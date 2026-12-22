package com.ludu.game.net

import com.ludu.game.engine.Board
import com.ludu.game.engine.GameState
import com.ludu.game.engine.MoveChoice
import com.ludu.game.engine.PlayerColor
import com.ludu.game.engine.RuleSet
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID

const val PROTOCOL_VERSION = 6

object RejectReason {
    const val FULL = "full"
    const val STARTED = "started"
    const val VERSION = "version"
    const val BAD_PIN = "bad_pin"
    const val KICKED = "kicked"
    const val RECONNECT_FAILED = "reconnect_failed"
    const val GAME_ENDED = "game_ended"
    const val TOKEN_EXPIRED = "token_expired"
    const val TOKEN_REVOKED = "token_revoked"
    const val AUTH_FAILED = "auth_failed"
    const val RATE_LIMITED = "rate_limited"
}

@Serializable
enum class SeatType { EMPTY, LOCAL, AI, REMOTE }

/**
 * A seat at the table. [owner] is "host" for seats controlled on the host phone,
 * or the client id for seats controlled by a connected phone.
 */
@Serializable
data class Seat(
    val color: PlayerColor,
    val name: String = "",
    val type: SeatType = SeatType.EMPTY,
    val owner: String = "",
    val avatar: String = "🎲",
    val isProfile: Boolean = false,
)

/**
 * Messages exchanged between phones. One JSON object per line (max 16 KB).
 * Over Wi-Fi/Hotspot, every frame after the ECDH+PIN handshake is wrapped inside an
 * AES-256-GCM authenticated [EncryptedFrame] envelope.
 * The host is authoritative: clients only send requests (hello / roll / move / chat / ping / pong / bye)
 * and the host broadcasts validated state transitions to everybody.
 */
@Serializable
sealed interface Msg {
    // client -> host
    @Serializable @SerialName("hello")
    data class Hello(
        val name: String,
        val version: Int = PROTOCOL_VERSION,
        val avatar: String = "🎲",
        val pin: String = "",
        val reconnectToken: String = "",
    ) : Msg {
        /** Mask sensitive PIN & reconnect token so accidental string formatting never leaks to Logcat. */
        override fun toString(): String =
            "Hello(name=$name, version=$version, avatar=$avatar, pin=${if (pin.isEmpty()) "<empty>" else "****"}, reconnectToken=${if (reconnectToken.isEmpty()) "<empty>" else "****"})"
    }

    @Serializable @SerialName("roll")
    data object Roll : Msg

    @Serializable @SerialName("move")
    data class Move(val choice: MoveChoice) : Msg

    @Serializable @SerialName("select_die")
    data class SelectDie(val index: Int) : Msg

    // client <-> host (live emoji & quick-chat reaction)
    @Serializable @SerialName("chat")
    data class Chat(
        val senderColor: PlayerColor,
        val senderName: String,
        val emoji: String = "",
        val text: String = "",
    ) : Msg

    // client <-> host keepalive
    @Serializable @SerialName("ping")
    data class Ping(val ts: Long = 0L) : Msg

    @Serializable @SerialName("pong")
    data class Pong(val ts: Long = 0L) : Msg

    // host -> client
    @Serializable @SerialName("welcome")
    data class Welcome(
        val clientId: String,
        val reconnectToken: String = "",
        val reconnected: Boolean = false,
        val roomId: String = "",
        val tokenExpiresAtMs: Long = 0L,
    ) : Msg {
        override fun toString(): String =
            "Welcome(clientId=$clientId, reconnected=$reconnected, roomId=$roomId, tokenExpiresAtMs=$tokenExpiresAtMs, reconnectToken=${if (reconnectToken.isEmpty()) "<empty>" else "****"})"
    }

    @Serializable @SerialName("lobby")
    data class Lobby(val seats: List<Seat>, val rules: RuleSet) : Msg

    @Serializable @SerialName("start")
    data class Start(val seats: List<Seat>, val rules: RuleSet, val state: GameState) : Msg

    @Serializable @SerialName("state")
    data class State(val seats: List<Seat>, val state: GameState) : Msg

    @Serializable @SerialName("reject")
    data class Reject(val reason: String) : Msg

    @Serializable @SerialName("kicked")
    data class Kicked(val reason: String = RejectReason.KICKED) : Msg

    // multiplayer post-game Play Again voting (everyone stays connected!)
    @Serializable @SerialName("rematch_vote")
    data object RematchVote : Msg

    @Serializable @SerialName("rematch_status")
    data class RematchStatus(val readyIds: List<String>, val totalCount: Int) : Msg

    // both
    @Serializable @SerialName("bye")
    data object Bye : Msg
}

val ProtocolJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    classDiscriminator = "t"
}

fun Msg.encode(): String = ProtocolJson.encodeToString(Msg.serializer(), this)
fun decodeMsg(line: String): Msg = ProtocolJson.decodeFromString(Msg.serializer(), line)

/**
 * Cryptographic Room PIN & Reconnect Token utilities (Phase 3 & Phase 4).
 * Never logs PINs or tokens.
 */
object RoomSecurity {
    private val secureRandom = SecureRandom()

    /** Generates a random 4-digit numeric PIN (`"0000"` .. `"9999"`). */
    fun generatePin(): String {
        val code = secureRandom.nextInt(10_000)
        return code.toString().padStart(4, '0')
    }

