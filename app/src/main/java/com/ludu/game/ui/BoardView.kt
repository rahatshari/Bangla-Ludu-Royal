package com.ludu.game.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ludu.game.engine.Board
import com.ludu.game.engine.EventType
import com.ludu.game.engine.GameEngine
import com.ludu.game.engine.GameEvent
import com.ludu.game.engine.GameState
import com.ludu.game.engine.MoveChoice
import com.ludu.game.engine.Phase
import com.ludu.game.engine.PlayerColor
import com.ludu.game.engine.RuleSet
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

/** Shared timing constants so [GameViewModel] audio/AI delays match [LudoBoard] hop & capture animations 1:1. */
internal const val HOP_MS_PER_STEP = 68L
internal const val CAPTURE_RETURN_BASE_MS = 340L
internal const val CAPTURE_STAGGER_MS = 65L

private val moveEventTypes = setOf(
    EventType.MOVED,
    EventType.RELEASED,
    EventType.CAPTURED,
    EventType.REACHED_HOME,
    EventType.PLAYER_FINISHED,
    EventType.GAME_OVER,
)

internal fun hopStepsFor(ev: GameEvent): Int {
    if (ev.type !in moveEventTypes || ev.movedOwner < 0 || ev.movedToken < 0 || ev.toPos < 0) return 0
    return when {
        ev.fromPos == Board.YARD -> 1
        ev.fromPos in 0 until ev.toPos -> ev.toPos - ev.fromPos
        ev.fromPos in 0..Board.LAST_TRACK && ev.toPos in 0 until ev.fromPos ->
            (Board.LAST_TRACK - ev.fromPos) + 1 + ev.toPos
        else -> 0
    }
}

internal fun captureReturnMsFor(victimCount: Int): Long =
    if (victimCount <= 0) 0L else CAPTURE_RETURN_BASE_MS + (victimCount - 1) * CAPTURE_STAGGER_MS

private val yardSpots = listOf(Offset(2f, 2f), Offset(4f, 2f), Offset(2f, 4f), Offset(4f, 4f))

/** Centre of a token in board-cell units (0..15). */
internal fun basePosition(color: PlayerColor, rel: Int, token: Int): Offset = when (rel) {
    Board.YARD -> {
        val o = Board.yardOrigin(color)
        Offset(o.col + yardSpots[token].x, o.row + yardSpots[token].y)
    }
    Board.FINISH -> when (color) {
        PlayerColor.RED -> Offset(6.52f, 7.5f + (token - 1.5f) * 0.22f)
        PlayerColor.GREEN -> Offset(7.5f + (token - 1.5f) * 0.22f, 6.52f)
        PlayerColor.YELLOW -> Offset(8.48f, 7.5f + (token - 1.5f) * 0.22f)
        PlayerColor.BLUE -> Offset(7.5f + (token - 1.5f) * 0.22f, 8.48f)
    }
    else -> Board.cellOf(color, rel)!!.let { Offset(it.col + 0.5f, it.row + 0.5f) }
}

private data class TokenKey(val player: Int, val token: Int)
private data class TokenOverride(val pos: Offset, val scale: Float = 1f, val zPriority: Int = 3)
private data class TokenDraw(
    val key: TokenKey,
    val color: PlayerColor,
    val pos: Offset,
    val radius: Float,
    val scale: Float = 1f,
    val zPriority: Int = 0,
    val shielded: Boolean = false,
)

private data class VictimFlightSpec(
    val key: TokenKey,
    val color: PlayerColor,
    val yardPad: Offset,
)

/** Pre-computed move animation descriptor built once per [GameState.version] (zero per-frame allocations). */
private data class MoveAnimSpec(
    val attackerKey: TokenKey,
    val attackerColor: PlayerColor,
    val waypoints: List<Offset>,
    val captureSquareCenter: Offset,
    val victims: List<VictimFlightSpec>,
)

private fun buildMoveAnimSpec(state: GameState, quarterTurns: Int): MoveAnimSpec? {
    val ev = state.lastEvent
    val steps = hopStepsFor(ev)
    val ownerState = state.players.getOrNull(ev.movedOwner) ?: return null
    if (steps <= 0) return null
    val ownerColor = ownerState.color
    val waypoints = buildHopWaypoints(ownerColor, ev).map { rotateBoardOffset(it, quarterTurns) }
    if (waypoints.size < 2) return null
    val captureCenter = rotateBoardOffset(basePosition(ownerColor, ev.toPos, ev.movedToken), quarterTurns)
    val victims = ev.capturedTokens.mapNotNull { vc ->
        val vp = state.players.getOrNull(vc.player) ?: return@mapNotNull null
        VictimFlightSpec(
            key = TokenKey(vc.player, vc.token),
            color = vp.color,
            yardPad = rotateBoardOffset(basePosition(vp.color, Board.YARD, vc.token), quarterTurns),
        )
    }
    return MoveAnimSpec(
        attackerKey = TokenKey(ev.movedOwner, ev.movedToken),
        attackerColor = ownerColor,
        waypoints = waypoints,
        captureSquareCenter = captureCenter,
        victims = victims,
    )
}

// =================================================================== Cached Static Board Geometry (Pillar 1)

private class YardStaticCache(
    val color: PlayerColor,
    val alpha: Float,
    val topLeft: Offset,
    val yardSize: Size,
    val yardBrush: Brush,
    val glowTopLeft: Offset,
    val glowSize: Size,
    val innerShadowTopLeft: Offset,
    val innerTopLeft: Offset,
    val innerSize: Size,
    val innerCornerRadius: CornerRadius,
    val padCenters: List<Offset>,
    val teamAnchor: Offset,
)

private class TrackCellStaticCache(
    val topLeft: Offset,
    val bgColor: Color,
    val starPath: Path?,
    val isSafeStar: Boolean,
    val isStartStar: Boolean,
    val arrowColor: Color?,
    val arrowTail: Offset,
    val arrowTip: Offset,
    val arrowHeadPath: Path?,
)

private class HomeCellStaticCache(
    val topLeft: Offset,
    val outerColor: Color,
    val innerTopLeft: Offset,
    val innerSize: Size,
)

private class CenterTriangleStaticCache(
    val path: Path,
    val brush: Brush,
)

private class CachedBoardGeometry(
    val cell: Float,
    val cellSize: Size,
    val gridStroke: Stroke,
    val activeYardStroke: Stroke,
    val padStroke: Stroke,
    val starStroke: Stroke,
    val triBorderStroke: Stroke,
    val medallionRingStroke: Stroke,
    val teamDashEffect: PathEffect,
    val yards: List<YardStaticCache>,
    val trackCells: List<TrackCellStaticCache>,
    val homeCells: List<HomeCellStaticCache>,
    val triangles: List<CenterTriangleStaticCache>,
    val centerPoint: Offset,
    val centerShadowOffset: Offset,
    val centerStarPath: Path,
)

internal enum class ScreenCorner { TOP_LEFT, TOP_RIGHT, BOTTOM_RIGHT, BOTTOM_LEFT }

/**
 * Returns the number of 90° clockwise quarter-turns (`0..3`) needed so [myColor]'s 6x6 court
 * always appears at [ScreenCorner.BOTTOM_RIGHT] (`ডান পাশের নিচে`).
 */
internal fun quarterTurnsToBottomRight(myColor: PlayerColor): Int = when (myColor) {
    PlayerColor.YELLOW -> 0
    PlayerColor.GREEN -> 1
    PlayerColor.RED -> 2
    PlayerColor.BLUE -> 3
}

/** Returns which [PlayerColor] occupies [corner] on screen after [quarterTurns] clockwise 90° turns. */
internal fun courtColorAtCorner(corner: ScreenCorner, quarterTurns: Int): PlayerColor {
    val baseRing = listOf(PlayerColor.RED, PlayerColor.GREEN, PlayerColor.YELLOW, PlayerColor.BLUE)
    val cornerIdx = when (corner) {
        ScreenCorner.TOP_LEFT -> 0
        ScreenCorner.TOP_RIGHT -> 1
        ScreenCorner.BOTTOM_RIGHT -> 2
        ScreenCorner.BOTTOM_LEFT -> 3
    }
    val q = ((quarterTurns % 4) + 4) % 4
    return baseRing[(cornerIdx - q + 4) % 4]
}

/** Rotates a continuous board coordinate `(0f..15f, 0f..15f)` around `(7.5f, 7.5f)` by [quarterTurns] CW. */
internal fun rotateBoardOffset(p: Offset, quarterTurns: Int): Offset = when (((quarterTurns % 4) + 4) % 4) {
    1 -> Offset(15f - p.y, p.x)
    2 -> Offset(15f - p.x, 15f - p.y)
    3 -> Offset(p.y, 15f - p.x)
    else -> p
}

/** Top-left board coordinate of a `sizeCells x sizeCells` square starting at `(col, row)` after [quarterTurns] CW. */
private fun rotateSquareTopLeft(col: Float, row: Float, sizeCells: Float, quarterTurns: Int): Offset =
    when (((quarterTurns % 4) + 4) % 4) {
        1 -> Offset(15f - (row + sizeCells), col)
        2 -> Offset(15f - (col + sizeCells), 15f - (row + sizeCells))
        3 -> Offset(row, 15f - (col + sizeCells))
        else -> Offset(col, row)
    }

/** Rotates a 2D unit direction vector by [quarterTurns] clockwise 90° turns. */
private fun rotateDirection(dir: Offset, quarterTurns: Int): Offset = when (((quarterTurns % 4) + 4) % 4) {
    1 -> Offset(-dir.y, dir.x)
    2 -> Offset(-dir.x, -dir.y)
    3 -> Offset(dir.y, -dir.x)
    else -> dir
}

private class BoardCacheHolder {
    private var widthPx: Float = -1f
    private var activeColors: Set<PlayerColor> = emptySet()
    private var palette: BoardPalette? = null
    private var quarterTurns: Int = -1
    private var arrowMode: Boolean = false
    private var cached: CachedBoardGeometry? = null

