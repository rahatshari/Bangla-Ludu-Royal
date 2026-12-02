package com.ludu.game.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ludu.game.engine.Board
import com.ludu.game.engine.EventType
import com.ludu.game.engine.GameState
import com.ludu.game.engine.MoveChoice
import com.ludu.game.engine.Phase
import com.ludu.game.engine.PlayerColor
import com.ludu.game.engine.RuleSet
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

private val yardSpots = listOf(Offset(2f, 2f), Offset(4f, 2f), Offset(2f, 4f), Offset(4f, 4f))

/** Centre of a token in board-cell units (0..15). */
private fun basePosition(color: PlayerColor, rel: Int, token: Int): Offset = when (rel) {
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
private data class TokenDraw(
    val key: TokenKey,
    val color: PlayerColor,
    val pos: Offset,
    val radius: Float,
    val shielded: Boolean = false,
)

/** Computes where every token is drawn, spreading out tokens that share a square. */
private fun layoutTokens(
    state: GameState,
    rules: RuleSet,
    overridePos: Pair<TokenKey, Offset>? = null,
): List<TokenDraw> {
    val raw = state.players.flatMapIndexed { p, pl ->
        pl.tokens.mapIndexed { t, rel ->
            val key = TokenKey(p, t)
            val pos = if (overridePos?.first == key) overridePos.second else basePosition(pl.color, rel, t)
            Triple(key, pl.color, pos)
        }
    }
    val groups = raw.groupBy { (it.third.x * 10).toInt() to (it.third.y * 10).toInt() }
    val result = ArrayList<TokenDraw>()
    for ((_, group) in groups) {
        val n = group.size
        // Check if this square forms a protected pair or blockade
        val isShielded = n >= 2 && (rules.doubleIsSafe || rules.blockadeEnabled) &&
            state.players[group.first().first.player].tokens[group.first().first.token] in 0..Board.LAST_TRACK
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
            result += TokenDraw(key, color, pos + offset, r, shielded = isShielded)
        }
    }
    return result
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

    // Step-by-step path hopping state for the latest moved token
    var hoppingKey by remember { mutableStateOf<TokenKey?>(null) }
    var hoppingOffset by remember { mutableStateOf<Offset?>(null) }
    var hopScale by remember { mutableFloatStateOf(1f) }

    // Burst effect (capture shockwave or home sparkle)
    val burstProgress = remember { Animatable(1f) }
    var burstCenter by remember { mutableStateOf<Offset?>(null) }
    var burstColor by remember { mutableStateOf(LudoColors.Gold) }

    LaunchedEffect(state.version) {
        val ev = state.lastEvent
        if (ev.movedOwner >= 0 && ev.movedToken >= 0 && ev.toPos >= 0 &&
            ev.type in setOf(EventType.MOVED, EventType.RELEASED, EventType.CAPTURED, EventType.REACHED_HOME, EventType.PLAYER_FINISHED, EventType.GAME_OVER)
        ) {
            val ownerColor = state.players.getOrNull(ev.movedOwner)?.color
            if (ownerColor != null) {
                val key = TokenKey(ev.movedOwner, ev.movedToken)
                hoppingKey = key
                val waypoints = buildList {
                    if (ev.fromPos == Board.YARD) {
                        add(basePosition(ownerColor, Board.YARD, ev.movedToken))
                        add(basePosition(ownerColor, 0, ev.movedToken))
                    } else if (ev.fromPos in 0 until ev.toPos) {
                        for (step in ev.fromPos..ev.toPos) {
                            add(basePosition(ownerColor, step, ev.movedToken))
                        }
                    }
                }
                if (waypoints.size >= 2) {
                    for (i in 0 until waypoints.lastIndex) {
                        val a = waypoints[i]
                        val b = waypoints[i + 1]
                        val subSteps = 4
                        for (s in 1..subSteps) {
                            val frac = s / subSteps.toFloat()
                            hoppingOffset = Offset(
                                a.x + (b.x - a.x) * frac,
                                a.y + (b.y - a.y) * frac - (sin(frac * PI) * 0.22).toFloat(),
                            )
                            hopScale = 1f + (sin(frac * PI) * 0.22).toFloat()
                            delay(18L)
                        }
                    }
                }
                hoppingKey = null
                hoppingOffset = null
                hopScale = 1f

                if (ev.type == EventType.CAPTURED || ev.toPos == Board.FINISH) {
                    burstCenter = basePosition(ownerColor, ev.toPos, ev.movedToken)
                    burstColor = if (ev.type == EventType.CAPTURED) LudoColors.Red else LudoColors.Gold
                    burstProgress.snapTo(0f)
                    burstProgress.animateTo(1f, tween(520, easing = FastOutSlowInEasing))
                }
            }
        }
    }

    val activeHop = if (hoppingKey != null && hoppingOffset != null) hoppingKey!! to hoppingOffset!! else null
    val layout = layoutTokens(state, rules, activeHop)

    val animated = layout.map { td ->
        key(td.key) {
            val targetPos = td.pos
            val p by animateOffsetAsState(
                targetValue = targetPos,
                animationSpec = tween(if (td.key == hoppingKey) 30 else 260, easing = FastOutSlowInEasing),
                label = "tokenPos",
            )
            td.copy(pos = if (td.key == hoppingKey) targetPos else p)
        }
    }

    val pulse by rememberInfiniteTransition(label = "pulse").animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(560, easing = LinearEasing), RepeatMode.Reverse),
        label = "pulseVal",
    )
    val showMovable = interactive && state.phase == Phase.MOVE
    val movable = if (showMovable) state.movable.map { TokenKey(it.player, it.token) }.toSet() else emptySet()
    val currentLayout by rememberUpdatedState(layout)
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
        Canvas(
            Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(12.dp))
                .pointerInput(Unit) {
                    detectTapGestures { tap ->
                        val cell = size.width / 15f
                        val hit = currentLayout
                            .filter { it.key in currentMovable }
                            .minByOrNull { hypot(it.pos.x * cell - tap.x, it.pos.y * cell - tap.y) }
                        if (hit != null && hypot(hit.pos.x * cell - tap.x, hit.pos.y * cell - tap.y) < cell * 1.18f) {
                            currentOnToken(MoveChoice(hit.key.player, hit.key.token))
                        }
                    }
                },
        ) {
            val cell = size.width / 15f
            drawModernBoard(cell, state.players.map { it.color }.toSet(), palette, state.currentPlayer.color)

            // Draw movable tokens (including partner's movable tokens) on top so they are effortless to tap
            val ordered = animated.sortedBy {
                when {
                    it.key == hoppingKey -> 3
                    it.key in movable -> 2
                    it.key.player == state.current -> 1
                    else -> 0
                }
            }
            for (td in ordered) {
                val scale = if (td.key == hoppingKey) hopScale else 1f
                drawModernPawn(td, cell, highlight = if (td.key in movable) pulse else null, extraScale = scale)
            }

            // Capture / Home burst particle ring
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
    }
}

