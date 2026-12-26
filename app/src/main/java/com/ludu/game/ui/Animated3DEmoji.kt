package com.ludu.game.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * Bespoke 60fps procedural 3D Animated Emojis with volumetric lighting, squash-and-stretch physics,
 * articulated mouths/eyes/brows, and particle effects (flying joy tears, waterfall sobbing tears,
 * swelling cheek teardrop, steam clouds, sunglasses glint sweep, and beating 3D hearts).
 *
 * Maps standard Unicode emoji codes so multiplayer [com.ludu.game.net.Msg.Chat] packets remain 100% compatible.
 */
enum class Emoji3DKind(val code: String) {
    LAUGH_TEARS("😂"),
    ROFL_LAUGH("🤣"),
    CRY_WATERFALL("😭"),
    SAD_TEAR("😢"),
    ANGRY_STEAM("😡"),
    SHOCKED("😱"),
    COOL_GLASSES("😎"),
    HEART_EYES("😍"),
    ;

    companion object {
        val pickerOrder: List<Emoji3DKind> = entries

        fun fromEmoji(emoji: String): Emoji3DKind? = entries.firstOrNull { it.code == emoji.trim() }
    }
}

@Composable
fun Animated3DEmoji(
    kind: Emoji3DKind,
    size: Dp = 56.dp,
    modifier: Modifier = Modifier,
) {
    val transition = rememberInfiniteTransition(label = "emoji3d_${kind.name}")
    // Seamless 0 .. 2π phase loop over 2400ms; all motions use integer harmonics so wrap-around has 0 seam.
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "emoji3dPhase",
    )

    val pathA = remember { Path() }
    val pathB = remember { Path() }
    val pathC = remember { Path() }

    Canvas(modifier = modifier.size(size)) {
        val cx = this.size.width * 0.5f
        val cy = this.size.height * 0.52f
        val r = this.size.minDimension * 0.37f
        val t = phase

        when (kind) {
            Emoji3DKind.LAUGH_TEARS -> drawLaughTears3D(cx, cy, r, t, pathA, pathB)
            Emoji3DKind.ROFL_LAUGH -> drawRoflLaugh3D(cx, cy, r, t, pathA, pathB)
            Emoji3DKind.CRY_WATERFALL -> drawCryWaterfall3D(cx, cy, r, t, pathA, pathB, pathC)
            Emoji3DKind.SAD_TEAR -> drawSadTear3D(cx, cy, r, t, pathA, pathB)
            Emoji3DKind.ANGRY_STEAM -> drawAngrySteam3D(cx, cy, r, t, pathA, pathB)
            Emoji3DKind.SHOCKED -> drawShocked3D(cx, cy, r, t, pathA, pathB)
            Emoji3DKind.COOL_GLASSES -> drawCoolGlasses3D(cx, cy, r, t, pathA, pathB, pathC)
            Emoji3DKind.HEART_EYES -> drawHeartEyes3D(cx, cy, r, t, pathA, pathB)
        }
    }
}

// =================================================================== Shared 3D Volumetric Helpers

private fun DrawScope.drawGroundShadow(cx: Float, bottomY: Float, r: Float, liftFactor: Float = 0f) {
    val scale = (1f - liftFactor * 0.18f).coerceIn(0.65f, 1.15f)
    val sw = r * 1.45f * scale
    val sh = r * 0.30f * scale
    drawOval(
        brush = Brush.radialGradient(
            colors = listOf(Color.Black.copy(alpha = 0.38f * scale), Color.Transparent),
            center = Offset(cx, bottomY),
            radius = max(sw * 0.6f, 1f),
        ),
        topLeft = Offset(cx - sw * 0.5f, bottomY - sh * 0.5f),
        size = Size(sw, sh),
    )
}

private fun DrawScope.draw3DHeadSphere(
    cx: Float,
    cy: Float,
    r: Float,
    colors: List<Color> = listOf(
        Color(0xFFFFFBEB),
        Color(0xFFFDE047),
        Color(0xFFF59E0B),
        Color(0xFFB45309),
    ),
    rimBorder: Color = Color(0xFF92400E),
    blushAlpha: Float = 0f,
    foreheadTint: Color? = null,
) {
    drawCircle(
        brush = Brush.radialGradient(
            colors = colors,
            center = Offset(cx - r * 0.30f, cy - r * 0.34f),
            radius = r * 1.42f,
        ),
        radius = r,
        center = Offset(cx, cy),
    )
    if (foreheadTint != null) {
        drawCircle(
            brush = Brush.verticalGradient(
                colors = listOf(foreheadTint, Color.Transparent),
                startY = cy - r,
                endY = cy + r * 0.18f,
            ),
            radius = r,
            center = Offset(cx, cy),
        )
    }
    // Rosy 3D airbrushed cheeks
    if (blushAlpha > 0.01f) {
        val cheekR = r * 0.28f
        for (dir in intArrayOf(-1, 1)) {
            val cheekCenter = Offset(cx + dir * r * 0.52f, cy + r * 0.14f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFFFB7185).copy(alpha = blushAlpha), Color.Transparent),
                    center = cheekCenter,
                    radius = cheekR,
                ),
                radius = cheekR,
                center = cheekCenter,
            )
        }
    }
    // Subsurface warm bottom bounce light
    drawArc(
        color = Color(0xFFFEF08A).copy(alpha = 0.26f),
        startAngle = 25f,
        sweepAngle = 130f,
        useCenter = false,
        topLeft = Offset(cx - r * 0.88f, cy - r * 0.88f),
        size = Size(r * 1.76f, r * 1.76f),
        style = Stroke(width = r * 0.08f, cap = StrokeCap.Round),
    )
    // Top-left glossy specular highlight
    withTransform({
        rotate(degrees = -28f, pivot = Offset(cx - r * 0.34f, cy - r * 0.44f))
    }) {
        drawOval(
            brush = Brush.verticalGradient(
                colors = listOf(Color.White.copy(alpha = 0.62f), Color.White.copy(alpha = 0.05f)),
                startY = cy - r * 0.66f,
                endY = cy - r * 0.22f,
            ),
            topLeft = Offset(cx - r * 0.62f, cy - r * 0.64f),
            size = Size(r * 0.56f, r * 0.34f),
        )
    }
    drawCircle(
        color = rimBorder.copy(alpha = 0.55f),
        radius = r,
        center = Offset(cx, cy),
        style = Stroke(width = r * 0.045f),
    )
}