    fun getOrBuild(
        w: Float,
        colors: Set<PlayerColor>,
        pal: BoardPalette,
        qTurns: Int,
        arrowMode: Boolean = false,
    ): CachedBoardGeometry {
        val normQ = ((qTurns % 4) + 4) % 4
        val existing = cached
        if (existing != null && widthPx == w && activeColors == colors && palette == pal && quarterTurns == normQ && this.arrowMode == arrowMode) {
            return existing
        }
        return createCachedBoardGeometry(w, colors, pal, normQ, arrowMode).also {
            widthPx = w
            activeColors = colors
            palette = pal
            quarterTurns = normQ
            this.arrowMode = arrowMode
            cached = it
        }
    }
}

private fun buildStarPath(c: Offset, r: Float): Path = Path().apply {
    for (i in 0 until 10) {
        val radius = if (i % 2 == 0) r else r * 0.44f
        val a = PI / 5 * i - PI / 2
        val x = c.x + (cos(a) * radius).toFloat()
        val y = c.y + (sin(a) * radius).toFloat()
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

private fun createCachedBoardGeometry(
    boardWidthPx: Float,
    activeColors: Set<PlayerColor>,
    palette: BoardPalette,
    quarterTurns: Int = 0,
    arrowMode: Boolean = false,
): CachedBoardGeometry {
    val cell = boardWidthPx / 15f
    val cellSize = Size(cell, cell)

    val yards = PlayerColor.entries.map { c ->
        val o = Board.yardOrigin(c)
        val alpha = if (c in activeColors) 1f else 0.38f
        val rotYardTl = rotateSquareTopLeft(o.col.toFloat(), o.row.toFloat(), 6f, quarterTurns)
        val topLeft = Offset(rotYardTl.x * cell, rotYardTl.y * cell)
        val yardSize = Size(6 * cell, 6 * cell)
        val innerTopLeft = Offset((rotYardTl.x + 0.82f) * cell, (rotYardTl.y + 0.82f) * cell)
        val innerSize = Size(4.36f * cell, 4.36f * cell)
        val rawAnchor = when (c) {
            PlayerColor.RED -> Offset(5.65f, 5.65f)
            PlayerColor.GREEN -> Offset(9.35f, 5.65f)
            PlayerColor.YELLOW -> Offset(9.35f, 9.35f)
            PlayerColor.BLUE -> Offset(5.65f, 9.35f)
        }
        val anchor = rotateBoardOffset(rawAnchor, quarterTurns) * cell
        YardStaticCache(
            color = c,
            alpha = alpha,
            topLeft = topLeft,
            yardSize = yardSize,
            yardBrush = Brush.linearGradient(
                colors = listOf(c.uiLight.copy(alpha = alpha), c.ui.copy(alpha = alpha), c.uiDark.copy(alpha = alpha)),
                start = topLeft,
                end = Offset(topLeft.x + yardSize.width, topLeft.y + yardSize.height),
            ),
            glowTopLeft = Offset(topLeft.x + cell * 0.08f, topLeft.y + cell * 0.08f),
            glowSize = Size(yardSize.width - cell * 0.16f, yardSize.height - cell * 0.16f),
            innerShadowTopLeft = innerTopLeft + Offset(0f, cell * 0.08f),
            innerTopLeft = innerTopLeft,
            innerSize = innerSize,
            innerCornerRadius = CornerRadius(cell * 0.72f),
            padCenters = yardSpots.map { s -> rotateBoardOffset(Offset(o.col + s.x, o.row + s.y), quarterTurns) * cell },
            teamAnchor = anchor,
        )
    }

    val homeEntryArrows = mapOf(
        50 to (PlayerColor.RED.ui to Offset(1f, 0f)),
        11 to (PlayerColor.GREEN.ui to Offset(0f, 1f)),
        24 to (PlayerColor.YELLOW.ui to Offset(-1f, 0f)),
        37 to (PlayerColor.BLUE.ui to Offset(0f, -1f)),
    )
    val boostArrows = mapOf(
        4 to (Color(0xFF059669) to Offset(0.707f, -0.707f)),
        17 to (Color(0xFF059669) to Offset(0.707f, 0.707f)),
        30 to (Color(0xFF059669) to Offset(-0.707f, 0.707f)),
        43 to (Color(0xFF059669) to Offset(-0.707f, -0.707f)),
    )

    val trackCells = Board.track.mapIndexed { i, sq ->
        val rotCell = rotateSquareTopLeft(sq.col.toFloat(), sq.row.toFloat(), 1f, quarterTurns)
        val tl = Offset(rotCell.x * cell, rotCell.y * cell)
        val startOf = PlayerColor.entries.firstOrNull { it.startIndex == i }
        val isBoostArrow = arrowMode && i in boostArrows
        val bg = when {
            startOf != null -> startOf.ui
            isBoostArrow -> Color(0xFFD1FAE5)
            (sq.col + sq.row) % 2 == 0 -> palette.boardSurface
            else -> palette.boardAltCell
        }
        val center = Offset(tl.x + cell / 2f, tl.y + cell / 2f)
        val isStar = i in Board.starSquares
        val isStart = startOf != null
        val starPath = when {
            isStar -> buildStarPath(center, cell * 0.35f)
            isStart -> buildStarPath(center, cell * 0.33f)
            else -> null
        }
        val arrowInfo = homeEntryArrows[i] ?: if (isBoostArrow) boostArrows[i] else null
        var arrowColor: Color? = null
        var arrowTail = Offset.Zero
        var arrowTip = Offset.Zero
        var arrowHead: Path? = null
        if (arrowInfo != null) {
            val (acColor, rawDir) = arrowInfo
            val dir = rotateDirection(rawDir, quarterTurns)
            val r = cell * 0.30f
            val perp = Offset(-dir.y, dir.x)
            arrowColor = acColor
            arrowTip = center + dir * r
            arrowTail = center - dir * (r * 0.75f)
            val wingBase = center + dir * (r * 0.05f)
            arrowHead = Path().apply {
                moveTo(arrowTip.x, arrowTip.y)
                lineTo(wingBase.x + perp.x * r * 0.65f, wingBase.y + perp.y * r * 0.65f)
                lineTo(wingBase.x - perp.x * r * 0.65f, wingBase.y - perp.y * r * 0.65f)
                close()
            }
        }
        TrackCellStaticCache(
            topLeft = tl,
            bgColor = bg,
            starPath = starPath,
            isSafeStar = isStar,
            isStartStar = isStart,
            arrowColor = arrowColor,
            arrowTail = arrowTail,
            arrowTip = arrowTip,
            arrowHeadPath = arrowHead,
        )
    }

    val homeCells = PlayerColor.entries.flatMap { c ->
        Board.homeColumn(c).map { sq ->
            val rotCell = rotateSquareTopLeft(sq.col.toFloat(), sq.row.toFloat(), 1f, quarterTurns)
            val tl = Offset(rotCell.x * cell, rotCell.y * cell)
            HomeCellStaticCache(
                topLeft = tl,
                outerColor = c.ui.copy(alpha = 0.88f),
                innerTopLeft = Offset(tl.x + cell * 0.12f, tl.y + cell * 0.12f),
                innerSize = Size(cell * 0.76f, cell * 0.76f),
            )
        }
    }

    val center = Offset(7.5f * cell, 7.5f * cell)
    val p66 = rotateBoardOffset(Offset(6f, 6f), quarterTurns) * cell
    val p96 = rotateBoardOffset(Offset(9f, 6f), quarterTurns) * cell
    val p69 = rotateBoardOffset(Offset(6f, 9f), quarterTurns) * cell
    val p99 = rotateBoardOffset(Offset(9f, 9f), quarterTurns) * cell
    fun makeTri(a: Offset, b: Offset, c: PlayerColor): CenterTriangleStaticCache {
        val path = Path().apply {
            moveTo(a.x, a.y)
            lineTo(b.x, b.y)
            lineTo(center.x, center.y)
            close()
        }
        return CenterTriangleStaticCache(
            path = path,
            brush = Brush.linearGradient(listOf(c.uiLight, c.uiDark), start = a, end = center),
        )
    }
    val triangles = listOf(
        makeTri(p66, p69, PlayerColor.RED),
        makeTri(p66, p96, PlayerColor.GREEN),
        makeTri(p96, p99, PlayerColor.YELLOW),
        makeTri(p69, p99, PlayerColor.BLUE),
    )

    return CachedBoardGeometry(
        cell = cell,
        cellSize = cellSize,
        gridStroke = Stroke(cell * 0.035f),
        activeYardStroke = Stroke(cell * 0.14f),
        padStroke = Stroke(cell * 0.07f),
        starStroke = Stroke(cell * 0.04f),
        triBorderStroke = Stroke(cell * 0.04f),
        medallionRingStroke = Stroke(cell * 0.05f),
        teamDashEffect = PathEffect.dashPathEffect(floatArrayOf(cell * 0.18f, cell * 0.14f), 0f),
        yards = yards,
        trackCells = trackCells,
        homeCells = homeCells,
        triangles = triangles,
        centerPoint = center,
        centerShadowOffset = center + Offset(0f, cell * 0.04f),
        centerStarPath = buildStarPath(center, cell * 0.24f),
    )
}

/** Computes where every token is drawn in rotated screen-board coordinates, spreading out shared-square tokens horizontally. */
private fun layoutTokens(
    state: GameState,
    rules: RuleSet,
    quarterTurns: Int = 0,
    overrides: Map<TokenKey, TokenOverride> = emptyMap(),
): List<TokenDraw> {
    val raw = ArrayList<Triple<TokenKey, PlayerColor, Offset>>(state.players.size * 4)
    for (p in state.players.indices) {
        val pl = state.players[p]
        for (t in pl.tokens.indices) {
            val key = TokenKey(p, t)
            val ov = overrides[key]
            val pos = ov?.pos ?: rotateBoardOffset(basePosition(pl.color, pl.tokens[t], t), quarterTurns)
            raw += Triple(key, pl.color, pos)
        }
    }

    val result = ArrayList<TokenDraw>(raw.size)
    val stationary = ArrayList<Triple<TokenKey, PlayerColor, Offset>>(raw.size)
    for (item in raw) {
        val ov = overrides[item.first]
        if (ov != null && ov.zPriority >= 4) {
            result += TokenDraw(
                key = item.first,
                color = item.second,
                pos = ov.pos,
                radius = 0.37f,
                scale = ov.scale,
                zPriority = ov.zPriority,
                shielded = false,
            )
        } else {
            stationary += item
        }
    }

    val groups = stationary.groupBy { (it.third.x * 10).toInt() to (it.third.y * 10).toInt() }
    for ((_, group) in groups) {
        val n = group.size
        val firstKey = group.first().first
        val isWaitingVictim = firstKey in overrides
        val sideCounts = if (!isWaitingVictim && n >= 2 && (rules.doubleIsSafe || rules.blockadeEnabled)) {
            group.groupingBy { if (rules.teamPlay) it.second.teamId else it.first.player }.eachCount()
        } else {
            emptyMap()
        }
        group.forEachIndexed { i, (key, color, pos) ->
            val offset = when {
                n == 1 -> Offset.Zero
                n == 2 -> Offset(if (i == 0) -0.21f else 0.21f, 0f)
                else -> {
                    val angle = (2 * PI * i / n) - PI / 2
                    Offset((cos(angle) * 0.23).toFloat(), (sin(angle) * 0.23).toFloat())
                }
            }
            val r = when (n) { 1 -> 0.37f; 2 -> 0.29f; else -> 0.24f }
            val ov = overrides[key]
            val relPos = state.players[key.player].tokens[key.token]
            val sideId = if (rules.teamPlay) color.teamId else key.player
            val isShielded = relPos in 0..Board.LAST_TRACK && (sideCounts[sideId] ?: 0) >= 2
            result += TokenDraw(
                key = key,
                color = color,
                pos = pos + offset,
                radius = r,
                scale = ov?.scale ?: 1f,
                zPriority = ov?.zPriority ?: 0,
                shielded = isShielded,
            )
        }
    }
    result.sortWith(compareBy({ it.key.player }, { it.key.token }))
    return result
}

private fun buildHopWaypoints(color: PlayerColor, ev: GameEvent): List<Offset> = buildList {
    if (ev.fromPos == Board.YARD) {
        add(basePosition(color, Board.YARD, ev.movedToken))
        add(basePosition(color, 0, ev.movedToken))
    } else if (ev.fromPos in 0 until ev.toPos) {
        for (step in ev.fromPos..ev.toPos) {
            add(basePosition(color, step, ev.movedToken))
        }
    } else if (ev.fromPos in 0..Board.LAST_TRACK && ev.toPos in 0 until ev.fromPos) {
        for (step in ev.fromPos..Board.LAST_TRACK) {
            add(basePosition(color, step, ev.movedToken))
        }
        for (step in 0..ev.toPos) {
            add(basePosition(color, step, ev.movedToken))
        }
    }
}

private fun interpolateHop(waypoints: List<Offset>, progress: Float): Pair<Offset, Float> {
    if (waypoints.size < 2) return (waypoints.firstOrNull() ?: Offset.Zero) to 1f
    val clamped = progress.coerceIn(0f, 1f)
    val segments = waypoints.lastIndex
    val scaled = clamped * segments
    val segIdx = scaled.toInt().coerceAtMost(segments - 1)
    val segFrac = (scaled - segIdx).coerceIn(0f, 1f)
    val a = waypoints[segIdx]
    val b = waypoints[segIdx + 1]
    val hopArc = (sin(segFrac * PI) * 0.24).toFloat()
    val pos = Offset(
        x = a.x + (b.x - a.x) * segFrac,
        y = a.y + (b.y - a.y) * segFrac - hopArc,
    )
    val scale = 1f + (sin(segFrac * PI) * 0.22).toFloat()
    return pos to scale
}

@Composable
fun LudoBoard(
    state: GameState,
    rules: RuleSet = RuleSet(),
    interactive: Boolean,
    onToken: (MoveChoice) -> Unit,
    viewQuarterTurns: Int = 0,
    turnTimerFraction: () -> Float = { 0f },
    modifier: Modifier = Modifier,
) {
    val palette = LocalBoardPalette.current
    val scope = rememberCoroutineScope()
    val normQ = ((viewQuarterTurns % 4) + 4) % 4

    // Tracks which state.version has completed all move/capture animations (prevents 1-frame flash on state mutation!)
    var settledVersion by remember { mutableIntStateOf(state.version) }
    var activeAnimVersion by remember { mutableIntStateOf(state.version) }

    val hopAnim = remember { Animatable(1f) }
    val captureAnim = remember { Animatable(1f) }
    val burstProgress = remember { Animatable(1f) }
    val shakeX = remember { Animatable(0f) }
    var burstCenter by remember { mutableStateOf<Offset?>(null) }
    var burstColor by remember { mutableStateOf(LudoColors.Gold) }

    // Selection tap feedback ripple (Pillar 4 micro-interaction)
    val selectionRipple = remember { Animatable(1f) }
    var selectionCenter by remember { mutableStateOf<Offset?>(null) }
    var selectionColor by remember { mutableStateOf(LudoColors.Gold) }

    // Move spec computed ONCE per state.version in Composition Phase (not per frame!)
    val moveSpec = remember(state.version, normQ) { buildMoveAnimSpec(state, normQ) }

    LaunchedEffect(state.version, normQ) {
        if (state.version == settledVersion) return@LaunchedEffect
        val targetVer = state.version
        val ev = state.lastEvent
        val steps = hopStepsFor(ev)
        val ownerColor = state.players.getOrNull(ev.movedOwner)?.color

        if (steps <= 0 || ownerColor == null) {
            settledVersion = targetVer
            activeAnimVersion = targetVer
            return@LaunchedEffect
        }

        try {
            // Stage 1: Reset both hop & capture progress BEFORE advancing activeAnimVersion
            hopAnim.snapTo(0f)
            captureAnim.snapTo(0f)
            activeAnimVersion = targetVer

            // Attacker hops step-by-step from fromPos -> toPos while any captured victims stay standing on toPos!
            val hopDurationMs = if (ev.fromPos == Board.YARD) 165 else (steps * HOP_MS_PER_STEP).toInt()
            hopAnim.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = hopDurationMs, easing = if (ev.fromPos == Board.YARD) FastOutSlowInEasing else LinearEasing),
            )

            // Stage 2: Impact at destination square -> trigger shockwave burst, capture micro-shake AND return captured victims!
            val destPos = rotateBoardOffset(basePosition(ownerColor, ev.toPos, ev.movedToken), normQ)
            val hasCaptures = ev.capturedTokens.isNotEmpty()
            val reachedFinish = ev.toPos == Board.FINISH

            if (hasCaptures || reachedFinish) {
                burstCenter = destPos
                burstColor = if (hasCaptures) LudoColors.Red else LudoColors.Gold
                burstProgress.snapTo(0f)
                coroutineScope {
                    launch {
                        burstProgress.animateTo(1f, tween(480, easing = FastOutSlowInEasing))
                    }
                    if (hasCaptures) {
                        launch {
                            for (dx in listOf(-9f, 8f, -6f, 4f, 0f)) {
                                shakeX.animateTo(dx, tween(42, easing = LinearEasing))
                            }
                        }
                        launch {
                            val returnMs = captureReturnMsFor(ev.capturedTokens.size).toInt()
                            captureAnim.animateTo(1f, tween(durationMillis = returnMs, easing = FastOutSlowInEasing))
                        }
                    }
                }
            }
        } finally {
            settledVersion = targetVer
            activeAnimVersion = targetVer
        }
    }

    val activeMoveSpec = if (state.version != settledVersion) moveSpec else null
    val isAnimatingMove = activeMoveSpec != null
    val boardCacheHolder = remember { BoardCacheHolder() }
    val reusablePinPath = remember { Path() }

    // Stationary layout computed ONLY when state, rules, or perspective rotation change
    val stationaryLayout = remember(state, rules, normQ) { layoutTokens(state, rules, normQ, emptyMap()) }
    val animAttackerKey = activeMoveSpec?.attackerKey
    val animVictimKeys = remember(activeMoveSpec) { activeMoveSpec?.victims?.map { it.key }?.toSet().orEmpty() }
    val settledOffsets = stationaryLayout.map { td ->
        key(td.key) {
            val isHopSubject = td.key == animAttackerKey || td.key in animVictimKeys
            val p by animateOffsetAsState(
                targetValue = td.pos,
                animationSpec = tween(if (isHopSubject) 40 else 180, easing = FastOutSlowInEasing),
                label = "settledPos",
            )
            td.key to p
        }
    }.toMap()

    val showMovable = interactive && state.phase == Phase.MOVE && !isAnimatingMove
    val movable = remember(showMovable, state.movable) {
        if (showMovable) state.movable.map { TokenKey(it.player, it.token) }.toSet() else emptySet()
    }
    val hasMovable = movable.isNotEmpty()
    val bengaliDigits = isBanglaLocale()
    val previewEngine = remember(rules) { GameEngine(rules) }

    // Home-entrance padlock centers for Quick/Master mode when a player/team still has 0 captures
    val lockedHomeEntries = remember(state.players, rules, normQ) {
        if (!rules.mustCaptureToEnterHome) {
            emptyList()
        } else {
            state.players.indices.mapNotNull { idx ->
                if (previewEngine.sideCaptures(state, idx) == 0) {
                    val col = state.players[idx].color
                    val entryCell = Board.homeColumn(col).first()
                    val pos = rotateBoardOffset(Offset(entryCell.col + 0.5f, entryCell.row + 0.5f), normQ)
                    pos to col
                } else {
                    null
                }
            }
        }
    }

    // Legal landing previews (capture = crimson ring, finish = gold star ring, normal = subtle owner dot)
    val landingPreviews = remember(showMovable, state, rules, normQ) {
        if (!showMovable || state.dice !in 1..6) {
            emptyList()
        } else {
            val seen = HashSet<Pair<Int, Int>>(8)
            buildList {
                for (mc in state.movable) {
                    val destRel = previewEngine.target(state, mc.player, mc.token, state.dice, state.current) ?: continue
                    if (!seen.add(mc.player to destRel)) continue
                    val ownerColor = state.players[mc.player].color
                    val pos = rotateBoardOffset(basePosition(ownerColor, destRel, mc.token), normQ)
                    val destAbs = Board.absolute(ownerColor, destRel)
                    val willFormPair = destAbs != null &&
                        "pair_cuts_pair" in rules.customRules &&
                        previewEngine.sideTokensAt(state, mc.player, destAbs) >= 1
                    val willCapture = destAbs != null && !previewEngine.isSafe(destAbs) &&
                        state.players.indices.any { q ->
                            !previewEngine.areTeammates(state, mc.player, q) &&
                                previewEngine.tokensAt(state, q, destAbs) > 0 &&
                                (willFormPair || !(rules.doubleIsSafe && previewEngine.sideTokensAt(state, q, destAbs) >= 2))
                        }
                    add(Triple(pos, ownerColor, if (willCapture) 2 else if (destRel == Board.FINISH) 1 else 0))
                }
            }
        }
    }

    // Same-color stacked token counts (2+ tokens of same color on one track or home-column square)
    val sameColorStacks = remember(state.players, normQ, isAnimatingMove) {
        if (isAnimatingMove) {
            emptyList()
        } else {
            buildList {
                for (p in state.players) {
                    val grouped = p.tokens.filter { it in 0 until Board.FINISH }.groupingBy { it }.eachCount()
                    for ((rel, count) in grouped) {
                        if (count >= 2) {
                            val cell = Board.cellOf(p.color, rel) ?: continue
                            val pos = rotateBoardOffset(Offset(cell.col + 0.5f, cell.row + 0.5f), normQ)
                            add(Triple(pos, p.color, count))
                        }
                    }
                }
            }
        }
    }

    val stackTextPaint = remember {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            textAlign = android.graphics.Paint.Align.CENTER
            isFakeBoldText = true
        }
    }

    // Activate 60fps pulse & sparkle clock ONLY while at least one token is movable — 0% idle GPU/battery drain!
    val pulseState = if (hasMovable) {
        val pulseTransition = rememberInfiniteTransition(label = "pulse")
        pulseTransition.animateFloat(
            initialValue = 0.25f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(520, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "pulseVal",
        )
    } else {
        null
    }
    val sparkleAngleState = if (hasMovable) {
        val sparkleTransition = rememberInfiniteTransition(label = "sparkle")
        sparkleTransition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(2200, easing = LinearEasing), RepeatMode.Restart),
            label = "sparkleAngle",
        )
    } else {
        null
    }
    val activeColors = remember(state.players) { state.players.map { it.color }.toSet() }

    val currentStationary by rememberUpdatedState(stationaryLayout)
    val currentMovable by rememberUpdatedState(movable)
    val currentOnToken by rememberUpdatedState(onToken)

    // Outer frame intentionally does NOT clip children (`clip = false`) so tall 3D pawns on row 0 never get cut off!
    Box(
        modifier
            .aspectRatio(1f)
            .graphicsLayer { translationX = shakeX.value }
            .shadow(14.dp, RoundedCornerShape(14.dp), clip = false)
            .background(
                brush = Brush.verticalGradient(listOf(LudoColors.GoldLight, palette.boardFrame, Color(0xFF92400E))),
                shape = RoundedCornerShape(14.dp),
            )
            .border(
                width = 4.5.dp,
                brush = Brush.verticalGradient(listOf(LudoColors.GoldLight, palette.boardFrame, Color(0xFF92400E))),
                shape = RoundedCornerShape(14.dp),
            )
            .padding(3.dp),
    ) {
        // Layer 1 (Clipped to inner rounded corners): Static 15x15 Ludo board grid, yards, stars, arrows & center medallion
        Box(
            Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(10.dp))
                .drawWithCache {
                    val cached = boardCacheHolder.getOrBuild(size.width, activeColors, palette, normQ, rules.arrowMode)
                    onDrawBehind {
                        drawCachedBoard(
                            cached = cached,
                            palette = palette,
                            activeTurnColor = state.currentPlayer.color,
                            teamPlay = rules.teamPlay,
                            starSquaresSafe = rules.starSquaresSafe,
                        )
                    }
                },
        )

        // Layer 2 (Unclipped 3D Pawn Foreground): Pawns, trails, selection ripples, capture bursts & touch input
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures { tap ->
                        val cell = size.width / 15f
                        val hit = currentStationary
                            .filter { it.key in currentMovable }
                            .minByOrNull { hypot(it.pos.x * cell - tap.x, it.pos.y * cell - tap.y) }
                        if (hit != null && hypot(hit.pos.x * cell - tap.x, hit.pos.y * cell - tap.y) < cell * 1.18f) {
                            selectionCenter = hit.pos
                            selectionColor = hit.color.ui
                            scope.launch {
                                selectionRipple.snapTo(0f)
                                selectionRipple.animateTo(1f, tween(240, easing = FastOutSlowInEasing))
                            }
                            currentOnToken(MoveChoice(hit.key.player, hit.key.token))
                        }
                    }
                }
                .drawWithCache {
                    val cell = size.width / 15f
                    onDrawBehind {
                        val activeTurnColor = state.currentPlayer.color

                        // 0. Quick / Master Mode Home-Entrance Padlock (🔒) while captures == 0
                        for ((lockPos, lockColor) in lockedHomeEntries) {
                            val cx = lockPos.x * cell
                            val cy = lockPos.y * cell
                            // Dark scrim disc
                            drawCircle(Color(0xBB0F172A), cell * 0.34f, Offset(cx, cy))
                            drawCircle(LudoColors.GoldLight.copy(alpha = 0.85f), cell * 0.34f, Offset(cx, cy), style = Stroke(cell * 0.045f))
                            // Padlock shackle arc
                            val shackleR = cell * 0.11f
                            drawArc(
                                color = Color(0xFFFEF08A),
                                startAngle = 180f,
                                sweepAngle = 180f,
                                useCenter = false,
                                topLeft = Offset(cx - shackleR, cy - cell * 0.21f),
                                size = Size(shackleR * 2f, shackleR * 2f),
                                style = Stroke(width = cell * 0.055f, cap = StrokeCap.Round),
                            )
                            // Padlock body
                            drawRoundRect(
                                color = Color(0xFFFACC15),
                                topLeft = Offset(cx - cell * 0.16f, cy - cell * 0.09f),
                                size = Size(cell * 0.32f, cell * 0.25f),
                                cornerRadius = CornerRadius(cell * 0.055f),
                            )
                            // Keyhole dot
                            drawCircle(lockColor.uiDark, cell * 0.045f, Offset(cx, cy + cell * 0.03f))
                        }

                        // 1. Read continuous Animatable states strictly when needed (0 idle redraws!)
                        val pulse = if (hasMovable) (pulseState?.value ?: 0.5f) else 0f

                        // 1b. Subtle Legal Landing Target Previews (Capture = Crimson Ring, Finish = Gold Ring, Normal = Owner Dot)
                        if (landingPreviews.isNotEmpty()) {
                            for ((lPos, lColor, kind) in landingPreviews) {
                                val lp = Offset(lPos.x * cell, lPos.y * cell)
                                when (kind) {
                                    2 -> { // Capture opportunity!
                                        drawCircle(Color(0xFFEF4444).copy(alpha = 0.24f + 0.16f * pulse), cell * (0.36f + 0.06f * pulse), lp)
                                        drawCircle(Color(0xFFEF4444).copy(alpha = 0.90f), cell * (0.34f + 0.05f * pulse), lp, style = Stroke(cell * 0.075f))
                                        drawCircle(Color.White.copy(alpha = 0.85f), cell * 0.13f, lp)
                                    }
                                    1 -> { // Exact roll reaches Finish Home!
                                        drawCircle(LudoColors.Gold.copy(alpha = 0.34f + 0.22f * pulse), cell * (0.36f + 0.06f * pulse), lp)
                                        drawCircle(Color(0xFFFEF08A), cell * 0.32f, lp, style = Stroke(cell * 0.07f))
                                    }
                                    else -> { // Normal landing cell preview
                                        drawCircle(lColor.ui.copy(alpha = 0.20f + 0.14f * pulse), cell * 0.28f, lp)
                                        drawCircle(lColor.ui.copy(alpha = 0.82f), cell * 0.15f, lp)
                                        drawCircle(Color.White.copy(alpha = 0.90f), cell * 0.15f, lp, style = Stroke(cell * 0.04f))
                                    }
                                }
                            }
                        }

                        val drawTokens: List<TokenDraw>
                        var trailSpec: Pair<MoveAnimSpec, Float>? = null

                        if (activeMoveSpec != null) {
                            val effHop = if (activeAnimVersion == state.version) hopAnim.value else 0f
                            val effCap = if (activeAnimVersion == state.version) captureAnim.value else 0f
                            if (effHop > 0.02f && effHop < 1f) {
                                trailSpec = activeMoveSpec to effHop
                            }
                            val overrides = buildMap {
                                if (effHop < 1f) {
                                    val (pos, sc) = interpolateHop(activeMoveSpec.waypoints, effHop)
                                    put(activeMoveSpec.attackerKey, TokenOverride(pos = pos, scale = sc, zPriority = 5))
                                }
                                val victimCount = activeMoveSpec.victims.size
                                if (victimCount > 0) {
                                    activeMoveSpec.victims.forEachIndexed { idx, v ->
                                        if (effHop < 1f || effCap <= 0f) {
                                            put(v.key, TokenOverride(pos = activeMoveSpec.captureSquareCenter, scale = 1f, zPriority = 1))
                                        } else if (effCap < 1f) {
                                            val staggerSpan = (victimCount - 1) * 0.14f
                                            val activeWindow = (1f - staggerSpan).coerceAtLeast(0.42f)
                                            val localFrac = ((effCap - idx * 0.14f) / activeWindow).coerceIn(0f, 1f)
                                            val arcLift = (sin(localFrac * PI) * 0.55).toFloat()
                                            val flightPos = Offset(
                                                x = activeMoveSpec.captureSquareCenter.x + (v.yardPad.x - activeMoveSpec.captureSquareCenter.x) * localFrac,
                                                y = activeMoveSpec.captureSquareCenter.y + (v.yardPad.y - activeMoveSpec.captureSquareCenter.y) * localFrac - arcLift,
                                            )
                                            val shrinkBounce = 1f - (sin(localFrac * PI) * 0.18).toFloat()
                                            put(v.key, TokenOverride(pos = flightPos, scale = shrinkBounce, zPriority = 4))
                                        }
                                    }
                                }
                            }
                            drawTokens = layoutTokens(state, rules, normQ, overrides)
                        } else {
                            drawTokens = stationaryLayout.map { td ->
                                td.copy(pos = settledOffsets[td.key] ?: td.pos)
                            }
                        }

                        // 2. Subtle Trail Glow behind moving pawn (Pillar 4 micro-interaction)
                        if (trailSpec != null) {
                            val (spec, effHop) = trailSpec
                            val trailSteps = floatArrayOf(0.12f, 0.08f, 0.04f)
                            val trailAlphas = floatArrayOf(0.10f, 0.18f, 0.28f)
                            val trailRadii = floatArrayOf(0.18f, 0.24f, 0.30f)
                            for (i in trailSteps.indices) {
                                val tp = (effHop - trailSteps[i]).coerceAtLeast(0f)
                                if (tp < effHop) {
                                    val (tPos, _) = interpolateHop(spec.waypoints, tp)
                                    val centerPx = Offset(tPos.x * cell, tPos.y * cell)
                                    drawCircle(
                                        brush = Brush.radialGradient(
                                            colors = listOf(
                                                spec.attackerColor.uiLight.copy(alpha = trailAlphas[i]),
                                                spec.attackerColor.ui.copy(alpha = trailAlphas[i] * 0.45f),
                                                Color.Transparent,
                                            ),
                                            center = centerPx,
                                            radius = cell * trailRadii[i] * 1.5f,
                                        ),
                                        radius = cell * trailRadii[i] * 1.5f,
                                        center = centerPx,
                                    )
                                }
                            }
                        }

                        // 3. Selection Tap Feedback Ripple
                        val selCenter = selectionCenter
                        if (selCenter != null) {
                            val selProg = selectionRipple.value
                            if (selProg < 1f) {
                                val scPx = Offset(selCenter.x * cell, selCenter.y * cell)
                                val sAlpha = (1f - selProg).coerceIn(0f, 1f)
                                drawCircle(
                                    color = selectionColor.copy(alpha = sAlpha * 0.45f),
                                    radius = cell * (0.35f + selProg * 0.65f),
                                    center = scPx,
                                )
                                drawCircle(
                                    color = Color.White.copy(alpha = sAlpha * 0.9f),
                                    radius = cell * (0.38f + selProg * 0.68f),
                                    center = scPx,
                                    style = Stroke(cell * 0.06f),
                                )
                            }
                        }

                        // 4. Draw 3D Pawns sorted by Z-priority
                        val ordered = drawTokens.sortedBy {
                            when {
                                it.zPriority > 0 -> 10 + it.zPriority
                                it.key in movable -> 3
                                it.key.player == state.current -> 2
                                else -> 1
                            }
                        }
                        val timerFrac = if (hasMovable) turnTimerFraction().coerceIn(0f, 1f) else 0f
                        val sparkleDeg = if (hasMovable) (sparkleAngleState?.value ?: 0f) else 0f
                        for (td in ordered) {
                            val isMovable = td.key in movable
                            val isPartnerMovable = isMovable && rules.teamPlay && td.key.player != state.current
                            drawModernPawn(
                                td = td,
                                cell = cell,
                                pinPath = reusablePinPath,
                                highlight = if (isMovable) pulse else null,
                                partnerLinkAccent = if (isPartnerMovable) activeTurnColor else null,
                                extraScale = td.scale,
                                timerFraction = if (isMovable) timerFrac else 0f,
                                sparkleAngle = if (isMovable) sparkleDeg else 0f,
                            )
                        }

                        // 4b. Crisp Same-Color Stack Counter Badge (×2 / ×3 / ×4) when 2+ tokens of same color share a square
                        if (sameColorStacks.isNotEmpty()) {
                            stackTextPaint.textSize = cell * 0.30f
                            val pillW = cell * 0.56f
                            val pillH = cell * 0.34f
                            for ((sPos, sColor, count) in sameColorStacks) {
                                val cx = sPos.x * cell
                                val cy = sPos.y * cell + cell * 0.34f
                                val tl = Offset(cx - pillW / 2f, cy - pillH / 2f)
                                drawRoundRect(
                                    color = sColor.uiDark.copy(alpha = 0.94f),
                                    topLeft = tl,
                                    size = Size(pillW, pillH),
                                    cornerRadius = CornerRadius(pillH / 2f),
                                )
                                drawRoundRect(
                                    color = Color.White.copy(alpha = 0.92f),
                                    topLeft = tl,
                                    size = Size(pillW, pillH),
                                    cornerRadius = CornerRadius(pillH / 2f),
                                    style = Stroke(cell * 0.038f),
                                )
                                val label = "×${count.formatLocalized(bengaliDigits)}"
                                drawIntoCanvas { canvas ->
                                    val textY = cy - (stackTextPaint.descent() + stackTextPaint.ascent()) / 2f
                                    canvas.nativeCanvas.drawText(label, cx, textY, stackTextPaint)
                                }
                            }
                        }

                        // 5. Capture / Home burst particle ring (fires strictly upon landing!)
                        val bc = burstCenter
                        if (bc != null) {
                            val bp = burstProgress.value
                            if (bp < 1f) {
                            val centerPx = Offset(bc.x * cell, bc.y * cell)
                            val alpha = (1f - bp).coerceIn(0f, 1f)
                            drawCircle(
                                color = burstColor.copy(alpha = alpha * 0.65f),
                                radius = cell * (0.4f + bp * 1.6f),
                                center = centerPx,
                                style = Stroke(width = cell * 0.12f * alpha),
                            )
                            for (ray in 0 until 8) {
                                val ang = ray * (PI / 4.0) + bp * 0.5
                                val r1 = cell * (0.3f + bp * 0.7f)
                                val r2 = cell * (0.55f + bp * 1.35f)
                                drawLine(
                                    color = burstColor.copy(alpha = alpha),
                                    start = Offset(centerPx.x + (cos(ang) * r1).toFloat(), centerPx.y + (sin(ang) * r1).toFloat()),
                                    end = Offset(centerPx.x + (cos(ang) * r2).toFloat(), centerPx.y + (sin(ang) * r2).toFloat()),
                                    strokeWidth = cell * 0.08f,
                                    cap = StrokeCap.Round,
                                )
                            }
                            }
                        }
                    }
                },
        )
    }
}