private fun DrawScope.drawModernBoard(
    cell: Float,
    activeColors: Set<PlayerColor>,
    palette: BoardPalette,
    activeTurnColor: PlayerColor,
) {
    drawRect(palette.boardSurface)

    // 1. Yards (6x6 corner bases with beveled gradient & inner rounded court)
    for (c in PlayerColor.entries) {
        val o = Board.yardOrigin(c)
        val alpha = if (c in activeColors) 1f else 0.38f
        val topLeft = Offset(o.col * cell, o.row * cell)
        val yardSize = Size(6 * cell, 6 * cell)
        drawRect(
            brush = Brush.linearGradient(
                colors = listOf(c.uiLight.copy(alpha = alpha), c.ui.copy(alpha = alpha), c.uiDark.copy(alpha = alpha)),
                start = topLeft,
                end = Offset(topLeft.x + yardSize.width, topLeft.y + yardSize.height),
            ),
            topLeft = topLeft,
            size = yardSize,
        )
        // Subtle glow border when it's this color's turn
        if (c == activeTurnColor) {
            drawRect(
                color = Color.White.copy(alpha = 0.35f),
                topLeft = Offset(topLeft.x + cell * 0.08f, topLeft.y + cell * 0.08f),
                size = Size(yardSize.width - cell * 0.16f, yardSize.height - cell * 0.16f),
                style = Stroke(cell * 0.14f),
            )
        }
        // Inner court
        val innerOffset = Offset((o.col + 0.82f) * cell, (o.row + 0.82f) * cell)
        val innerSize = Size(4.36f * cell, 4.36f * cell)
        drawRoundRect(
            color = Color.Black.copy(alpha = 0.14f),
            topLeft = innerOffset + Offset(0f, cell * 0.08f),
            size = innerSize,
            cornerRadius = CornerRadius(cell * 0.72f),
        )
        drawRoundRect(
            color = palette.yardInner,
            topLeft = innerOffset,
            size = innerSize,
            cornerRadius = CornerRadius(cell * 0.72f),
        )
        // 4 circular token pads
        for (s in yardSpots) {
            val center = Offset((o.col + s.x) * cell, (o.row + s.y) * cell)
            drawCircle(c.ui.copy(alpha = 0.18f * alpha), cell * 0.56f, center)
            drawCircle(c.ui.copy(alpha = 0.85f * alpha), cell * 0.56f, center, style = Stroke(cell * 0.07f))
            drawCircle(c.uiLight.copy(alpha = 0.25f * alpha), cell * 0.30f, center)
        }
    }

    // 2. Shared 52-square main track
    val homeEntryArrows = mapOf(
        50 to (PlayerColor.RED to Offset(1f, 0f)),
        11 to (PlayerColor.GREEN to Offset(0f, 1f)),
        24 to (PlayerColor.YELLOW to Offset(-1f, 0f)),
        37 to (PlayerColor.BLUE to Offset(0f, -1f)),
    )
    for ((i, sq) in Board.track.withIndex()) {
        val tl = Offset(sq.col * cell, sq.row * cell)
        val startOf = PlayerColor.entries.firstOrNull { it.startIndex == i }
        val bg = when {
            startOf != null -> startOf.ui
            (sq.col + sq.row) % 2 == 0 -> palette.boardSurface
            else -> palette.boardAltCell
        }
        drawRect(bg, tl, Size(cell, cell))
        drawRect(palette.boardLine, tl, Size(cell, cell), style = Stroke(cell * 0.035f))

        val center = Offset(tl.x + cell / 2f, tl.y + cell / 2f)
        if (i in Board.starSquares) {
            drawStar(center, cell * 0.35f, palette.starColor.copy(alpha = 0.55f))
            drawStar(center, cell * 0.35f, palette.starColor, strokeOnly = true, strokeWidth = cell * 0.04f)
        }
        if (startOf != null) {
            drawStar(center, cell * 0.33f, Color.White.copy(alpha = 0.88f))
        }
        val arrow = homeEntryArrows[i]
        if (arrow != null) {
            drawDirectionalArrow(center, cell * 0.28f, arrow.second, arrow.first.ui)
        }
    }

    // 3. Home columns
    for (c in PlayerColor.entries) {
        for (sq in Board.homeColumn(c)) {
            val tl = Offset(sq.col * cell, sq.row * cell)
            drawRect(c.ui.copy(alpha = 0.88f), tl, Size(cell, cell))
            drawRect(
                Color.White.copy(alpha = 0.22f),
                Offset(tl.x + cell * 0.12f, tl.y + cell * 0.12f),
                Size(cell * 0.76f, cell * 0.76f),
            )
            drawRect(palette.boardLine, tl, Size(cell, cell), style = Stroke(cell * 0.035f))
        }
    }

    // 4. Center Home Triangles + Golden Crown Emblem
    val center = Offset(7.5f * cell, 7.5f * cell)
    fun tri(a: Offset, b: Offset, c: PlayerColor) {
        val path = Path().apply {
            moveTo(a.x, a.y)
            lineTo(b.x, b.y)
            lineTo(center.x, center.y)
            close()
        }
        drawPath(
            path = path,
            brush = Brush.linearGradient(listOf(c.uiLight, c.uiDark), start = a, end = center),
        )
        drawPath(path, Color.White.copy(alpha = 0.45f), style = Stroke(cell * 0.04f))
    }
    val p66 = Offset(6 * cell, 6 * cell)
    val p96 = Offset(9 * cell, 6 * cell)
    val p69 = Offset(6 * cell, 9 * cell)
    val p99 = Offset(9 * cell, 9 * cell)
    tri(p66, p69, PlayerColor.RED)
    tri(p66, p96, PlayerColor.GREEN)
    tri(p96, p99, PlayerColor.YELLOW)
    tri(p69, p99, PlayerColor.BLUE)

    // Center golden medallion
    drawCircle(Color(0xFF1E293B).copy(alpha = 0.35f), cell * 0.48f, center + Offset(0f, cell * 0.04f))
    drawCircle(LudoColors.Gold, cell * 0.44f, center)
    drawCircle(Color(0xFFFEF3C7), cell * 0.36f, center, style = Stroke(cell * 0.05f))
    drawStar(center, cell * 0.24f, Color.White)
}