private fun DrawScope.draw3DTeardrop(
    path: Path,
    center: Offset,
    dropR: Float,
    angleDeg: Float = 0f,
    alpha: Float = 1f,
) {
    if (alpha <= 0.02f || dropR <= 0.5f) return
    withTransform({
        rotate(degrees = angleDeg, pivot = center)
    }) {
        val tipY = center.y - dropR * 1.45f
        path.reset()
        path.moveTo(center.x, tipY)
        path.cubicTo(
            center.x + dropR * 0.95f,
            center.y - dropR * 0.35f,
            center.x + dropR * 1.05f,
            center.y + dropR * 0.95f,
            center.x,
            center.y + dropR * 0.95f,
        )
        path.cubicTo(
            center.x - dropR * 1.05f,
            center.y + dropR * 0.95f,
            center.x - dropR * 0.95f,
            center.y - dropR * 0.35f,
            center.x,
            tipY,
        )
        path.close()
        drawPath(
            path = path,
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFFE0F2FE).copy(alpha = alpha),
                    Color(0xFF38BDF8).copy(alpha = alpha),
                    Color(0xFF0284C7).copy(alpha = alpha),
                ),
                center = Offset(center.x - dropR * 0.25f, center.y - dropR * 0.1f),
                radius = dropR * 1.5f,
            ),
        )
        drawPath(
            path = path,
            color = Color(0xFF0369A1).copy(alpha = alpha * 0.7f),
            style = Stroke(width = dropR * 0.14f),
        )
        drawCircle(
            color = Color.White.copy(alpha = alpha * 0.88f),
            radius = dropR * 0.26f,
            center = Offset(center.x - dropR * 0.26f, center.y + dropR * 0.12f),
        )
    }
}

private fun DrawScope.drawOpenLaughMouth(
    mouthPath: Path,
    cx: Float,
    mouthTopY: Float,
    halfW: Float,
    openH: Float,
) {
    mouthPath.reset()
    mouthPath.moveTo(cx - halfW, mouthTopY)
    mouthPath.quadraticTo(cx, mouthTopY + openH * 0.12f, cx + halfW, mouthTopY)
    mouthPath.cubicTo(
        cx + halfW * 0.96f,
        mouthTopY + openH * 0.88f,
        cx + halfW * 0.42f,
        mouthTopY + openH,
        cx,
        mouthTopY + openH,
    )
    mouthPath.cubicTo(
        cx - halfW * 0.42f,
        mouthTopY + openH,
        cx - halfW * 0.96f,
        mouthTopY + openH * 0.88f,
        cx - halfW,
        mouthTopY,
    )
    mouthPath.close()

    // Deep 3D throat cavity
    drawPath(
        path = mouthPath,
        brush = Brush.verticalGradient(
            colors = listOf(Color(0xFF450A0A), Color(0xFF7F1D1D)),
            startY = mouthTopY,
            endY = mouthTopY + openH,
        ),
    )

    // Clipped teeth & bouncing 3D pink tongue inside mouth
    clipPath(mouthPath) {
        // Upper white 3D teeth bar
        drawRoundRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color.White, Color(0xFFE2E8F0)),
                startY = mouthTopY - openH * 0.05f,
                endY = mouthTopY + openH * 0.30f,
            ),
            topLeft = Offset(cx - halfW * 0.95f, mouthTopY - openH * 0.06f),
            size = Size(halfW * 1.90f, openH * 0.34f),
            cornerRadius = CornerRadius(openH * 0.10f),
        )
        // Bouncing 3D pink tongue
        drawOval(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFFFDA4AF), Color(0xFFF43F5E), Color(0xFFBE123C)),
                center = Offset(cx - halfW * 0.12f, mouthTopY + openH * 0.72f),
                radius = halfW * 0.85f,
            ),
            topLeft = Offset(cx - halfW * 0.62f, mouthTopY + openH * 0.50f),
            size = Size(halfW * 1.24f, openH * 0.70f),
        )
    }

    drawPath(
        path = mouthPath,
        color = Color(0xFF451A03),
        style = Stroke(width = halfW * 0.09f, join = StrokeJoin.Round),
    )
}

