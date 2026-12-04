package com.ludu.game.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ludu.game.engine.Board
import com.ludu.game.engine.EventType
import com.ludu.game.engine.GameEvent
import com.ludu.game.engine.GameState
import com.ludu.game.engine.MoveChoice
import com.ludu.game.engine.Phase
import com.ludu.game.engine.PlayerColor
import com.ludu.game.engine.RuleSet
import kotlinx.coroutines.coroutineScope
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

private fun buildMoveAnimSpec(state: GameState): MoveAnimSpec? {
    val ev = state.lastEvent
    val steps = hopStepsFor(ev)
    val ownerState = state.players.getOrNull(ev.movedOwner) ?: return null
    if (steps <= 0) return null
    val ownerColor = ownerState.color
    val waypoints = buildHopWaypoints(ownerColor, ev)
    if (waypoints.size < 2) return null
    val captureCenter = basePosition(ownerColor, ev.toPos, ev.movedToken)
    val victims = ev.capturedTokens.mapNotNull { vc ->
        val vp = state.players.getOrNull(vc.player) ?: return@mapNotNull null
        VictimFlightSpec(
            key = TokenKey(vc.player, vc.token),
            color = vp.color,
            yardPad = basePosition(vp.color, Board.YARD, vc.token),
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

private class BoardCacheHolder {
    private var widthPx: Float = -1f
    private var activeColors: Set<PlayerColor> = emptySet()
    private var palette: BoardPalette? = null
    private var cached: CachedBoardGeometry? = null

    fun getOrBuild(w: Float, colors: Set<PlayerColor>, pal: BoardPalette): CachedBoardGeometry {
        val existing = cached
        if (existing != null && widthPx == w && activeColors == colors && palette == pal) {
            return existing
        }
        return createCachedBoardGeometry(w, colors, pal).also {
            widthPx = w
            activeColors = colors
            palette = pal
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
): CachedBoardGeometry {
    val cell = boardWidthPx / 15f
    val cellSize = Size(cell, cell)

    val yards = PlayerColor.entries.map { c ->
        val o = Board.yardOrigin(c)
        val alpha = if (c in activeColors) 1f else 0.38f
        val topLeft = Offset(o.col * cell, o.row * cell)
        val yardSize = Size(6 * cell, 6 * cell)
        val innerTopLeft = Offset((o.col + 0.82f) * cell, (o.row + 0.82f) * cell)
        val innerSize = Size(4.36f * cell, 4.36f * cell)
        val anchor = when (c) {
            PlayerColor.RED -> Offset(5.65f * cell, 5.65f * cell)
            PlayerColor.GREEN -> Offset(9.35f * cell, 5.65f * cell)
            PlayerColor.YELLOW -> Offset(9.35f * cell, 9.35f * cell)
            PlayerColor.BLUE -> Offset(5.65f * cell, 9.35f * cell)
        }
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
            padCenters = yardSpots.map { s -> Offset((o.col + s.x) * cell, (o.row + s.y) * cell) },
            teamAnchor = anchor,
        )
    }

    val homeEntryArrows = mapOf(
        50 to (PlayerColor.RED to Offset(1f, 0f)),
        11 to (PlayerColor.GREEN to Offset(0f, 1f)),
        24 to (PlayerColor.YELLOW to Offset(-1f, 0f)),
        37 to (PlayerColor.BLUE to Offset(0f, -1f)),
    )

    val trackCells = Board.track.mapIndexed { i, sq ->
        val tl = Offset(sq.col * cell, sq.row * cell)
        val startOf = PlayerColor.entries.firstOrNull { it.startIndex == i }
        val bg = when {
            startOf != null -> startOf.ui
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
        val arrowInfo = homeEntryArrows[i]
        var arrowColor: Color? = null
        var arrowTail = Offset.Zero
        var arrowTip = Offset.Zero
        var arrowHead: Path? = null
        if (arrowInfo != null) {
            val (ac, dir) = arrowInfo
            val r = cell * 0.28f
            val perp = Offset(-dir.y, dir.x)
            arrowColor = ac.ui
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
            val tl = Offset(sq.col * cell, sq.row * cell)
            HomeCellStaticCache(
                topLeft = tl,
                outerColor = c.ui.copy(alpha = 0.88f),
                innerTopLeft = Offset(tl.x + cell * 0.12f, tl.y + cell * 0.12f),
                innerSize = Size(cell * 0.76f, cell * 0.76f),
            )
        }
    }

    val center = Offset(7.5f * cell, 7.5f * cell)
    val p66 = Offset(6 * cell, 6 * cell)
    val p96 = Offset(9 * cell, 6 * cell)
    val p69 = Offset(6 * cell, 9 * cell)
    val p99 = Offset(9 * cell, 9 * cell)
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

/** Computes where every token is drawn, spreading out tokens that share a square. */
private fun layoutTokens(
    state: GameState,
    rules: RuleSet,
    overrides: Map<TokenKey, TokenOverride> = emptyMap(),
): List<TokenDraw> {
    val raw = ArrayList<Triple<TokenKey, PlayerColor, Offset>>(state.players.size * 4)
    for (p in state.players.indices) {
        val pl = state.players[p]
        for (t in pl.tokens.indices) {
            val key = TokenKey(p, t)
            val ov = overrides[key]
            val pos = ov?.pos ?: basePosition(pl.color, pl.tokens[t], t)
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
        val isShielded = !isWaitingVictim && n >= 2 && (rules.doubleIsSafe || rules.blockadeEnabled) &&
            state.players[firstKey.player].tokens[firstKey.token] in 0..Board.LAST_TRACK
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
    modifier: Modifier = Modifier,
) {
    val palette = LocalBoardPalette.current
    val scope = rememberCoroutineScope()

    // Tracks which state.version has completed all move/capture animations (prevents 1-frame flash on state mutation!)
    var settledVersion by remember { mutableIntStateOf(state.version) }
    var activeAnimVersion by remember { mutableIntStateOf(state.version) }

    val hopAnim = remember { Animatable(1f) }
    val captureAnim = remember { Animatable(1f) }
    val burstProgress = remember { Animatable(1f) }
    var burstCenter by remember { mutableStateOf<Offset?>(null) }
    var burstColor by remember { mutableStateOf(LudoColors.Gold) }

    // Selection tap feedback ripple (Pillar 4 micro-interaction)
    val selectionRipple = remember { Animatable(1f) }
    var selectionCenter by remember { mutableStateOf<Offset?>(null) }
    var selectionColor by remember { mutableStateOf(LudoColors.Gold) }

    // Move spec computed ONCE per state.version in Composition Phase (not per frame!)
    val moveSpec = remember(state.version) { buildMoveAnimSpec(state) }

    LaunchedEffect(state.version) {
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
            hopAnim.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = (steps * HOP_MS_PER_STEP).toInt(), easing = LinearEasing),
            )

            // Stage 2: Impact at destination square -> trigger shockwave burst AND return captured victims to Yard!
            val destPos = basePosition(ownerColor, ev.toPos, ev.movedToken)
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

    // Stationary layout computed ONLY when state or rules change (0 recompositions during hop/capture frames!)
    val stationaryLayout = remember(state, rules) { layoutTokens(state, rules, emptyMap()) }
    val settledOffsets = stationaryLayout.map { td ->
        key(td.key) {
            val p by animateOffsetAsState(
                targetValue = td.pos,
                animationSpec = tween(200, easing = FastOutSlowInEasing),
                label = "settledPos",
            )
            td.key to p
        }
    }.toMap()

    // Read pulseState ONLY inside DrawScope so infinite pulse causes 0 Compose recompositions!
    val pulseState = rememberInfiniteTransition(label = "pulse").animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(560, easing = LinearEasing), RepeatMode.Reverse),
        label = "pulseVal",
    )

    val showMovable = interactive && state.phase == Phase.MOVE && !isAnimatingMove
    val movable = remember(showMovable, state.movable) {
        if (showMovable) state.movable.map { TokenKey(it.player, it.token) }.toSet() else emptySet()
    }
    val activeColors = remember(state.players) { state.players.map { it.color }.toSet() }

    val currentStationary by rememberUpdatedState(stationaryLayout)
    val currentMovable by rememberUpdatedState(movable)
    val currentOnToken by rememberUpdatedState(onToken)

    Box(
        modifier
            .aspectRatio(1f)
            .shadow(10.dp, RoundedCornerShape(16.dp))
            .clip(RoundedCornerShape(16.dp))
            .border(4.dp, palette.boardFrame, RoundedCornerShape(16.dp))
            .padding(2.dp),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(12.dp))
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
                    // Static board geometry (Paths, Brushes, Offsets, Strokes) cached across turns in O(1)!
                    val cached = boardCacheHolder.getOrBuild(size.width, activeColors, palette)
                    onDrawBehind {
                        val cell = cached.cell
                        val activeTurnColor = state.currentPlayer.color

                        // 1. Draw cached static board + subtle 2v2 team corner link badge
                        drawCachedBoard(
                            cached = cached,
                            palette = palette,
                            activeTurnColor = activeTurnColor,
                            teamPlay = rules.teamPlay,
                        )

                        // 2. Read Animatable states strictly inside Draw Phase (0 Composition/Layout invalidations!)
                        val pulse = pulseState.value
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
                            drawTokens = layoutTokens(state, rules, overrides)
                        } else {
                            drawTokens = stationaryLayout.map { td ->
                                td.copy(pos = settledOffsets[td.key] ?: td.pos)
                            }
                        }

                        // 3. Subtle Trail Glow behind moving pawn (Pillar 4 micro-interaction)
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

                        // 4. Selection Tap Feedback Ripple
                        val selCenter = selectionCenter
                        val selProg = selectionRipple.value
                        if (selCenter != null && selProg < 1f) {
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

                        // 5. Draw 3D Pawns sorted by Z-priority
                        val ordered = drawTokens.sortedBy {
                            when {
                                it.zPriority > 0 -> 10 + it.zPriority
                                it.key in movable -> 3
                                it.key.player == state.current -> 2
                                else -> 1
                            }
                        }
                        for (td in ordered) {
                            val isMovable = td.key in movable
                            val isPartnerMovable = isMovable && rules.teamPlay && td.key.player != state.current
                            drawModernPawn(
                                td = td,
                                cell = cell,
                                highlight = if (isMovable) pulse else null,
                                partnerLinkAccent = if (isPartnerMovable) activeTurnColor else null,
                                extraScale = td.scale,
                            )
                        }

                        // 6. Capture / Home burst particle ring (fires strictly upon landing!)
                        val bc = burstCenter
                        val bp = burstProgress.value
                        if (bc != null && bp < 1f) {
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
                },
        )
    }
}

private fun DrawScope.drawCachedBoard(
    cached: CachedBoardGeometry,
    palette: BoardPalette,
    activeTurnColor: PlayerColor,
    teamPlay: Boolean,
) {
    val cell = cached.cell
    drawRect(palette.boardSurface)

    // 1. Cached Yards
    for (y in cached.yards) {
        drawRect(brush = y.yardBrush, topLeft = y.topLeft, size = y.yardSize)
        if (y.color == activeTurnColor) {
            drawRect(
                color = Color.White.copy(alpha = 0.38f),
                topLeft = y.glowTopLeft,
                size = y.glowSize,
                style = cached.activeYardStroke,
            )
        } else if (teamPlay && y.color.teamId == activeTurnColor.teamId) {
            // Subtle partner-yard synergy border in 2v2 Team Play
            drawRect(
                color = activeTurnColor.uiLight.copy(alpha = 0.28f),
                topLeft = y.glowTopLeft,
                size = y.glowSize,
                style = Stroke(cell * 0.08f),
            )
        }
        drawRoundRect(
            color = Color.Black.copy(alpha = 0.14f),
            topLeft = y.innerShadowTopLeft,
            size = y.innerSize,
            cornerRadius = y.innerCornerRadius,
        )
        drawRoundRect(
            color = palette.yardInner,
            topLeft = y.innerTopLeft,
            size = y.innerSize,
            cornerRadius = y.innerCornerRadius,
        )
        for (padCenter in y.padCenters) {
            drawCircle(y.color.ui.copy(alpha = 0.18f * y.alpha), cell * 0.56f, padCenter)
            drawCircle(y.color.ui.copy(alpha = 0.85f * y.alpha), cell * 0.56f, padCenter, style = cached.padStroke)
            drawCircle(y.color.uiLight.copy(alpha = 0.25f * y.alpha), cell * 0.30f, padCenter)
        }
    }

    // 2. Cached 52-square main track
    for (tc in cached.trackCells) {
        drawRect(tc.bgColor, tc.topLeft, cached.cellSize)
        drawRect(palette.boardLine, tc.topLeft, cached.cellSize, style = cached.gridStroke)
        if (tc.starPath != null) {
            if (tc.isSafeStar) {
                drawPath(tc.starPath, palette.starColor.copy(alpha = 0.55f))
                drawPath(tc.starPath, palette.starColor, style = cached.starStroke)
            } else if (tc.isStartStar) {
                drawPath(tc.starPath, Color.White.copy(alpha = 0.88f))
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
        drawRect(Color.White.copy(alpha = 0.22f), hc.innerTopLeft, hc.innerSize)
        drawRect(palette.boardLine, hc.topLeft, cached.cellSize, style = cached.gridStroke)
    }

    // 4. Cached Center Home Triangles + Medallion
    for (tri in cached.triangles) {
        drawPath(path = tri.path, brush = tri.brush)
        drawPath(tri.path, Color.White.copy(alpha = 0.45f), style = cached.triBorderStroke)
    }

    // 5. Subtle Team 2v2 Diagonal Link Indicator across Center Medallion
    if (teamPlay) {
        val activeYard = cached.yards.first { it.color == activeTurnColor }
        val partnerYard = cached.yards.first { it.color == activeTurnColor.partner }
        drawLine(
            color = Color.White.copy(alpha = 0.42f),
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

    drawCircle(Color(0xFF1E293B).copy(alpha = 0.35f), cell * 0.48f, cached.centerShadowOffset)
    drawCircle(LudoColors.Gold, cell * 0.44f, cached.centerPoint)
    drawCircle(Color(0xFFFEF3C7), cell * 0.36f, cached.centerPoint, style = cached.medallionRingStroke)
    drawPath(cached.centerStarPath, Color.White)
}

private fun DrawScope.drawModernPawn(
    td: TokenDraw,
    cell: Float,
    highlight: Float?,
    partnerLinkAccent: PlayerColor? = null,
    extraScale: Float = 1f,
) {
    // Subtle vertical hover lift for selectable tokens so selection state is crystal clear
    val hoverLift = if (highlight != null) -cell * 0.045f * highlight else 0f
    val c = Offset(td.pos.x * cell, td.pos.y * cell + hoverLift)
    val groundShadowCenter = Offset(td.pos.x * cell + td.radius * cell * 0.10f, td.pos.y * cell + td.radius * cell * 0.22f)
    val r = td.radius * cell * extraScale

    if (td.shielded) {
        drawCircle(LudoColors.Gold.copy(alpha = 0.32f), r * 1.35f, c)
        drawCircle(LudoColors.Gold, r * 1.28f, c, style = Stroke(cell * 0.055f))
    }

    if (highlight != null) {
        val ringRadius = r * (1.36f + highlight * 0.30f)
        val haloColor = partnerLinkAccent?.uiLight ?: LudoColors.Gold
        drawCircle(haloColor.copy(alpha = highlight * 0.38f), ringRadius, c)
        drawCircle(Color.White.copy(alpha = 0.94f), r * 1.36f, c, style = Stroke(cell * 0.075f))
        drawCircle(
            color = (partnerLinkAccent?.ui ?: td.color.uiDark).copy(alpha = highlight),
            radius = ringRadius,
            center = c,
            style = Stroke(cell * 0.06f),
        )
    }

    drawCircle(Color.Black.copy(alpha = 0.30f), r * 0.96f, groundShadowCenter)
    drawCircle(Color.White, r, c)

    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(td.color.uiLight, td.color.ui, td.color.uiDark),
            center = c - Offset(r * 0.28f, r * 0.30f),
            radius = r * 1.35f,
        ),
        radius = r * 0.86f,
        center = c,
    )

    drawCircle(Color.White.copy(alpha = 0.85f), r * 0.44f, c, style = Stroke(r * 0.16f))
    drawCircle(Color.White.copy(alpha = 0.65f), r * 0.20f, c - Offset(r * 0.24f, r * 0.26f))
    drawCircle(td.color.uiDark.copy(alpha = 0.65f), r, c, style = Stroke(cell * 0.035f))
}

// =================================================================== 3D Beveled Dice with Soft Impact Shadow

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

@Composable
fun Dice(
    value: Int,
    rollId: Int,
    color: Color,
    enabled: Boolean,
    onClick: () -> Unit,
    size: Dp = 64.dp,
) {
    var shown by remember { mutableIntStateOf(if (value in 1..6) value else 6) }
    val rotation = remember { Animatable(0f) }
    val bounce = remember { Animatable(1f) }
    val landingRing = remember { Animatable(1f) }
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    LaunchedEffect(rollId, value) {
        if (rollId > 0) {
            rotation.snapTo(0f)
            bounce.snapTo(1.20f)
            repeat(7) {
                shown = Random.nextInt(1, 7)
                rotation.animateTo(rotation.value + 52f, tween(42))
            }
            shown = if (value in 1..6) value else 6
            rotation.animateTo(360f, tween(90))
            // Soft landing impact squash-and-settle + expanding soft shadow halo
            coroutineScope {
                launch {
                    bounce.animateTo(0.93f, tween(65, easing = FastOutSlowInEasing))
                    bounce.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium))
                }
                launch {
                    landingRing.snapTo(0f)
                    landingRing.animateTo(1f, tween(340, easing = FastOutSlowInEasing))
                }
            }
            rotation.snapTo(0f)
        } else if (value in 1..6) {
            shown = value
        }
    }
    val pulseState = rememberInfiniteTransition(label = "dice").animateFloat(
        1f, 1.07f, infiniteRepeatable(tween(520), RepeatMode.Reverse), label = "dicePulse",
    )

    Box(
        modifier = Modifier.size(size + 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        // Soft ground impact shadow & landing halo rendered strictly in Draw Phase
        Canvas(Modifier.fillMaxSize()) {
            val b = bounce.value
            val lr = landingRing.value
            val shadowRadius = (this.size.minDimension * 0.44f) * (2f - b.coerceIn(0.88f, 1.25f))
            val shadowAlpha = if (b > 1.05f) 0.16f else 0.30f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.Black.copy(alpha = shadowAlpha),
                        color.copy(alpha = shadowAlpha * 0.45f),
                        Color.Transparent,
                    ),
                    center = Offset(this.size.width * 0.5f, this.size.height * 0.58f),
                    radius = shadowRadius.coerceAtLeast(1f),
                ),
                radius = shadowRadius.coerceAtLeast(1f),
                center = Offset(this.size.width * 0.5f, this.size.height * 0.58f),
            )
            if (lr < 1f) {
                val rAlpha = (1f - lr) * 0.45f
                drawCircle(
                    color = color.copy(alpha = rAlpha),
                    radius = this.size.minDimension * (0.36f + lr * 0.22f),
                    center = center,
                    style = Stroke(width = this.size.minDimension * 0.045f * (1f - lr)),
                )
            }
        }

        Box(
            Modifier
                .size(size)
                .graphicsLayer {
                    val pressScale = if (isPressed && enabled) 0.92f else 1f
                    val idlePulse = if (enabled) pulseState.value else 1f
                    val s = idlePulse * bounce.value * pressScale
                    scaleX = s
                    scaleY = s
                    rotationZ = rotation.value
                }
                .clip(RoundedCornerShape(18.dp))
                .border(
                    width = if (enabled) 3.5.dp else 2.dp,
                    color = if (enabled) color else color.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(18.dp),
                )
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    enabled = enabled,
                    onClick = onClick,
                )
                .drawWithCache {
                    val bodyBrush = Brush.linearGradient(
                        colors = listOf(Color(0xFFFFFFFF), Color(0xFFF1F5F9), Color(0xFFE2E8F0)),
                        start = Offset.Zero,
                        end = Offset(this.size.width, this.size.height),
                    )
                    val pad = this.size.width * 0.08f
                    val innerTl = Offset(pad, pad)
                    val innerSz = Size(this.size.width - pad * 2, this.size.height - pad * 2)
                    val innerCorner = CornerRadius(this.size.width * 0.18f)
                    onDrawBehind {
                        drawRect(brush = bodyBrush)
                        drawRoundRect(color = Color(0xFFFAFAFA), topLeft = innerTl, size = innerSz, cornerRadius = innerCorner)
                        val pips = pipLayout[shown] ?: pipLayout[6]!!
                        val pipColor = when (shown) {
                            6 -> Color(0xFFD32F2F)
                            1 -> Color(0xFFE53935)
                            else -> Color(0xFF1E293B)
                        }
                        val r = if (shown == 1) this.size.width * 0.125f else this.size.width * 0.088f
                        for (p in pips) {
                            val c = Offset(p.x * this.size.width, p.y * this.size.height)
                            drawCircle(Color.Black.copy(alpha = 0.15f), r * 1.08f, c + Offset(0f, r * 0.14f))
                            drawCircle(pipColor, r, c)
                            drawCircle(Color.White.copy(alpha = 0.35f), r * 0.32f, c - Offset(r * 0.25f, r * 0.25f))
                        }
                    }
                },
        )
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