private fun DrawScope.drawCachedBoard(
    cached: CachedBoardGeometry,
    palette: BoardPalette,
    activeTurnColor: PlayerColor,
    teamPlay: Boolean,
    starSquaresSafe: Boolean = true,
) {
    val cell = cached.cell
    drawRect(palette.boardSurface)

    // 1. Cached 4-Color Home Quadrants with Crisp White Recessed Court & 3D Base Pads (Reference 2 style)
    val crispInnerCorner = CornerRadius(cell * 0.22f)
    for (y in cached.yards) {
        drawRect(brush = y.yardBrush, topLeft = y.topLeft, size = y.yardSize)
        if (y.color == activeTurnColor) {
            drawRect(
                color = Color.White.copy(alpha = 0.55f),
                topLeft = y.glowTopLeft,
                size = y.glowSize,
                style = cached.activeYardStroke,
            )
        } else if (teamPlay && y.color.teamId == activeTurnColor.teamId) {
            drawRect(
                color = activeTurnColor.uiLight.copy(alpha = 0.34f),
                topLeft = y.glowTopLeft,
                size = y.glowSize,
                style = Stroke(cell * 0.09f),
            )
        }
        drawRoundRect(
            color = Color.Black.copy(alpha = 0.18f),
            topLeft = y.innerShadowTopLeft,
            size = y.innerSize,
            cornerRadius = crispInnerCorner,
        )
        drawRoundRect(
            color = palette.yardInner,
            topLeft = y.innerTopLeft,
            size = y.innerSize,
            cornerRadius = crispInnerCorner,
        )
        drawRoundRect(
            color = y.color.uiDark.copy(alpha = 0.35f),
            topLeft = y.innerTopLeft,
            size = y.innerSize,
            cornerRadius = crispInnerCorner,
            style = Stroke(cell * 0.045f),
        )
        for (padCenter in y.padCenters) {
            // Vibrant 3D circular token pad matching Reference 2 yard spots
            drawCircle(Color.Black.copy(alpha = 0.14f * y.alpha), cell * 0.56f, padCenter + Offset(0f, cell * 0.04f))
            drawCircle(y.color.ui.copy(alpha = 0.90f * y.alpha), cell * 0.54f, padCenter)
            drawCircle(y.color.uiDark.copy(alpha = 0.55f * y.alpha), cell * 0.54f, padCenter, style = cached.padStroke)
            drawCircle(Color.White.copy(alpha = 0.26f * y.alpha), cell * 0.36f, padCenter)
        }
    }

    // 2. Cached 52-square main track
    for (tc in cached.trackCells) {
        drawRect(tc.bgColor, tc.topLeft, cached.cellSize)
        drawRect(palette.boardLine, tc.topLeft, cached.cellSize, style = cached.gridStroke)
        if (tc.starPath != null) {
            if (tc.isSafeStar) {
                if (starSquaresSafe) {
                    drawPath(tc.starPath, palette.starColor.copy(alpha = 0.18f))
                    drawPath(tc.starPath, palette.starColor, style = Stroke(cell * 0.055f))
                }
            } else if (tc.isStartStar) {
                drawPath(tc.starPath, Color.White.copy(alpha = 0.92f))
            }
        }
        if (tc.arrowColor != null && tc.arrowHeadPath != null) {
            drawLine(tc.arrowColor, tc.arrowTail, tc.arrowTip, strokeWidth = cell * 0.10f, cap = StrokeCap.Round)
            drawPath(tc.arrowHeadPath, tc.arrowColor)
        }
    }

    // 3. Cached Home Columns
    for (hc in cached.homeCells) {
        drawRect(hc.outerColor, hc.topLeft, cached.cellSize)
        drawRect(Color.White.copy(alpha = 0.16f), hc.innerTopLeft, hc.innerSize)
        drawRect(palette.boardLine, hc.topLeft, cached.cellSize, style = cached.gridStroke)
    }

    // 4. Cached Center Home Triangles + Royal Medallion
    for (tri in cached.triangles) {
        drawPath(path = tri.path, brush = tri.brush)
        drawPath(tri.path, Color.White.copy(alpha = 0.55f), style = cached.triBorderStroke)
    }

    // 5. Subtle Team 2v2 Diagonal Link Indicator across Center Medallion
    if (teamPlay) {
        val activeYard = cached.yards.first { it.color == activeTurnColor }
        val partnerYard = cached.yards.first { it.color == activeTurnColor.partner }
        drawLine(
            color = Color.White.copy(alpha = 0.45f),
            start = activeYard.teamAnchor,
            end = partnerYard.teamAnchor,
            strokeWidth = cell * 0.055f,
            cap = StrokeCap.Round,
            pathEffect = cached.teamDashEffect,
        )
        drawCircle(activeTurnColor.ui, cell * 0.13f, activeYard.teamAnchor)
        drawCircle(Color.White, cell * 0.13f, activeYard.teamAnchor, style = Stroke(cell * 0.03f))
        drawCircle(activeTurnColor.partner.ui, cell * 0.13f, partnerYard.teamAnchor)
        drawCircle(Color.White, cell * 0.13f, partnerYard.teamAnchor, style = Stroke(cell * 0.03f))
    }

    drawCircle(Color(0xFF0F172A).copy(alpha = 0.36f), cell * 0.44f, cached.centerShadowOffset)
    drawCircle(LudoColors.Gold, cell * 0.40f, cached.centerPoint)
    drawCircle(Color(0xFFFEF3C7), cell * 0.33f, cached.centerPoint, style = cached.medallionRingStroke)
    drawPath(cached.centerStarPath, Color.White)
}

