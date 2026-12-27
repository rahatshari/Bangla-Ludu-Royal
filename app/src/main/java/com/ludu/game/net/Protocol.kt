package com.ludu.game.net

import com.ludu.game.engine.Board
import com.ludu.game.engine.GameEvent
import com.ludu.game.engine.GameState
import com.ludu.game.engine.MoveChoice
import com.ludu.game.engine.Phase
import com.ludu.game.engine.PlayerColor
import com.ludu.game.engine.PlayerState
import com.ludu.game.engine.RuleSet
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID

const val PROTOCOL_VERSION = 6

/** Bitmask capability advertised in [Msg.Hello.caps] indicating support for compact [Msg.Delta] frames. */
const val CAP_DELTA_SYNC = 1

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
        val caps: Int = CAP_DELTA_SYNC,
    ) : Msg {
        /** Mask sensitive PIN & reconnect token so accidental string formatting never leaks to Logcat. */
        override fun toString(): String =
            "Hello(name=$name, version=$version, avatar=$avatar, caps=$caps, pin=${if (pin.isEmpty()) "<empty>" else "****"}, reconnectToken=${if (reconnectToken.isEmpty()) "<empty>" else "****"})"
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

    /**
     * Ultra-compact, idempotent snapshot-delta (~120–210 bytes vs ~2.2 KB full [State]) for 2G/3G/low-network play.
     * Omits static [Seat] metadata and default-valued fields while carrying all token coordinates so even if
     * intermediate packets are coalesced or dropped, a single [Delta] reconstructs the exact [GameState].
     */
    @Serializable @SerialName("delta")
    data class Delta(
        val v: Int,
        val r: Int,
        val c: Int = 0,
        val ph: Phase = Phase.ROLL,
        val d: Int = 0,
        val s6: Int = 0,
        val tc: Int = 0,
        val tk: List<Int>,
        val st: List<Int> = emptyList(),
        val rk: List<Int> = emptyList(),
        val mv: List<Int> = emptyList(),
        val dh: List<Int> = emptyList(),
        val pd: List<Int> = emptyList(),
        val ad: Int = 0,
        val ev: GameEvent = GameEvent(),
        val fl: Map<Int, Map<String, Int>> = emptyMap(),
    ) : Msg {
        fun toGameState(seats: List<Seat>, previousPlayers: List<PlayerState>? = null): GameState? {
            val count = seats.size
            if (count !in 2..4 || tk.size != count * 4) return null
            if (st.isNotEmpty() && st.size != count * 5) return null
            val players = List(count) { idx ->
                val seat = seats[idx]
                val prev = previousPlayers?.getOrNull(idx)
                val baseTok = idx * 4
                val statBase = idx * 5
                PlayerState(
                    color = prev?.color ?: seat.color,
                    name = prev?.name ?: seat.name,
                    tokens = listOf(tk[baseTok], tk[baseTok + 1], tk[baseTok + 2], tk[baseTok + 3]),
                    captures = if (st.isEmpty()) 0 else st[statBase],
                    sixes = if (st.isEmpty()) 0 else st[statBase + 1],
                    moves = if (st.isEmpty()) 0 else st[statBase + 2],
                    score = if (st.isEmpty()) 0 else st[statBase + 3],
                    missedTurns = if (st.isEmpty()) 0 else st[statBase + 4],
                    flags = fl[idx] ?: emptyMap(),
                )
            }
            val unpackedMovable = mv.mapNotNull { packed ->
                if (packed < 0) return@mapNotNull null
                val pIdx = packed / 4
                val tIdx = packed % 4
                if (pIdx in 0 until count && tIdx in 0..3) MoveChoice(pIdx, tIdx) else return null
            }
            return GameState(
                players = players,
                current = c,
                phase = ph,
                dice = d,
                consecutiveSixes = s6,
                ranking = rk,
                lastEvent = ev,
                version = v,
                rollId = r,
                movable = unpackedMovable,
                diceHistory = dh,
                turnCount = tc,
                pendingDice = pd,
                activeDieIndex = ad,
            )
        }

        companion object {
            fun from(state: GameState): Delta {
                val tokensFlat = ArrayList<Int>(state.players.size * 4)
                var anyNonZeroStat = false
                val statsFlat = ArrayList<Int>(state.players.size * 5)
                val flagsMap = LinkedHashMap<Int, Map<String, Int>>()
                state.players.forEachIndexed { idx, p ->
                    tokensFlat.addAll(p.tokens)
                    if (p.captures != 0 || p.sixes != 0 || p.moves != 0 || p.score != 0 || p.missedTurns != 0) {
                        anyNonZeroStat = true
                    }
                    statsFlat.add(p.captures)
                    statsFlat.add(p.sixes)
                    statsFlat.add(p.moves)
                    statsFlat.add(p.score)
                    statsFlat.add(p.missedTurns)
                    if (p.flags.isNotEmpty()) flagsMap[idx] = p.flags
                }
                return Delta(
                    v = state.version,
                    r = state.rollId,
                    c = state.current,
                    ph = state.phase,
                    d = state.dice,
                    s6 = state.consecutiveSixes,
                    tc = state.turnCount,
                    tk = tokensFlat,
                    st = if (anyNonZeroStat) statsFlat else emptyList(),
                    rk = state.ranking,
                    mv = state.movable.map { it.player * 4 + it.token },
                    dh = state.diceHistory,
                    pd = state.pendingDice,
                    ad = state.activeDieIndex,
                    ev = state.lastEvent,
                    fl = flagsMap,
                )
            }
        }
    }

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

/** Preserved with `encodeDefaults = true` for deterministic Wi-Fi J-PAKE handshake transcripts & AEAD envelopes. */
val ProtocolJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    classDiscriminator = "t"
}

/** Compact wire JSON omitting default-valued fields (reduces frame sizes by 55–90% while remaining 100% backward-compatible). */
val CompactMsgJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = false
    classDiscriminator = "t"
}

fun Msg.encode(): String = CompactMsgJson.encodeToString(Msg.serializer(), this)
fun decodeMsg(line: String): Msg = CompactMsgJson.decodeFromString(Msg.serializer(), line)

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
        is Msg.Delta,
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