private fun buildHeartPath(path: Path, cx: Float, cy: Float, size: Float) {
    path.reset()
    val topY = cy - size * 0.32f
    val bottomY = cy + size * 0.78f
    path.moveTo(cx, bottomY)
    path.cubicTo(
        cx - size * 1.05f,
        cy + size * 0.18f,
        cx - size * 0.95f,
        cy - size * 0.85f,
        cx,
        topY,
    )
    path.cubicTo(
        cx + size * 0.95f,
        cy - size * 0.85f,
        cx + size * 1.05f,
        cy + size * 0.18f,
        cx,
        bottomY,
    )
    path.close()
}

// =================================================================== 1. 😂 LAUGH_TEARS (অট্টহাসি)

private fun DrawScope.drawLaughTears3D(
    cx: Float,
    cy: Float,
    r: Float,
    t: Float,
    mouthPath: Path,
    dropPath: Path,
) {
    val laugh = abs(sin(3f * t))
    val lift = r * 0.09f * laugh
    val sx = 1f + 0.055f * cos(6f * t)
    val sy = 1f - 0.055f * cos(6f * t)
    val tilt = 4.5f * sin(2f * t)

    drawGroundShadow(cx, cy + r * 1.12f, r, laugh)

    withTransform({
        translate(left = 0f, top = -lift)
        rotate(degrees = tilt, pivot = Offset(cx, cy))
        scale(scaleX = sx, scaleY = sy, pivot = Offset(cx, cy))
    }) {
        draw3DHeadSphere(cx, cy, r, blushAlpha = 0.42f)

        // Joyful raised eyebrows
        for (dir in intArrayOf(-1, 1)) {
            val bx = cx + dir * r * 0.36f
            val by = cy - r * 0.40f - r * 0.03f * laugh
            mouthPath.reset()
            mouthPath.moveTo(bx - r * 0.18f, by + dir * r * 0.03f)
            mouthPath.quadraticTo(bx, by - r * 0.13f, bx + r * 0.18f, by - dir * r * 0.02f)
            drawPath(mouthPath, Color(0xFF78350F), style = Stroke(width = r * 0.075f, cap = StrokeCap.Round))
        }

        // Happy squeezed ^ ^ laughing eyes
        for (dir in intArrayOf(-1, 1)) {
            val ex = cx + dir * r * 0.35f
            val ey = cy - r * 0.14f
            mouthPath.reset()
            mouthPath.moveTo(ex - r * 0.19f, ey + r * 0.05f)
            mouthPath.quadraticTo(ex, ey - r * (0.16f + 0.05f * laugh), ex + r * 0.19f, ey + r * 0.05f)
            drawPath(mouthPath, Color(0xFF451A03), style = Stroke(width = r * 0.095f, cap = StrokeCap.Round))
        }

        // Belly-laughing chattering 3D mouth
        val openH = r * (0.50f + 0.22f * laugh)
        drawOpenLaughMouth(mouthPath, cx, cy + r * 0.10f, halfW = r * 0.54f, openH = openH)
    }

    // Flying 3D glossy teardrops arcing outward from both eye corners!
    val norm = (t / (2.0 * PI)).toFloat()
    for (dir in intArrayOf(-1, 1)) {
        val phaseOffset = if (dir < 0) 0f else 0.5f
        val p = (norm * 2f + phaseOffset) % 1f
        val startX = cx + dir * r * 0.54f
        val startY = cy - r * 0.08f - lift
        val tx = startX + dir * r * (0.16f + 0.58f * p)
        val ty = startY - r * 0.16f * sin(p * PI.toFloat()) + r * 0.42f * p * p
        val alpha = if (p < 0.75f) 1f else ((1f - p) / 0.25f).coerceIn(0f, 1f)
        val dropSize = r * (0.14f + 0.08f * sin(p * PI.toFloat()))
        draw3DTeardrop(
            path = dropPath,
            center = Offset(tx, ty),
            dropR = dropSize,
            angleDeg = dir * (-52f + 35f * p),
            alpha = alpha,
        )
    }
}

// =================================================================== 2. 🤣 ROFL_LAUGH (গড়াগড়ি হাসি)

