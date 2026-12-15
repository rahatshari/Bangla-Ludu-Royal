package com.ludu.game.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.os.ConfigurationCompat
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// =================================================================== Bangla Locale & Numeral Utilities

@Composable
fun isBanglaLocale(): Boolean {
    val locale = ConfigurationCompat.getLocales(LocalConfiguration.current)[0]
    return locale == null || locale.language.isEmpty() || locale.language == "bn"
}

fun String.toLocalizedDigits(bengali: Boolean): String {
    if (!bengali) return this
    val sb = StringBuilder(length)
    for (ch in this) {
        if (ch in '0'..'9') {
            sb.append(('০'.code + (ch.code - '0'.code)).toChar())
        } else {
            sb.append(ch)
        }
    }
    return sb.toString()
}

fun Int.formatLocalized(bengali: Boolean): String = this.toString().toLocalizedDigits(bengali)

// =================================================================== 3D Outlined Casual Game Typography

@Composable
fun OutlinedGameText(
    text: String,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 16.sp,
    fillColor: Color = Color.White,
    outlineColor: Color = Color(0xFF091533),
    outlineWidthPx: Float = 5.5f,
    textAlign: TextAlign = TextAlign.Center,
    maxLines: Int = 2,
    lineHeight: TextUnit = (fontSize.value * 1.16f).sp,
) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        // Drop shadow layer
        Text(
            text = text,
            fontSize = fontSize,
            fontWeight = FontWeight.Black,
            color = outlineColor.copy(alpha = 0.72f),
            textAlign = textAlign,
            maxLines = maxLines,
            lineHeight = lineHeight,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.offset(y = 1.6.dp),
        )
        // Thick cartoon stroke layer
        Text(
            text = text,
            fontSize = fontSize,
            fontWeight = FontWeight.Black,
            textAlign = textAlign,
            maxLines = maxLines,
            lineHeight = lineHeight,
            overflow = TextOverflow.Ellipsis,
            style = TextStyle(
                color = outlineColor,
                drawStyle = Stroke(
                    width = outlineWidthPx,
                    join = StrokeJoin.Round,
                    cap = StrokeCap.Round,
                ),
            ),
        )
        // Crisp bright fill layer
        Text(
            text = text,
            fontSize = fontSize,
            fontWeight = FontWeight.ExtraBold,
            color = fillColor,
            textAlign = textAlign,
            maxLines = maxLines,
            lineHeight = lineHeight,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

// =================================================================== Rich Deep-Blue Textured 3D Arena Background

@Composable
fun RoyalTexturedBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val palette = LocalBoardPalette.current
    Box(
        modifier = modifier.drawWithCache {
            val w = size.width
            val h = size.height
            val baseBrush = Brush.verticalGradient(
                colors = listOf(palette.appBgTop, palette.appBgMid, palette.appBgBottom),
            )
            val centerSpotlight = Brush.radialGradient(
                colors = listOf(
                    palette.spotlightGlow.copy(alpha = 0.55f),
                    palette.spotlightGlow.copy(alpha = 0.18f),
                    Color.Transparent,
                ),
                center = Offset(w * 0.5f, h * 0.36f),
                radius = maxOf(w, h) * 0.62f,
            )
            val vignette = Brush.radialGradient(
                colors = listOf(
                    Color.Transparent,
                    Color.Black.copy(alpha = 0.36f),
                ),
                center = Offset(w * 0.5f, h * 0.5f),
                radius = maxOf(w, h) * 0.75f,
            )
            val tileStep = (minOf(w, h) / 5.2f).coerceAtLeast(64f)
            onDrawBehind {
                drawRect(brush = baseBrush)
                drawRect(brush = centerSpotlight)

                // Subtle tilted Ludo board & dice watermark pattern (matching Reference 2 backdrop texture)
                rotate(degrees = -18f, pivot = Offset(w * 0.5f, h * 0.5f)) {
                    val lineCol = Color.White.copy(alpha = 0.038f)
                    val dotCol = Color.White.copy(alpha = 0.032f)
                    var x = -w * 0.4f
                    var colIdx = 0
                    while (x < w * 1.4f) {
                        drawLine(lineCol, Offset(x, -h * 0.3f), Offset(x, h * 1.3f), strokeWidth = 1.5f)
                        var y = -h * 0.3f
                        var rowIdx = 0
                        while (y < h * 1.3f) {
                            if ((colIdx + rowIdx) % 3 == 0) {
                                val pad = tileStep * 0.16f
                                drawRoundRect(
                                    color = lineCol,
                                    topLeft = Offset(x + pad, y + pad),
                                    size = Size(tileStep - pad * 2, tileStep - pad * 2),
                                    cornerRadius = CornerRadius(tileStep * 0.18f),
                                    style = Stroke(width = 1.4f),
                                )
                                val cx = x + tileStep * 0.5f
                                val cy = y + tileStep * 0.5f
                                val d = tileStep * 0.15f
                                drawCircle(dotCol, tileStep * 0.048f, Offset(cx - d, cy - d))
                                drawCircle(dotCol, tileStep * 0.048f, Offset(cx + d, cy - d))
                                drawCircle(dotCol, tileStep * 0.048f, Offset(cx - d, cy + d))
                                drawCircle(dotCol, tileStep * 0.048f, Offset(cx + d, cy + d))
                            }
                            y += tileStep
                            rowIdx++
                        }
                        x += tileStep
                        colIdx++
                    }
                }
                drawRect(brush = vignette)
            }
        },
        content = content,
    )
}

// =================================================================== Glossy 3D Cushion Buttons & Panels