private fun DrawScope.drawDirectionalArrow(center: Offset, r: Float, dir: Offset, color: Color) {
    val perp = Offset(-dir.y, dir.x)
    val tip = center + dir * r
    val tail = center - dir * (r * 0.75f)
    val wingBase = center + dir * (r * 0.05f)
    drawLine(color, tail, tip, strokeWidth = r * 0.36f, cap = StrokeCap.Round)
    val head = Path().apply {
        moveTo(tip.x, tip.y)
        lineTo(wingBase.x + perp.x * r * 0.65f, wingBase.y + perp.y * r * 0.65f)
        lineTo(wingBase.x - perp.x * r * 0.65f, wingBase.y - perp.y * r * 0.65f)
        close()
    }
    drawPath(head, color)
}

private fun DrawScope.drawStar(
    c: Offset,
    r: Float,
    color: Color,
    strokeOnly: Boolean = false,
    strokeWidth: Float = 2f,
) {
    val path = Path()
    for (i in 0 until 10) {
        val radius = if (i % 2 == 0) r else r * 0.44f
        val a = PI / 5 * i - PI / 2
        val x = c.x + (cos(a) * radius).toFloat()
        val y = c.y + (sin(a) * radius).toFloat()
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    if (strokeOnly) drawPath(path, color, style = Stroke(strokeWidth)) else drawPath(path, color)
}

private fun DrawScope.drawModernPawn(
    td: TokenDraw,
    cell: Float,
    highlight: Float?,
    extraScale: Float = 1f,
) {
    val c = Offset(td.pos.x * cell, td.pos.y * cell)
    val r = td.radius * cell * extraScale

    // Protected pair / blockade golden shield aura
    if (td.shielded) {
        drawCircle(LudoColors.Gold.copy(alpha = 0.32f), r * 1.35f, c)
        drawCircle(LudoColors.Gold, r * 1.28f, c, style = Stroke(cell * 0.055f))
    }

    // Pulsing target ring for legal moves (own or partner's token!)
    if (highlight != null) {
        val ringRadius = r * (1.35f + highlight * 0.32f)
        drawCircle(LudoColors.Gold.copy(alpha = highlight * 0.38f), ringRadius, c)
        drawCircle(Color.White.copy(alpha = 0.92f), r * 1.38f, c, style = Stroke(cell * 0.08f))
        drawCircle(td.color.uiDark.copy(alpha = highlight), ringRadius, c, style = Stroke(cell * 0.06f))
    }

    // Drop shadow
    drawCircle(Color.Black.copy(alpha = 0.32f), r * 0.98f, c + Offset(r * 0.10f, r * 0.22f))

    // Outer metallic white rim
    drawCircle(Color.White, r, c)

    // 3D glossy colored dome body
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(td.color.uiLight, td.color.ui, td.color.uiDark),
            center = c - Offset(r * 0.28f, r * 0.30f),
            radius = r * 1.35f,
        ),
        radius = r * 0.86f,
        center = c,
    )

    // Inner crown ring + top specular shine
    drawCircle(Color.White.copy(alpha = 0.85f), r * 0.44f, c, style = Stroke(r * 0.16f))
    drawCircle(Color.White.copy(alpha = 0.65f), r * 0.20f, c - Offset(r * 0.24f, r * 0.26f))
    drawCircle(td.color.uiDark.copy(alpha = 0.65f), r, c, style = Stroke(cell * 0.035f))
}

