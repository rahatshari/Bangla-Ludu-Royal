package com.ludu.game.engine

/**
 * Board geometry for a classic 15x15 Ludo board.
 * Cells are addressed as (col, row) with (0,0) at the top-left.
 *
 * Layout: RED yard top-left, GREEN top-right, YELLOW bottom-right, BLUE bottom-left.
 * Tokens move clockwise.
 */
object Board {
    const val YARD = -1
    const val TRACK_LENGTH = 52
    /** Last relative position on the main track before turning into the home column. */
    const val LAST_TRACK = 50
    const val HOME_COLUMN_START = 51
    const val FINISH = 56

    data class Cell(val col: Int, val row: Int)

    /** The 52 squares of the shared main track, starting at RED's start square. */
    val track: List<Cell> = buildList {
        for (x in 1..5) add(Cell(x, 6))          // 0..4
        for (y in 5 downTo 0) add(Cell(6, y))    // 5..10
        add(Cell(7, 0))                          // 11
        for (y in 0..5) add(Cell(8, y))          // 12..17
        for (x in 9..14) add(Cell(x, 6))         // 18..23
        add(Cell(14, 7))                         // 24
        for (x in 14 downTo 9) add(Cell(x, 8))   // 25..30
        for (y in 9..14) add(Cell(8, y))         // 31..36
        add(Cell(7, 14))                         // 37
        for (y in 14 downTo 9) add(Cell(6, y))   // 38..43
        for (x in 5 downTo 0) add(Cell(x, 8))    // 44..49
        add(Cell(0, 7))                          // 50
        add(Cell(0, 6))                          // 51
    }

    /** Home column cells (relative positions 51..55) for each colour. */
    fun homeColumn(color: PlayerColor): List<Cell> = when (color) {
        PlayerColor.RED -> (1..5).map { Cell(it, 7) }
        PlayerColor.GREEN -> (1..5).map { Cell(7, it) }
        PlayerColor.YELLOW -> (13 downTo 9).map { Cell(it, 7) }
        PlayerColor.BLUE -> (13 downTo 9).map { Cell(7, it) }
    }

    /** Top-left cell of the 6x6 yard for each colour. */
    fun yardOrigin(color: PlayerColor): Cell = when (color) {
        PlayerColor.RED -> Cell(0, 0)
        PlayerColor.GREEN -> Cell(9, 0)
        PlayerColor.YELLOW -> Cell(9, 9)
        PlayerColor.BLUE -> Cell(0, 9)
    }

    /** Absolute track index (0..51) for a relative position on the main track, or null if not on the track. */
    fun absolute(color: PlayerColor, rel: Int): Int? =
        if (rel in 0..LAST_TRACK) (color.startIndex + rel) % TRACK_LENGTH else null

    /** Start squares of all colours. */
    val startSquares: Set<Int> = PlayerColor.entries.map { it.startIndex }.toSet()

    /** "Star" squares, 8 steps after each start square. */
    val starSquares: Set<Int> = PlayerColor.entries.map { (it.startIndex + 8) % TRACK_LENGTH }.toSet()

    /** Arrow shortcut squares used in the Arrow variation (4 steps after each start square). */
    val arrowSquares: Set<Int> = PlayerColor.entries.map { (it.startIndex + 4) % TRACK_LENGTH }.toSet()
    const val ARROW_BOOST = 4

    /** The cell a token with relative position [rel] is drawn in (null for yard/finish). */
    fun cellOf(color: PlayerColor, rel: Int): Cell? = when {
        rel in 0..LAST_TRACK -> track[absolute(color, rel)!!]
        rel in HOME_COLUMN_START until FINISH -> homeColumn(color)[rel - HOME_COLUMN_START]
        else -> null
    }
}