    /** Generates a 256-bit cryptographically random reconnection token (`SecureRandom`, 32 bytes). */
    fun generateReconnectToken(): String {
        val bytes = ByteArray(32)
        secureRandom.nextBytes(bytes)
        return Base64Codec.encode(bytes)
    }

    /** Generates a unique room/session identifier to prevent duplicate restored host sessions. */
    fun generateRoomId(): String = UUID.randomUUID().toString()

    /** Validates that [pin] is exactly 4 ASCII digits. */
    fun isWellFormedPin(pin: String): Boolean =
        pin.length == 4 && pin.all { it in '0'..'9' }

    /**
     * Constant-time PIN verification using [MessageDigest.isEqual] to prevent timing side-channels.
     * When [expectedPin] is empty (e.g. Bluetooth mode), no PIN is required.
     */
    fun verifyPin(expectedPin: String, candidatePin: String): Boolean {
        if (expectedPin.isEmpty()) return true
        val cleanCandidate = candidatePin.trim()
        if (!isWellFormedPin(cleanCandidate)) return false
        val a = expectedPin.toByteArray(Charsets.UTF_8)
        val b = cleanCandidate.toByteArray(Charsets.UTF_8)
        return MessageDigest.isEqual(a, b)
    }
}

/**
 * Strict Host & Client protocol validator (Phase 3 Section 4).
 * Rejects invalid seat lists, out-of-range token/player indices, malformed GameStates,
 * and unexpected message directions.
 */
object ProtocolValidator {
    private const val MAX_NAME_LEN = 24
    private const val MAX_CHAT_LEN = 80
    private const val MAX_EMOJI_LEN = 12

    fun isAllowedFromClient(msg: Msg): Boolean = when (msg) {
        is Msg.Hello,
        is Msg.Roll,
        is Msg.Move,
        is Msg.SelectDie,
        is Msg.Chat,
        is Msg.Ping,
        is Msg.Pong,
        is Msg.RematchVote,
        is Msg.Bye,
        -> true
        else -> false
    }

    fun isAllowedFromHost(msg: Msg): Boolean = when (msg) {
        is Msg.Welcome,
        is Msg.Lobby,
        is Msg.Start,
        is Msg.State,
        is Msg.Chat,
        is Msg.Reject,
        is Msg.Kicked,
        is Msg.Ping,
        is Msg.Pong,
        is Msg.RematchStatus,
        is Msg.Bye,
        -> true
        else -> false
    }

    fun isValidMoveChoice(choice: MoveChoice, playerCount: Int): Boolean =
        choice.player in 0 until playerCount && choice.token in 0..3

    fun sanitizeName(raw: String, fallback: String = "?"): String =
        raw.trim().replace(Regex("[\\r\\n\\t]"), " ").take(16).ifBlank { fallback }

    fun sanitizeChat(msg: Msg.Chat, authoritativeSeat: Seat): Msg.Chat = Msg.Chat(
        senderColor = authoritativeSeat.color,
        senderName = authoritativeSeat.name.take(MAX_NAME_LEN),
        emoji = msg.emoji.trim().take(MAX_EMOJI_LEN),
        text = msg.text.trim().replace(Regex("[\\r\\n]"), " ").take(MAX_CHAT_LEN),
    )

    fun isValidLobbySeats(seats: List<Seat>): Boolean {
        if (seats.size != 4) return false
        val colors = seats.map { it.color }
        if (colors != PlayerColor.entries) return false
        return seats.all { it.name.length <= 40 && it.avatar.length <= 16 }
    }

    fun isValidActiveSeats(seats: List<Seat>): Boolean {
        if (seats.size !in 2..4) return false
        if (seats.map { it.color }.distinct().size != seats.size) return false
        return seats.all { it.type != SeatType.EMPTY && it.name.length <= 40 }
    }

    fun isValidRuleSet(rules: RuleSet): Boolean {
        if (rules.releaseValues.isEmpty() || rules.releaseValues.any { it !in 1..6 }) return false
        if (rules.maxConsecutiveSixes !in 0..10) return false
        if (rules.turnTimerSeconds !in 0..300) return false
        return true
    }

    fun isValidGameState(state: GameState, expectedPlayerCount: Int = state.players.size): Boolean {
        if (state.players.size !in 2..4 || state.players.size != expectedPlayerCount) return false
        if (state.players.map { it.color }.distinct().size != state.players.size) return false
        if (state.current !in state.players.indices) return false
        if (state.dice !in 0..6) return false
        if (state.consecutiveSixes < 0) return false
        if (state.version < 0 || state.rollId < 0) return false

        for (p in state.players) {
            if (p.tokens.size != 4) return false
            if (p.tokens.any { it < Board.YARD || it > Board.FINISH }) return false
            if (p.captures < 0 || p.sixes < 0 || p.moves < 0) return false
        }

        if (state.ranking.any { it !in state.players.indices }) return false
        if (state.ranking.distinct().size != state.ranking.size) return false

        if (state.movable.any { !isValidMoveChoice(it, state.players.size) }) return false
        if (state.diceHistory.size > 16 || state.diceHistory.any { it !in 1..6 }) return false

        val ev = state.lastEvent
        if (ev.player !in -1 until state.players.size) return false
        if (ev.victim !in -1 until state.players.size) return false
        if (ev.movedOwner !in -1 until state.players.size) return false
        if (ev.movedToken !in -1..3) return false
        if (ev.capturedTokens.any { !isValidMoveChoice(it, state.players.size) }) return false

        return true
    }
}
