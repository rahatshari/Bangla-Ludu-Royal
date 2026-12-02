package com.ludu.game.net

import com.ludu.game.engine.GameState
import com.ludu.game.engine.MoveChoice
import com.ludu.game.engine.PlayerColor
import com.ludu.game.engine.RuleSet
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

const val PROTOCOL_VERSION = 3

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
)

/**
 * Messages exchanged between phones. One JSON object per line.
 * The host is authoritative: clients only send requests (roll / move / chat) and the host
 * broadcasts the resulting [GameState] and chat reactions to everybody.
 */
@Serializable
sealed interface Msg {
    // client -> host
    @Serializable @SerialName("hello")
    data class Hello(
        val name: String,
        val version: Int = PROTOCOL_VERSION,
        val avatar: String = "🎲",
    ) : Msg

    @Serializable @SerialName("roll")
    data object Roll : Msg

    @Serializable @SerialName("move")
    data class Move(val choice: MoveChoice) : Msg

    // client <-> host (live emoji & quick-chat reaction)
    @Serializable @SerialName("chat")
    data class Chat(
        val senderColor: PlayerColor,
        val senderName: String,
        val emoji: String = "",
        val text: String = "",
    ) : Msg

    // host -> client
    @Serializable @SerialName("welcome")
    data class Welcome(val clientId: String) : Msg

    @Serializable @SerialName("lobby")
    data class Lobby(val seats: List<Seat>, val rules: RuleSet) : Msg

    @Serializable @SerialName("start")
    data class Start(val seats: List<Seat>, val rules: RuleSet, val state: GameState) : Msg

    @Serializable @SerialName("state")
    data class State(val seats: List<Seat>, val state: GameState) : Msg

    @Serializable @SerialName("reject")
    data class Reject(val reason: String) : Msg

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