private fun DrawScope.drawRoflLaugh3D(
    cx: Float,
    cy: Float,
    r: Float,
    t: Float,
    mouthPath: Path,
    dropPath: Path,
) {
    val chuckle = abs(sin(4f * t))
    val rollDeg = -22f + 16f * sin(2f * t)
    val sx = 1f + 0.065f * sin(6f * t)
    val sy = 1f - 0.065f * sin(6f * t)

    drawGroundShadow(cx, cy + r * 1.12f, r, chuckle * 0.7f)

    withTransform({
        rotate(degrees = rollDeg, pivot = Offset(cx, cy))
        scale(scaleX = sx, scaleY = sy, pivot = Offset(cx, cy))
    }) {
        draw3DHeadSphere(cx, cy, r, blushAlpha = 0.48f)

        // Tightly squinted > < laughing eyes
        val eyeY = cy - r * 0.16f
        // Left '>'
        mouthPath.reset()
        mouthPath.moveTo(cx - r * 0.52f, eyeY - r * 0.13f)
        mouthPath.lineTo(cx - r * 0.22f, eyeY)
        mouthPath.lineTo(cx - r * 0.52f, eyeY + r * 0.13f)
        drawPath(mouthPath, Color(0xFF451A03), style = Stroke(width = r * 0.095f, cap = StrokeCap.Round, join = StrokeJoin.Round))

        // Right '<'
        mouthPath.reset()
        mouthPath.moveTo(cx + r * 0.52f, eyeY - r * 0.13f)
        mouthPath.lineTo(cx + r * 0.22f, eyeY)
        mouthPath.lineTo(cx + r * 0.52f, eyeY + r * 0.13f)
        drawPath(mouthPath, Color(0xFF451A03), style = Stroke(width = r * 0.095f, cap = StrokeCap.Round, join = StrokeJoin.Round))

        // Huge grinning 3D mouth
        val openH = r * (0.56f + 0.20f * chuckle)
        drawOpenLaughMouth(mouthPath, cx, cy + r * 0.08f, halfW = r * 0.60f, openH = openH)

        // Pinned wobbling 3D joy tears at outer eye corners
        val wobble = 8f * sin(6f * t)
        draw3DTeardrop(dropPath, Offset(cx - r * 0.72f, eyeY + r * 0.14f), r * 0.21f, angleDeg = 68f + wobble)
        draw3DTeardrop(dropPath, Offset(cx + r * 0.72f, eyeY + r * 0.14f), r * 0.21f, angleDeg = -68f - wobble)
    }
}

// =================================================================== 3. 😭 CRY_WATERFALL (অঝোরে কান্না)

private fun DrawScope.drawCryWaterfall3D(
    cx: Float,
    cy: Float,
    r: Float,
    t: Float,
    pathA: Path,
    pathB: Path,
    dropPath: Path,
) {
    val sob = 0.5f + 0.5f * sin(2f * t)
    val shiverX = r * 0.03f * sin(10f * t)
    val bobY = r * 0.04f * sin(2f * t)

    drawGroundShadow(cx, cy + r * 1.12f, r, 0f)

    withTransform({
        translate(left = shiverX, top = bobY)
    }) {
        draw3DHeadSphere(cx, cy, r, blushAlpha = 0.28f)

        val eyeY = cy - r * 0.14f
        val norm = (t / (2.0 * PI)).toFloat()
        val streamScroll = (norm * 4f) % 1f

        // Continuous glossy 3D dual tear waterfalls pouring down both cheeks!
        for (dir in intArrayOf(-1, 1)) {
            val streamX = cx + dir * r * 0.36f
            val streamW = r * 0.24f
            val streamTop = eyeY + r * 0.02f
            val streamBottom = cy + r * 0.92f
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        Color(0xFF0284C7),
                        Color(0xFF7DD3FC),
                        Color(0xFFE0F2FE),
                        Color(0xFF0284C7),
                    ),
                    startX = streamX - streamW * 0.5f,
                    endX = streamX + streamW * 0.5f,
                ),
                topLeft = Offset(streamX - streamW * 0.5f, streamTop),
                size = Size(streamW, streamBottom - streamTop),
                cornerRadius = CornerRadius(streamW * 0.45f),
            )
            // Flowing white water-glint streaks scrolling downward inside the waterfall
            for (k in 0..2) {
                val p = (streamScroll + k / 3f) % 1f
                val gy = streamTop + (streamBottom - streamTop - r * 0.18f) * p
                drawLine(
                    color = Color.White.copy(alpha = 0.72f * (1f - abs(p - 0.5f))),
                    start = Offset(streamX - streamW * 0.12f, gy),
                    end = Offset(streamX - streamW * 0.12f, gy + r * 0.15f),
                    strokeWidth = r * 0.045f,
                    cap = StrokeCap.Round,
                )
            }
        }

        // Sad upturned eyebrows & closed sobbing eye arcs
        for (dir in intArrayOf(-1, 1)) {
            val ex = cx + dir * r * 0.36f
            // Sad brow slanting up toward center
            pathA.reset()
            pathA.moveTo(ex - dir * r * 0.18f, eyeY - r * 0.27f)
            pathA.quadraticTo(ex, eyeY - r * 0.22f, ex + dir * r * 0.20f, eyeY - r * 0.10f)
            drawPath(pathA, Color(0xFF78350F), style = Stroke(width = r * 0.07f, cap = StrokeCap.Round))

            // Closed sobbing eye arch
            pathB.reset()
            pathB.moveTo(ex - r * 0.18f, eyeY + r * 0.03f)
            pathB.quadraticTo(ex, eyeY - r * 0.09f, ex + r * 0.18f, eyeY + r * 0.03f)
            drawPath(pathB, Color(0xFF451A03), style = Stroke(width = r * 0.088f, cap = StrokeCap.Round))
        }

        // Trembling wailing mouth (kidney / sad open O)
        val mw = r * 0.32f
        val mh = r * (0.34f + 0.12f * sob)
        val my = cy + r * 0.22f
        pathA.reset()
        pathA.addRoundRect(
            androidx.compose.ui.geometry.RoundRect(
                rect = Rect(cx - mw, my, cx + mw, my + mh),
                topLeft = CornerRadius(mw, mw),
                topRight = CornerRadius(mw, mw),
                bottomLeft = CornerRadius(mw * 0.45f, mw * 0.45f),
                bottomRight = CornerRadius(mw * 0.45f, mw * 0.45f),
            ),
        )
        drawPath(pathA, Color(0xFF450A0A))
        clipPath(pathA) {
            drawRect(
                color = Color.White,
                topLeft = Offset(cx - mw, my),
                size = Size(mw * 2f, mh * 0.26f),
            )
            drawOval(
                color = Color(0xFFF43F5E),
                topLeft = Offset(cx - mw * 0.65f, my + mh * 0.55f),
                size = Size(mw * 1.3f, mh * 0.6f),
            )
        }
        drawPath(pathA, Color(0xFF451A03), style = Stroke(width = r * 0.055f))
    }

    // Splashing tear droplets bouncing off the bottom of both waterfalls!
    val norm = (t / (2.0 * PI)).toFloat()
    for (dir in intArrayOf(-1, 1)) {
        val p = (norm * 3f + if (dir < 0) 0f else 0.5f) % 1f
        val sx = cx + dir * r * (0.38f + 0.34f * p)
        val sy = cy + r * 0.88f - r * 0.22f * sin(p * PI.toFloat())
        draw3DTeardrop(
            path = dropPath,
            center = Offset(sx, sy),
            dropR = r * 0.13f * (1f - p * 0.4f),
            angleDeg = dir * -45f,
            alpha = (1f - p).coerceIn(0f, 1f),
        )
    }
}