/**
 * Draws a glossy 3D Teardrop / Pin-Drop Ludo Pawn matching Reference Screenshot 2,
 * reusing [pinPath] so zero heap objects are allocated per animation frame!
 */
private fun DrawScope.drawModernPawn(
    td: TokenDraw,
    cell: Float,
    pinPath: Path,
    highlight: Float?,
    partnerLinkAccent: PlayerColor? = null,
    extraScale: Float = 1f,
    timerFraction: Float = 0f,
    sparkleAngle: Float = 0f,
) {
    val hoverLift = if (highlight != null) -cell * (0.04f + 0.095f * highlight) else 0f
    val basePos = Offset(td.pos.x * cell, td.pos.y * cell + cell * 0.18f)
    val tipPos = Offset(td.pos.x * cell, td.pos.y * cell + cell * 0.18f + hoverLift)
    val highlightScale = if (highlight != null) 1f + 0.085f * highlight else 1f
    val r = td.radius * cell * extraScale * highlightScale
    val headCenter = Offset(tipPos.x, tipPos.y - r * 1.05f)
    val headR = r * 0.85f

    // 1. Safe-pair / blockade golden aura on base
    if (td.shielded) {
        drawCircle(LudoColors.Gold.copy(alpha = 0.35f), r * 1.25f, basePos)
        drawCircle(LudoColors.Gold, r * 1.16f, basePos, style = Stroke(cell * 0.055f))
    }

    // 2. Vivid glowing halo & pulsing target rings for movable tokens
    if (highlight != null) {
        val haloRadius = r * (1.42f + highlight * 0.42f)
        val haloColor = partnerLinkAccent?.uiLight ?: Color(0xFFFEF08A)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    haloColor.copy(alpha = 0.68f * highlight),
                    (partnerLinkAccent?.ui ?: LudoColors.Gold).copy(alpha = 0.36f * highlight),
                    Color.Transparent,
                ),
                center = basePos,
                radius = haloRadius,
            ),
            radius = haloRadius,
            center = basePos,
        )
        // Bright crisp inner beacon ring
        drawCircle(
            color = Color.White.copy(alpha = 0.72f + 0.28f * highlight),
            radius = r * (1.12f + highlight * 0.10f),
            center = basePos,
            style = Stroke(cell * 0.075f),
        )
        // Expanding outer golden shimmer ring
        drawCircle(
            color = (partnerLinkAccent?.ui ?: Color(0xFFFDE047)).copy(alpha = 0.45f + 0.50f * highlight),
            radius = r * (1.28f + highlight * 0.28f),
            center = basePos,
            style = Stroke(cell * 0.055f),
        )
    }

    // 2b. Clockwise 30s turn countdown arc sweeping around movable token
    if (timerFraction > 0.005f) {
        val arcR = r * 1.48f
        val arcTopLeft = Offset(basePos.x - arcR, basePos.y - arcR)
        val arcSize = Size(arcR * 2f, arcR * 2f)
        val timerColor = when {
            timerFraction > 0.50f -> Color(0xFF4ADE80) // Emerald Green
            timerFraction > 0.25f -> Color(0xFFFACC15) // Bright Gold/Amber
            else -> Color(0xFFEF4444)                  // Urgent Crimson Red
        }
        drawCircle(
            color = Color(0xFF06181F).copy(alpha = 0.42f),
            radius = arcR,
            center = basePos,
            style = Stroke(width = cell * 0.105f),
        )
        drawArc(
            color = timerColor,
            startAngle = -90f,
            sweepAngle = 360f * timerFraction.coerceIn(0f, 1f),
            useCenter = false,
            topLeft = arcTopLeft,
            size = arcSize,
            style = Stroke(width = cell * 0.095f, cap = StrokeCap.Round),
        )
    }

    // 3. Ground contact ring & soft drop shadow (Reference 2 colored ring under pin tip)
    drawOval(
        color = Color.Black.copy(alpha = 0.32f),
        topLeft = Offset(basePos.x - r * 0.72f, basePos.y - r * 0.28f),
        size = Size(r * 1.44f, r * 0.62f),
    )
    drawCircle(
        color = td.color.uiDark.copy(alpha = 0.85f),
        radius = r * 0.50f,
        center = basePos,
        style = Stroke(cell * 0.055f),
    )

    // 4. 3D White/Silver Teardrop Pin Body (Reference 2 iconic pin silhouette)
    pinPath.reset()
    pinPath.moveTo(tipPos.x, tipPos.y)
    pinPath.cubicTo(
        tipPos.x - headR * 0.56f,
        tipPos.y - r * 0.38f,
        headCenter.x - headR * 1.05f,
        headCenter.y + headR * 0.52f,
        headCenter.x - headR * 0.98f,
        headCenter.y,
    )
    pinPath.cubicTo(
        headCenter.x - headR * 0.98f,
        headCenter.y - headR * 0.62f,
        headCenter.x - headR * 0.54f,
        headCenter.y - headR * 1.02f,
        headCenter.x,
        headCenter.y - headR * 1.02f,
    )
    pinPath.cubicTo(
        headCenter.x + headR * 0.54f,
        headCenter.y - headR * 1.02f,
        headCenter.x + headR * 0.98f,
        headCenter.y - headR * 0.62f,
        headCenter.x + headR * 0.98f,
        headCenter.y,
    )
    pinPath.cubicTo(
        headCenter.x + headR * 1.05f,
        headCenter.y + headR * 0.52f,
        tipPos.x + headR * 0.56f,
        tipPos.y - r * 0.38f,
        tipPos.x,
        tipPos.y,
    )
    pinPath.close()

    // Pin shell gradient (warmer bright gold-white sheen when movable)
    drawPath(
        path = pinPath,
        brush = Brush.horizontalGradient(
            colors = if (highlight != null) {
                listOf(Color(0xFFFFFFFF), Color(0xFFFEF9C3), Color(0xFFFDE68A))
            } else {
                listOf(Color(0xFFFFFFFF), Color(0xFFF1F5F9), Color(0xFFCBD5E1))
            },
            startX = headCenter.x - headR,
            endX = headCenter.x + headR,
        ),
    )
    drawPath(
        path = pinPath,
        color = if (highlight != null) Color(0xFFF59E0B) else Color(0xFF334155),
        style = Stroke(width = if (highlight != null) cell * 0.062f else cell * 0.042f),
    )

    // 5. Inner Glossy Colored 3D Gem Sphere inside Pin Head
    val gemR = headR * 0.64f
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(td.color.uiLight, td.color.ui, td.color.uiDark),
            center = headCenter - Offset(gemR * 0.30f, gemR * 0.32f),
            radius = gemR * 1.45f,
        ),
        radius = gemR,
        center = headCenter,
    )
    drawCircle(td.color.uiDark.copy(alpha = 0.75f), gemR, headCenter, style = Stroke(cell * 0.025f))
    // Specular white highlight dot on gem (extra bright shimmer when movable)
    drawCircle(
        color = Color.White.copy(alpha = if (highlight != null) 0.72f + 0.28f * highlight else 0.78f),
        radius = gemR * (if (highlight != null) 0.34f else 0.27f),
        center = headCenter - Offset(gemR * 0.28f, gemR * 0.30f),
    )

    // 6. Twinkling golden star glints around the head so movable tokens visibly sparkle ("জলজল করে")
    if (highlight != null) {
        val orbitR = headR * 1.24f
        val starArm = cell * (0.11f + 0.08f * highlight)
        for (i in 0 until 3) {
            val rad = Math.toRadians((sparkleAngle + i * 120f).toDouble())
            val sx = headCenter.x + (cos(rad) * orbitR).toFloat()
            val sy = headCenter.y + (sin(rad) * orbitR).toFloat()
            val starAlpha = (0.50f + 0.50f * highlight).coerceIn(0f, 1f)
            drawLine(
                color = Color(0xFFFFFBEB).copy(alpha = starAlpha),
                start = Offset(sx - starArm, sy),
                end = Offset(sx + starArm, sy),
                strokeWidth = cell * 0.042f,
                cap = StrokeCap.Round,
            )
            drawLine(
                color = Color(0xFFFFFBEB).copy(alpha = starAlpha),
                start = Offset(sx, sy - starArm),
                end = Offset(sx, sy + starArm),
                strokeWidth = cell * 0.042f,
                cap = StrokeCap.Round,
            )
            drawCircle(
                color = Color(0xFFFDE047).copy(alpha = starAlpha),
                radius = cell * 0.045f,
                center = Offset(sx, sy),
            )
        }
    }
}