@Composable
fun Glossy3DButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    topColor: Color = Color(0xFF34D399),
    bottomColor: Color = Color(0xFF059669),
    lipColor: Color = Color(0xFF065F46),
    borderColor: Color = Color(0xFFA7F3D0),
    textOutlineColor: Color = Color(0xFF043927),
    enabled: Boolean = true,
    height: Dp = 52.dp,
    cornerRadius: Dp = 18.dp,
    fontSize: TextUnit = 16.sp,
    leadingContent: (@Composable () -> Unit)? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val isPressed by interaction.collectIsPressedAsState()
    val pressOffset by animateDpAsState(
        targetValue = if (isPressed && enabled) 3.dp else 0.dp,
        animationSpec = spring(stiffness = Spring.StiffnessHigh),
        label = "btnPress",
    )
    val effTop = if (enabled) topColor else Color(0xFF475569)
    val effBottom = if (enabled) bottomColor else Color(0xFF334155)
    val effLip = if (enabled) lipColor else Color(0xFF1E293B)
    val effBorder = if (enabled) borderColor else Color(0xFF64748B)
    val shape = RoundedCornerShape(cornerRadius)

    Box(
        modifier = modifier
            .height(height + 4.dp)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClick = onClick,
            ),
    ) {
        // 3D Bottom Lip Shadow Base
        Box(
            Modifier
                .fillMaxWidth()
                .height(height)
                .align(Alignment.BottomCenter)
                .shadow(if (enabled) 6.dp else 2.dp, shape)
                .clip(shape)
                .background(effLip),
        )
        // Main Glossy Face
        Box(
            Modifier
                .fillMaxWidth()
                .height(height)
                .offset(y = pressOffset)
                .clip(shape)
                .background(Brush.verticalGradient(listOf(effTop, effBottom)))
                .border(1.8.dp, effBorder.copy(alpha = 0.85f), shape),
            contentAlignment = Alignment.Center,
        ) {
            // Top Specular Gloss Highlight Band
            Box(
                Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.46f)
                    .align(Alignment.TopCenter)
                    .padding(horizontal = 3.dp, vertical = 2.dp)
                    .clip(RoundedCornerShape(topStart = cornerRadius - 2.dp, topEnd = cornerRadius - 2.dp, bottomStart = 10.dp, bottomEnd = 10.dp))
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.White.copy(alpha = 0.34f), Color.White.copy(alpha = 0.04f)),
                        ),
                    ),
            )
            Row(
                Modifier.padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                if (leadingContent != null) {
                    leadingContent()
                    Spacer(Modifier.width(8.dp))
                }
                OutlinedGameText(
                    text = text,
                    fontSize = fontSize,
                    fillColor = if (enabled) Color.White else Color(0xFFCBD5E1),
                    outlineColor = if (enabled) textOutlineColor else Color(0xFF0F172A),
                    outlineWidthPx = 4.5f,
                    maxLines = 1,
                )
            }
        }
    }
}

enum class QuickIconKind { SETTINGS, STATS, RULES, THEME_WHEEL, SOUND_ON, SOUND_OFF, CHAT, UNDO, PAUSE, PLAYERS }

@Composable
fun Glossy3DSquareIconButton(
    kind: QuickIconKind,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 50.dp,
    topColor: Color = Color(0xFF38BDF8),
    bottomColor: Color = Color(0xFF0284C7),
    lipColor: Color = Color(0xFF075985),
) {
    val interaction = remember { MutableInteractionSource() }
    val isPressed by interaction.collectIsPressedAsState()
    val pressOffset by animateDpAsState(
        targetValue = if (isPressed) 2.5.dp else 0.dp,
        animationSpec = spring(stiffness = Spring.StiffnessHigh),
        label = "sqBtnPress",
    )
    val shape = RoundedCornerShape(size * 0.28f)

    Box(
        modifier = modifier
            .size(width = size, height = size + 3.5.dp)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            ),
    ) {
        Box(
            Modifier
                .size(size)
                .align(Alignment.BottomCenter)
                .shadow(5.dp, shape)
                .clip(shape)
                .background(lipColor),
        )
        Box(
            Modifier
                .size(size)
                .offset(y = pressOffset)
                .clip(shape)
                .background(Brush.verticalGradient(listOf(topColor, bottomColor)))
                .border(1.6.dp, Color(0xFFBAE6FD), shape),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.45f)
                    .align(Alignment.TopCenter)
                    .padding(horizontal = 3.dp, vertical = 2.dp)
                    .clip(RoundedCornerShape(size * 0.22f))
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.White.copy(alpha = 0.36f), Color.Transparent),
                        ),
                    ),
            )
            Canvas(Modifier.size(size * 0.62f)) {
                drawQuick3DIcon(kind)
            }
        }
    }
}