// =================================================================== 4. 😢 SAD_TEAR (অভিমানী কান্না)

private fun DrawScope.drawSadTear3D(
    cx: Float,
    cy: Float,
    r: Float,
    t: Float,
    pathA: Path,
    dropPath: Path,
) {
    val swayDeg = 4.5f * sin(t)
    val sigh = 0.5f + 0.5f * cos(2f * t)
    val sy = 0.96f + 0.04f * sigh
    val sx = 1.03f - 0.03f * sigh

    drawGroundShadow(cx, cy + r * 1.12f, r, 0f)

    withTransform({
        rotate(degrees = swayDeg, pivot = Offset(cx, cy + r * 0.3f))
        scale(scaleX = sx, scaleY = sy, pivot = Offset(cx, cy + r * 0.5f))
    }) {
        draw3DHeadSphere(cx, cy, r, blushAlpha = 0.26f)

        // Big glossy watery 3D puppy eyes with quivering catchlights
        val shimmerX = r * 0.015f * sin(8f * t)
        val eyeY = cy - r * 0.10f
        for (dir in intArrayOf(-1, 1)) {
            val ex = cx + dir * r * 0.34f
            // Upturned pleading brow
            pathA.reset()
            pathA.moveTo(ex - dir * r * 0.16f, eyeY - r * 0.30f)
            pathA.quadraticTo(ex, eyeY - r * 0.26f, ex + dir * r * 0.20f, eyeY - r * 0.14f)
            drawPath(pathA, Color(0xFF78350F), style = Stroke(width = r * 0.068f, cap = StrokeCap.Round))

            // Glossy dark 3D eyeball
            val er = r * 0.17f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFF451A03), Color(0xFF1C1917)),
                    center = Offset(ex, eyeY + er * 0.2f),
                    radius = er * 1.2f,
                ),
                radius = er,
                center = Offset(ex, eyeY),
            )
            // Watery cyan lower tear rim inside eye
            drawArc(
                color = Color(0xFF38BDF8).copy(alpha = 0.85f),
                startAngle = 20f,
                sweepAngle = 140f,
                useCenter = false,
                topLeft = Offset(ex - er * 0.85f, eyeY - er * 0.85f),
                size = Size(er * 1.7f, er * 1.7f),
                style = Stroke(width = er * 0.22f, cap = StrokeCap.Round),
            )
            // Shimmering white specular catchlights
            drawCircle(Color.White, er * 0.36f, Offset(ex - er * 0.30f + shimmerX, eyeY - er * 0.30f))
            drawCircle(Color.White.copy(alpha = 0.85f), er * 0.17f, Offset(ex + er * 0.32f - shimmerX, eyeY + er * 0.24f))
        }

        // Quivering downturned sad frown
        val frownTremor = r * 0.02f * sin(10f * t)
        val my = cy + r * 0.36f
        pathA.reset()
        pathA.moveTo(cx - r * 0.28f, my + r * 0.08f)
        pathA.quadraticTo(cx, my - r * 0.12f + frownTremor, cx + r * 0.28f, my + r * 0.08f)
        drawPath(pathA, Color(0xFF451A03), style = Stroke(width = r * 0.082f, cap = StrokeCap.Round))

        // Large glossy 3D teardrop swelling at eye corner and sliding down the cheek!
        val p = ((t / (2.0 * PI)).toFloat()) % 1f
        val swell = if (p < 0.32f) (p / 0.32f) else 1f
        val slide = if (p < 0.32f) 0f else ((p - 0.32f) / 0.68f)
        val dropAlpha = if (p > 0.86f) ((1f - p) / 0.14f).coerceIn(0f, 1f) else 1f
        val tearX = cx + r * 0.46f
        val tearY = (eyeY + r * 0.20f) + slide * slide * r * 0.68f
        draw3DTeardrop(
            path = dropPath,
            center = Offset(tearX, tearY),
            dropR = r * (0.08f + 0.13f * swell),
            angleDeg = -6f,
            alpha = dropAlpha,
        )
    }
}

