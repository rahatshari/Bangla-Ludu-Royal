package com.ludu.game.net

import com.ludu.game.engine.Phase
import com.ludu.game.engine.PlayerColor
import kotlinx.serialization.Serializable
import java.security.MessageDigest

/**
 * Pure, authoritative session & seat registry for a hosted multiplayer room (Phase 3 & Phase 4).
 *
 * Phase 4 Hardening:
 *  1. 4-digit Room PINs and 256-bit reconnection tokens are verified in constant time.
 *  2. Enforces token TTL expiration ([RejectReason.TOKEN_EXPIRED]) and single-use token rotation
 *     on every reconnect — previously used tokens move to [revokedTokens] and are permanently
 *     rejected ([RejectReason.TOKEN_REVOKED]) on replay.
 *  3. Disallows tokenless name-only mid-game seat takeover to prevent session hijacking.
 *  4. Exports and restores validated [RegistrySnapshot]s so Host Process Recovery preserves
 *     exact client seats, active tokens, and revoked-token history without duplicate sessions.
 */
class HostSessionRegistry(
    val roomPin: String = "",
    val roomId: String = RoomSecurity.generateRoomId(),
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val tokenTtlMs: Long = DEFAULT_TOKEN_TTL_MS,
) {
    data class ClientSession(
        val clientId: String,
        var reconnectToken: String,
        var color: PlayerColor,
        val name: String,
        val avatar: String,
        var connected: Boolean = true,
        var kicked: Boolean = false,
        var tokenExpiresAtMs: Long = Long.MAX_VALUE,
    ) {
        override fun toString(): String =
            "ClientSession(clientId=$clientId, color=$color, name=$name, connected=$connected, kicked=$kicked, tokenExpiresAtMs=$tokenExpiresAtMs, reconnectToken=****)"
    }

    @Serializable
    data class PersistedClientSession(
        val clientId: String,
        val reconnectToken: String,
        val color: PlayerColor,
        val name: String,
        val avatar: String,
        val kicked: Boolean,
        val tokenExpiresAtMs: Long,
    ) {
        override fun toString(): String =
            "PersistedClientSession(clientId=$clientId, color=$color, name=$name, kicked=$kicked, tokenExpiresAtMs=$tokenExpiresAtMs, reconnectToken=****)"
    }

    @Serializable
    data class RegistrySnapshot(
        val roomId: String,
        val roomPin: String,
        val clientCounter: Int,
        val sessions: List<PersistedClientSession>,
        val revokedTokens: List<String> = emptyList(),
    ) {
        override fun toString(): String =
            "RegistrySnapshot(roomId=$roomId, clientCounter=$clientCounter, sessions=${sessions.size}, revoked=${revokedTokens.size}, roomPin=****)"
    }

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
    private val revokedTokens = LinkedHashSet<String>()

    fun sessionFor(clientId: String): ClientSession? = sessionsById[clientId]

    fun activeRemoteSessions(): List<ClientSession> =
        sessionsById.values.filter { !it.kicked }

    fun isTokenRevoked(token: String): Boolean {
        val candidate = token.trim()
        if (candidate.isEmpty()) return false
        return revokedTokens.any { constantTimeEquals(it, candidate) } ||
            sessionsById.values.any { it.kicked && constantTimeEquals(it.reconnectToken, candidate) }
    }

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
        revokedTokens.clear()
    }

    fun exportSnapshot(): RegistrySnapshot = RegistrySnapshot(
        roomId = roomId,
        roomPin = roomPin,
        clientCounter = clientCounter,
        sessions = sessionsById.values.map {
            PersistedClientSession(
                clientId = it.clientId,
                reconnectToken = it.reconnectToken,
                color = it.color,
                name = it.name,
                avatar = it.avatar,
                kicked = it.kicked,
                tokenExpiresAtMs = it.tokenExpiresAtMs,
            )
        },
        revokedTokens = revokedTokens.take(MAX_REVOKED_HISTORY),
    )

    /**
     * Evaluates an incoming [Msg.Hello] for either fresh Lobby join or mid-game Reconnection.
     * Enforces constant-time PIN/token comparison, TTL expiration, revocation checks, and
     * automatic single-use token rotation on reconnection.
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
        if (inActiveGame && gamePhase == Phase.OVER) {
            return HelloOutcome.Rejected(RejectReason.GAME_ENDED)
        }

        val now = clockMs()
        val cleanName = ProtocolValidator.sanitizeName(msg.name, "?")
        val cleanAvatar = msg.avatar.trim().take(8).ifBlank { "🎲" }
        val tokenCandidate = msg.reconnectToken.trim()

        var matchedSession: ClientSession? = null
        if (tokenCandidate.isNotEmpty()) {
            val kickedOwner = sessionsById.values.firstOrNull {
                it.kicked && constantTimeEquals(it.reconnectToken, tokenCandidate)
            }
            if (kickedOwner != null) {
                return HelloOutcome.Rejected(RejectReason.RECONNECT_FAILED)
            }

            if (revokedTokens.any { constantTimeEquals(it, tokenCandidate) }) {
                return HelloOutcome.Rejected(RejectReason.TOKEN_REVOKED)
            }

            val found = sessionsById.values.firstOrNull {
                !it.kicked && constantTimeEquals(it.reconnectToken, tokenCandidate)
            }
            if (found != null) {
                if (now > found.tokenExpiresAtMs) {
                    recordRevokedToken(found.reconnectToken)
                    found.reconnectToken = RoomSecurity.generateReconnectToken()
                    found.tokenExpiresAtMs = 0L
                    return HelloOutcome.Rejected(RejectReason.TOKEN_EXPIRED)
                }
                matchedSession = found
            } else if (inActiveGame) {
                return HelloOutcome.Rejected(RejectReason.RECONNECT_FAILED)
            }
        } else if (inActiveGame) {
            // Mid-game reconnection strictly requires a valid cryptographic reconnection token
            return HelloOutcome.Rejected(RejectReason.RECONNECT_FAILED)
        }

        // 1. Mid-Game Reconnection
        if (inActiveGame) {
            val targetSession = matchedSession ?: return HelloOutcome.Rejected(RejectReason.RECONNECT_FAILED)
            val seatIndex = gameSeats.indexOfFirst { it.color == targetSession.color }
            if (seatIndex < 0) {
                return HelloOutcome.Rejected(RejectReason.RECONNECT_FAILED)
            }

            rotateSessionToken(targetSession, now)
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

        // 2. Lobby Rejoin (with valid existing token) or Fresh Lobby Join
        if (matchedSession != null) {
            val existingIdx = lobbySeats.indexOfFirst {
                it.owner == matchedSession.clientId || (it.type == SeatType.EMPTY && it.color == matchedSession.color)
            }
            if (existingIdx >= 0) {
                rotateSessionToken(matchedSession, now)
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

        val occupiedSeats = lobbySeats.filter { it.type != SeatType.EMPTY }
        val preferredOppositeIdx = if (occupiedSeats.size == 1) {
            val oppositeColor = occupiedSeats.first().color.partner
            lobbySeats.indexOfFirst { it.color == oppositeColor && it.type == SeatType.EMPTY }
        } else {
            -1
        }
        val emptyIdx = if (preferredOppositeIdx >= 0) {
            preferredOppositeIdx
        } else {
            lobbySeats.indexOfFirst { it.type == SeatType.EMPTY }
        }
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
            kicked = false,
            tokenExpiresAtMs = now + tokenTtlMs,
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
     * the session for reconnection (refreshing its TTL window) while temporarily converting
     * the seat to an AI stand-in.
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
            session.tokenExpiresAtMs = clockMs() + tokenTtlMs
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
        recordRevokedToken(session.reconnectToken)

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

    private fun rotateSessionToken(session: ClientSession, nowMs: Long) {
        recordRevokedToken(session.reconnectToken)
        session.reconnectToken = RoomSecurity.generateReconnectToken()
        session.tokenExpiresAtMs = nowMs + tokenTtlMs
    }

    private fun recordRevokedToken(oldToken: String) {
        if (oldToken.isEmpty()) return
        if (revokedTokens.size >= MAX_REVOKED_HISTORY) {
            val first = revokedTokens.firstOrNull()
            if (first != null) revokedTokens.remove(first)
        }
        revokedTokens += oldToken
    }

    private fun constantTimeEquals(a: String, b: String): Boolean =
        MessageDigest.isEqual(a.toByteArray(Charsets.UTF_8), b.toByteArray(Charsets.UTF_8))

    companion object {
        const val DEFAULT_TOKEN_TTL_MS = 30L * 60L * 1_000L // 30 minutes
        private const val MAX_REVOKED_HISTORY = 128

        fun fromSnapshot(
            snapshot: RegistrySnapshot,
            clockMs: () -> Long = { System.currentTimeMillis() },
            tokenTtlMs: Long = DEFAULT_TOKEN_TTL_MS,
        ): HostSessionRegistry {
            val reg = HostSessionRegistry(
                roomPin = snapshot.roomPin,
                roomId = snapshot.roomId,
                clockMs = clockMs,
                tokenTtlMs = tokenTtlMs,
            )
            reg.clientCounter = snapshot.clientCounter.coerceAtLeast(snapshot.sessions.size)
            reg.revokedTokens.addAll(snapshot.revokedTokens.filter { it.isNotEmpty() }.take(MAX_REVOKED_HISTORY))
            for (ps in snapshot.sessions) {
                reg.sessionsById[ps.clientId] = ClientSession(
                    clientId = ps.clientId,
                    reconnectToken = ps.reconnectToken,
                    color = ps.color,
                    name = ps.name,
                    avatar = ps.avatar,
                    connected = false, // Clients must establish a fresh socket after host process restart
                    kicked = ps.kicked,
                    tokenExpiresAtMs = ps.tokenExpiresAtMs,
                )
            }
            return reg
        }
    }
}