private fun DrawScope.drawQuick3DIcon(kind: QuickIconKind) {
    val w = size.width
    val h = size.height
    val c = Offset(w / 2f, h / 2f)
    val r = minOf(w, h) / 2f

    when (kind) {
        QuickIconKind.SETTINGS -> {
            // 3D Golden Gear (matching Reference 1 top-left icon)
            val shadowOff = Offset(0f, r * 0.10f)
            for (i in 0 until 8) {
                val ang = i * (PI / 4.0)
                val tc = c + Offset((cos(ang) * r * 0.72).toFloat(), (sin(ang) * r * 0.72).toFloat())
                drawCircle(Color(0xFF92400E), r * 0.22f, tc + shadowOff)
                drawCircle(Color(0xFFF59E0B), r * 0.22f, tc)
            }
            drawCircle(Color(0xFF92400E), r * 0.68f, c + shadowOff)
            drawCircle(
                brush = Brush.linearGradient(listOf(Color(0xFFFFE066), Color(0xFFF59E0B), Color(0xFFD97706))),
                radius = r * 0.68f,
                center = c,
            )
            drawCircle(Color(0xFF0284C7), r * 0.28f, c)
            drawCircle(Color(0xFFFEF08A), r * 0.28f, c, style = Stroke(r * 0.08f))
        }
        QuickIconKind.STATS -> {
            // 3D Multi-color Players Trio (matching Reference 1 middle-left icon)
            fun person(center: Offset, scale: Float, light: Color, main: Color, dark: Color) {
                val headR = r * 0.24f * scale
                val headC = center - Offset(0f, r * 0.22f * scale)
                drawCircle(Color.Black.copy(alpha = 0.25f), r * 0.36f * scale, center + Offset(0f, r * 0.24f * scale))
                drawArc(
                    brush = Brush.verticalGradient(listOf(light, main, dark)),
                    startAngle = 180f,
                    sweepAngle = 180f,
                    useCenter = true,
                    topLeft = Offset(center.x - r * 0.38f * scale, center.y - r * 0.02f * scale),
                    size = Size(r * 0.76f * scale, r * 0.62f * scale),
                )
                drawCircle(
                    brush = Brush.radialGradient(listOf(light, main, dark), center = headC - Offset(headR * 0.25f, headR * 0.25f)),
                    radius = headR,
                    center = headC,
                )
            }
            person(c + Offset(-r * 0.44f, r * 0.06f), 0.84f, LudoColors.RedLight, LudoColors.Red, LudoColors.RedDark)
            person(c + Offset(r * 0.44f, r * 0.06f), 0.84f, LudoColors.GreenLight, LudoColors.Green, LudoColors.GreenDark)
            person(c + Offset(0f, r * 0.14f), 1.0f, LudoColors.YellowLight, LudoColors.Yellow, LudoColors.YellowDark)
        }
        QuickIconKind.RULES -> {
            // 3D Golden Rulebook / Scroll Emblem
            val bookTl = Offset(w * 0.14f, h * 0.12f)
            val bookSz = Size(w * 0.72f, h * 0.78f)
            drawRoundRect(Color(0xFF78350F), bookTl + Offset(0f, r * 0.10f), bookSz, CornerRadius(r * 0.20f))
            drawRoundRect(
                brush = Brush.verticalGradient(listOf(Color(0xFFFFE066), Color(0xFFF59E0B))),
                topLeft = bookTl,
                size = bookSz,
                cornerRadius = CornerRadius(r * 0.20f),
            )
            drawRoundRect(Color.White, bookTl + Offset(w * 0.11f, h * 0.11f), Size(w * 0.50f, h * 0.54f), CornerRadius(r * 0.10f))
            for (line in 0..2) {
                val ly = h * (0.29f + line * 0.14f)
                drawLine(Color(0xFFD97706), Offset(w * 0.32f, ly), Offset(w * 0.68f, ly), strokeWidth = r * 0.10f, cap = StrokeCap.Round)
            }
        }
        QuickIconKind.THEME_WHEEL -> {
            // 3D 4-Quadrant Color Spin Wheel (matching Reference 1 top-right icon)
            val colors = listOf(LudoColors.Red, LudoColors.Yellow, LudoColors.Green, LudoColors.Blue, Color(0xFFA855F7), Color(0xFFF97316))
            val sweep = 360f / colors.size
            drawCircle(Color.Black.copy(alpha = 0.28f), r * 0.88f, c + Offset(0f, r * 0.08f))
            colors.forEachIndexed { idx, col ->
                drawArc(
                    color = col,
                    startAngle = idx * sweep,
                    sweepAngle = sweep + 1f,
                    useCenter = true,
                    topLeft = Offset(c.x - r * 0.82f, c.y - r * 0.82f),
                    size = Size(r * 1.64f, r * 1.64f),
                )
            }
            drawCircle(Color(0xFFFFE066), r * 0.84f, c, style = Stroke(r * 0.13f))
            drawCircle(Color.White, r * 0.22f, c)
        }
        QuickIconKind.SOUND_ON, QuickIconKind.SOUND_OFF -> {
            val spkPath = Path().apply {
                moveTo(w * 0.16f, h * 0.38f)
                lineTo(w * 0.36f, h * 0.38f)
                lineTo(w * 0.58f, h * 0.18f)
                lineTo(w * 0.58f, h * 0.82f)
                lineTo(w * 0.36f, h * 0.62f)
                lineTo(w * 0.16f, h * 0.62f)
                close()
            }
            drawPath(spkPath, Color(0xFFFFE066))
            if (kind == QuickIconKind.SOUND_ON) {
                drawArc(Color.White, -45f, 90f, false, Offset(w * 0.42f, h * 0.26f), Size(w * 0.42f, h * 0.48f), style = Stroke(r * 0.12f, cap = StrokeCap.Round))
            } else {
                drawLine(LudoColors.RedLight, Offset(w * 0.66f, h * 0.34f), Offset(w * 0.88f, h * 0.66f), strokeWidth = r * 0.15f, cap = StrokeCap.Round)
                drawLine(LudoColors.RedLight, Offset(w * 0.88f, h * 0.34f), Offset(w * 0.66f, h * 0.66f), strokeWidth = r * 0.15f, cap = StrokeCap.Round)
            }
        }
        QuickIconKind.CHAT -> {
            drawRoundRect(Color.White, Offset(w * 0.12f, h * 0.16f), Size(w * 0.76f, h * 0.56f), CornerRadius(r * 0.36f))
            val tail = Path().apply {
                moveTo(w * 0.28f, h * 0.68f)
                lineTo(w * 0.18f, h * 0.88f)
                lineTo(w * 0.46f, h * 0.68f)
                close()
            }
            drawPath(tail, Color.White)
            listOf(0.32f, 0.50f, 0.68f).forEach { xf ->
                drawCircle(Color(0xFF0284C7), r * 0.09f, Offset(w * xf, h * 0.44f))
            }
        }
        QuickIconKind.UNDO -> {
            drawArc(Color(0xFFFFE066), 180f, 210f, false, Offset(w * 0.20f, h * 0.22f), Size(w * 0.62f, h * 0.62f), style = Stroke(r * 0.17f, cap = StrokeCap.Round))
            val arrow = Path().apply {
                moveTo(w * 0.12f, h * 0.48f)
                lineTo(w * 0.34f, h * 0.28f)
                lineTo(w * 0.36f, h * 0.56f)
                close()
            }
            drawPath(arrow, Color(0xFFFFE066))
        }
        QuickIconKind.PAUSE -> {
            drawRoundRect(Color(0xFFFFE066), Offset(w * 0.24f, h * 0.20f), Size(w * 0.18f, h * 0.60f), CornerRadius(r * 0.10f))
            drawRoundRect(Color(0xFFFFE066), Offset(w * 0.58f, h * 0.20f), Size(w * 0.18f, h * 0.60f), CornerRadius(r * 0.10f))
        }
        QuickIconKind.PLAYERS -> {
            drawCircle(Color(0xFFFFE066), r * 0.26f, Offset(w * 0.36f, h * 0.36f))
            drawCircle(Color.White, r * 0.22f, Offset(w * 0.68f, h * 0.40f))
            drawRoundRect(Color(0xFFFFE066), Offset(w * 0.14f, h * 0.62f), Size(w * 0.44f, h * 0.24f), CornerRadius(r * 0.14f))
            drawRoundRect(Color.White, Offset(w * 0.50f, h * 0.66f), Size(w * 0.36f, h * 0.20f), CornerRadius(r * 0.12f))
        }
    }
}

// =================================================================== Royal Gold-Trimmed 3D Panel & Scaffold

@Composable
fun Royal3DPanel(
    modifier: Modifier = Modifier,
    topColor: Color = LocalBoardPalette.current.cardBg,
    bottomColor: Color = LocalBoardPalette.current.cardBgBottom,
    borderColor: Color = LudoColors.Gold,
    cornerRadius: Dp = 20.dp,
    contentPadding: PaddingValues = PaddingValues(14.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(cornerRadius)
    Column(
        modifier = modifier
            .shadow(8.dp, shape)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(topColor, bottomColor)))
            .border(2.dp, Brush.verticalGradient(listOf(LudoColors.GoldLight, borderColor, LudoColors.GoldDeep)), shape)
            .padding(contentPadding),
        content = content,
    )
}

// =================================================================== Top 3D Player HUD Bar (Reference 1 Top Ribbon)