// =================================================================== 5. 😡 ANGRY_STEAM (রেগে আগুন)

private fun DrawScope.drawAngrySteam3D(
    cx: Float,
    cy: Float,
    r: Float,
    t: Float,
    pathA: Path,
    pathB: Path,
) {
    val rageShake = r * 0.04f * sin(12f * t)
    val swell = 1f + 0.04f * sin(3f * t)

    drawGroundShadow(cx, cy + r * 1.12f, r, 0f)

    withTransform({
        translate(left = rageShake, top = 0f)
        scale(scaleX = swell, scaleY = swell, pivot = Offset(cx, cy))
    }) {
        draw3DHeadSphere(
            cx = cx,
            cy = cy,
            r = r,
            colors = listOf(
                Color(0xFFFEE2E2),
                Color(0xFFFB7185),
                Color(0xFFDC2626),
                Color(0xFF7F1D1D),
            ),
            rimBorder = Color(0xFF450A0A),
        )

        val eyeY = cy - r * 0.06f
        // Fierce gleaming eyes
        for (dir in intArrayOf(-1, 1)) {
            val ex = cx + dir * r * 0.33f
            drawCircle(Color(0xFF1C1917), r * 0.13f, Offset(ex, eyeY))
            drawCircle(Color.White, r * 0.045f, Offset(ex - r * 0.04f, eyeY - r * 0.04f))
        }

        // Heavy V-furrowed angry 3D eyebrows pressing down
        pathA.reset()
        pathA.moveTo(cx - r * 0.56f, eyeY - r * 0.24f)
        pathA.lineTo(cx - r * 0.10f, eyeY - r * 0.04f)
        pathA.moveTo(cx + r * 0.56f, eyeY - r * 0.24f)
        pathA.lineTo(cx + r * 0.10f, eyeY - r * 0.04f)
        drawPath(pathA, Color(0xFF270909), style = Stroke(width = r * 0.115f, cap = StrokeCap.Round))

        // Gritted chomping white teeth mouth
        val mw = r * 0.42f
        val mh = r * (0.20f + 0.04f * abs(sin(6f * t)))
        val my = cy + r * 0.26f
        pathB.reset()
        pathB.addRoundRect(
            androidx.compose.ui.geometry.RoundRect(
                rect = Rect(cx - mw, my, cx + mw, my + mh),
                cornerRadius = CornerRadius(mh * 0.45f),
            ),
        )
        drawPath(pathB, Color.White)
        drawLine(Color(0xFF450A0A), Offset(cx - mw, my + mh * 0.5f), Offset(cx + mw, my + mh * 0.5f), strokeWidth = r * 0.035f)
        for (i in -1..1) {
            val tx = cx + i * mw * 0.45f
            drawLine(Color(0xFF450A0A), Offset(tx, my), Offset(tx, my + mh), strokeWidth = r * 0.035f)
        }
        drawPath(pathB, Color(0xFF270909), style = Stroke(width = r * 0.065f))
    }

    // Animated 3D white steam puffs blasting outward from both sides!
    val norm = (t / (2.0 * PI)).toFloat()
    for (dir in intArrayOf(-1, 1)) {
        val p = (norm * 2f + if (dir < 0) 0f else 0.5f) % 1f
        val alpha = (1f - p).coerceIn(0f, 1f)
        val baseX = cx + dir * (r * 0.72f + r * 0.46f * p)
        val baseY = cy + r * 0.10f - r * 0.35f * p
        val puffR = r * (0.14f + 0.15f * p)
        drawCircle(Color.White.copy(alpha = alpha * 0.85f), puffR, Offset(baseX, baseY))
        drawCircle(Color(0xFFE2E8F0).copy(alpha = alpha * 0.75f), puffR * 0.75f, Offset(baseX + dir * puffR * 0.6f, baseY - puffR * 0.4f))
    }
}

// =================================================================== 6. 😱 SHOCKED (হায় হায় / অবাক!)

