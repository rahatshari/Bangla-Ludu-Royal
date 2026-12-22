package com.ludu.game.engine

import kotlinx.serialization.Serializable

/**
 * The four player colours. Order matters: this is the clockwise turn order
 * and the order of the starting squares on the main track.
 *
 * In team play, opposite corners are partners:
 *  - Team 0: [RED] + [YELLOW]
 *  - Team 1: [GREEN] + [BLUE]
 */
@Serializable
enum class PlayerColor(val startIndex: Int) {
    RED(0), GREEN(13), YELLOW(26), BLUE(39);

    val partner: PlayerColor
        get() = when (this) {
            RED -> YELLOW
            YELLOW -> RED
            GREEN -> BLUE
            BLUE -> GREEN
        }

    val teamId: Int
        get() = when (this) {
            RED, YELLOW -> 0
            GREEN, BLUE -> 1
        }
}

@Serializable
enum class Phase { ROLL, MOVE, OVER }

/** Identifies a specific token on the board: [player] index in [GameState.players] and [token] index `0..3`. */
@Serializable
data class MoveChoice(
    val player: Int,
    val token: Int,
)

/** A short description of what happened last, used by the UI for messages, animations, and sounds. */
@Serializable
enum class EventType {
    NONE, ROLLED, NO_MOVE, MOVED, RELEASED, CAPTURED, REACHED_HOME, THREE_SIXES, PLAYER_FINISHED, GAME_OVER
}

@Serializable
data class GameEvent(
    val type: EventType = EventType.NONE,
    /** Turn player who acted. */
    val player: Int = -1,
    val victim: Int = -1,
    val dice: Int = 0,
    /** Owner of the token that was moved (may be [player]'s partner in team play). */
    val movedOwner: Int = -1,
    /** Token index (`0..3`) that was moved, or `-1` if none. */
    val movedToken: Int = -1,
    /** Relative position before the move (`Board.YARD` .. `55`). */
    val fromPos: Int = -1,
    /** Relative position after the move (`0` .. `Board.FINISH`). */
    val toPos: Int = -1,
    /** Specific `(player, token)` pairs that were cut on this move. */
    val capturedTokens: List<MoveChoice> = emptyList(),
)

/**
 * Token positions are stored relative to the player's own start square:
 *  - [Board.YARD] (-1)         : still in the yard (house)
 *  - 0 .. [Board.LAST_TRACK]  : on the shared main track
 *  - 51 .. 55                 : inside the player's home column
 *  - [Board.FINISH] (56)       : reached home (finished)
 */
@Serializable
data class PlayerState(
    val color: PlayerColor,
    val name: String,
    val tokens: List<Int>,
    /** Number of opponent tokens cut by this player/seat. */
    val captures: Int = 0,
    /** Number of sixes rolled by this player/seat. */
    val sixes: Int = 0,
    /** Total moves performed by this player/seat. */
    val moves: Int = 0,
    /** Live score for Ludo King Rush Mode (steps + captures + home bonus). */
    val score: Int = 0,
    /** Consecutive/total timed-out turns for Ludo King 3-Life (heart) rule. */
    val missedTurns: Int = 0,
    /** Free-form counters that custom/regional rules may use. */
    val flags: Map<String, Int> = emptyMap(),
) {
    val finished: Boolean get() = tokens.all { it == Board.FINISH }
}

@Serializable
data class GameState(
    val players: List<PlayerState>,
    val current: Int = 0,
    val phase: Phase = Phase.ROLL,
    /** The last dice value rolled (0 = not rolled yet). */
    val dice: Int = 0,
    val consecutiveSixes: Int = 0,
    /** Indices into [players], in finishing order. */
    val ranking: List<Int> = emptyList(),
    val lastEvent: GameEvent = GameEvent(),
    /** Monotonically increasing counter; changes on every state mutation (useful for network sync / animations). */
    val version: Int = 0,
    /** Incremented on every dice roll (used to trigger the dice animation). */
    val rollId: Int = 0,
    /** Legal `(player, token)` choices available to [current] in [Phase.MOVE]. */
    val movable: List<MoveChoice> = emptyList(),
    /** Recent dice values rolled (up to last 8 rolls) for the modern dice history strip. */
    val diceHistory: List<Int> = emptyList(),
    /** Total turns/actions elapsed in the match. */
    val turnCount: Int = 0,
    /** Queued dice values for stacked-roll mode (e.g. [6, 2] rolled before moving). */
    val pendingDice: List<Int> = emptyList(),
    /** Index inside [pendingDice] currently selected to move. */
    val activeDieIndex: Int = 0,
) {
    val currentPlayer: PlayerState get() = players[current]
}