@Composable
fun Royal3DTopHud(
    playerName: String,
    playerAvatar: String,
    level: Int,
    xpInLevel: Int,
    wins: Int,
    totalXp: Int,
    bengaliDigits: Boolean,
) {
    Surface(
        color = Color.Transparent,
        modifier = Modifier
            .fillMaxWidth()
            .shadow(8.dp, RoundedCornerShape(bottomStart = 20.dp, bottomEnd = 20.dp))
            .clip(RoundedCornerShape(bottomStart = 20.dp, bottomEnd = 20.dp))
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF143C8C), Color(0xFF0B2560), Color(0xFF071845)),
                ),
            )
            .border(
                width = 1.5.dp,
                brush = Brush.horizontalGradient(listOf(Color(0xFF38BDF8), LudoColors.Gold, Color(0xFF38BDF8))),
                shape = RoundedCornerShape(bottomStart = 20.dp, bottomEnd = 20.dp),
            ),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // 1. Framed 3D Avatar Box + Name
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier
                        .size(46.dp)
                        .shadow(4.dp, RoundedCornerShape(12.dp))
                        .clip(RoundedCornerShape(12.dp))
                        .background(Brush.verticalGradient(listOf(Color(0xFFE0F2FE), Color(0xFF93C5FD))))
                        .border(2.2.dp, Color.White, RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(playerAvatar, fontSize = 24.sp)
                }
                Spacer(Modifier.height(2.dp))
                OutlinedGameText(
                    text = playerName,
                    fontSize = 10.5.sp,
                    outlineWidthPx = 3.5f,
                    maxLines = 1,
                    modifier = Modifier.widthIn(max = 76.dp),
                )
            }

            // 2. 3D Golden Star Level Badge + Glossy Orange XP Bar
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 18.dp)
                        .height(22.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color(0xFF040D26))
                        .border(1.3.dp, Color(0xFF1E40AF), RoundedCornerShape(50))
                        .padding(2.5.dp),
                ) {
                    val frac = (xpInLevel / 150f).coerceIn(0.08f, 1f)
                    Box(
                        Modifier
                            .fillMaxWidth(frac)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(50))
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color(0xFFFFD54F), Color(0xFFF97316), Color(0xFFD97706)),
                                ),
                            ),
                    )
                }
                Box(Modifier.size(38.dp), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize()) {
                        val star = Path().apply {
                            val cx = size.width / 2f
                            val cy = size.height / 2f
                            val outer = size.minDimension * 0.48f
                            val inner = outer * 0.52f
                            for (i in 0 until 10) {
                                val rad = if (i % 2 == 0) outer else inner
                                val a = PI / 5 * i - PI / 2
                                val x = cx + (cos(a) * rad).toFloat()
                                val y = cy + (sin(a) * rad).toFloat()
                                if (i == 0) moveTo(x, y) else lineTo(x, y)
                            }
                            close()
                        }
                        drawPath(star, Brush.verticalGradient(listOf(Color(0xFFFFF176), Color(0xFFFFB300), Color(0xFFE65100))))
                        drawPath(star, Color(0xFF78350F), style = Stroke(width = 2.4f, join = StrokeJoin.Round))
                    }
                    OutlinedGameText(
                        text = level.formatLocalized(bengaliDigits),
                        fontSize = 12.sp,
                        fillColor = Color.White,
                        outlineColor = Color(0xFF451A03),
                        outlineWidthPx = 4f,
                    )
                }
            }

            // 3. Glossy Trophy Wins Counter Pill
            HudStatPill(
                valueText = wins.formatLocalized(bengaliDigits),
                isCoinIcon = true,
            )

            // 4. Glossy Royal Gem XP Counter Pill
            HudStatPill(
                valueText = totalXp.formatLocalized(bengaliDigits),
                isCoinIcon = false,
            )
        }
    }
}