private fun DrawScope.drawShocked3D(
    cx: Float,
    cy: Float,
    r: Float,
    t: Float,
    pathA: Path,
    pathB: Path,
) {
    val gasp = 0.5f + 0.5f * sin(2f * t)
    val shiver = r * 0.022f * sin(12f * t)
    val sx = 1f - 0.055f * gasp
    val sy = 1f + 0.085f * gasp

    drawGroundShadow(cx, cy + r * 1.14f, r, 0f)

    withTransform({
        translate(left = shiver, top = 0f)
        scale(scaleX = sx, scaleY = sy, pivot = Offset(cx, cy))
    }) {
        draw3DHeadSphere(
            cx = cx,
            cy = cy,
            r = r,
            foreheadTint = Color(0xFF38BDF8).copy(alpha = 0.62f),
        )

        // Bulging white 3D eyes with tiny shocked pupils
        val eyeY = cy - r * 0.16f
        for (dir in intArrayOf(-1, 1)) {
            val ex = cx + dir * r * 0.32f
            drawOval(
                color = Color.White,
                topLeft = Offset(ex - r * 0.19f, eyeY - r * 0.24f),
                size = Size(r * 0.38f, r * 0.48f),
            )
            drawOval(
                color = Color(0xFF451A03),
                topLeft = Offset(ex - r * 0.19f, eyeY - r * 0.24f),
                size = Size(r * 0.38f, r * 0.48f),
                style = Stroke(width = r * 0.045f),
            )
            val pupilR = r * (0.075f - 0.02f * gasp)
            drawCircle(Color(0xFF0F172A), pupilR, Offset(ex, eyeY))
            drawCircle(Color.White, pupilR * 0.38f, Offset(ex - pupilR * 0.3f, eyeY - pupilR * 0.3f))
        }

        // Tall dark screaming oval mouth
        val mw = r * 0.22f
        val mh = r * (0.34f + 0.14f * gasp)
        drawOval(
            brush = Brush.verticalGradient(listOf(Color(0xFF270909), Color(0xFF7F1D1D))),
            topLeft = Offset(cx - mw, cy + r * 0.16f),
            size = Size(mw * 2f, mh),
        )
        drawOval(
            color = Color(0xFF451A03),
            topLeft = Offset(cx - mw, cy + r * 0.16f),
            size = Size(mw * 2f, mh),
            style = Stroke(width = r * 0.05f),
        )

        // Two 3D golden hands pressed to lower cheeks!
        for (dir in intArrayOf(-1, 1)) {
            val hx = cx + dir * r * 0.66f
            val hy = cy + r * 0.42f
            withTransform({
                rotate(degrees = dir * -18f, pivot = Offset(hx, hy))
            }) {
                pathA.reset()
                pathB.reset()
                drawRoundRect(
                    brush = Brush.verticalGradient(listOf(Color(0xFFFDE047), Color(0xFFD97706))),
                    topLeft = Offset(hx - r * 0.17f, hy - r * 0.28f),
                    size = Size(r * 0.34f, r * 0.56f),
                    cornerRadius = CornerRadius(r * 0.17f),
                )
                drawRoundRect(
                    color = Color(0xFF92400E),
                    topLeft = Offset(hx - r * 0.17f, hy - r * 0.28f),
                    size = Size(r * 0.34f, r * 0.56f),
                    cornerRadius = CornerRadius(r * 0.17f),
                    style = Stroke(width = r * 0.045f),
                )
            }
        }
    }
}

// =================================================================== 7. 😎 COOL_GLASSES (রাজকীয় কুল)

