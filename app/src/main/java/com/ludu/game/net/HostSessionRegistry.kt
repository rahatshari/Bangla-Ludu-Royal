package com.ludu.game.net

import com.ludu.game.engine.Phase
import com.ludu.game.engine.PlayerColor

/**
 * Pure, authoritative session & seat registry for a hosted multiplayer room (Phase 3 Section 5, 6, 8).
 *
 * Separates game-seat identity from transient TCP/Bluetooth connection state so:
 *  1. 4-digit Room PINs are verified in constant time before granting access.
 *  2. Host can kick any connected client and revoke their session token.
 *  3. Clients who suffer temporary Wi-Fi drops during an active match can reconnect
 *     using their [ClientSession.reconnectToken] and reclaim their exact seat & colour
 *     without creating duplicate players or duplicate turns.
 */
class HostSessionRegistry(
    val roomPin: String = "",
) {
    data class ClientSession(
        val clientId: String,
        val reconnectToken: String,
        var color: PlayerColor,
        val name: String,
        val avatar: String,
        var connected: Boolean = true,
        var kicked: Boolean = false,
    )

    sealed interface HelloOutcome {
        data class JoinedLobby(
            val session: ClientSession,
            val updatedLobbySeats: List<Seat>,
        ) : HelloOutcome

        data class ReconnectedGame(
            val session: ClientSession,
            val seatIndex: Int,
            val updatedLobbySeats: List<Seat>,
            val updatedGameSeats: List<Seat>,
        ) : HelloOutcome

        data class Rejected(val reason: String) : HelloOutcome
    }

    private var clientCounter = 0
    private val sessionsById = LinkedHashMap<String, ClientSession>()

    fun sessionFor(clientId: String): ClientSession? = sessionsById[clientId]

    fun activeRemoteSessions(): List<ClientSession> =
        sessionsById.values.filter { !it.kicked }

    /** Syncs stored session colours whenever the host swaps two seats in the Lobby. */
    fun syncLobbySeatColors(lobbySeats: List<Seat>) {
        for (seat in lobbySeats) {
            if (seat.owner.isNotEmpty() && seat.owner in sessionsById) {
                sessionsById[seat.owner]?.color = seat.color
            }
        }
    }

    fun clear() {
        clientCounter = 0
        sessionsById.clear()
    }

    /**
     * Evaluates an incoming [Msg.Hello] for either fresh Lobby join or mid-game Reconnection.
     */
    fun handleHello(
        msg: Msg.Hello,
        inActiveGame: Boolean,
        gamePhase: Phase?,
        lobbySeats: List<Seat>,
        gameSeats: List<Seat>,
    ): HelloOutcome {
        if (msg.version != PROTOCOL_VERSION) {
            return HelloOutcome.Rejected(RejectReason.VERSION)
        }
        if (!RoomSecurity.verifyPin(roomPin, msg.pin)) {
            return HelloOutcome.Rejected(RejectReason.BAD_PIN)
        }

        val cleanName = ProtocolValidator.sanitizeName(msg.name, "?")
        val cleanAvatar = msg.avatar.trim().take(8).ifBlank { "🎲" }

        // 1. Check if client presented a valid reconnection token (works in both Lobby & Active Game!)
        val tokenCandidate = msg.reconnectToken.trim()
        val matchedSession = if (tokenCandidate.isNotEmpty()) {
            sessionsById.values.firstOrNull { !it.kicked && it.reconnectToken == tokenCandidate }
        } else {
            null
        }

        if (inActiveGame) {
            if (gamePhase == Phase.OVER) {
                return HelloOutcome.Rejected(RejectReason.GAME_ENDED)
            }
            // Fallback if app process restarted but user re-entered valid Room PIN + exact disconnected name
            val targetSession = matchedSession ?: sessionsById.values.firstOrNull {
                !it.kicked && !it.connected && it.name.equals(cleanName, ignoreCase = true)
            } ?: return HelloOutcome.Rejected(RejectReason.RECONNECT_FAILED)

            val seatIndex = gameSeats.indexOfFirst { it.color == targetSession.color }
            if (seatIndex < 0) {
                return HelloOutcome.Rejected(RejectReason.RECONNECT_FAILED)
            }

            targetSession.connected = true
            val restoredSeat = Seat(
                color = targetSession.color,
                name = targetSession.name,
                type = SeatType.REMOTE,
                owner = targetSession.clientId,
                avatar = targetSession.avatar,
                isProfile = false,
            )
            val newGameSeats = gameSeats.toMutableList().also { it[seatIndex] = restoredSeat }
            val newLobbySeats = lobbySeats.map {
                if (it.color == targetSession.color) restoredSeat else it
            }
            return HelloOutcome.ReconnectedGame(
                session = targetSession,
                seatIndex = seatIndex,
                updatedLobbySeats = newLobbySeats,
                updatedGameSeats = newGameSeats,
            )
        }

        // 2. Lobby Join (or Lobby Rejoin)
        if (matchedSession != null) {
            val existingIdx = lobbySeats.indexOfFirst { it.owner == matchedSession.clientId || (it.type == SeatType.EMPTY && it.color == matchedSession.color) }
            if (existingIdx >= 0) {
                matchedSession.connected = true
                matchedSession.color = lobbySeats[existingIdx].color
                val restoredSeat = Seat(
                    color = matchedSession.color,
                    name = matchedSession.name,
                    type = SeatType.REMOTE,
                    owner = matchedSession.clientId,
                    avatar = matchedSession.avatar,
                    isProfile = false,
                )
                val updated = lobbySeats.toMutableList().also { it[existingIdx] = restoredSeat }
                return HelloOutcome.JoinedLobby(matchedSession, updated)
            }
        }

        val emptyIdx = lobbySeats.indexOfFirst { it.type == SeatType.EMPTY }
        if (emptyIdx < 0) {
            return HelloOutcome.Rejected(RejectReason.FULL)
        }

        val newId = "c${++clientCounter}"
        val session = ClientSession(
            clientId = newId,
            reconnectToken = RoomSecurity.generateReconnectToken(),
            color = lobbySeats[emptyIdx].color,
            name = cleanName,
            avatar = cleanAvatar,
            connected = true,
        )
        sessionsById[newId] = session
        val assignedSeat = Seat(
            color = session.color,
            name = session.name,
            type = SeatType.REMOTE,
            owner = session.clientId,
            avatar = session.avatar,
            isProfile = false,
        )
        val updatedLobby = lobbySeats.toMutableList().also { it[emptyIdx] = assignedSeat }
        return HelloOutcome.JoinedLobby(session, updatedLobby)
    }

    /**
     * Marks [clientId] disconnected. In Lobby, frees the seat; in Active Game, preserves
     * the session for reconnection while temporarily converting the seat to an AI stand-in.
     */
    fun onClientDisconnected(
        clientId: String,
        inActiveGame: Boolean,
        aiSuffix: String,
        lobbySeats: List<Seat>,
        gameSeats: List<Seat>,
    ): Pair<List<Seat>, List<Seat>> {
        val session = sessionsById[clientId]
        session?.connected = false

        return if (inActiveGame && session != null && !session.kicked) {
            val updatedGameSeats = gameSeats.map { seat ->
                if (seat.color == session.color && (seat.owner == clientId || seat.type == SeatType.REMOTE)) {
                    seat.copy(
                        type = SeatType.AI,
                        owner = clientId,
                        name = "${session.name} ($aiSuffix)",
                        avatar = "🤖",
                        isProfile = false,
                    )
                } else {
                    seat
                }
            }
            lobbySeats to updatedGameSeats
        } else {
            val updatedLobby = lobbySeats.map { if (it.owner == clientId) Seat(it.color) else it }
            updatedLobby to gameSeats
        }
    }

    /**
     * Permanently kicks [clientId] from the room, revoking their reconnection token.
     */
    fun kickClient(
        clientId: String,
        inActiveGame: Boolean,
        aiSuffix: String,
        lobbySeats: List<Seat>,
        gameSeats: List<Seat>,
    ): Pair<List<Seat>, List<Seat>>? {
        val session = sessionsById[clientId] ?: return null
        session.kicked = true
        session.connected = false

        val updatedLobby = lobbySeats.map { if (it.owner == clientId) Seat(it.color) else it }
        val updatedGame = if (inActiveGame) {
            gameSeats.map { seat ->
                if (seat.color == session.color) {
                    seat.copy(
                        type = SeatType.AI,
                        owner = "host",
                        name = "${session.name} ($aiSuffix)",
                        avatar = "🤖",
                        isProfile = false,
                    )
                } else {
                    seat
                }
            }
        } else {
            gameSeats
        }
        return updatedLobby to updatedGame
    }
}