@Composable
private fun HudStatPill(
    valueText: String,
    isCoinIcon: Boolean,
) {
    Box(
        Modifier.height(30.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(
            Modifier
                .padding(start = 11.dp)
                .height(24.dp)
                .clip(RoundedCornerShape(50))
                .background(Color(0xFF040D26))
                .border(1.2.dp, Color(0xFF1D4ED8), RoundedCornerShape(50))
                .padding(start = 18.dp, end = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedGameText(
                text = valueText,
                fontSize = 11.5.sp,
                outlineWidthPx = 3f,
                maxLines = 1,
            )
        }
        // 3D Coin / Gem Emblem on the left edge
        Canvas(Modifier.size(26.dp)) {
            val c = Offset(size.width / 2f, size.height / 2f)
            val r = size.minDimension * 0.44f
            if (isCoinIcon) {
                drawCircle(Color(0xFF92400E), r, c + Offset(0f, r * 0.12f))
                drawCircle(
                    brush = Brush.radialGradient(listOf(Color(0xFFFFF59D), Color(0xFFFFCA28), Color(0xFFF57F17)), center = c - Offset(r * 0.25f, r * 0.25f)),
                    radius = r,
                    center = c,
                )
                drawCircle(Color(0xFFFFE082), r * 0.68f, c, style = Stroke(2f))
            } else {
                // 3D Purple/Magenta Faceted Gem
                val gem = Path().apply {
                    moveTo(c.x, c.y - r)
                    lineTo(c.x + r * 0.92f, c.y - r * 0.18f)
                    lineTo(c.x, c.y + r)
                    lineTo(c.x - r * 0.92f, c.y - r * 0.18f)
                    close()
                }
                drawPath(gem, Brush.linearGradient(listOf(Color(0xFFF472B6), Color(0xFFC026D3), Color(0xFF7E22CE))))
                drawPath(gem, Color(0xFFFBCFE8), style = Stroke(1.8f, join = StrokeJoin.Round))
            }
        }
    }
}

// =================================================================== Original "বাংলা লুডু রয়্যাল" 3D Brand Emblem

@Composable
fun BanglaLuduRoyal3DLogo(
    topRibbonText: String,
    mainLogoText: String,
    modifier: Modifier = Modifier,
) {
    val infinite = rememberInfiniteTransition(label = "logo_royal_anim")
    val wavePhase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "logo_wave_phase",
    )
    val glowPulse by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "logo_glow_pulse",
    )
    val shimmerProgress by infinite.animateFloat(
        initialValue = -0.6f,
        targetValue = 1.6f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "logo_shimmer",
    )

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Custom Animated 3D Canvas Illustration: 4 Floating Glossy Pawns + Levitating 3D Dice + Golden Sparkles
        Canvas(
            Modifier
                .width(196.dp)
                .height(92.dp),
        ) {
            val w = size.width
            val h = size.height

            // Soft pulsing golden radial aura behind emblem
            val auraRadius = w * (0.44f + 0.06f * glowPulse)
            val auraAlpha = 0.24f + 0.22f * glowPulse
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFFFFD54F).copy(alpha = auraAlpha), Color.Transparent),
                    center = Offset(w * 0.5f, h * 0.56f),
                    radius = auraRadius,
                ),
                radius = auraRadius,
                center = Offset(w * 0.5f, h * 0.56f),
            )

            // 4 Glossy 3D Pawns gently floating & swaying with staggered wave phases
            val p1 = sin(wavePhase.toDouble()).toFloat()
            val p2 = sin(wavePhase.toDouble() + 1.1).toFloat()
            val p3 = sin(wavePhase.toDouble() + 2.2).toFloat()
            val p4 = sin(wavePhase.toDouble() + 3.3).toFloat()
            val bobAmp = h * 0.045f

            drawIllustrated3DPawn(
                baseCenter = Offset(w * 0.25f, h * 0.84f + p1 * bobAmp),
                height = h * 0.56f,
                tiltDeg = -24f + p1 * 2.5f,
                light = LudoColors.GreenLight,
                main = LudoColors.Green,
                dark = LudoColors.GreenDark,
            )
            drawIllustrated3DPawn(
                baseCenter = Offset(w * 0.38f, h * 0.72f + p2 * bobAmp),
                height = h * 0.64f,
                tiltDeg = -11f + p2 * 2.2f,
                light = LudoColors.YellowLight,
                main = LudoColors.Yellow,
                dark = LudoColors.YellowDark,
            )
            drawIllustrated3DPawn(
                baseCenter = Offset(w * 0.63f, h * 0.72f + p3 * bobAmp),
                height = h * 0.64f,
                tiltDeg = 12f + p3 * 2.2f,
                light = LudoColors.RedLight,
                main = LudoColors.Red,
                dark = LudoColors.RedDark,
            )
            drawIllustrated3DPawn(
                baseCenter = Offset(w * 0.75f, h * 0.84f + p4 * bobAmp),
                height = h * 0.56f,
                tiltDeg = 25f + p4 * 2.5f,
                light = LudoColors.BlueLight,
                main = LudoColors.Blue,
                dark = LudoColors.BlueDark,
            )

            // Center 3D Perspective White Dice Cube with gentle levitation, tilt, and breathing scale
            val diceFloatY = sin(wavePhase.toDouble() * 1.0 + 0.6).toFloat() * (h * 0.048f)
            val diceTilt = cos(wavePhase.toDouble()).toFloat() * 3.2f
            val diceScale = 0.98f + 0.045f * glowPulse
            val diceCenter = Offset(w * 0.50f, h * 0.61f + diceFloatY)
            rotate(degrees = diceTilt, pivot = diceCenter) {
                scale(scale = diceScale, pivot = diceCenter) {
                    drawIsometric3DDice(center = diceCenter, radius = h * 0.33f)
                }
            }

            // Twinkling 4-point golden royal sparkles around the emblem
            val sparkles = listOf(
                Triple(Offset(w * 0.14f, h * 0.28f), 0.0f, h * 0.085f),
                Triple(Offset(w * 0.86f, h * 0.25f), 1.7f, h * 0.09f),
                Triple(Offset(w * 0.50f, h * 0.14f), 3.1f, h * 0.10f),
                Triple(Offset(w * 0.20f, h * 0.64f), 4.4f, h * 0.065f),
                Triple(Offset(w * 0.82f, h * 0.62f), 5.3f, h * 0.065f),
            )
            sparkles.forEach { (pos, phaseOffset, maxR) ->
                val twinkle = ((sin(wavePhase.toDouble() * 2.0 + phaseOffset) + 1.0) * 0.5).toFloat()
                val r = maxR * (0.35f + 0.65f * twinkle)
                val alpha = 0.20f + 0.80f * twinkle
                drawFourPointSparkle(center = pos, radius = r, alpha = alpha)
            }
        }

        // Overlapping 3D Royal Ribbon & Beveled Gold Title Plaque
        Box(
            Modifier
                .offset(y = (-10).dp)
                .graphicsLayer {
                    val s = 1f + 0.025f * glowPulse
                    scaleX = s
                    scaleY = s
                }
                .clip(RoundedCornerShape(50))
                .background(Brush.horizontalGradient(listOf(Color(0xFFB91C1C), Color(0xFFEF4444), Color(0xFFB91C1C))))
                .border(1.5.dp, LudoColors.GoldLight, RoundedCornerShape(50))
                .padding(horizontal = 14.dp, vertical = 1.5.dp),
        ) {
            OutlinedGameText(
                text = "👑 $topRibbonText 👑",
                fontSize = 11.5.sp,
                fillColor = Color(0xFFFFF59D),
                outlineColor = Color(0xFF450A0A),
                outlineWidthPx = 3.5f,
            )
        }

        Box(
            Modifier
                .offset(y = (-6).dp)
                .shadow(8.dp, RoundedCornerShape(18.dp))
                .clip(RoundedCornerShape(18.dp))
                .background(Brush.verticalGradient(listOf(Color(0xFF3B0764), Color(0xFF1E1B4B))))
                .drawWithContent {
                    drawContent()
                    // Subtle glossy golden shimmer sweep across the title plaque
                    val sweepX = size.width * shimmerProgress
                    val bandW = size.width * 0.34f
                    drawRect(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color(0xFFFFF59D).copy(alpha = 0.26f),
                                Color.White.copy(alpha = 0.34f),
                                Color(0xFFFFF59D).copy(alpha = 0.22f),
                                Color.Transparent,
                            ),
                            start = Offset(sweepX - bandW, 0f),
                            end = Offset(sweepX + bandW, size.height),
                        ),
                    )
                }
                .border(2.5.dp, Color.White, RoundedCornerShape(18.dp))
                .padding(horizontal = 18.dp, vertical = 4.dp),
        ) {
            OutlinedGameText(
                text = mainLogoText,
                fontSize = 27.sp,
                fillColor = Color(0xFFFFCA28),
                outlineColor = Color(0xFF451A03),
                outlineWidthPx = 8f,
                maxLines = 1,
            )
        }
    }
}

private fun DrawScope.drawFourPointSparkle(
    center: Offset,
    radius: Float,
    alpha: Float,
) {
    val inner = radius * 0.28f
    val star = Path().apply {
        moveTo(center.x, center.y - radius)
        lineTo(center.x + inner, center.y - inner)
        lineTo(center.x + radius, center.y)
        lineTo(center.x + inner, center.y + inner)
        lineTo(center.x, center.y + radius)
        lineTo(center.x - inner, center.y + inner)
        lineTo(center.x - radius, center.y)
        lineTo(center.x - inner, center.y - inner)
        close()
    }
    drawPath(star, color = Color(0xFFFFF59D).copy(alpha = alpha))
    drawCircle(color = Color.White.copy(alpha = alpha), radius = inner * 0.65f, center = center)
}

private fun DrawScope.drawIllustrated3DPawn(
    baseCenter: Offset,
    height: Float,
    tiltDeg: Float = 0f,
    light: Color,
    main: Color,
    dark: Color,
) {
    rotate(degrees = tiltDeg, pivot = baseCenter) {
        val headR = height * 0.27f
        val headCenter = Offset(baseCenter.x, baseCenter.y - height + headR)
        val baseW = height * 0.54f

        // Ground shadow
        drawOval(
            color = Color.Black.copy(alpha = 0.28f),
            topLeft = Offset(baseCenter.x - baseW * 0.55f, baseCenter.y - height * 0.08f),
            size = Size(baseW * 1.1f, height * 0.20f),
        )

        // Cone body
        val body = Path().apply {
            moveTo(headCenter.x - headR * 0.52f, headCenter.y + headR * 0.55f)
            lineTo(baseCenter.x - baseW * 0.48f, baseCenter.y)
            quadraticTo(baseCenter.x, baseCenter.y + height * 0.14f, baseCenter.x + baseW * 0.48f, baseCenter.y)
            lineTo(headCenter.x + headR * 0.52f, headCenter.y + headR * 0.55f)
            close()
        }
        drawPath(
            path = body,
            brush = Brush.horizontalGradient(
                colors = listOf(light, main, dark),
                startX = baseCenter.x - baseW * 0.5f,
                endX = baseCenter.x + baseW * 0.5f,
            ),
        )
        drawPath(body, Color.White.copy(alpha = 0.55f), style = Stroke(width = 2f, join = StrokeJoin.Round))

        // Glossy spherical head
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color.White, light, main, dark),
                center = headCenter - Offset(headR * 0.32f, headR * 0.32f),
                radius = headR * 1.35f,
            ),
            radius = headR,
            center = headCenter,
        )
        drawCircle(Color.White.copy(alpha = 0.65f), headR, headCenter, style = Stroke(1.8f))
    }
}