private fun DrawScope.drawCoolGlasses3D(
    cx: Float,
    cy: Float,
    r: Float,
    t: Float,
    pathA: Path,
    lensLeft: Path,
    lensRight: Path,
) {
    val nodY = -r * 0.05f * abs(sin(2f * t))
    val swaggerTilt = 6f * sin(t)

    drawGroundShadow(cx, cy + r * 1.12f, r, abs(sin(2f * t)) * 0.5f)

    withTransform({
        translate(left = 0f, top = nodY)
        rotate(degrees = swaggerTilt, pivot = Offset(cx, cy))
    }) {
        draw3DHeadSphere(cx, cy, r)

        // Playful raised eyebrow peeking above sunglasses
        val browLift = r * 0.045f * (0.5f + 0.5f * sin(2f * t))
        pathA.reset()
        pathA.moveTo(cx + r * 0.16f, cy - r * 0.38f - browLift)
        pathA.quadraticTo(cx + r * 0.38f, cy - r * 0.50f - browLift, cx + r * 0.58f, cy - r * 0.36f - browLift)
        drawPath(pathA, Color(0xFF78350F), style = Stroke(width = r * 0.072f, cap = StrokeCap.Round))

        // 3D Wayfarer Sunglasses with animated diagonal light sheen sweep!
        val gy = cy - r * 0.14f
        val lw = r * 0.72f
        val lh = r * 0.44f

        // Top frame bar
        drawLine(
            color = Color(0xFF0F172A),
            start = Offset(cx - r * 0.94f, gy - lh * 0.32f),
            end = Offset(cx + r * 0.94f, gy - lh * 0.32f),
            strokeWidth = r * 0.095f,
            cap = StrokeCap.Round,
        )

        lensLeft.reset()
        lensLeft.addRoundRect(
            androidx.compose.ui.geometry.RoundRect(
                rect = Rect(cx - r * 0.84f, gy - lh * 0.36f, cx - r * 0.08f, gy + lh * 0.64f),
                topLeft = CornerRadius(r * 0.10f),
                topRight = CornerRadius(r * 0.10f),
                bottomLeft = CornerRadius(r * 0.24f),
                bottomRight = CornerRadius(r * 0.22f),
            ),
        )
        lensRight.reset()
        lensRight.addRoundRect(
            androidx.compose.ui.geometry.RoundRect(
                rect = Rect(cx + r * 0.08f, gy - lh * 0.36f, cx + r * 0.84f, gy + lh * 0.64f),
                topLeft = CornerRadius(r * 0.10f),
                topRight = CornerRadius(r * 0.10f),
                bottomLeft = CornerRadius(r * 0.22f),
                bottomRight = CornerRadius(r * 0.24f),
            ),
        )

        val sweepNorm = ((t / (2.0 * PI)).toFloat() * 2f) % 1f
        val sheenX = cx - r * 1.3f + sweepNorm * r * 2.6f

        for (lp in arrayOf(lensLeft, lensRight)) {
            drawPath(
                path = lp,
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFF1E293B), Color(0xFF020617)),
                    startY = gy - lh * 0.36f,
                    endY = gy + lh * 0.64f,
                ),
            )
            clipPath(lp) {
                drawLine(
                    color = Color.White.copy(alpha = 0.65f),
                    start = Offset(sheenX - r * 0.22f, gy + lh * 0.75f),
                    end = Offset(sheenX + r * 0.22f, gy - lh * 0.45f),
                    strokeWidth = r * 0.14f,
                )
            }
            drawPath(lp, Color(0xFF0F172A), style = Stroke(width = r * 0.068f))
        }
        // Golden bridge highlight
        drawLine(
            color = Color(0xFFFBBF24),
            start = Offset(cx - r * 0.09f, gy - lh * 0.18f),
            end = Offset(cx + r * 0.09f, gy - lh * 0.18f),
            strokeWidth = r * 0.055f,
            cap = StrokeCap.Round,
        )

        // Confident asymmetrical smirk
        pathA.reset()
        pathA.moveTo(cx - r * 0.30f, cy + r * 0.36f)
        pathA.quadraticTo(cx + r * 0.08f, cy + r * 0.48f, cx + r * 0.40f, cy + r * 0.24f)
        drawPath(pathA, Color(0xFF451A03), style = Stroke(width = r * 0.085f, cap = StrokeCap.Round))
    }
}

// =================================================================== 8. 😍 HEART_EYES (ভালোবাসা)

private fun DrawScope.drawHeartEyes3D(
    cx: Float,
    cy: Float,
    r: Float,
    t: Float,
    heartPath: Path,
    mouthPath: Path,
) {
    val sway = 6.5f * sin(t)
    val floatY = -r * 0.05f * sin(2f * t)
    // Authentic lub-dub double heartbeat pulse!
    val beat1 = max(0f, sin(2f * t))
    val beat2 = max(0f, sin(4f * t - 0.8f)) * 0.55f
    val heartScale = 1f + 0.20f * max(beat1 * beat1, beat2)

    drawGroundShadow(cx, cy + r * 1.12f, r, 0.3f)

    withTransform({
        translate(left = 0f, top = floatY)
        rotate(degrees = sway, pivot = Offset(cx, cy))
    }) {
        draw3DHeadSphere(cx, cy, r, blushAlpha = 0.50f)

        // Joyful open 3D smile
        drawOpenLaughMouth(mouthPath, cx, cy + r * 0.20f, halfW = r * 0.44f, openH = r * 0.44f)

        // Popping 3D Ruby Heart-Eyes!
        val eyeY = cy - r * 0.14f
        for (dir in intArrayOf(-1, 1)) {
            val hx = cx + dir * r * 0.36f
            withTransform({
                rotate(degrees = dir * 10f, pivot = Offset(hx, eyeY))
                scale(scaleX = heartScale, scaleY = heartScale, pivot = Offset(hx, eyeY))
            }) {
                buildHeartPath(heartPath, hx, eyeY, r * 0.31f)
                drawPath(
                    path = heartPath,
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xFFFECDD3), Color(0xFFF43F5E), Color(0xFF9F1239)),
                        center = Offset(hx - r * 0.08f, eyeY - r * 0.10f),
                        radius = r * 0.42f,
                    ),
                )
                drawPath(heartPath, Color(0xFF881337), style = Stroke(width = r * 0.038f))
                drawCircle(
                    color = Color.White.copy(alpha = 0.80f),
                    radius = r * 0.055f,
                    center = Offset(hx - r * 0.10f, eyeY - r * 0.10f),
                )
            }
        }
    }

    // Floating mini 3D hearts drifting upward around the crown!
    val norm = (t / (2.0 * PI)).toFloat()
    for (dir in intArrayOf(-1, 1)) {
        val p = (norm * 2f + if (dir < 0) 0f else 0.5f) % 1f
        val mx = cx + dir * (r * 0.65f + r * 0.16f * sin(p * PI.toFloat() * 2f))
        val my = cy - r * 0.55f - r * 0.52f * p
        val alpha = sin(p * PI.toFloat()).coerceIn(0f, 1f)
        buildHeartPath(heartPath, mx, my, r * 0.15f)
        drawPath(heartPath, Color(0xFFFB7185).copy(alpha = alpha))
    }
}