// =================================================================== 3D Glossy Beveled Dice (Reference 2 Style)

private val pipLayout = mapOf(
    1 to listOf(Offset(.5f, .5f)),
    2 to listOf(Offset(.27f, .27f), Offset(.73f, .73f)),
    3 to listOf(Offset(.27f, .27f), Offset(.5f, .5f), Offset(.73f, .73f)),
    4 to listOf(Offset(.27f, .27f), Offset(.73f, .27f), Offset(.27f, .73f), Offset(.73f, .73f)),
    5 to listOf(Offset(.27f, .27f), Offset(.73f, .27f), Offset(.5f, .5f), Offset(.27f, .73f), Offset(.73f, .73f)),
    6 to listOf(
        Offset(.27f, .24f), Offset(.73f, .24f), Offset(.27f, .5f),
        Offset(.73f, .5f), Offset(.27f, .76f), Offset(.73f, .76f),
    ),
)

private fun nextDistinctDieFace(current: Int): Int {
    val raw = Random.nextInt(1, 6)
    return if (raw >= current) raw + 1 else raw
}

@Composable
fun Dice(
    value: Int,
    rollId: Int,
    color: Color,
    enabled: Boolean,
    onClick: () -> Unit,
    size: Dp = 64.dp,
    isOptimisticRolling: Boolean = false,
    isCurrentTurn: Boolean = enabled,
) {
    var shown by remember { mutableIntStateOf(if (value in 1..6) value else 6) }
    var lastSeenRollId by remember { mutableIntStateOf(rollId) }
    var optimisticStartMs by remember { mutableLongStateOf(0L) }
    var isAnimatingRoll by remember { mutableStateOf(false) }
    var postRollHold by remember { mutableStateOf(false) }

    val rotation = remember { Animatable(0f) }
    val tumbleX = remember { Animatable(0f) }
    val tumbleY = remember { Animatable(0f) }
    val tossLift = remember { Animatable(0f) }
    val bounceScaleX = remember { Animatable(1f) }
    val bounceScaleY = remember { Animatable(1f) }
    val landingBurst = remember { Animatable(1f) }
    var burstIsSix by remember { mutableStateOf(false) }

    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    // Idle "ready to tap" breathing pulse — strictly active only when the local player can tap Roll (0% idle GPU drain!)
    val showReadyPulse = enabled && !isOptimisticRolling && !isAnimatingRoll
    val readyPulseState = if (showReadyPulse) {
        val pulse = rememberInfiniteTransition(label = "diceReadyPulse")
        pulse.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(720, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "diceReadyVal",
        )
    } else {
        null
    }

    LaunchedEffect(isOptimisticRolling, rollId, value) {
        when {
            // Rematch / new match reset while staying on GameScreen
            rollId == 0 && lastSeenRollId != 0 && !isOptimisticRolling -> {
                lastSeenRollId = 0
                optimisticStartMs = 0L
                isAnimatingRoll = false
                postRollHold = false
                burstIsSix = false
                shown = if (value in 1..6) value else 6
                rotation.snapTo(0f)
                tumbleX.snapTo(0f)
                tumbleY.snapTo(0f)
                tossLift.snapTo(0f)
                bounceScaleX.snapTo(1f)
                bounceScaleY.snapTo(1f)
                landingBurst.snapTo(1f)
            }
            // Client tapped Roll and is spinning immediately while awaiting Host's authoritative roll
            isOptimisticRolling -> {
                isAnimatingRoll = true
                postRollHold = false
                if (optimisticStartMs <= 0L) {
                    optimisticStartMs = System.currentTimeMillis()
                }
                var stepIdx = 0
                while (true) {
                    shown = nextDistinctDieFace(shown)
                    val tx = if (stepIdx % 2 == 0) 24f else -22f
                    val ty = if (stepIdx % 3 == 0) -22f else 20f
                    val lift = if (stepIdx % 2 == 0) 1f else 0.72f
                    val sc = if (stepIdx % 2 == 0) 1.07f else 0.96f
                    stepIdx++
                    coroutineScope {
                        launch { rotation.animateTo(rotation.value + 90f, tween(48, easing = LinearEasing)) }
                        launch { tumbleX.animateTo(tx, tween(48, easing = LinearEasing)) }
                        launch { tumbleY.animateTo(ty, tween(48, easing = LinearEasing)) }
                        launch { tossLift.animateTo(lift, tween(48, easing = LinearEasing)) }
                        launch { bounceScaleX.animateTo(sc, tween(48, easing = LinearEasing)) }
                        launch { bounceScaleY.animateTo(sc, tween(48, easing = LinearEasing)) }
                    }
                }
            }
            // Authoritative roll arrived (Host, Local, AI, Remote Opponent, or Client reconciliation)
            rollId > lastSeenRollId && rollId > 0 -> {
                lastSeenRollId = rollId
                isAnimatingRoll = true
                postRollHold = false
                val spunMs = if (optimisticStartMs > 0L) {
                    (System.currentTimeMillis() - optimisticStartMs).coerceAtLeast(0L)
                } else {
                    0L
                }
                optimisticStartMs = 0L

                val intermediateSteps = when {
                    spunMs <= 0L -> 5
                    spunMs < 240L -> ((250L - spunMs) / 50L).toInt().coerceIn(1, 4)
                    else -> 0
                }
                val stepDurations = intArrayOf(36, 44, 52, 62, 74)

                // Phase 1: Decelerating multi-axis 3D physics toss with airborne lift
                for (step in 0 until intermediateSteps) {
                    shown = nextDistinctDieFace(shown)
                    val dur = stepDurations[step.coerceAtMost(stepDurations.lastIndex)]
                    val progress = (step + 1f) / (intermediateSteps + 1f)
                    val arc = sin(progress * PI).toFloat()
                    val tx = (if (step % 2 == 0) 26f else -24f) * (1f - progress * 0.35f)
                    val ty = (if (step % 2 == 0) -20f else 22f) * (1f - progress * 0.35f)
                    val sc = 0.98f + 0.11f * arc
                    coroutineScope {
                        launch { rotation.animateTo(rotation.value + 90f, tween(dur, easing = LinearEasing)) }
                        launch { tumbleX.animateTo(tx, tween(dur, easing = LinearEasing)) }
                        launch { tumbleY.animateTo(ty, tween(dur, easing = LinearEasing)) }
                        launch { tossLift.animateTo(arc, tween(dur, easing = LinearEasing)) }
                        launch { bounceScaleX.animateTo(sc, tween(dur, easing = LinearEasing)) }
                        launch { bounceScaleY.animateTo(sc, tween(dur, easing = LinearEasing)) }
                    }
                }

                // Phase 2: Crisp upright landing with elastic squash-and-stretch impact & celebration burst
                val finalFace = if (value in 1..6) value else 6
                shown = finalFace
                burstIsSix = finalFace == 6
                val nextFullTurn = (((rotation.value / 360f).toInt()) + 1) * 360f
                coroutineScope {
                    launch { rotation.animateTo(nextFullTurn, tween(74, easing = FastOutSlowInEasing)) }
                    launch { tumbleX.animateTo(0f, tween(74, easing = FastOutSlowInEasing)) }
                    launch { tumbleY.animateTo(0f, tween(74, easing = FastOutSlowInEasing)) }
                    launch { tossLift.animateTo(0f, tween(74, easing = FastOutSlowInEasing)) }
                    // Impact squash: wider & slightly shorter on hit, then elastic rebound to 1.0!
                    launch {
                        bounceScaleX.animateTo(1.11f, tween(52, easing = FastOutSlowInEasing))
                        bounceScaleX.animateTo(0.95f, tween(48, easing = FastOutSlowInEasing))
                        bounceScaleX.animateTo(1f, tween(56, easing = FastOutSlowInEasing))
                    }
                    launch {
                        bounceScaleY.animateTo(0.89f, tween(52, easing = FastOutSlowInEasing))
                        bounceScaleY.animateTo(1.06f, tween(48, easing = FastOutSlowInEasing))
                        bounceScaleY.animateTo(1f, tween(56, easing = FastOutSlowInEasing))
                    }
                    launch {
                        delay(42L)
                        landingBurst.snapTo(0f)
                        landingBurst.animateTo(1f, tween(if (burstIsSix) 420 else 260, easing = FastOutSlowInEasing))
                    }
                }
                rotation.snapTo(0f)
                isAnimatingRoll = false
                postRollHold = true
                delay(240L)
                postRollHold = false
            }
            else -> {
                optimisticStartMs = 0L
                isAnimatingRoll = false
                rotation.snapTo(0f)
                tumbleX.snapTo(0f)
                tumbleY.snapTo(0f)
                tossLift.snapTo(0f)
                bounceScaleX.snapTo(1f)
                bounceScaleY.snapTo(1f)
                if (value in 1..6) {
                    shown = value
                }
            }
        }
    }

    val isVisualActive = enabled || isOptimisticRolling || isAnimatingRoll
    val isBright = isCurrentTurn || isVisualActive || postRollHold
    val slotAlpha by animateFloatAsState(
        targetValue = if (isBright) 1f else 0.48f,
        animationSpec = tween(durationMillis = 160, easing = FastOutSlowInEasing),
        label = "diceSlotAlpha",
    )

    Box(
        modifier = Modifier
            .size(size + 8.dp)
            .graphicsLayer { alpha = slotAlpha },
        contentAlignment = Alignment.Center,
    ) {
        // Outer Ambient Glow, Idle Breathing Aura & Golden 6 Landing Starburst (strictly unclipped!)
        Canvas(Modifier.fillMaxSize()) {
            val readyGlow = readyPulseState?.value ?: 0f
            val lift = tossLift.value.coerceIn(0f, 1f)
            val cx = this.size.width * 0.5f
            val cy = this.size.height * 0.5f
            val shadowRadius = this.size.minDimension * (0.46f - 0.08f * lift)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.Black.copy(alpha = 0.34f - 0.14f * lift),
                        color.copy(alpha = (0.20f + 0.16f * readyGlow) * (1f - 0.3f * lift)),
                        Color.Transparent,
                    ),
                    center = Offset(cx, this.size.height * (0.58f + 0.04f * lift)),
                    radius = shadowRadius.coerceAtLeast(1f),
                ),
                radius = shadowRadius.coerceAtLeast(1f),
                center = Offset(cx, this.size.height * (0.58f + 0.04f * lift)),
            )

            // Breathing golden halo when it's your turn to roll
            if (showReadyPulse && readyGlow > 0.02f) {
                val auraR = this.size.minDimension * (0.48f + 0.07f * readyGlow)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFFFEF08A).copy(alpha = 0.34f * readyGlow),
                            LudoColors.Gold.copy(alpha = 0.18f * readyGlow),
                            Color.Transparent,
                        ),
                        center = Offset(cx, cy),
                        radius = auraR,
                    ),
                    radius = auraR,
                    center = Offset(cx, cy),
                )
            }

            // Impact ripple & Golden 6 starburst rays
            val bp = landingBurst.value
            if (bp < 0.99f) {
                val bAlpha = (1f - bp).coerceIn(0f, 1f)
                val burstCol = if (burstIsSix) Color(0xFFFDE047) else Color(0xFFBAE6FD)
                val ringR = this.size.minDimension * (0.38f + bp * (if (burstIsSix) 0.24f else 0.14f))
                drawCircle(
                    color = burstCol.copy(alpha = bAlpha * (if (burstIsSix) 0.85f else 0.55f)),
                    radius = ringR,
                    center = Offset(cx, cy),
                    style = Stroke(width = this.size.minDimension * (if (burstIsSix) 0.055f else 0.035f) * bAlpha),
                )
                if (burstIsSix) {
                    for (ray in 0 until 8) {
                        val ang = ray * (PI / 4.0) + bp * 0.35
                        val r1 = this.size.minDimension * (0.42f + bp * 0.08f)
                        val r2 = this.size.minDimension * (0.50f + bp * 0.20f)
                        drawLine(
                            color = Color(0xFFFEF08A).copy(alpha = bAlpha),
                            start = Offset(cx + (cos(ang) * r1).toFloat(), cy + (sin(ang) * r1).toFloat()),
                            end = Offset(cx + (cos(ang) * r2).toFloat(), cy + (sin(ang) * r2).toFloat()),
                            strokeWidth = this.size.minDimension * 0.045f,
                            cap = StrokeCap.Round,
                        )
                    }
                }
            }
        }

        // Stationary Outer 3D Recessed Tray (NEVER rotates, so corners never clip inside CourtDicePod3D!)
        val readyScale = if (showReadyPulse) 1f + 0.042f * (readyPulseState?.value ?: 0f) else 1f
        Box(
            Modifier
                .size(size)
                .graphicsLayer {
                    val pressScale = if (isPressed && enabled) 0.91f else readyScale
                    scaleX = pressScale
                    scaleY = pressScale
                }
                .clip(RoundedCornerShape(15.dp))
                .background(
                    Brush.verticalGradient(
                        colors = if (isVisualActive) {
                            listOf(Color(0xFFFEF9C3), Color(0xFFE2E8F0), Color(0xFF94A3B8))
                        } else {
                            listOf(Color(0xFFF8FAFC), Color(0xFFE2E8F0), Color(0xFFCBD5E1))
                        },
                    ),
                )
                .border(
                    width = if (isVisualActive) 2.8.dp else 2.dp,
                    brush = if (isVisualActive) {
                        Brush.linearGradient(listOf(Color(0xFFFEF08A), LudoColors.Gold, Color(0xFFF59E0B)))
                    } else {
                        Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.78f), Color(0xFF94A3B8).copy(alpha = 0.55f)))
                    },
                    shape = RoundedCornerShape(15.dp),
                )
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    enabled = enabled,
                    onClick = onClick,
                ),
            contentAlignment = Alignment.Center,
        ) {
            // Dynamic Inner 3D Tumbling Cube (live Canvas — zero stale drawWithCache state!)
            Canvas(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val deg = ((rotation.value % 90f) + 90f) % 90f
                        val diagFit = 1f - 0.175f * sin(Math.toRadians(deg * 2.0)).toFloat()
                        scaleX = bounceScaleX.value * diagFit
                        scaleY = bounceScaleY.value * diagFit
                        translationY = -tossLift.value * 2.8f * density
                        rotationZ = rotation.value
                        rotationX = tumbleX.value
                        rotationY = tumbleY.value
                        cameraDistance = 12f * density
                    },
            ) {
                val pad = this.size.width * 0.095f
                val innerTl = Offset(pad, pad)
                val innerSz = Size(this.size.width - pad * 2f, this.size.height - pad * 2f)
                val innerCorner = CornerRadius(this.size.width * 0.22f)
                val isSixHighlight = shown == 6 && !isAnimatingRoll && !isOptimisticRolling && (postRollHold || isCurrentTurn)

                val cubeBrush = when {
                    isVisualActive -> Brush.linearGradient(
                        colors = listOf(Color(0xFF38BDF8), Color(0xFF0284C7), Color(0xFF075985)),
                        start = innerTl,
                        end = Offset(innerTl.x + innerSz.width, innerTl.y + innerSz.height),
                    )
                    isSixHighlight -> Brush.linearGradient(
                        colors = listOf(Color(0xFFFFFFFF), Color(0xFFFFFBEB), Color(0xFFFDE68A)),
                        start = innerTl,
                        end = Offset(innerTl.x + innerSz.width, innerTl.y + innerSz.height),
                    )
                    else -> Brush.linearGradient(
                        colors = listOf(Color(0xFFFFFFFF), Color(0xFFF1F5F9), Color(0xFFCBD5E1)),
                        start = innerTl,
                        end = Offset(innerTl.x + innerSz.width, innerTl.y + innerSz.height),
                    )
                }

                // 1. Dynamic 3D depth shadow inside recessed tray
                val liftShadow = 0.34f + tossLift.value * 0.32f
                drawRoundRect(
                    color = Color.Black.copy(alpha = 0.26f - tossLift.value * 0.10f),
                    topLeft = innerTl + Offset(0f, pad * liftShadow),
                    size = innerSz,
                    cornerRadius = innerCorner,
                )

                // 2. Glossy beveled 3D cube body
                drawRoundRect(
                    brush = cubeBrush,
                    topLeft = innerTl,
                    size = innerSz,
                    cornerRadius = innerCorner,
                )

                // 3. Crisp 3D rim bevel (bright top-left catchlight + subtle deep rim)
                drawRoundRect(
                    brush = Brush.linearGradient(
                        colors = if (isVisualActive) {
                            listOf(Color.White.copy(alpha = 0.65f), Color(0xFF7DD3FC).copy(alpha = 0.35f), Color(0xFF0C4A6E).copy(alpha = 0.55f))
                        } else {
                            listOf(Color.White.copy(alpha = 0.90f), Color(0xFF94A3B8).copy(alpha = 0.35f), Color(0xFF64748B).copy(alpha = 0.50f))
                        },
                        start = innerTl,
                        end = Offset(innerTl.x + innerSz.width, innerTl.y + innerSz.height),
                    ),
                    topLeft = innerTl,
                    size = innerSz,
                    cornerRadius = innerCorner,
                    style = Stroke(width = this.size.width * 0.028f),
                )

                // 4. Compact top-edge glass sheen (sweeps brighter during active spin!)
                val sheenAlpha = when {
                    isAnimatingRoll || isOptimisticRolling -> 0.34f
                    isVisualActive -> 0.22f
                    else -> 0.36f
                }
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(Color.White.copy(alpha = sheenAlpha), Color.Transparent),
                        startY = innerTl.y,
                        endY = innerTl.y + innerSz.height * 0.28f,
                    ),
                    topLeft = innerTl + Offset(pad * 0.32f, pad * 0.16f),
                    size = Size(innerSz.width - pad * 0.64f, innerSz.height * 0.22f),
                    cornerRadius = CornerRadius(this.size.width * 0.14f),
                )

                // 5. Deeply recessed 3D concave pip dimples with specular inner glint
                val pips = pipLayout[shown] ?: pipLayout[6]!!
                val pipColor = when {
                    isVisualActive && shown == 6 -> Color(0xFFFEF08A)
                    isVisualActive -> Color.White
                    shown == 6 || shown == 1 -> LudoColors.Red
                    else -> Color(0xFF0F172A)
                }
                val pipRecessRim = if (isVisualActive) {
                    Color(0xFF082F49).copy(alpha = 0.52f)
                } else {
                    Color.Black.copy(alpha = 0.24f)
                }
                val r = if (shown == 1) this.size.width * 0.118f else this.size.width * 0.082f
                for (p in pips) {
                    val c = Offset(p.x * this.size.width, p.y * this.size.height)
                    // Recessed concave dimple shadow
                    drawCircle(pipRecessRim, r * 1.12f, c + Offset(0f, r * 0.15f))
                    // Glossy pip body
                    drawCircle(pipColor, r, c)
                    // Subtle top-left specular dot for realistic polished enamel feel
                    drawCircle(
                        color = Color.White.copy(alpha = if (isVisualActive) 0.55f else 0.42f),
                        radius = r * 0.32f,
                        center = Offset(c.x - r * 0.26f, c.y - r * 0.28f),
                    )
                }
            }
        }
    }
}

// =================================================================== Victory Confetti

@Composable
fun ConfettiOverlay(modifier: Modifier = Modifier) {
    val progressState = rememberInfiniteTransition(label = "confetti").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(3200, easing = LinearEasing), RepeatMode.Restart),
        label = "confettiFall",
    )
    val particles = remember {
        val colors = listOf(LudoColors.Red, LudoColors.Green, LudoColors.Yellow, LudoColors.Blue, LudoColors.Gold)
        List(36) { i ->
            Triple(
                (i * 0.27f + (i % 5) * 0.13f) % 1f,
                (i * 0.19f) % 1f,
                colors[i % colors.size],
            )
        }
    }
    Canvas(modifier) {
        val progress = progressState.value
        particles.forEachIndexed { idx, (xFrac, ySeed, col) ->
            val yFrac = (ySeed + progress * (0.7f + (idx % 3) * 0.3f)) % 1f
            val sway = sin((progress * 2 * PI + idx).toDouble()).toFloat() * 18f
            val x = xFrac * size.width + sway
            val y = yFrac * size.height
            drawCircle(col.copy(alpha = 0.85f), radius = 5.5f + (idx % 3) * 2f, center = Offset(x, y))
        }
    }
}