private fun DrawScope.drawIsometric3DDice(center: Offset, radius: Float) {
    val top = Offset(center.x, center.y - radius)
    val left = Offset(center.x - radius * 0.88f, center.y - radius * 0.44f)
    val right = Offset(center.x + radius * 0.88f, center.y - radius * 0.44f)
    val mid = Offset(center.x, center.y + radius * 0.08f)
    val botLeft = Offset(center.x - radius * 0.82f, center.y + radius * 0.52f)
    val botRight = Offset(center.x + radius * 0.82f, center.y + radius * 0.52f)
    val bot = Offset(center.x, center.y + radius)

    val topFace = Path().apply {
        moveTo(top.x, top.y); lineTo(right.x, right.y); lineTo(mid.x, mid.y); lineTo(left.x, left.y); close()
    }
    val leftFace = Path().apply {
        moveTo(left.x, left.y); lineTo(mid.x, mid.y); lineTo(bot.x, bot.y); lineTo(botLeft.x, botLeft.y); close()
    }
    val rightFace = Path().apply {
        moveTo(mid.x, mid.y); lineTo(right.x, right.y); lineTo(botRight.x, botRight.y); lineTo(bot.x, bot.y); close()
    }

    drawCircle(Color.Black.copy(alpha = 0.34f), radius * 0.92f, center + Offset(0f, radius * 0.34f))
    drawPath(topFace, Color(0xFFFFFFFF))
    drawPath(leftFace, Color(0xFFE2E8F0))
    drawPath(rightFace, Color(0xFFCBD5E1))

    val edgeStroke = Stroke(width = 2.2f, join = StrokeJoin.Round)
    drawPath(topFace, Color(0xFF94A3B8), style = edgeStroke)
    drawPath(leftFace, Color(0xFF94A3B8), style = edgeStroke)
    drawPath(rightFace, Color(0xFF64748B), style = edgeStroke)

    val pipCol = Color(0xFF0F172A)
    val pr = radius * 0.105f
    // Top face 5 pips
    val tc = Offset(center.x, center.y - radius * 0.46f)
    drawCircle(Color(0xFFDC2626), pr * 1.15f, tc)
    drawCircle(pipCol, pr, tc + Offset(-radius * 0.34f, 0f))
    drawCircle(pipCol, pr, tc + Offset(radius * 0.34f, 0f))
    drawCircle(pipCol, pr, tc + Offset(0f, -radius * 0.22f))
    drawCircle(pipCol, pr, tc + Offset(0f, radius * 0.22f))

    // Left face 3 pips
    val lc = Offset(center.x - radius * 0.42f, center.y + radius * 0.28f)
    drawCircle(pipCol, pr * 0.9f, lc - Offset(radius * 0.18f, radius * 0.20f))
    drawCircle(pipCol, pr * 0.9f, lc)
    drawCircle(pipCol, pr * 0.9f, lc + Offset(radius * 0.18f, radius * 0.20f))

    // Right face 2 pips
    val rc = Offset(center.x + radius * 0.42f, center.y + radius * 0.28f)
    drawCircle(pipCol, pr * 0.9f, rc - Offset(-radius * 0.16f, radius * 0.18f))
    drawCircle(pipCol, pr * 0.9f, rc + Offset(-radius * 0.16f, radius * 0.18f))
}

// =================================================================== 6 Glossy 3D Game Mode Cards (Reference 1 Style)

enum class ModeIllustrationKind {
    TEAM_2V2,
    COMPUTER,
    PASS_PLAY,
    WIFI,
    BLUETOOTH,
}

@Composable
fun Glossy3DModeCard(
    title: String,
    kind: ModeIllustrationKind,
    topColor: Color,
    bottomColor: Color,
    lipColor: Color,
    borderColor: Color,
    textOutlineColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badgeText: String? = null,
    subtitleText: String? = null,
    horizontalLayout: Boolean = false,
) {
    val interaction = remember { MutableInteractionSource() }
    val isPressed by interaction.collectIsPressedAsState()
    val pressOffset by animateDpAsState(
        targetValue = if (isPressed) 3.5.dp else 0.dp,
        animationSpec = spring(stiffness = Spring.StiffnessHigh),
        label = "cardPress",
    )
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.975f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "cardScale",
    )
    val corner = 22.dp
    val shape = RoundedCornerShape(corner)
    val cardHeight = if (horizontalLayout) 106.dp else 130.dp

    Box(
        modifier = modifier
            .height(cardHeight + 5.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            ),
    ) {
        // Thick 3D Beveled Bottom Cushion Lip
        Box(
            Modifier
                .fillMaxWidth()
                .height(cardHeight)
                .align(Alignment.BottomCenter)
                .shadow(8.dp, shape)
                .clip(shape)
                .background(lipColor),
        )

        // Vibrant Glossy Card Body
        Box(
            Modifier
                .fillMaxWidth()
                .height(cardHeight)
                .offset(y = pressOffset)
                .clip(shape)
                .background(Brush.verticalGradient(listOf(topColor, bottomColor)))
                .border(2.2.dp, borderColor, shape),
        ) {
            // Curved Upper Glass Sheen Arc
            Canvas(Modifier.fillMaxSize()) {
                val glossPath = Path().apply {
                    moveTo(0f, 0f)
                    lineTo(size.width, 0f)
                    lineTo(size.width, size.height * 0.36f)
                    quadraticTo(size.width * 0.5f, size.height * 0.54f, 0f, size.height * 0.40f)
                    close()
                }
                drawPath(
                    path = glossPath,
                    brush = Brush.verticalGradient(
                        listOf(Color.White.copy(alpha = 0.36f), Color.White.copy(alpha = 0.08f)),
                    ),
                )
            }

            if (badgeText != null) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(7.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color(0xFF0F172A).copy(alpha = 0.68f))
                        .border(1.dp, Color.White.copy(alpha = 0.75f), RoundedCornerShape(50))
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text(badgeText, color = Color(0xFFFFF59D), fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
                }
            }

            if (horizontalLayout) {
                Row(
                    Modifier
                        .fillMaxSize()
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Canvas(
                        Modifier
                            .width(126.dp)
                            .height(82.dp),
                    ) {
                        drawMode3DIllustration(kind)
                    }
                    Column(
                        Modifier.weight(1f),
                        verticalArrangement = Arrangement.Center,
                    ) {
                        OutlinedGameText(
                            text = title,
                            fontSize = 18.sp,
                            fillColor = Color.White,
                            outlineColor = textOutlineColor,
                            outlineWidthPx = 6f,
                            textAlign = TextAlign.Start,
                            maxLines = 1,
                        )
                        if (subtitleText != null) {
                            Spacer(Modifier.height(3.dp))
                            Text(
                                subtitleText,
                                color = Color(0xFFECFDF5),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                lineHeight = 15.sp,
                            )
                        }
                    }
                }
            } else {
                Column(
                    Modifier
                        .fillMaxSize()
                        .padding(horizontal = 8.dp, vertical = 7.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Canvas(
                        Modifier
                            .fillMaxWidth()
                            .height(72.dp),
                    ) {
                        drawMode3DIllustration(kind)
                    }

                    OutlinedGameText(
                        text = title,
                        fontSize = 14.5.sp,
                        fillColor = Color.White,
                        outlineColor = textOutlineColor,
                        outlineWidthPx = 5.5f,
                        maxLines = 2,
                    )
                }
            }
        }
    }
}

