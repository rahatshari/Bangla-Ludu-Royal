package com.ludu.game.ui

import androidx.annotation.StringRes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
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
    val appBgMid: Color,
    val appBgBottom: Color,
    val spotlightGlow: Color,
    val cardBg: Color,
    val cardBgBottom: Color,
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
    // Rich, saturated 3D casual game quadrant colors matching Reference Screenshots 1 & 2
    val Red = Color(0xFFE52521)
    val RedLight = Color(0xFFFF6B66)
    val RedDark = Color(0xFF990F0C)

    val Green = Color(0xFF00A651)
    val GreenLight = Color(0xFF4ADE80)
    val GreenDark = Color(0xFF006832)

    val Yellow = Color(0xFFFFCC00)
    val YellowLight = Color(0xFFFFF066)
    val YellowDark = Color(0xFFC68A00)

    val Blue = Color(0xFF0088E8)
    val BlueLight = Color(0xFF56C2FF)
    val BlueDark = Color(0xFF004C99)

    val Gold = Color(0xFFFFC107)
    val GoldLight = Color(0xFFFFE57F)
    val GoldDeep = Color(0xFFD97706)
    val RoyalNavy = Color(0xFF0A2463)
    val RoyalBluePanel = Color(0xFF103F9E)
    val RoyalBlueLight = Color(0xFF2B7FFF)
    val Emerald = Color(0xFF16A34A)
    val Magenta = Color(0xFFE11D74)
    val Violet = Color(0xFF7C3AED)
    val Orange = Color(0xFFF97316)

    fun paletteFor(skin: BoardSkin): BoardPalette = when (skin) {
        // Default: Rich Deep-Blue Textured 3D Arena + Crisp White & Vibrant Quadrant Board (Reference 1 & 2!)
        BoardSkin.ROYAL_CLASSIC -> BoardPalette(
            skin = skin,
            isDark = true,
            appBgTop = Color(0xFF0D3282),
            appBgMid = Color(0xFF0A2668),
            appBgBottom = Color(0xFF05143D),
            spotlightGlow = Color(0xFF1F5CC7),
            cardBg = Color(0xFF113C94),
            cardBgBottom = Color(0xFF092360),
            cardBorder = Color(0xFFFBBF24),
            textPrimary = Color(0xFFFFFFFF),
            textSecondary = Color(0xFFBFDBFE),
            accentGold = Color(0xFFFFD54F),
            boardSurface = Color(0xFFFFFFFF),
            boardAltCell = Color(0xFFF8FAFC),
            boardLine = Color(0xFF94A3B8),
            boardFrame = Color(0xFFF59E0B),
            yardInner = Color(0xFFFFFFFF),
            starColor = Color(0xFF64748B),
        )
        // Midnight Gold 3D Arena: Deep Sapphire-Obsidian + Glowing Dark Board
        BoardSkin.MIDNIGHT_ARENA -> BoardPalette(
            skin = skin,
            isDark = true,
            appBgTop = Color(0xFF0B132B),
            appBgMid = Color(0xFF111E42),
            appBgBottom = Color(0xFF060A18),
            spotlightGlow = Color(0xFF1E3A8A),
            cardBg = Color(0xFF172752),
            cardBgBottom = Color(0xFF0D1736),
            cardBorder = Color(0xFFF59E0B),
            textPrimary = Color(0xFFF8FAFC),
            textSecondary = Color(0xFFA5B4FC),
            accentGold = Color(0xFFFBBF24),
            boardSurface = Color(0xFF152342),
            boardAltCell = Color(0xFF1C2E54),
            boardLine = Color(0xFF3B558C),
            boardFrame = Color(0xFFFFC107),
            yardInner = Color(0xFF0E1830),
            starColor = Color(0xFF94A3B8),
        )
        // Royal Mahogany & Ivory 3D Heritage Arena
        BoardSkin.WOODEN_HERITAGE -> BoardPalette(
            skin = skin,
            isDark = true,
            appBgTop = Color(0xFF3E1F0D),
            appBgMid = Color(0xFF2B1408),
            appBgBottom = Color(0xFF1A0B04),
            spotlightGlow = Color(0xFF6E3818),
            cardBg = Color(0xFF4E2712),
            cardBgBottom = Color(0xFF2E1508),
            cardBorder = Color(0xFFF59E0B),
            textPrimary = Color(0xFFFFFBEB),
            textSecondary = Color(0xFFFDE68A),
            accentGold = Color(0xFFFFCA28),
            boardSurface = Color(0xFFFFF9EE),
            boardAltCell = Color(0xFFF5E6CA),
            boardLine = Color(0xFF9C744F),
            boardFrame = Color(0xFFD97706),
            yardInner = Color(0xFFFFFDF7),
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
    val scheme = darkColorScheme(
        primary = LudoColors.Gold,
        onPrimary = Color(0xFF1E1300),
        secondary = LudoColors.RoyalBlueLight,
        background = palette.appBgTop,
        surface = palette.cardBg,
        onBackground = palette.textPrimary,
        onSurface = palette.textPrimary,
    )
    CompositionLocalProvider(LocalBoardPalette provides palette) {
        MaterialTheme(
            colorScheme = scheme,
            content = content,
        )
    }
}
