package com.ludu.game.ui

import androidx.annotation.StringRes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.ludu.game.R
import com.ludu.game.data.BoardSkin
import com.ludu.game.engine.PlayerColor

data class BoardPalette(
    val skin: BoardSkin,
    val isDark: Boolean,
    val appBgTop: Color,
    val appBgBottom: Color,
    val cardBg: Color,
    val cardBorder: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val accentGold: Color,
    val boardSurface: Color,
    val boardAltCell: Color,
    val boardLine: Color,
    val boardFrame: Color,
    val yardInner: Color,
    val starColor: Color,
)

object LudoColors {
    val Red = Color(0xFFE53935)
    val RedLight = Color(0xFFFF6F60)
    val RedDark = Color(0xFF9F1212)

    val Green = Color(0xFF2E9E4F)
    val GreenLight = Color(0xFF66D27F)
    val GreenDark = Color(0xFF155D2B)

    val Yellow = Color(0xFFF59E0B)
    val YellowLight = Color(0xFFFCD34D)
    val YellowDark = Color(0xFFB45309)

    val Blue = Color(0xFF1E88E5)
    val BlueLight = Color(0xFF64B5F6)
    val BlueDark = Color(0xFF0D47A1)

    val Gold = Color(0xFFF59E0B)
    val RoyalNavy = Color(0xFF102A43)
    val Emerald = Color(0xFF0F766E)

    fun paletteFor(skin: BoardSkin): BoardPalette = when (skin) {
        BoardSkin.ROYAL_CLASSIC -> BoardPalette(
            skin = skin,
            isDark = false,
            appBgTop = Color(0xFFF6F2E9),
            appBgBottom = Color(0xFFE9E2D2),
            cardBg = Color(0xFFFFFFFF),
            cardBorder = Color(0xFFE2D9C8),
            textPrimary = Color(0xFF102A43),
            textSecondary = Color(0xFF52606D),
            accentGold = Color(0xFFD97706),
            boardSurface = Color(0xFFFFFDF9),
            boardAltCell = Color(0xFFF5F1E8),
            boardLine = Color(0xFFB8B0A2),
            boardFrame = Color(0xFF102A43),
            yardInner = Color(0xFFFFFFFF),
            starColor = Color(0xFF9AA5B1),
        )
        BoardSkin.MIDNIGHT_ARENA -> BoardPalette(
            skin = skin,
            isDark = true,
            appBgTop = Color(0xFF0B132B),
            appBgBottom = Color(0xFF132042),
            cardBg = Color(0xFF1A294B),
            cardBorder = Color(0xFF2B416E),
            textPrimary = Color(0xFFF8FAFC),
            textSecondary = Color(0xFF94A3B8),
            accentGold = Color(0xFFFBBF24),
            boardSurface = Color(0xFF162440),
            boardAltCell = Color(0xFF1D2E50),
            boardLine = Color(0xFF334E7B),
            boardFrame = Color(0xFFD97706),
            yardInner = Color(0xFF0F1B33),
            starColor = Color(0xFF64748B),
        )
        BoardSkin.WOODEN_HERITAGE -> BoardPalette(
            skin = skin,
            isDark = false,
            appBgTop = Color(0xFFF3E4CE),
            appBgBottom = Color(0xFFE3CCA8),
            cardBg = Color(0xFFFFFBF4),
            cardBorder = Color(0xFFD4B58C),
            textPrimary = Color(0xFF3E1F0D),
            textSecondary = Color(0xFF6E472B),
            accentGold = Color(0xFFB45309),
            boardSurface = Color(0xFFFCF3E3),
            boardAltCell = Color(0xFFF3E3C6),
            boardLine = Color(0xFF9C744F),
            boardFrame = Color(0xFF5C3317),
            yardInner = Color(0xFFFFF9EE),
            starColor = Color(0xFF8C6239),
        )
    }
}

val LocalBoardPalette = staticCompositionLocalOf { LudoColors.paletteFor(BoardSkin.ROYAL_CLASSIC) }

val PlayerColor.ui: Color
    get() = when (this) {
        PlayerColor.RED -> LudoColors.Red
        PlayerColor.GREEN -> LudoColors.Green
        PlayerColor.YELLOW -> LudoColors.Yellow
        PlayerColor.BLUE -> LudoColors.Blue
    }

val PlayerColor.uiLight: Color
    get() = when (this) {
        PlayerColor.RED -> LudoColors.RedLight
        PlayerColor.GREEN -> LudoColors.GreenLight
        PlayerColor.YELLOW -> LudoColors.YellowLight
        PlayerColor.BLUE -> LudoColors.BlueLight
    }

val PlayerColor.uiDark: Color
    get() = when (this) {
        PlayerColor.RED -> LudoColors.RedDark
        PlayerColor.GREEN -> LudoColors.GreenDark
        PlayerColor.YELLOW -> LudoColors.YellowDark
        PlayerColor.BLUE -> LudoColors.BlueDark
    }

@get:StringRes
val PlayerColor.label: Int
    get() = when (this) {
        PlayerColor.RED -> R.string.red
        PlayerColor.GREEN -> R.string.green
        PlayerColor.YELLOW -> R.string.yellow
        PlayerColor.BLUE -> R.string.blue
    }

@Composable
fun LudoTheme(
    skin: BoardSkin = BoardSkin.ROYAL_CLASSIC,
    content: @Composable () -> Unit,
) {
    val palette = LudoColors.paletteFor(skin)
    val scheme = if (palette.isDark) {
        darkColorScheme(
            primary = Color(0xFFFBBF24),
            onPrimary = Color(0xFF0B132B),
            secondary = Color(0xFF38BDF8),
            background = palette.appBgTop,
            surface = palette.cardBg,
            onBackground = palette.textPrimary,
            onSurface = palette.textPrimary,
        )
    } else {
        lightColorScheme(
            primary = if (skin == BoardSkin.WOODEN_HERITAGE) Color(0xFF6B3410) else LudoColors.RoyalNavy,
            onPrimary = Color.White,
            secondary = palette.accentGold,
            background = palette.appBgTop,
            surface = palette.cardBg,
            onBackground = palette.textPrimary,
            onSurface = palette.textPrimary,
        )
    }
    CompositionLocalProvider(LocalBoardPalette provides palette) {
        MaterialTheme(
            colorScheme = scheme,
            content = content,
        )
    }
}