// =================================================================== 3D beveled dice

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
    size: Dp = 68.dp,
) {
    var shown by remember { mutableIntStateOf(if (value in 1..6) value else 6) }
    val rotation = remember { Animatable(0f) }
    val bounce = remember { Animatable(1f) }
    LaunchedEffect(rollId, value) {
        if (rollId > 0) {
            rotation.snapTo(0f)
            bounce.snapTo(1.18f)
            repeat(7) {
                shown = Random.nextInt(1, 7)
                rotation.animateTo(rotation.value + 52f, tween(45))
            }
            shown = if (value in 1..6) value else 6
            rotation.animateTo(360f, tween(95))
            bounce.animateTo(1f, tween(110))
            rotation.snapTo(0f)
        } else if (value in 1..6) {
            shown = value
        }
    }
    val pulse by rememberInfiniteTransition(label = "dice").animateFloat(
        1f, 1.09f, infiniteRepeatable(tween(480), RepeatMode.Reverse), label = "dicePulse",
    )
    Box(
        Modifier
            .size(size)
            .scale((if (enabled) pulse else 1f) * bounce.value)
            .rotate(rotation.value)
            .shadow(if (enabled) 10.dp else 4.dp, RoundedCornerShape(18.dp))
            .clip(RoundedCornerShape(18.dp))
            .border(if (enabled) 3.5.dp else 2.dp, if (enabled) color else color.copy(alpha = 0.55f), RoundedCornerShape(18.dp))
            .clickable(enabled = enabled, onClick = onClick),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            // Outer beveled body
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(Color(0xFFFFFFFF), Color(0xFFF1F5F9), Color(0xFFE2E8F0)),
                    start = Offset.Zero,
                    end = Offset(this.size.width, this.size.height),
                ),
            )
            // Inner recessed face
            val pad = this.size.width * 0.08f
            drawRoundRect(
                color = Color(0xFFFAFAFA),
                topLeft = Offset(pad, pad),
                size = Size(this.size.width - pad * 2, this.size.height - pad * 2),
                cornerRadius = CornerRadius(this.size.width * 0.18f),
            )
            val pips = pipLayout[shown] ?: pipLayout[6]!!
            val pipColor = when (shown) {
                6 -> Color(0xFFD32F2F)
                1 -> Color(0xFFE53935)
                else -> Color(0xFF1E293B)
            }
            val r = if (shown == 1) this.size.width * 0.125f else this.size.width * 0.088f
            for (p in pips) {
                val center = Offset(p.x * this.size.width, p.y * this.size.height)
                drawCircle(Color.Black.copy(alpha = 0.15f), r * 1.08f, center + Offset(0f, r * 0.14f))
                drawCircle(pipColor, r, center)
                drawCircle(Color.White.copy(alpha = 0.35f), r * 0.32f, center - Offset(r * 0.25f, r * 0.25f))
            }
        }
    }
}

// =================================================================== Victory Confetti

@Composable
fun ConfettiOverlay(modifier: Modifier = Modifier) {
    val progress by rememberInfiniteTransition(label = "confetti").animateFloat(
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
        particles.forEachIndexed { idx, (xFrac, ySeed, col) ->
            val yFrac = (ySeed + progress * (0.7f + (idx % 3) * 0.3f)) % 1f
            val sway = sin((progress * 2 * PI + idx).toDouble()).toFloat() * 18f
            val x = xFrac * size.width + sway
            val y = yFrac * size.height
            drawCircle(col.copy(alpha = 0.85f), radius = 5.5f + (idx % 3) * 2f, center = Offset(x, y))
        }
    }
}