private fun DrawScope.drawMode3DIllustration(kind: ModeIllustrationKind) {
    val w = size.width
    val h = size.height
    val cx = w * 0.5f

    when (kind) {
        ModeIllustrationKind.TEAM_2V2 -> {
            drawCircle(Color.White.copy(alpha = 0.22f), h * 0.44f, Offset(cx, h * 0.50f))
            drawIllustrated3DPawn(Offset(cx - h * 0.54f, h * 0.88f), h * 0.64f, -10f, LudoColors.RedLight, LudoColors.Red, LudoColors.RedDark)
            drawIllustrated3DPawn(Offset(cx - h * 0.24f, h * 0.92f), h * 0.70f, -3f, LudoColors.YellowLight, LudoColors.Yellow, LudoColors.YellowDark)
            drawIllustrated3DPawn(Offset(cx + h * 0.24f, h * 0.92f), h * 0.70f, 3f, LudoColors.GreenLight, LudoColors.Green, LudoColors.GreenDark)
            drawIllustrated3DPawn(Offset(cx + h * 0.54f, h * 0.88f), h * 0.64f, 10f, LudoColors.BlueLight, LudoColors.Blue, LudoColors.BlueDark)
            drawCircle(Color(0xFF78350F), h * 0.22f, Offset(cx, h * 0.34f))
            drawCircle(Brush.radialGradient(listOf(Color(0xFFFFF59D), Color(0xFFFFB300))), h * 0.19f, Offset(cx, h * 0.32f))
        }
        ModeIllustrationKind.COMPUTER -> {
            val pw = h * 0.64f
            val ph = h * 0.86f
            val ptl = Offset(cx - pw * 0.5f, h * 0.08f)
            drawRoundRect(Color(0xFF0F172A), ptl + Offset(0f, 4f), Size(pw, ph), CornerRadius(12f))
            drawRoundRect(
                brush = Brush.verticalGradient(listOf(Color(0xFF334155), Color(0xFF1E293B))),
                topLeft = ptl,
                size = Size(pw, ph),
                cornerRadius = CornerRadius(12f),
            )
            drawRoundRect(
                brush = Brush.verticalGradient(listOf(Color(0xFF38BDF8), Color(0xFF0284C7))),
                topLeft = ptl + Offset(pw * 0.11f, ph * 0.12f),
                size = Size(pw * 0.78f, ph * 0.72f),
                cornerRadius = CornerRadius(7f),
            )
            drawCircle(Color(0xFF16A34A), h * 0.26f, Offset(cx + pw * 0.26f, h * 0.56f))
            drawCircle(Color.White, h * 0.26f, Offset(cx + pw * 0.26f, h * 0.56f), style = Stroke(3f))
            drawCircle(Color.White, h * 0.07f, Offset(cx - pw * 0.14f, h * 0.42f))
            drawCircle(Color.White, h * 0.07f, Offset(cx + pw * 0.08f, h * 0.42f))
        }
        ModeIllustrationKind.PASS_PLAY -> {
            val topW = w * 0.54f
            val botW = w * 0.84f
            val topY = h * 0.40f
            val botY = h * 0.90f
            val boardPath = Path().apply {
                moveTo(cx - topW * 0.5f, topY)
                lineTo(cx + topW * 0.5f, topY)
                lineTo(cx + botW * 0.5f, botY)
                lineTo(cx - botW * 0.5f, botY)
                close()
            }
            drawPath(boardPath, Color(0xFF0C4A6E))
            val innerBoard = Path().apply {
                moveTo(cx - topW * 0.46f, topY + 2f)
                lineTo(cx + topW * 0.46f, topY + 2f)
                lineTo(cx + botW * 0.46f, botY - 4f)
                lineTo(cx - botW * 0.46f, botY - 4f)
                close()
            }
            drawPath(innerBoard, Color.White)
            drawCircle(LudoColors.Green, h * 0.11f, Offset(cx - botW * 0.24f, h * 0.74f))
            drawCircle(LudoColors.Red, h * 0.11f, Offset(cx + botW * 0.24f, h * 0.74f))
            drawIllustrated3DPawn(Offset(cx - topW * 0.26f, h * 0.54f), h * 0.42f, 0f, LudoColors.YellowLight, LudoColors.Yellow, LudoColors.YellowDark)
            drawIllustrated3DPawn(Offset(cx + topW * 0.26f, h * 0.54f), h * 0.42f, 0f, LudoColors.BlueLight, LudoColors.Blue, LudoColors.BlueDark)
            drawIllustrated3DPawn(Offset(cx - botW * 0.24f, h * 0.82f), h * 0.52f, 0f, LudoColors.GreenLight, LudoColors.Green, LudoColors.GreenDark)
            drawIllustrated3DPawn(Offset(cx + botW * 0.24f, h * 0.82f), h * 0.52f, 0f, LudoColors.RedLight, LudoColors.Red, LudoColors.RedDark)
        }
        ModeIllustrationKind.WIFI -> {
            val signalOrigin = Offset(cx, h * 0.74f)
            listOf(0.62f, 0.44f, 0.26f).forEach { rf ->
                val rad = h * rf
                drawArc(
                    color = Color.White.copy(alpha = 0.92f),
                    startAngle = 215f,
                    sweepAngle = 110f,
                    useCenter = false,
                    topLeft = Offset(signalOrigin.x - rad, signalOrigin.y - rad),
                    size = Size(rad * 2, rad * 2),
                    style = Stroke(width = h * 0.085f, cap = StrokeCap.Round),
                )
            }
            drawCircle(Color(0xFFFFF59D), h * 0.10f, signalOrigin)
            drawIllustrated3DPawn(Offset(cx - h * 0.62f, h * 0.90f), h * 0.56f, -8f, LudoColors.BlueLight, LudoColors.Blue, LudoColors.BlueDark)
            drawIllustrated3DPawn(Offset(cx + h * 0.62f, h * 0.90f), h * 0.56f, 8f, LudoColors.GreenLight, LudoColors.Green, LudoColors.GreenDark)
        }
        ModeIllustrationKind.BLUETOOTH -> {
            val sc = Offset(cx, h * 0.50f)
            val sr = h * 0.40f
            drawCircle(Color.White.copy(alpha = 0.16f), sr * 1.25f, sc)
            drawCircle(
                brush = Brush.radialGradient(listOf(Color(0xFF60A5FA), Color(0xFF1D4ED8), Color(0xFF1E3A8A))),
                radius = sr,
                center = sc,
            )
            drawCircle(Color.White, sr, sc, style = Stroke(2.5f))
            val btPath = Path().apply {
                moveTo(sc.x - sr * 0.26f, sc.y - sr * 0.30f)
                lineTo(sc.x + sr * 0.28f, sc.y + sr * 0.28f)
                lineTo(sc.x, sc.y + sr * 0.56f)
                lineTo(sc.x, sc.y - sr * 0.56f)
                lineTo(sc.x + sr * 0.28f, sc.y - sr * 0.28f)
                lineTo(sc.x - sr * 0.26f, sc.y + sr * 0.30f)
            }
            drawPath(btPath, Color.White, style = Stroke(width = h * 0.075f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

// =================================================================== Bottom 3D Docked Navigation Bar (4 Unique Non-Overlapping Tabs)

enum class BottomNavTab { HOME, STATS, RULES, SETTINGS }

@Composable
fun Royal3DBottomNavBar(
    activeTab: BottomNavTab,
    homeLabel: String,
    statsLabel: String,
    rulesLabel: String,
    settingsLabel: String,
    onSelect: (BottomNavTab) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(64.dp)
            .shadow(10.dp)
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF1D63D8), Color(0xFF0F3E99), Color(0xFF082463)),
                ),
            )
            .border(
                width = 1.5.dp,
                brush = Brush.verticalGradient(listOf(Color(0xFF7DD3FC), Color(0xFF1E3A8A))),
                shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp),
            )
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        BottomDockItem(
            tab = BottomNavTab.HOME,
            label = homeLabel,
            selected = activeTab == BottomNavTab.HOME,
            onClick = { onSelect(BottomNavTab.HOME) },
        )
        BottomDockItem(
            tab = BottomNavTab.STATS,
            label = statsLabel,
            selected = activeTab == BottomNavTab.STATS,
            onClick = { onSelect(BottomNavTab.STATS) },
        )
        BottomDockItem(
            tab = BottomNavTab.RULES,
            label = rulesLabel,
            selected = activeTab == BottomNavTab.RULES,
            onClick = { onSelect(BottomNavTab.RULES) },
        )
        BottomDockItem(
            tab = BottomNavTab.SETTINGS,
            label = settingsLabel,
            selected = activeTab == BottomNavTab.SETTINGS,
            onClick = { onSelect(BottomNavTab.SETTINGS) },
        )
    }
}

@Composable
private fun RowScope.BottomDockItem(
    tab: BottomNavTab,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val itemShape = RoundedCornerShape(14.dp)
    Column(
        Modifier
            .weight(1f)
            .fillMaxHeight()
            .clip(itemShape)
            .background(
                if (selected) {
                    Brush.verticalGradient(listOf(Color(0xFF38BDF8), Color(0xFF0284C7), Color(0xFF0369A1)))
                } else {
                    Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent))
                },
            )
            .then(
                if (selected) Modifier.border(1.5.dp, Color(0xFFBAE6FD), itemShape) else Modifier,
            )
            .clickable(onClick = onClick)
            .padding(vertical = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Canvas(Modifier.size(28.dp)) {
            val w = size.width
            val h = size.height
            when (tab) {
                BottomNavTab.HOME -> {
                    drawRoundRect(Color(0xFFE0F2FE), Offset(w * 0.22f, h * 0.44f), Size(w * 0.56f, h * 0.46f), CornerRadius(4f))
                    drawRoundRect(Color(0xFFB45309), Offset(w * 0.42f, h * 0.60f), Size(w * 0.16f, h * 0.30f), CornerRadius(3f))
                    val roof = Path().apply {
                        moveTo(w * 0.50f, h * 0.10f)
                        lineTo(w * 0.92f, h * 0.48f)
                        lineTo(w * 0.08f, h * 0.48f)
                        close()
                    }
                    drawPath(roof, Brush.verticalGradient(listOf(Color(0xFFFF5252), Color(0xFFD32F2F))))
                    drawPath(roof, Color.White, style = Stroke(2f, join = StrokeJoin.Round))
                }
                BottomNavTab.STATS -> {
                    drawRoundRect(Color(0xFF4ADE80), Offset(w * 0.08f, h * 0.54f), Size(w * 0.26f, h * 0.38f), CornerRadius(3f))
                    drawRoundRect(Color(0xFFFACC15), Offset(w * 0.37f, h * 0.34f), Size(w * 0.26f, h * 0.58f), CornerRadius(3f))
                    drawRoundRect(Color(0xFFFB923C), Offset(w * 0.66f, h * 0.62f), Size(w * 0.26f, h * 0.30f), CornerRadius(3f))
                    drawCircle(Color(0xFFFFF59D), w * 0.10f, Offset(w * 0.50f, h * 0.20f))
                }
                BottomNavTab.RULES -> {
                    val ribL = Path().apply {
                        moveTo(w * 0.42f, h * 0.54f); lineTo(w * 0.26f, h * 0.92f); lineTo(w * 0.46f, h * 0.84f); close()
                    }
                    val ribR = Path().apply {
                        moveTo(w * 0.58f, h * 0.54f); lineTo(w * 0.74f, h * 0.92f); lineTo(w * 0.54f, h * 0.84f); close()
                    }
                    drawPath(ribL, LudoColors.Red)
                    drawPath(ribR, LudoColors.Red)
                    drawCircle(Color(0xFFF59E0B), w * 0.30f, Offset(w * 0.50f, h * 0.38f))
                    drawCircle(Color(0xFFFFF59D), w * 0.18f, Offset(w * 0.50f, h * 0.38f))
                }
                BottomNavTab.SETTINGS -> {
                    drawRoundRect(Color(0xFFFEF3C7), Offset(w * 0.18f, h * 0.44f), Size(w * 0.64f, h * 0.46f), CornerRadius(4f))
                    drawRoundRect(Color(0xFF0284C7), Offset(w * 0.38f, h * 0.58f), Size(w * 0.24f, h * 0.32f), CornerRadius(3f))
                    for (stripe in 0..3) {
                        drawRoundRect(
                            color = if (stripe % 2 == 0) LudoColors.Red else Color.White,
                            topLeft = Offset(w * (0.12f + stripe * 0.19f), h * 0.18f),
                            size = Size(w * 0.19f, h * 0.28f),
                            cornerRadius = CornerRadius(4f),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(2.dp))
        OutlinedGameText(
            text = label,
            fontSize = 10.5.sp,
            fillColor = if (selected) Color(0xFFFFF59D) else Color.White,
            outlineWidthPx = 3f,
            maxLines = 1,
        )
    }
}
