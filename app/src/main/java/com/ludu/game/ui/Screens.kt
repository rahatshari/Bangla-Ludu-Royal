package com.ludu.game.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.LocationOff
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.ludu.game.R
import com.ludu.game.data.BoardSkin
import com.ludu.game.data.Prefs
import com.ludu.game.engine.AiDifficulty
import com.ludu.game.engine.Board
import com.ludu.game.engine.EventType
import com.ludu.game.engine.GameState
import com.ludu.game.engine.Phase
import com.ludu.game.engine.PlayerColor
import com.ludu.game.engine.RegionalRules
import com.ludu.game.engine.RulePreset
import com.ludu.game.engine.RuleSet
import com.ludu.game.net.Seat
import com.ludu.game.net.SeatType
import kotlin.math.ceil

// =================================================================== Shared 3D Royal Widgets & Scaffold

@Composable
fun ScreenScaffold(
    title: String,
    onBack: () -> Unit,
    bottomNavTab: BottomNavTab? = null,
    onBottomNav: ((BottomNavTab) -> Unit)? = null,
    actions: @Composable () -> Unit = {},
    content: @Composable () -> Unit,
) {
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        // Gold-Trimmed 3D Royal Header Ribbon
        Surface(
            color = Color.Transparent,
            modifier = Modifier
                .fillMaxWidth()
                .shadow(8.dp, RoundedCornerShape(bottomStart = 20.dp, bottomEnd = 20.dp))
                .clip(RoundedCornerShape(bottomStart = 20.dp, bottomEnd = 20.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xFF16439C), Color(0xFF0C2766), Color(0xFF071845)),
                    ),
                )
                .border(
                    width = 1.6.dp,
                    brush = Brush.horizontalGradient(listOf(LudoColors.GoldDeep, LudoColors.GoldLight, LudoColors.GoldDeep)),
                    shape = RoundedCornerShape(bottomStart = 20.dp, bottomEnd = 20.dp),
                ),
        ) {
            Row(
                Modifier
                    .widthIn(max = 680.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Royal3DBackButton(onClick = onBack)
                Spacer(Modifier.width(12.dp))
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    OutlinedGameText(
                        text = title,
                        fontSize = 19.sp,
                        fillColor = Color(0xFFFFF59D),
                        outlineColor = Color(0xFF06112B),
                        outlineWidthPx = 6f,
                        textAlign = TextAlign.Start,
                        maxLines = 1,
                    )
                }
                actions()
            }
        }

        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.TopCenter,
        ) {
            Box(Modifier.widthIn(max = 680.dp).fillMaxSize()) {
                content()
            }
        }

        if (bottomNavTab != null && onBottomNav != null) {
            Royal3DBottomNavBar(
                activeTab = bottomNavTab,
                statsLabel = stringResource(R.string.nav_stats),
                rulesLabel = stringResource(R.string.nav_rules),
                homeLabel = stringResource(R.string.nav_home),
                quickLabel = stringResource(R.string.nav_quick),
                settingsLabel = stringResource(R.string.nav_settings),
                onSelect = onBottomNav,
            )
        }
    }
}

@Composable
private fun Royal3DBackButton(onClick: () -> Unit, size: Dp = 40.dp) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        Modifier
            .size(size)
            .shadow(4.dp, shape)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(Color(0xFFFB7185), Color(0xFFE11D48), Color(0xFF9F1239))))
            .border(1.8.dp, Color(0xFFFECDD3), shape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.AutoMirrored.Filled.ArrowBack,
            contentDescription = stringResource(R.string.back),
            tint = Color.White,
            modifier = Modifier.size(size * 0.56f),
        )
    }
}

@Composable
private fun Royal3DChip(
    label: String,
    selected: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(14.dp)
    val bg = if (selected) {
        Brush.verticalGradient(listOf(Color(0xFFFFE066), Color(0xFFF59E0B)))
    } else {
        Brush.verticalGradient(listOf(Color(0xFF1E3A8A), Color(0xFF0F2359)))
    }
    val borderCol = if (selected) Color(0xFFFFFBEB) else Color(0xFF3B82F6).copy(alpha = 0.65f)
    Box(
        Modifier
            .shadow(if (selected) 5.dp else 2.dp, shape)
            .clip(shape)
            .background(bg)
            .border(1.5.dp, borderCol, shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        OutlinedGameText(
            text = label,
            fontSize = 12.5.sp,
            fillColor = if (selected) Color(0xFFFFFBEB) else Color(0xFFE0F2FE),
            outlineColor = if (selected) Color(0xFF78350F) else Color(0xFF06112B),
            outlineWidthPx = 4f,
            maxLines = 1,
        )
    }
}

@Composable
private fun royalTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = Color.White,
    unfocusedTextColor = Color.White,
    focusedContainerColor = Color(0xFF061336),
    unfocusedContainerColor = Color(0xFF061336).copy(alpha = 0.85f),
    focusedBorderColor = LudoColors.GoldLight,
    unfocusedBorderColor = Color(0xFF3B82F6),
    focusedLabelColor = LudoColors.GoldLight,
    unfocusedLabelColor = Color(0xFFBAE6FD),
    cursorColor = LudoColors.GoldLight,
)

@Composable
private fun royalSwitchColors() = SwitchDefaults.colors(
    checkedThumbColor = Color(0xFFFFFBEB),
    checkedTrackColor = Color(0xFF16A34A),
    checkedBorderColor = Color(0xFF86EFAC),
    uncheckedThumbColor = Color(0xFFCBD5E1),
    uncheckedTrackColor = Color(0xFF091945),
    uncheckedBorderColor = Color(0xFF3B82F6),
)

@Composable
private fun ColorDot(color: Color, size: Int = 20) {
    Box(
        Modifier
            .size(size.dp)
            .shadow(2.dp, CircleShape)
            .clip(CircleShape)
            .background(
                Brush.radialGradient(
                    listOf(Color.White.copy(alpha = 0.7f), color),
                ),
            )
            .border(1.8.dp, Color.White, CircleShape),
    )
}

/** Compact dual-color 3D badge illustrating Team 2v2 corner partnership (`RED ↔ YELLOW` or `GREEN ↔ BLUE`). */
@Composable
private fun TeamLinkBadge(color: PlayerColor, label: String, highlighted: Boolean) {
    val palette = LocalBoardPalette.current
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(
                if (highlighted) Color(0xFF071538).copy(alpha = 0.85f) else palette.cardBorder.copy(alpha = 0.35f),
            )
            .border(
                width = 1.dp,
                color = if (highlighted) LudoColors.Gold.copy(alpha = 0.75f) else Color.White.copy(alpha = 0.2f),
                shape = RoundedCornerShape(50),
            )
            .padding(horizontal = 6.dp, vertical = 1.5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Box(Modifier.size(6.5.dp).clip(CircleShape).background(color.ui))
        Text("↔", fontSize = 8.sp, color = LudoColors.GoldLight, lineHeight = 9.sp)
        Box(Modifier.size(6.5.dp).clip(CircleShape).background(color.partner.ui))
        Text(
            label,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.ExtraBold,
            color = if (highlighted) Color(0xFFFFF59D) else palette.textSecondary,
            lineHeight = 11.sp,
        )
    }
}

private fun handleBottomNav(tab: BottomNavTab, vm: GameViewModel) {
    when (tab) {
        BottomNavTab.STATS -> vm.openStats()
        BottomNavTab.RULES -> vm.openRules()
        BottomNavTab.HOME -> vm.goHome()
        BottomNavTab.QUICK -> vm.startQuickRush()
        BottomNavTab.SETTINGS -> vm.openSettings()
    }
}

// =================================================================== Home Screen (Reference 1 Premium 3D Layout)

private enum class HomeModalKind { NONE, FRIENDS, WIFI, BLUETOOTH }

@Composable
fun HomeScreen(
    vm: GameViewModel,
    onHostWifi: () -> Unit,
    onHostBt: () -> Unit,
    onJoinWifi: () -> Unit,
    onJoinBt: () -> Unit,
) {
    val stats = vm.stats
    val bengaliDigits = isBanglaLocale()
    var activeModal by rememberSaveable { mutableStateOf(HomeModalKind.NONE) }

    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        // 1. Top 3D Player Profile, Level Star, XP Progress & Wins/XP Pills
        Royal3DTopHud(
            playerName = vm.playerName,
            playerAvatar = vm.playerAvatar,
            level = stats.level,
            xpInLevel = stats.xpInLevel,
            wins = stats.wins,
            totalXp = stats.xp,
            bengaliDigits = bengaliDigits,
            onProfileClick = vm::openStats,
        )

        // 2. Scrollable 3D Center Arena & 6 Glossy Mode Cards
        Column(
            Modifier
                .weight(1f)
                .widthIn(max = 600.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Center Hero Row: Left Floating 3D Quick Buttons + Bangla Ludu Royal 3D Logo + Right Floating 3D Quick Buttons
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Glossy3DSquareIconButton(
                        kind = QuickIconKind.SETTINGS,
                        contentDescription = stringResource(R.string.settings),
                        onClick = vm::openSettings,
                    )
                    Glossy3DSquareIconButton(
                        kind = QuickIconKind.STATS,
                        contentDescription = stringResource(R.string.stats_title),
                        onClick = vm::openStats,
                    )
                    Glossy3DSquareIconButton(
                        kind = QuickIconKind.RULES,
                        contentDescription = stringResource(R.string.rules),
                        onClick = vm::openRules,
                    )
                }

                BanglaLuduRoyal3DLogo(
                    topRibbonText = stringResource(R.string.brand_title_top),
                    mainLogoText = stringResource(R.string.brand_title_main),
                    modifier = Modifier.weight(1f),
                )

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Glossy3DSquareIconButton(
                        kind = QuickIconKind.THEME_WHEEL,
                        contentDescription = stringResource(R.string.board_skin_label),
                        onClick = vm::cycleBoardSkin,
                    )
                    Glossy3DSquareIconButton(
                        kind = if (vm.soundEnabled) QuickIconKind.SOUND_ON else QuickIconKind.SOUND_OFF,
                        contentDescription = stringResource(R.string.sound_effects),
                        onClick = vm::toggleSoundQuick,
                    )
                    Glossy3DSquareIconButton(
                        kind = QuickIconKind.PLAYERS,
                        contentDescription = stringResource(R.string.mode_card_friends),
                        onClick = { activeModal = HomeModalKind.FRIENDS },
                    )
                }
            }

            // Active Recovery / Reconnect / Saved Local Match 3D Banners
            if (vm.recoverableHostSession != null) {
                HostRecoveryBanner(vm = vm, bengaliDigits = bengaliDigits)
            }
            if (vm.reconnectTarget != null) {
                ReconnectMatchBanner(vm = vm, bengaliDigits = bengaliDigits)
            }
            if (vm.savedMatch != null) {
                SavedLocalMatch3DBanner(vm = vm)
            }

            // 6 Glossy 3D Cushion Game Mode Cards (2x3 Grid matching Reference 1!)
            // Row 1: Play vs Computer | Play with Friends
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Glossy3DModeCard(
                    title = stringResource(R.string.mode_card_computer),
                    kind = ModeIllustrationKind.COMPUTER,
                    topColor = Color(0xFFFDE047),
                    bottomColor = Color(0xFFEAB308),
                    lipColor = Color(0xFFA16207),
                    borderColor = Color(0xFFFEF9C3),
                    textOutlineColor = Color(0xFF422006),
                    onClick = vm::startVsComputer,
                    modifier = Modifier.weight(1f),
                )
                Glossy3DModeCard(
                    title = stringResource(R.string.mode_card_friends),
                    kind = ModeIllustrationKind.FRIENDS,
                    topColor = Color(0xFFF472B6),
                    bottomColor = Color(0xFFDB2777),
                    lipColor = Color(0xFF831843),
                    borderColor = Color(0xFFFBCFE8),
                    textOutlineColor = Color(0xFF500724),
                    onClick = { activeModal = HomeModalKind.FRIENDS },
                    modifier = Modifier.weight(1f),
                )
            }

            // Row 2: Pass & Play | Team Ludo (2v2)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Glossy3DModeCard(
                    title = stringResource(R.string.mode_card_pass_play),
                    kind = ModeIllustrationKind.PASS_PLAY,
                    topColor = Color(0xFF38BDF8),
                    bottomColor = Color(0xFF0284C7),
                    lipColor = Color(0xFF075985),
                    borderColor = Color(0xFFBAE6FD),
                    textOutlineColor = Color(0xFF082F49),
                    onClick = vm::startPassAndPlay,
                    modifier = Modifier.weight(1f),
                )
                Glossy3DModeCard(
                    title = stringResource(R.string.mode_card_team_2v2),
                    kind = ModeIllustrationKind.TEAM_2V2,
                    topColor = Color(0xFF4ADE80),
                    bottomColor = Color(0xFF16A34A),
                    lipColor = Color(0xFF14532D),
                    borderColor = Color(0xFFBBF7D0),
                    textOutlineColor = Color(0xFF052E16),
                    badgeText = "2v2".toLocalizedDigits(bengaliDigits),
                    onClick = vm::startBanglaTeam,
                    modifier = Modifier.weight(1f),
                )
            }

            // Row 3: Wi-Fi / Hotspot Multiplayer | Bluetooth Multiplayer
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Glossy3DModeCard(
                    title = stringResource(R.string.mode_card_wifi),
                    kind = ModeIllustrationKind.WIFI,
                    topColor = Color(0xFFFB923C),
                    bottomColor = Color(0xFFEA580C),
                    lipColor = Color(0xFF9A3412),
                    borderColor = Color(0xFFFED7AA),
                    textOutlineColor = Color(0xFF431407),
                    onClick = { activeModal = HomeModalKind.WIFI },
                    modifier = Modifier.weight(1f),
                )
                Glossy3DModeCard(
                    title = stringResource(R.string.mode_card_bluetooth),
                    kind = ModeIllustrationKind.BLUETOOTH,
                    topColor = Color(0xFFA78BFA),
                    bottomColor = Color(0xFF7C3AED),
                    lipColor = Color(0xFF4C1D95),
                    borderColor = Color(0xFFDDD6FE),
                    textOutlineColor = Color(0xFF2E1065),
                    onClick = { activeModal = HomeModalKind.BLUETOOTH },
                    modifier = Modifier.weight(1f),
                )
            }

            Spacer(Modifier.height(4.dp))
        }

        // 3. Docked 3D Bottom Navigation Bar (Reference 1 Bottom Bar)
        Royal3DBottomNavBar(
            activeTab = BottomNavTab.HOME,
            statsLabel = stringResource(R.string.nav_stats),
            rulesLabel = stringResource(R.string.nav_rules),
            homeLabel = stringResource(R.string.nav_home),
            quickLabel = stringResource(R.string.nav_quick),
            settingsLabel = stringResource(R.string.nav_settings),
            onSelect = { tab -> handleBottomNav(tab, vm) },
        )
    }

    // 3D Mode Selection Sub-Modals
    when (activeModal) {
        HomeModalKind.WIFI -> MultiplayerHub3DDialog(
            title = stringResource(R.string.mp_hub_wifi_title),
            subtitle = stringResource(R.string.join_wifi_help),
            isWifi = true,
            onHost = { activeModal = HomeModalKind.NONE; onHostWifi() },
            onJoin = { activeModal = HomeModalKind.NONE; onJoinWifi() },
            onDismiss = { activeModal = HomeModalKind.NONE },
        )
        HomeModalKind.BLUETOOTH -> MultiplayerHub3DDialog(
            title = stringResource(R.string.mp_hub_bt_title),
            subtitle = stringResource(R.string.bt_help),
            isWifi = false,
            onHost = { activeModal = HomeModalKind.NONE; onHostBt() },
            onJoin = { activeModal = HomeModalKind.NONE; onJoinBt() },
            onDismiss = { activeModal = HomeModalKind.NONE },
        )
        HomeModalKind.FRIENDS -> FriendsHub3DDialog(
            onTeam2v2 = { activeModal = HomeModalKind.NONE; vm.startBanglaTeam() },
            onPassPlay = { activeModal = HomeModalKind.NONE; vm.startPassAndPlay() },
            onWifi = { activeModal = HomeModalKind.WIFI },
            onBluetooth = { activeModal = HomeModalKind.BLUETOOTH },
            onDismiss = { activeModal = HomeModalKind.NONE },
        )
        HomeModalKind.NONE -> {}
    }
}

@Composable
private fun MultiplayerHub3DDialog(
    title: String,
    subtitle: String,
    isWifi: Boolean,
    onHost: () -> Unit,
    onJoin: () -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Royal3DPanel(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 24.dp,
            contentPadding = PaddingValues(18.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    if (isWifi) Icons.Filled.Wifi else Icons.Filled.Bluetooth,
                    contentDescription = null,
                    tint = LudoColors.GoldLight,
                    modifier = Modifier.size(26.dp),
                )
                Spacer(Modifier.width(10.dp))
                OutlinedGameText(
                    text = title,
                    fontSize = 18.sp,
                    fillColor = Color(0xFFFFF59D),
                    textAlign = TextAlign.Start,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Filled.Close, stringResource(R.string.cancel), tint = Color.White)
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                subtitle,
                color = Color(0xFFBAE6FD),
                fontSize = 12.5.sp,
                lineHeight = 17.sp,
            )
            Spacer(Modifier.height(14.dp))
            Glossy3DButton(
                text = stringResource(R.string.mp_create_room),
                onClick = onHost,
                modifier = Modifier.fillMaxWidth(),
                topColor = Color(0xFF4ADE80),
                bottomColor = Color(0xFF16A34A),
                lipColor = Color(0xFF14532D),
                borderColor = Color(0xFFBBF7D0),
                textOutlineColor = Color(0xFF052E16),
                leadingContent = {
                    Icon(
                        if (isWifi) Icons.Filled.WifiTethering else Icons.Filled.Bluetooth,
                        null,
                        tint = Color.White,
                        modifier = Modifier.size(20.dp),
                    )
                },
            )
            Spacer(Modifier.height(10.dp))
            Glossy3DButton(
                text = stringResource(R.string.mp_join_room),
                onClick = onJoin,
                modifier = Modifier.fillMaxWidth(),
                topColor = Color(0xFF38BDF8),
                bottomColor = Color(0xFF0284C7),
                lipColor = Color(0xFF075985),
                borderColor = Color(0xFFBAE6FD),
                textOutlineColor = Color(0xFF082F49),
                leadingContent = {
                    Icon(
                        if (isWifi) Icons.Filled.Wifi else Icons.Filled.Bluetooth,
                        null,
                        tint = Color.White,
                        modifier = Modifier.size(20.dp),
                    )
                },
            )
        }
    }
}

@Composable
private fun FriendsHub3DDialog(
    onTeam2v2: () -> Unit,
    onPassPlay: () -> Unit,
    onWifi: () -> Unit,
    onBluetooth: () -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Royal3DPanel(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 24.dp,
            contentPadding = PaddingValues(18.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                OutlinedGameText(
                    text = stringResource(R.string.mp_hub_friends_title),
                    fontSize = 17.sp,
                    fillColor = Color(0xFFFFF59D),
                    textAlign = TextAlign.Start,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Filled.Close, stringResource(R.string.cancel), tint = Color.White)
                }
            }
            Spacer(Modifier.height(12.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Glossy3DButton(
                    text = stringResource(R.string.mode_card_wifi),
                    onClick = onWifi,
                    modifier = Modifier.fillMaxWidth(),
                    topColor = Color(0xFFFB923C),
                    bottomColor = Color(0xFFEA580C),
                    lipColor = Color(0xFF9A3412),
                    borderColor = Color(0xFFFED7AA),
                    textOutlineColor = Color(0xFF431407),
                )
                Glossy3DButton(
                    text = stringResource(R.string.mode_card_bluetooth),
                    onClick = onBluetooth,
                    modifier = Modifier.fillMaxWidth(),
                    topColor = Color(0xFFA78BFA),
                    bottomColor = Color(0xFF7C3AED),
                    lipColor = Color(0xFF4C1D95),
                    borderColor = Color(0xFFDDD6FE),
                    textOutlineColor = Color(0xFF2E1065),
                )
                Glossy3DButton(
                    text = stringResource(R.string.mode_card_team_2v2),
                    onClick = onTeam2v2,
                    modifier = Modifier.fillMaxWidth(),
                    topColor = Color(0xFF4ADE80),
                    bottomColor = Color(0xFF16A34A),
                    lipColor = Color(0xFF14532D),
                    borderColor = Color(0xFFBBF7D0),
                    textOutlineColor = Color(0xFF052E16),
                )
                Glossy3DButton(
                    text = stringResource(R.string.mode_card_pass_play),
                    onClick = onPassPlay,
                    modifier = Modifier.fillMaxWidth(),
                    topColor = Color(0xFF38BDF8),
                    bottomColor = Color(0xFF0284C7),
                    lipColor = Color(0xFF075985),
                    borderColor = Color(0xFFBAE6FD),
                    textOutlineColor = Color(0xFF082F49),
                )
            }
        }
    }
}

@Composable
private fun SavedLocalMatch3DBanner(vm: GameViewModel) {
    Royal3DPanel(
        modifier = Modifier.fillMaxWidth(),
        topColor = Color(0xFF065F46),
        bottomColor = Color(0xFF064E3B),
        borderColor = Color(0xFF34D399),
        cornerRadius = 18.dp,
        contentPadding = PaddingValues(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                OutlinedGameText(
                    text = stringResource(R.string.resume_game),
                    fontSize = 14.5.sp,
                    fillColor = Color(0xFFA7F3D0),
                    textAlign = TextAlign.Start,
                )
                Text(
                    stringResource(R.string.resume_game_desc),
                    fontSize = 11.5.sp,
                    color = Color(0xFFECFDF5),
                )
            }
            Text(
                stringResource(R.string.discard_saved),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFFFCA5A5),
                modifier = Modifier
                    .clickable(onClick = vm::discardSavedMatch)
                    .padding(horizontal = 6.dp, vertical = 4.dp),
            )
            Glossy3DButton(
                text = stringResource(R.string.resume_play_btn),
                onClick = vm::resumeSavedMatch,
                height = 38.dp,
                fontSize = 13.5.sp,
                cornerRadius = 12.dp,
                modifier = Modifier.width(88.dp),
            )
        }
    }
}

@Composable
private fun ReconnectMatchBanner(vm: GameViewModel, bengaliDigits: Boolean = isBanglaLocale()) {
    val target = vm.reconnectTarget ?: return
    Royal3DPanel(
        modifier = Modifier.fillMaxWidth(),
        topColor = Color(0xFF1E3A8A),
        bottomColor = Color(0xFF0F2359),
        borderColor = Color(0xFF38BDF8),
        cornerRadius = 18.dp,
        contentPadding = PaddingValues(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                OutlinedGameText(
                    text = stringResource(R.string.reconnect_banner_title),
                    fontSize = 14.5.sp,
                    fillColor = Color(0xFFBAE6FD),
                    textAlign = TextAlign.Start,
                )
                Text(
                    stringResource(R.string.reconnect_banner_desc, target.host.toLocalizedDigits(bengaliDigits)),
                    fontSize = 11.5.sp,
                    color = Color(0xFFE0F2FE),
                )
            }
            Text(
                stringResource(R.string.discard_saved),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFFFCA5A5),
                modifier = Modifier
                    .clickable(enabled = !vm.connecting, onClick = vm::dismissReconnectTarget)
                    .padding(horizontal = 6.dp, vertical = 4.dp),
            )
            Glossy3DButton(
                text = stringResource(R.string.reconnect_btn),
                onClick = vm::reconnectToMatch,
                enabled = !vm.connecting,
                topColor = Color(0xFF38BDF8),
                bottomColor = Color(0xFF0284C7),
                lipColor = Color(0xFF075985),
                borderColor = Color(0xFFBAE6FD),
                textOutlineColor = Color(0xFF082F49),
                height = 38.dp,
                fontSize = 12.5.sp,
                cornerRadius = 12.dp,
                modifier = Modifier.width(96.dp),
            )
        }
    }
}

@Composable
private fun HostRecoveryBanner(vm: GameViewModel, bengaliDigits: Boolean = isBanglaLocale()) {
    val snap = vm.recoverableHostSession ?: return
    Royal3DPanel(
        modifier = Modifier.fillMaxWidth(),
        topColor = Color(0xFF78350F),
        bottomColor = Color(0xFF451A03),
        borderColor = LudoColors.GoldLight,
        cornerRadius = 18.dp,
        contentPadding = PaddingValues(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                OutlinedGameText(
                    text = stringResource(R.string.host_recovery_title),
                    fontSize = 14.5.sp,
                    fillColor = Color(0xFFFFF59D),
                    textAlign = TextAlign.Start,
                )
                Text(
                    stringResource(R.string.host_recovery_desc, snap.registry.roomPin.toLocalizedDigits(bengaliDigits)),
                    fontSize = 11.5.sp,
                    color = Color(0xFFFEF3C7),
                )
            }
            Text(
                stringResource(R.string.discard_saved),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFFFCA5A5),
                modifier = Modifier
                    .clickable(onClick = vm::discardHostRecovery)
                    .padding(horizontal = 6.dp, vertical = 4.dp),
            )
            Glossy3DButton(
                text = stringResource(R.string.host_recovery_btn),
                onClick = vm::restoreHostSession,
                topColor = Color(0xFFFDE047),
                bottomColor = Color(0xFFEAB308),
                lipColor = Color(0xFFA16207),
                borderColor = Color(0xFFFEF9C3),
                textOutlineColor = Color(0xFF422006),
                height = 38.dp,
                fontSize = 12.5.sp,
                cornerRadius = 12.dp,
                modifier = Modifier.width(98.dp),
            )
        }
    }
}

@Composable
private fun ConnectedPlayerListSection(
    players: List<ConnectedClientUi>,
    onKick: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        players.forEach { p ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF061336))
                    .border(1.dp, Color(0xFF3B82F6).copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ColorDot(p.color.ui, 16)
                Spacer(Modifier.width(8.dp))
                Text(p.avatar, fontSize = 18.sp)
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(p.name, fontWeight = FontWeight.ExtraBold, fontSize = 13.5.sp, color = Color.White)
                    Text(
                        stringResource(if (p.connected) R.string.status_online else R.string.status_offline_reconnectable),
                        fontSize = 11.sp,
                        color = if (p.connected) Color(0xFF4ADE80) else LudoColors.GoldLight,
                    )
                }
                Glossy3DButton(
                    text = stringResource(R.string.kick_player),
                    onClick = { onKick(p.clientId) },
                    topColor = Color(0xFFFB7185),
                    bottomColor = Color(0xFFE11D48),
                    lipColor = Color(0xFF881337),
                    borderColor = Color(0xFFFECDD3),
                    textOutlineColor = Color(0xFF4C0519),
                    height = 32.dp,
                    fontSize = 11.5.sp,
                    cornerRadius = 10.dp,
                    modifier = Modifier.width(74.dp),
                )
            }
        }
    }
}

// =================================================================== 3D Player Selection & Multiplayer Lobby Screen

@Composable
fun LobbyScreen(vm: GameViewModel, onBackRequest: () -> Unit = vm::goHome) {
    val bengaliDigits = isBanglaLocale()
    val title = when (vm.mode) {
        Mode.LOCAL -> stringResource(R.string.lobby_local)
        Mode.HOST -> stringResource(R.string.lobby_host)
        Mode.CLIENT -> stringResource(R.string.lobby_client)
    }
    ScreenScaffold(title, onBack = onBackRequest) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (vm.mode == Mode.HOST) {
                Royal3DPanel(
                    modifier = Modifier.fillMaxWidth(),
                    borderColor = Color(0xFF38BDF8),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (vm.hostInfo.isEmpty()) {
                            Text(stringResource(R.string.host_starting), color = Color.White, fontWeight = FontWeight.Bold)
                        } else {
                            Text(
                                if (vm.transportKind == TransportKind.WIFI) {
                                    stringResource(R.string.host_wifi_help, vm.hostInfo.toLocalizedDigits(bengaliDigits))
                                } else {
                                    stringResource(R.string.host_bt_help, vm.hostInfo)
                                },
                                color = Color(0xFFE0F2FE),
                                fontSize = 13.sp,
                            )
                        }
                        if (vm.transportKind == TransportKind.WIFI && vm.roomPin.isNotEmpty()) {
                            // 3D Golden Vault PIN Plaque
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(Brush.horizontalGradient(listOf(Color(0xFF451A03), Color(0xFF78350F), Color(0xFF451A03))))
                                    .border(1.8.dp, LudoColors.GoldLight, RoundedCornerShape(16.dp))
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Filled.Lock, null, tint = LudoColors.GoldLight, modifier = Modifier.size(22.dp))
                                Spacer(Modifier.width(8.dp))
                                Column(Modifier.weight(1f)) {
                                    OutlinedGameText(
                                        text = stringResource(R.string.room_pin_label),
                                        fontSize = 13.sp,
                                        fillColor = Color(0xFFFFF59D),
                                        textAlign = TextAlign.Start,
                                    )
                                    Text(stringResource(R.string.room_pin_share_hint), fontSize = 11.sp, color = Color(0xFFFEF3C7))
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                    vm.roomPin.toLocalizedDigits(bengaliDigits).forEach { ch ->
                                        Box(
                                            Modifier
                                                .size(34.dp, 40.dp)
                                                .clip(RoundedCornerShape(9.dp))
                                                .background(Color(0xFF091533))
                                                .border(1.5.dp, LudoColors.Gold, RoundedCornerShape(9.dp)),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            OutlinedGameText(
                                                text = ch.toString(),
                                                fontSize = 19.sp,
                                                fillColor = Color(0xFFFFF59D),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        OutlinedGameText(
                            text = stringResource(R.string.connected_count, vm.connectedCount).toLocalizedDigits(bengaliDigits),
                            fontSize = 13.5.sp,
                            fillColor = Color(0xFF7DD3FC),
                            textAlign = TextAlign.Start,
                        )
                        if (vm.connectedPlayers.isNotEmpty()) {
                            HorizontalDivider(color = Color.White.copy(alpha = 0.16f))
                            Text(
                                stringResource(R.string.connected_players_title),
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = LudoColors.GoldLight,
                            )
                            ConnectedPlayerListSection(
                                players = vm.connectedPlayers,
                                onKick = vm::kickPlayer,
                            )
                        }
                    }
                }
            }

            if (vm.mode != Mode.CLIENT) {
                OutlinedGameText(
                    text = stringResource(R.string.preset_label),
                    fontSize = 13.5.sp,
                    fillColor = Color(0xFFBAE6FD),
                    textAlign = TextAlign.Start,
                )
                Row(
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val presets = listOf(
                        RulePreset.BANGLA_TEAM to R.string.preset_bangla_team,
                        RulePreset.QUICK_RUSH to R.string.preset_quick,
                        RulePreset.CLASSIC_SOLO to R.string.preset_classic,
                        RulePreset.HARDCORE_REGIONAL to R.string.preset_hardcore,
                    )
                    presets.forEach { (preset, labelRes) ->
                        Royal3DChip(
                            label = stringResource(labelRes),
                            selected = vm.rules == preset.toRuleSet(),
                            onClick = { vm.applyPreset(preset) },
                        )
                    }
                }
            }

            // Team 2v2 Partnership 3D Panel
            Royal3DPanel(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.rule_team_play),
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp),
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.5.sp,
                        color = Color.White,
                    )
                    Switch(
                        checked = vm.rules.teamPlay,
                        enabled = vm.mode != Mode.CLIENT,
                        onCheckedChange = { vm.updateRules(vm.rules.copy(teamPlay = it)) },
                        colors = royalSwitchColors(),
                    )
                }
                if (vm.rules.teamPlay) {
                    Spacer(Modifier.height(6.dp))
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        TeamLinkBadge(PlayerColor.RED, stringResource(R.string.team_a), highlighted = true)
                        TeamLinkBadge(PlayerColor.GREEN, stringResource(R.string.team_b), highlighted = true)
                    }
                }
            }

            if (vm.mode != Mode.CLIENT) {
                Text(
                    stringResource(if (vm.swapSelection != null) R.string.swap_seat_hint else R.string.tap_seat_hint),
                    color = if (vm.swapSelection != null) LudoColors.GoldLight else Color(0xFFBAE6FD),
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.5.sp,
                )
            }

            vm.seats.forEachIndexed { i, seat ->
                SeatRow3D(
                    seat = seat,
                    teamPlay = vm.rules.teamPlay,
                    mine = vm.mode == Mode.CLIENT && seat.type == SeatType.REMOTE && seat.owner == vm.myClientId,
                    swapSelected = vm.swapSelection == i,
                    canEdit = vm.mode != Mode.CLIENT,
                    canKick = vm.mode == Mode.HOST && seat.type == SeatType.REMOTE && seat.owner.isNotEmpty(),
                    clickable = vm.mode != Mode.CLIENT && (vm.swapSelection != null || seat.type != SeatType.REMOTE),
                    onClick = { vm.cycleSeat(i) },
                    onSwap = { vm.onSwapSeatClicked(i) },
                    onKick = { vm.kickPlayer(seat.owner) },
                )
            }

            Glossy3DButton(
                text = stringResource(R.string.rules),
                onClick = vm::openRules,
                modifier = Modifier.fillMaxWidth(),
                topColor = Color(0xFF38BDF8),
                bottomColor = Color(0xFF0284C7),
                lipColor = Color(0xFF075985),
                borderColor = Color(0xFFBAE6FD),
                textOutlineColor = Color(0xFF082F49),
                height = 46.dp,
            )

            if (vm.mode == Mode.CLIENT) {
                Royal3DPanel(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.5.dp, color = LudoColors.GoldLight)
                        Spacer(Modifier.width(10.dp))
                        OutlinedGameText(text = stringResource(R.string.waiting_host), fontSize = 15.sp)
                    }
                }
            } else {
                Glossy3DButton(
                    text = stringResource(R.string.start_game),
                    onClick = vm::startGame,
                    modifier = Modifier.fillMaxWidth(),
                    topColor = Color(0xFF4ADE80),
                    bottomColor = Color(0xFF16A34A),
                    lipColor = Color(0xFF14532D),
                    borderColor = Color(0xFFBBF7D0),
                    textOutlineColor = Color(0xFF052E16),
                    height = 56.dp,
                    fontSize = 19.sp,
                )
            }
        }
    }
}

@Composable
private fun SeatRow3D(
    seat: Seat,
    teamPlay: Boolean,
    mine: Boolean,
    swapSelected: Boolean,
    canEdit: Boolean,
    canKick: Boolean,
    clickable: Boolean,
    onClick: () -> Unit,
    onSwap: () -> Unit,
    onKick: () -> Unit,
) {
    val typeLabel = when (seat.type) {
        SeatType.EMPTY -> R.string.seat_empty
        SeatType.LOCAL -> R.string.seat_local
        SeatType.AI -> R.string.seat_ai
        SeatType.REMOTE -> R.string.seat_remote
    }
    val active = seat.type != SeatType.EMPTY
    val shape = RoundedCornerShape(18.dp)
    val borderColor = when {
        swapSelected -> LudoColors.GoldLight
        mine -> seat.color.uiLight
        active -> seat.color.ui
        else -> Color(0xFF3B82F6).copy(alpha = 0.45f)
    }

    Row(
        Modifier
            .fillMaxWidth()
            .shadow(if (active) 6.dp else 2.dp, shape)
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    if (active) listOf(Color(0xFF173D8C), Color(0xFF0B2259))
                    else listOf(Color(0xFF0B1E4D).copy(alpha = 0.7f), Color(0xFF071336).copy(alpha = 0.7f)),
                ),
            )
            .border(if (swapSelected || mine) 2.5.dp else 1.8.dp, borderColor, shape)
            .then(if (clickable) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 3D Pawn Color Avatar Medallion
        Box(
            Modifier
                .size(46.dp)
                .shadow(4.dp, RoundedCornerShape(13.dp))
                .clip(RoundedCornerShape(13.dp))
                .background(
                    Brush.verticalGradient(
                        if (active) listOf(seat.color.uiLight, seat.color.ui, seat.color.uiDark)
                        else listOf(seat.color.ui.copy(alpha = 0.35f), seat.color.uiDark.copy(alpha = 0.35f)),
                    ),
                )
                .border(2.dp, Color.White.copy(alpha = if (active) 0.9f else 0.4f), RoundedCornerShape(13.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (active) {
                Text(seat.avatar, fontSize = 22.sp)
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            OutlinedGameText(
                text = if (active) seat.name + if (mine) " (${stringResource(R.string.you)})" else "" else stringResource(seat.color.label),
                fontSize = 15.sp,
                fillColor = if (active) Color.White else Color(0xFF94A3B8),
                textAlign = TextAlign.Start,
            )
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (teamPlay) {
                    TeamLinkBadge(
                        color = seat.color,
                        label = stringResource(if (seat.color.teamId == 0) R.string.team_short_a else R.string.team_short_b),
                        highlighted = active,
                    )
                }
                Text(
                    stringResource(typeLabel),
                    color = if (active) Color(0xFFBAE6FD) else Color(0xFF64748B),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        if (canEdit) {
            IconButton(onClick = onSwap) {
                Icon(
                    Icons.Filled.SwapVert,
                    contentDescription = stringResource(R.string.swap_seat),
                    tint = if (swapSelected) LudoColors.GoldLight else Color(0xFFBAE6FD),
                )
            }
        }
        if (canKick) {
            IconButton(onClick = onKick) {
                Icon(
                    Icons.Filled.Close,
                    contentDescription = stringResource(R.string.kick_player),
                    tint = LudoColors.RedLight,
                )
            }
        }
    }
}

// =================================================================== 3D Wi-Fi & Bluetooth Connection Screen

@Composable
fun JoinScreen(vm: GameViewModel, onScanBt: () -> Unit) {
    val wifi = vm.transportKind == TransportKind.WIFI
    ScreenScaffold(
        stringResource(if (wifi) R.string.join_title_wifi else R.string.join_title_bt),
        onBack = vm::goHome,
    ) {
        if (wifi) {
            DisposableEffect(Unit) {
                vm.startLanDiscovery()
                onDispose { vm.stopDiscovery() }
            }
        } else {
            DisposableEffect(Unit) { onDispose { vm.stopDiscovery() } }
        }
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (vm.connecting) {
                Royal3DPanel(modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.5.dp, color = LudoColors.GoldLight)
                        Spacer(Modifier.width(12.dp))
                        OutlinedGameText(text = stringResource(R.string.connecting), fontSize = 15.sp)
                    }
                }
            }
            if (wifi) WifiJoin3D(vm) else BtJoin3D(vm, onScanBt)
        }
    }
}

@Composable
private fun WifiJoin3D(vm: GameViewModel) {
    val bengaliDigits = isBanglaLocale()
    val pinReady = vm.joinPin.length == 4

    if (vm.reconnectTarget != null) {
        ReconnectMatchBanner(vm = vm, bengaliDigits = bengaliDigits)
    }

    Royal3DPanel(modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.join_wifi_help), color = Color(0xFFBAE6FD), fontSize = 13.sp, lineHeight = 18.sp)
        Spacer(Modifier.height(10.dp))

        // 4 Visual 3D Golden PIN Slots
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        ) {
            val localizedPin = vm.joinPin.toLocalizedDigits(bengaliDigits)
            for (idx in 0 until 4) {
                val ch = localizedPin.getOrNull(idx)?.toString() ?: "•"
                val filled = idx < vm.joinPin.length
                Box(
                    Modifier
                        .size(48.dp, 54.dp)
                        .shadow(4.dp, RoundedCornerShape(12.dp))
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF061336))
                        .border(2.dp, if (filled) LudoColors.GoldLight else Color(0xFF3B82F6), RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    OutlinedGameText(
                        text = ch,
                        fontSize = 22.sp,
                        fillColor = if (filled) Color(0xFFFFF59D) else Color(0xFF475569),
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = vm.joinPin,
            onValueChange = vm::updateJoinPin,
            label = { Text(stringResource(R.string.enter_pin_label)) },
            placeholder = { Text("০০০০".toLocalizedDigits(bengaliDigits)) },
            leadingIcon = { Icon(Icons.Filled.Lock, null, tint = LudoColors.GoldLight) },
            supportingText = {
                if (!pinReady) {
                    Text(stringResource(R.string.pin_required_hint), fontSize = 11.5.sp, color = Color(0xFFFDE047))
                }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            colors = royalTextFieldColors(),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth(),
        )

        val gateway = remember { vm.hotspotGateway() }
        if (gateway != null) {
            Spacer(Modifier.height(8.dp))
            Glossy3DButton(
                text = stringResource(R.string.join_hotspot_owner, gateway.toLocalizedDigits(bengaliDigits)),
                onClick = { vm.joinLan(gateway) },
                enabled = !vm.connecting && pinReady,
                modifier = Modifier.fillMaxWidth(),
                topColor = Color(0xFFFB923C),
                bottomColor = Color(0xFFEA580C),
                lipColor = Color(0xFF9A3412),
                borderColor = Color(0xFFFED7AA),
                textOutlineColor = Color(0xFF431407),
            )
        }
    }

    Royal3DPanel(modifier = Modifier.fillMaxWidth(), borderColor = Color(0xFF38BDF8)) {
        OutlinedGameText(
            text = stringResource(R.string.found_games),
            fontSize = 15.sp,
            fillColor = Color(0xFFFFF59D),
            textAlign = TextAlign.Start,
        )
        Spacer(Modifier.height(8.dp))
        if (vm.foundLan.isEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = Color(0xFF38BDF8))
                Spacer(Modifier.width(10.dp))
                Text(stringResource(R.string.searching), color = Color(0xFFBAE6FD), fontSize = 13.sp)
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            vm.foundLan.forEach { h ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF061336))
                        .border(1.5.dp, if (pinReady) LudoColors.Gold else Color(0xFF3B82F6), RoundedCornerShape(14.dp))
                        .clickable(enabled = !vm.connecting) { vm.joinLan(h.host, h.port) }
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.Groups, null, tint = Color(0xFF38BDF8), modifier = Modifier.size(26.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(h.name, fontWeight = FontWeight.ExtraBold, color = Color.White, fontSize = 15.sp)
                        Text(h.host.toLocalizedDigits(bengaliDigits), color = Color(0xFFBAE6FD), fontSize = 12.5.sp)
                    }
                    Icon(
                        Icons.Filled.Lock,
                        null,
                        tint = if (pinReady) Color(0xFF4ADE80) else Color(0xFF94A3B8),
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        HorizontalDivider(color = Color.White.copy(alpha = 0.14f))
        Spacer(Modifier.height(10.dp))
        var ip by rememberSaveable { mutableStateOf("") }
        OutlinedTextField(
            value = ip,
            onValueChange = { ip = it },
            label = { Text(stringResource(R.string.manual_ip)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            colors = royalTextFieldColors(),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(10.dp))
        Glossy3DButton(
            text = stringResource(R.string.connect),
            onClick = { vm.joinLan(ip) },
            enabled = ip.isNotBlank() && pinReady && !vm.connecting,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun BtJoin3D(vm: GameViewModel, onScan: () -> Unit) {
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        vm.refreshBtEnvironmentState()
    }

    Royal3DPanel(modifier = Modifier.fillMaxWidth(), borderColor = Color(0xFFA78BFA)) {
        Text(stringResource(R.string.bt_help), color = Color(0xFFDDD6FE), fontSize = 13.sp, lineHeight = 18.sp)

        if (vm.btLocationOffWarning) {
            Spacer(Modifier.height(10.dp))
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF450A0A))
                    .border(1.5.dp, Color(0xFFFB7185), RoundedCornerShape(14.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.LocationOff, null, tint = Color(0xFFFDA4AF), modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        stringResource(R.string.bt_location_off_warning),
                        color = Color.White,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = 17.sp,
                    )
                }
                Glossy3DButton(
                    text = stringResource(R.string.open_location_settings),
                    onClick = {
                        try {
                            context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                        } catch (_: Exception) {}
                    },
                    topColor = Color(0xFFFB7185),
                    bottomColor = Color(0xFFE11D48),
                    lipColor = Color(0xFF881337),
                    borderColor = Color(0xFFFECDD3),
                    textOutlineColor = Color(0xFF4C0519),
                    height = 42.dp,
                    fontSize = 13.5.sp,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedGameText(
                text = stringResource(R.string.bt_devices),
                fontSize = 15.sp,
                fillColor = Color(0xFFFFF59D),
                textAlign = TextAlign.Start,
                modifier = Modifier.weight(1f),
            )
            Glossy3DButton(
                text = stringResource(R.string.scan),
                onClick = onScan,
                topColor = Color(0xFFA78BFA),
                bottomColor = Color(0xFF7C3AED),
                lipColor = Color(0xFF4C1D95),
                borderColor = Color(0xFFDDD6FE),
                textOutlineColor = Color(0xFF2E1065),
                height = 38.dp,
                fontSize = 13.sp,
                cornerRadius = 12.dp,
                modifier = Modifier.width(126.dp),
            )
        }

        if (vm.btScanning) {
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = Color(0xFFC4B5FD))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.bt_scanning), color = Color(0xFFDDD6FE), fontSize = 12.5.sp)
            }
        }

        Spacer(Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            vm.foundBt.forEach { d ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF061336))
                        .border(1.5.dp, Color(0xFFA78BFA), RoundedCornerShape(14.dp))
                        .clickable(enabled = !vm.connecting) { vm.joinBt(d.address) }
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.Bluetooth, null, tint = Color(0xFF60A5FA), modifier = Modifier.size(24.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(d.name, fontWeight = FontWeight.ExtraBold, color = Color.White, fontSize = 14.5.sp)
                        Text(d.address, color = Color(0xFFBAE6FD), fontSize = 12.sp)
                    }
                    if (d.paired) {
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(50))
                                .background(Color(0xFF1E3A8A))
                                .padding(horizontal = 8.dp, vertical = 3.dp),
                        ) {
                            Text(stringResource(R.string.paired), color = Color(0xFFBAE6FD), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

// =================================================================== Premium 3D 4-Corner Game Arena (Reference 2 Style)

@Composable
fun GameScreen(vm: GameViewModel, onLeaveRequest: () -> Unit) {
    val state = vm.game ?: return
    val seats = vm.gameSeats
    val bengaliDigits = isBanglaLocale()
    var showChatSheet by remember { mutableStateOf(false) }
    var showHostPlayersDialog by remember { mutableStateOf(false) }
    var showPauseDialog by remember { mutableStateOf(false) }

    fun nameOf(i: Int) = seats.getOrNull(i)?.name ?: state.players.getOrNull(i)?.name ?: "?"

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 6.dp, vertical = 4.dp),
    ) {
        val isLandscapeWide = maxWidth > maxHeight * 1.12f
        val isCompact = if (isLandscapeWide) maxHeight < 420.dp else (maxHeight < 700.dp || maxWidth < 360.dp)

        if (isLandscapeWide) {
            val boardSide = minOf(maxHeight - 8.dp, (maxWidth - 20.dp) * 0.55f, 650.dp).coerceAtLeast(160.dp)
            Row(
                Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LudoBoard(
                    state = state,
                    rules = vm.rules,
                    interactive = vm.isMyTurn,
                    onToken = vm::onTokenClicked,
                    modifier = Modifier.size(boardSide),
                )
                Column(
                    Modifier
                        .weight(1f)
                        .widthIn(max = 460.dp)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    GameTopCrestBar3D(
                        vm = vm,
                        compact = isCompact,
                        bengaliDigits = bengaliDigits,
                        onOpenPause = { showPauseDialog = true },
                        onOpenChat = { showChatSheet = true },
                        onOpenHostPlayers = { showHostPlayersDialog = true },
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CornerPlayerPod3D(PlayerColor.RED, state, vm, bengaliDigits, compact = isCompact, modifier = Modifier.weight(1f))
                        CornerPlayerPod3D(PlayerColor.GREEN, state, vm, bengaliDigits, compact = isCompact, modifier = Modifier.weight(1f))
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CornerPlayerPod3D(PlayerColor.BLUE, state, vm, bengaliDigits, compact = isCompact, modifier = Modifier.weight(1f))
                        CornerPlayerPod3D(PlayerColor.YELLOW, state, vm, bengaliDigits, compact = isCompact, modifier = Modifier.weight(1f))
                    }
                    GameControlDock3D(
                        state = state,
                        seats = seats,
                        vm = vm,
                        bengaliDigits = bengaliDigits,
                        compact = isCompact,
                        nameOf = ::nameOf,
                    )
                }
            }
        } else {
            // Portrait Phone / Foldable / Tablet: maximize 3D LudoBoard width while keeping all 4 Gold Player Pods & Control Dock visible
            val reservedVertical = if (isCompact) 232.dp else 266.dp
            val boardSide = minOf(
                maxWidth - 2.dp,
                (maxHeight - reservedVertical).coerceAtLeast(180.dp),
                600.dp,
            )
            val arenaWidth = maxOf(boardSide, minOf(maxWidth, 560.dp))

            Column(
                Modifier
                    .width(arenaWidth)
                    .fillMaxHeight()
                    .align(Alignment.TopCenter),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                GameTopCrestBar3D(
                    vm = vm,
                    compact = isCompact,
                    bengaliDigits = bengaliDigits,
                    onOpenPause = { showPauseDialog = true },
                    onOpenChat = { showChatSheet = true },
                    onOpenHostPlayers = { showHostPlayersDialog = true },
                )

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CornerPlayerPod3D(PlayerColor.RED, state, vm, bengaliDigits, compact = isCompact, modifier = Modifier.weight(1f))
                    CornerPlayerPod3D(PlayerColor.GREEN, state, vm, bengaliDigits, compact = isCompact, modifier = Modifier.weight(1f))
                }

                LudoBoard(
                    state = state,
                    rules = vm.rules,
                    interactive = vm.isMyTurn,
                    onToken = vm::onTokenClicked,
                    modifier = Modifier.size(boardSide),
                )

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CornerPlayerPod3D(PlayerColor.BLUE, state, vm, bengaliDigits, compact = isCompact, modifier = Modifier.weight(1f))
                    CornerPlayerPod3D(PlayerColor.YELLOW, state, vm, bengaliDigits, compact = isCompact, modifier = Modifier.weight(1f))
                }

                GameControlDock3D(
                    state = state,
                    seats = seats,
                    vm = vm,
                    bengaliDigits = bengaliDigits,
                    compact = isCompact,
                    nameOf = ::nameOf,
                )
            }
        }
    }

    if (showPauseDialog) {
        PauseMenu3DDialog(
            vm = vm,
            onResume = { showPauseDialog = false },
            onRules = {
                showPauseDialog = false
                vm.openRules()
            },
            onQuitToHome = {
                showPauseDialog = false
                onLeaveRequest()
            },
        )
    }

    if (showChatSheet) {
        QuickChat3DDialog(
            teamPlay = vm.rules.teamPlay,
            onSend = { emoji, text ->
                vm.sendReaction(emoji, text)
                showChatSheet = false
            },
            onDismiss = { showChatSheet = false },
        )
    }

    if (showHostPlayersDialog && vm.mode == Mode.HOST) {
        Dialog(onDismissRequest = { showHostPlayersDialog = false }) {
            Royal3DPanel(modifier = Modifier.fillMaxWidth(), cornerRadius = 22.dp) {
                OutlinedGameText(
                    text = stringResource(R.string.connected_players_title),
                    fontSize = 18.sp,
                    fillColor = Color(0xFFFFF59D),
                    textAlign = TextAlign.Start,
                )
                Spacer(Modifier.height(10.dp))
                if (vm.transportKind == TransportKind.WIFI && vm.roomPin.isNotEmpty()) {
                    Text(
                        "${stringResource(R.string.room_pin_label)}: ${vm.roomPin.toLocalizedDigits(bengaliDigits)}",
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 15.sp,
                        color = LudoColors.GoldLight,
                    )
                    Spacer(Modifier.height(8.dp))
                }
                ConnectedPlayerListSection(
                    players = vm.connectedPlayers,
                    onKick = { cid ->
                        vm.kickPlayer(cid)
                        if (vm.connectedPlayers.isEmpty()) showHostPlayersDialog = false
                    },
                )
                Spacer(Modifier.height(12.dp))
                Glossy3DButton(
                    text = stringResource(R.string.cancel),
                    onClick = { showHostPlayersDialog = false },
                    modifier = Modifier.fillMaxWidth(),
                    height = 44.dp,
                )
            }
        }
    }

    if (state.phase == Phase.OVER) {
        VictoryPodium3DDialog(
            state = state,
            seats = seats,
            teamPlay = vm.rules.teamPlay,
            bengaliDigits = bengaliDigits,
            nameOf = ::nameOf,
            canRematch = vm.mode != Mode.CLIENT,
            onRematch = vm::rematch,
            onHome = vm::goHome,
        )
    }
}

@Composable
private fun GameTopCrestBar3D(
    vm: GameViewModel,
    compact: Boolean,
    bengaliDigits: Boolean,
    onOpenPause: () -> Unit,
    onOpenChat: () -> Unit,
    onOpenHostPlayers: () -> Unit = {},
) {
    val btnSize = if (compact) 35.dp else 39.dp
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Brush.verticalGradient(listOf(Color(0xFF17439E), Color(0xFF0A2158))))
            .border(1.4.dp, Brush.horizontalGradient(listOf(LudoColors.GoldDeep, LudoColors.GoldLight, LudoColors.GoldDeep)), RoundedCornerShape(16.dp))
            .padding(horizontal = 8.dp, vertical = if (compact) 4.dp else 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Glossy3DSquareIconButton(
            kind = QuickIconKind.PAUSE,
            contentDescription = stringResource(R.string.pause_menu_title),
            onClick = onOpenPause,
            size = btnSize,
        )

        Column(Modifier.weight(1f)) {
            OutlinedGameText(
                text = stringResource(R.string.app_name),
                fontSize = if (compact) 13.5.sp else 15.sp,
                fillColor = Color(0xFFFFF59D),
                outlineWidthPx = 4.5f,
                textAlign = TextAlign.Start,
                maxLines = 1,
            )
            val modeBadge = buildList {
                if (vm.rules.teamPlay) add("2v2".toLocalizedDigits(bengaliDigits))
                if (vm.rules.quickMode) add(stringResource(R.string.nav_quick))
                if (vm.rules.turnTimerSeconds > 0) {
                    add(stringResource(R.string.timer_seconds, vm.rules.turnTimerSeconds).toLocalizedDigits(bengaliDigits))
                }
            }.joinToString(" · ")
            if (modeBadge.isNotEmpty()) {
                Text(
                    modeBadge,
                    fontSize = 10.sp,
                    color = Color(0xFFBAE6FD),
                    fontWeight = FontWeight.Bold,
                    lineHeight = 11.sp,
                    maxLines = 1,
                )
            }
        }

        if (vm.mode == Mode.HOST && vm.connectedPlayers.isNotEmpty()) {
            Glossy3DSquareIconButton(
                kind = QuickIconKind.PLAYERS,
                contentDescription = stringResource(R.string.connected_players_title),
                onClick = onOpenHostPlayers,
                size = btnSize,
            )
        }
        if (vm.mode == Mode.LOCAL && vm.canUndo) {
            Glossy3DSquareIconButton(
                kind = QuickIconKind.UNDO,
                contentDescription = stringResource(R.string.undo_move),
                onClick = vm::undoLastMove,
                size = btnSize,
            )
        }
        Glossy3DSquareIconButton(
            kind = QuickIconKind.THEME_WHEEL,
            contentDescription = stringResource(R.string.board_skin_label),
            onClick = vm::cycleBoardSkin,
            size = btnSize,
        )
        Glossy3DSquareIconButton(
            kind = if (vm.soundEnabled) QuickIconKind.SOUND_ON else QuickIconKind.SOUND_OFF,
            contentDescription = stringResource(R.string.sound_effects),
            onClick = vm::toggleSoundQuick,
            size = btnSize,
        )
        Glossy3DSquareIconButton(
            kind = QuickIconKind.CHAT,
            contentDescription = stringResource(R.string.quick_chat),
            onClick = onOpenChat,
            size = btnSize,
        )
    }
}

/**
 * Reference 2 Style Gold-Trimmed 3D Corner Player Pod with Framed Avatar, Token Progress Orbs,
 * Integrated 3D Dice Bay, Crown/Capture Counter & Turn Timer!
 */
@Composable
private fun CornerPlayerPod3D(
    cornerColor: PlayerColor,
    state: GameState,
    vm: GameViewModel,
    bengaliDigits: Boolean,
    compact: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val playerIdx = state.players.indexOfFirst { it.color == cornerColor }
    val emptyHeight: Dp = if (compact) 48.dp else 56.dp
    val podShape = RoundedCornerShape(15.dp)

    if (playerIdx < 0) {
        Box(
            modifier
                .height(emptyHeight)
                .clip(podShape)
                .background(Color(0xFF081B4B).copy(alpha = 0.45f))
                .border(1.2.dp, LudoColors.GoldDeep.copy(alpha = 0.35f), podShape),
        )
        return
    }

    val p = state.players[playerIdx]
    val seat = vm.gameSeats.getOrNull(playerIdx)
    val isCurrent = playerIdx == state.current && state.phase != Phase.OVER
    val isPartnerTurn = vm.rules.teamPlay && !isCurrent && state.phase != Phase.OVER &&
        p.color.teamId == state.currentPlayer.color.teamId
    val bubble = vm.chatBubbles[cornerColor]

    val bgBrush = when {
        isCurrent -> Brush.verticalGradient(listOf(Color(0xFF1E56C8), Color(0xFF103282)))
        isPartnerTurn -> Brush.verticalGradient(listOf(Color(0xFF163F99), Color(0xFF0C2563)))
        else -> Brush.verticalGradient(listOf(Color(0xFF112F75), Color(0xFF081A48)))
    }
    val borderBrush = when {
        isCurrent -> Brush.verticalGradient(listOf(Color(0xFF86EFAC), LudoColors.GoldLight, Color(0xFF22C55E)))
        isPartnerTurn -> Brush.verticalGradient(listOf(LudoColors.GoldLight, LudoColors.Gold))
        else -> Brush.verticalGradient(listOf(LudoColors.Gold, LudoColors.GoldDeep))
    }

    Box(modifier) {
        Column(
            Modifier
                .fillMaxWidth()
                .shadow(if (isCurrent) 8.dp else 4.dp, podShape)
                .clip(podShape)
                .background(bgBrush)
                .border(width = if (isCurrent) 2.6.dp else 1.6.dp, brush = borderBrush, shape = podShape)
                .padding(horizontal = 7.dp, vertical = if (compact) 4.dp else 5.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // Framed 3D Avatar Square (Reference 2 style)
                Box(
                    Modifier
                        .size(if (compact) 32.dp else 36.dp)
                        .shadow(3.dp, RoundedCornerShape(9.dp))
                        .clip(RoundedCornerShape(9.dp))
                        .background(Brush.verticalGradient(listOf(cornerColor.uiLight, cornerColor.uiDark)))
                        .border(1.8.dp, Color.White, RoundedCornerShape(9.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(seat?.avatar ?: "🎲", fontSize = if (compact) 15.sp else 17.sp)
                }

                Spacer(Modifier.width(6.dp))

                Column(Modifier.weight(1f)) {
                    OutlinedGameText(
                        text = (seat?.name ?: p.name) + if (vm.mode != Mode.LOCAL && vm.canControl(playerIdx)) " ★" else "",
                        fontSize = if (compact) 11.sp else 12.sp,
                        fillColor = if (isCurrent) Color(0xFFFFF59D) else Color.White,
                        outlineWidthPx = 3.5f,
                        textAlign = TextAlign.Start,
                        maxLines = 1,
                    )
                    Spacer(Modifier.height(2.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        // 4 Glossy 3D Token Status Dots
                        Row(horizontalArrangement = Arrangement.spacedBy(2.5.dp)) {
                            p.tokens.forEach { rel ->
                                val dotCol = when (rel) {
                                    Board.FINISH -> LudoColors.GoldLight
                                    Board.YARD -> Color(0xFF1E3A8A)
                                    else -> cornerColor.uiLight
                                }
                                Box(
                                    Modifier
                                        .size(if (compact) 6.5.dp else 7.5.dp)
                                        .clip(CircleShape)
                                        .background(dotCol)
                                        .border(0.9.dp, Color.White.copy(alpha = 0.85f), CircleShape),
                                )
                            }
                        }
                        if (p.captures > 0) {
                            Text(
                                "👑${p.captures.formatLocalized(bengaliDigits)}",
                                fontSize = 9.5.sp,
                                color = LudoColors.GoldLight,
                                fontWeight = FontWeight.ExtraBold,
                                lineHeight = 10.sp,
                            )
                        } else if (vm.rules.teamPlay) {
                            TeamLinkBadge(
                                color = cornerColor,
                                label = stringResource(if (p.color.teamId == 0) R.string.team_short_a else R.string.team_short_b),
                                highlighted = isCurrent || isPartnerTurn,
                            )
                        }
                    }
                }

                // Integrated Recessed 3D Dice Bay inside the Player Pod (Reference 2 signature element!)
                val podDiceSize = if (compact) 34.dp else 38.dp
                if (isCurrent) {
                    Dice(
                        value = state.dice,
                        rollId = state.rollId,
                        color = cornerColor.ui,
                        enabled = vm.isMyTurn && state.phase == Phase.ROLL,
                        onClick = vm::onRollClicked,
                        size = podDiceSize,
                    )
                } else {
                    Box(
                        Modifier
                            .size(podDiceSize)
                            .clip(RoundedCornerShape(9.dp))
                            .background(Color(0xFF050E29))
                            .border(1.dp, Color(0xFF1E3A8A), RoundedCornerShape(9.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            Modifier
                                .size(podDiceSize * 0.42f)
                                .clip(CircleShape)
                                .background(cornerColor.ui.copy(alpha = 0.35f)),
                        )
                    }
                }
            }

            if (isCurrent && vm.turnTimer.active) {
                TurnCountdownBar3D(
                    timer = vm.turnTimer,
                    bengaliDigits = bengaliDigits,
                    accentColor = Color(0xFF4ADE80),
                    trackColor = Color(0xFF050E29),
                )
            }
        }

        // Comic Speech Bubble Overlay
        AnimatedVisibility(
            visible = bubble != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(2.dp),
        ) {
            if (bubble != null) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = Color.White,
                    border = BorderStroke(1.5.dp, LudoColors.GoldDeep),
                    shadowElevation = 6.dp,
                ) {
                    Row(
                        Modifier.padding(horizontal = 9.dp, vertical = 3.5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (bubble.emoji.isNotEmpty()) Text(bubble.emoji, fontSize = 14.sp)
                        if (bubble.text.isNotEmpty()) {
                            Text(bubble.text, color = Color(0xFF0F172A), fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GameControlDock3D(
    state: GameState,
    seats: List<Seat>,
    vm: GameViewModel,
    bengaliDigits: Boolean,
    compact: Boolean,
    nameOf: (Int) -> String,
) {
    val ev = state.lastEvent
    val eventText = when (ev.type) {
        EventType.CAPTURED -> stringResource(R.string.ev_captured, nameOf(ev.player), nameOf(ev.victim))
        EventType.REACHED_HOME -> stringResource(R.string.ev_home, nameOf(ev.player))
        EventType.RELEASED -> stringResource(R.string.ev_released, nameOf(ev.player))
        EventType.PLAYER_FINISHED -> stringResource(R.string.ev_finished, nameOf(ev.player))
        EventType.NO_MOVE -> stringResource(R.string.ev_no_move, nameOf(ev.player), ev.dice).toLocalizedDigits(bengaliDigits)
        EventType.THREE_SIXES -> stringResource(R.string.ev_three_sixes, nameOf(ev.player))
        else -> null
    }
    val canMovePartnerNow = vm.rules.teamPlay && state.movable.any { it.player != state.current }
    val turnText = when {
        state.phase == Phase.OVER -> stringResource(R.string.game_over)
        vm.isMyTurn && state.phase == Phase.ROLL -> stringResource(R.string.your_turn_roll)
        vm.isMyTurn && canMovePartnerNow -> stringResource(R.string.your_turn_move_partner)
        vm.isMyTurn -> stringResource(R.string.your_turn_move)
        vm.mode == Mode.LOCAL || seats.getOrNull(state.current)?.type == SeatType.AI ->
            stringResource(R.string.turn_of, nameOf(state.current))
        else -> stringResource(R.string.waiting_for, nameOf(state.current))
    }

    val dockShape = RoundedCornerShape(18.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .shadow(8.dp, dockShape)
            .clip(dockShape)
            .background(Brush.verticalGradient(listOf(Color(0xFF153E90), Color(0xFF081B4B))))
            .border(2.dp, Brush.horizontalGradient(listOf(LudoColors.Gold, state.currentPlayer.color.uiLight, LudoColors.Gold)), dockShape)
            .padding(horizontal = if (compact) 10.dp else 12.dp, vertical = if (compact) 5.dp else 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ColorDot(state.currentPlayer.color.ui, 13)
                OutlinedGameText(
                    text = turnText,
                    fontSize = if (compact) 13.sp else 14.5.sp,
                    fillColor = Color(0xFFFFF59D),
                    outlineWidthPx = 4f,
                    textAlign = TextAlign.Start,
                    maxLines = 1,
                )
                if (state.consecutiveSixes > 0) {
                    Text(
                        "🔥${"6×${state.consecutiveSixes}".toLocalizedDigits(bengaliDigits)}",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color(0xFFFB923C),
                    )
                }
            }
            if (eventText != null) {
                Text(
                    eventText,
                    fontSize = if (compact) 10.5.sp else 11.5.sp,
                    color = Color(0xFFBAE6FD),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (state.diceHistory.isNotEmpty()) {
                Spacer(Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.dice_history), fontSize = 10.sp, color = Color(0xFF93C5FD))
                    state.diceHistory.takeLast(6).forEach { d ->
                        Box(
                            Modifier
                                .size(if (compact) 16.dp else 18.dp)
                                .clip(RoundedCornerShape(5.dp))
                                .background(if (d == 6) Color(0xFF78350F) else Color(0xFF061336))
                                .border(1.dp, if (d == 6) LudoColors.GoldLight else Color(0xFF1D4ED8), RoundedCornerShape(5.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                d.formatLocalized(bengaliDigits),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (d == 6) Color(0xFFFFF59D) else Color.White,
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.width(8.dp))
        Dice(
            value = state.dice,
            rollId = state.rollId,
            color = state.players[if (state.phase == Phase.MOVE) state.current else ev.player.coerceAtLeast(0)].color.ui,
            enabled = vm.isMyTurn && state.phase == Phase.ROLL,
            onClick = vm::onRollClicked,
            size = if (compact) 50.dp else 56.dp,
        )
    }
}

@Composable
private fun TurnCountdownBar3D(
    timer: TurnTimerState,
    bengaliDigits: Boolean,
    accentColor: Color,
    trackColor: Color,
) {
    val animFrac = remember { Animatable(timer.initialFraction) }
    LaunchedEffect(timer.epoch, timer.paused, timer.active) {
        if (!timer.active || timer.totalMs <= 0L) {
            animFrac.snapTo(0f)
            return@LaunchedEffect
        }
        animFrac.snapTo(timer.initialFraction)
        if (!timer.paused && timer.remainingAtStartMs > 0L) {
            animFrac.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = timer.remainingAtStartMs.toInt(), easing = LinearEasing),
            )
        }
    }

    val secondsLeft by remember(timer.totalMs) {
        derivedStateOf {
            ceil((animFrac.value * timer.totalMs) / 1000.0).toInt().coerceAtLeast(0)
        }
    }
    val urgent = secondsLeft in 1..5
    val barColor = if (urgent) LudoColors.RedLight else accentColor

    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Canvas(
            Modifier
                .weight(1f)
                .height(4.5.dp)
                .clip(RoundedCornerShape(50)),
        ) {
            val frac = animFrac.value.coerceIn(0f, 1f)
            val cr = CornerRadius(size.height / 2f, size.height / 2f)
            drawRoundRect(color = trackColor, size = size, cornerRadius = cr)
            if (frac > 0f) {
                drawRoundRect(
                    color = barColor,
                    size = Size(size.width * frac, size.height),
                    cornerRadius = cr,
                )
            }
        }
        Text(
            text = stringResource(R.string.timer_seconds, secondsLeft).toLocalizedDigits(bengaliDigits),
            fontSize = 9.5.sp,
            fontWeight = FontWeight.ExtraBold,
            color = barColor,
            lineHeight = 10.sp,
        )
    }
}

// =================================================================== 3D Pause Menu, Quick Chat, Victory Podium & Leave Dialogs

@Composable
private fun PauseMenu3DDialog(
    vm: GameViewModel,
    onResume: () -> Unit,
    onRules: () -> Unit,
    onQuitToHome: () -> Unit,
) {
    Dialog(onDismissRequest = onResume) {
        Royal3DPanel(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 24.dp,
            contentPadding = PaddingValues(20.dp),
        ) {
            Column(
                Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedGameText(
                    text = "⏸  ${stringResource(R.string.pause_menu_title)}",
                    fontSize = 22.sp,
                    fillColor = Color(0xFFFFF59D),
                )
                HorizontalDivider(color = Color.White.copy(alpha = 0.16f))

                RuleSwitch3D(stringResource(R.string.sound_effects), vm.soundEnabled, true, vm::updateSound)
                RuleSwitch3D(stringResource(R.string.haptic_vibration), vm.hapticsEnabled, true, vm::updateHaptics)

                HorizontalDivider(color = Color.White.copy(alpha = 0.16f))

                Glossy3DButton(
                    text = stringResource(R.string.pause_resume),
                    onClick = onResume,
                    modifier = Modifier.fillMaxWidth(),
                    topColor = Color(0xFF4ADE80),
                    bottomColor = Color(0xFF16A34A),
                    lipColor = Color(0xFF14532D),
                    borderColor = Color(0xFFBBF7D0),
                    textOutlineColor = Color(0xFF052E16),
                )
                Glossy3DButton(
                    text = stringResource(R.string.pause_rules),
                    onClick = onRules,
                    modifier = Modifier.fillMaxWidth(),
                    topColor = Color(0xFF38BDF8),
                    bottomColor = Color(0xFF0284C7),
                    lipColor = Color(0xFF075985),
                    borderColor = Color(0xFFBAE6FD),
                    textOutlineColor = Color(0xFF082F49),
                )
                Glossy3DButton(
                    text = stringResource(R.string.pause_quit),
                    onClick = onQuitToHome,
                    modifier = Modifier.fillMaxWidth(),
                    topColor = Color(0xFFFB7185),
                    bottomColor = Color(0xFFE11D48),
                    lipColor = Color(0xFF881337),
                    borderColor = Color(0xFFFECDD3),
                    textOutlineColor = Color(0xFF4C0519),
                )
            }
        }
    }
}

@Composable
private fun QuickChat3DDialog(
    teamPlay: Boolean,
    onSend: (emoji: String, text: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val emojis = listOf("😂", "🔥", "👏", "😱", "😎", "🎯", "🤝", "🎉")
    val phrases = buildList {
        if (teamPlay) add("🤝" to stringResource(R.string.chat_partner_move))
        add("⏳" to stringResource(R.string.chat_hurry))
        add("🔥" to stringResource(R.string.chat_nice))
        add("😱" to stringResource(R.string.chat_oh_no))
        add("😎" to stringResource(R.string.chat_gg))
        if (teamPlay) add("🙏" to stringResource(R.string.chat_thanks))
    }

    Dialog(onDismissRequest = onDismiss) {
        Royal3DPanel(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 24.dp,
            contentPadding = PaddingValues(18.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                OutlinedGameText(
                    text = stringResource(R.string.quick_chat),
                    fontSize = 18.sp,
                    fillColor = Color(0xFFFFF59D),
                    textAlign = TextAlign.Start,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Filled.Close, stringResource(R.string.cancel), tint = Color.White)
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                emojis.forEach { em ->
                    Box(
                        Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF061336))
                            .border(1.5.dp, LudoColors.Gold, CircleShape)
                            .clickable { onSend(em, "") },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(em, fontSize = 22.sp)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                phrases.forEach { (em, txt) ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF061336))
                            .border(1.2.dp, Color(0xFF38BDF8).copy(alpha = 0.65f), RoundedCornerShape(12.dp))
                            .clickable { onSend(em, txt) }
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(txt, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun VictoryPodium3DDialog(
    state: GameState,
    seats: List<Seat>,
    teamPlay: Boolean,
    bengaliDigits: Boolean,
    nameOf: (Int) -> String,
    canRematch: Boolean,
    onRematch: () -> Unit,
    onHome: () -> Unit,
) {
    Dialog(onDismissRequest = {}) {
        Box(
            Modifier
                .fillMaxWidth()
                .shadow(16.dp, RoundedCornerShape(26.dp))
                .clip(RoundedCornerShape(26.dp))
                .background(Brush.verticalGradient(listOf(Color(0xFF1A47A6), Color(0xFF0B2259), Color(0xFF061336))))
                .border(2.8.dp, Brush.verticalGradient(listOf(LudoColors.GoldLight, LudoColors.Gold, LudoColors.GoldDeep)), RoundedCornerShape(26.dp)),
        ) {
            ConfettiOverlay(Modifier.matchParentSize())
            Column(
                Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // 3D Crown Trophy Crest
                Box(
                    Modifier
                        .size(72.dp)
                        .shadow(8.dp, CircleShape)
                        .clip(CircleShape)
                        .background(Brush.radialGradient(listOf(Color(0xFFFFF59D), Color(0xFFF59E0B), Color(0xFFB45309))))
                        .border(2.5.dp, Color.White, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("🏆", fontSize = 38.sp)
                }

                OutlinedGameText(
                    text = stringResource(R.string.game_over),
                    fontSize = 25.sp,
                    fillColor = Color(0xFFFFF59D),
                    outlineWidthPx = 7f,
                )

                if (teamPlay && state.ranking.size >= 2) {
                    val w0 = state.ranking[0]
                    val w1 = state.ranking[1]
                    OutlinedGameText(
                        text = stringResource(R.string.winning_team, nameOf(w0), nameOf(w1)),
                        fontSize = 15.5.sp,
                        fillColor = Color(0xFF86EFAC),
                    )
                } else if (state.ranking.isNotEmpty()) {
                    OutlinedGameText(
                        text = stringResource(R.string.winner_solo, nameOf(state.ranking[0])),
                        fontSize = 16.5.sp,
                        fillColor = Color(0xFF86EFAC),
                    )
                }

                HorizontalDivider(color = Color.White.copy(alpha = 0.18f))

                state.ranking.forEachIndexed { rank, pIdx ->
                    val pl = state.players[pIdx]
                    val isWinner = if (teamPlay) rank < 2 else rank == 0
                    val medal = when {
                        isWinner -> "🥇"
                        rank == 1 -> "🥈"
                        rank == 2 -> "🥉"
                        else -> "${(rank + 1).formatLocalized(bengaliDigits)}."
                    }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (isWinner) Color(0xFF78350F).copy(alpha = 0.55f) else Color(0xFF061336).copy(alpha = 0.7f))
                            .border(
                                width = if (isWinner) 1.8.dp else 1.dp,
                                color = if (isWinner) LudoColors.GoldLight else Color(0xFF1E3A8A),
                                shape = RoundedCornerShape(14.dp),
                            )
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(medal, fontSize = 20.sp, modifier = Modifier.width(32.dp))
                        Text(seats.getOrNull(pIdx)?.avatar ?: "🎲", fontSize = 19.sp)
                        Spacer(Modifier.width(8.dp))
                        ColorDot(pl.color.ui, 16)
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            OutlinedGameText(
                                text = nameOf(pIdx),
                                fontSize = 14.5.sp,
                                fillColor = if (isWinner) Color(0xFFFFF59D) else Color.White,
                                textAlign = TextAlign.Start,
                            )
                            Text(
                                stringResource(R.string.match_summary_stats, pl.captures, pl.sixes).toLocalizedDigits(bengaliDigits),
                                fontSize = 11.5.sp,
                                color = Color(0xFFBAE6FD),
                            )
                        }
                    }
                }

                Spacer(Modifier.height(4.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Glossy3DButton(
                        text = stringResource(R.string.home),
                        onClick = onHome,
                        modifier = Modifier.weight(1f),
                        topColor = Color(0xFF38BDF8),
                        bottomColor = Color(0xFF0284C7),
                        lipColor = Color(0xFF075985),
                        borderColor = Color(0xFFBAE6FD),
                        textOutlineColor = Color(0xFF082F49),
                        height = 48.dp,
                        fontSize = 14.5.sp,
                    )
                    if (canRematch) {
                        Glossy3DButton(
                            text = stringResource(R.string.rematch),
                            onClick = onRematch,
                            modifier = Modifier.weight(1f),
                            topColor = Color(0xFF4ADE80),
                            bottomColor = Color(0xFF16A34A),
                            lipColor = Color(0xFF14532D),
                            borderColor = Color(0xFFBBF7D0),
                            textOutlineColor = Color(0xFF052E16),
                            height = 48.dp,
                            fontSize = 14.5.sp,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun LeaveDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    titleRes: Int = R.string.leave_title,
    msgRes: Int = R.string.leave_msg,
) {
    Dialog(onDismissRequest = onDismiss) {
        Royal3DPanel(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 24.dp,
            contentPadding = PaddingValues(20.dp),
        ) {
            OutlinedGameText(
                text = stringResource(titleRes),
                fontSize = 20.sp,
                fillColor = Color(0xFFFFF59D),
                textAlign = TextAlign.Start,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(msgRes),
                color = Color(0xFFE0F2FE),
                fontSize = 13.5.sp,
                lineHeight = 19.sp,
            )
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Glossy3DButton(
                    text = stringResource(R.string.cancel),
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                    topColor = Color(0xFF38BDF8),
                    bottomColor = Color(0xFF0284C7),
                    lipColor = Color(0xFF075985),
                    borderColor = Color(0xFFBAE6FD),
                    textOutlineColor = Color(0xFF082F49),
                    height = 46.dp,
                )
                Glossy3DButton(
                    text = stringResource(R.string.leave),
                    onClick = onConfirm,
                    modifier = Modifier.weight(1f),
                    topColor = Color(0xFFFB7185),
                    bottomColor = Color(0xFFE11D48),
                    lipColor = Color(0xFF881337),
                    borderColor = Color(0xFFFECDD3),
                    textOutlineColor = Color(0xFF4C0519),
                    height = 46.dp,
                )
            }
        }
    }
}

// =================================================================== 3D Profile & Statistics Screen

@Composable
fun StatsScreen(vm: GameViewModel) {
    val st = vm.stats
    val bengaliDigits = isBanglaLocale()

    ScreenScaffold(
        title = stringResource(R.string.stats_title),
        onBack = vm::goHome,
        bottomNavTab = BottomNavTab.STATS,
        onBottomNav = { handleBottomNav(it, vm) },
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Royal3DPanel(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        Modifier
                            .size(78.dp)
                            .shadow(8.dp, RoundedCornerShape(22.dp))
                            .clip(RoundedCornerShape(22.dp))
                            .background(Brush.verticalGradient(listOf(Color(0xFFE0F2FE), Color(0xFF60A5FA))))
                            .border(3.dp, LudoColors.GoldLight, RoundedCornerShape(22.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(vm.playerAvatar, fontSize = 42.sp)
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedGameText(text = vm.playerName, fontSize = 22.sp, fillColor = Color.White)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "${stringResource(R.string.level_badge, st.level)}  ·  ${stringResource(R.string.xp_progress, st.xpInLevel)}".toLocalizedDigits(bengaliDigits),
                        fontSize = 13.sp,
                        color = LudoColors.GoldLight,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    Spacer(Modifier.height(8.dp))
                    // Glossy 3D Orange XP Bar
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(14.dp)
                            .clip(RoundedCornerShape(50))
                            .background(Color(0xFF050E29))
                            .border(1.2.dp, Color(0xFF1D4ED8), RoundedCornerShape(50))
                            .padding(2.dp),
                    ) {
                        val frac = (st.xpInLevel / 150f).coerceIn(0.05f, 1f)
                        Box(
                            Modifier
                                .fillMaxWidth(frac)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(50))
                                .background(Brush.horizontalGradient(listOf(Color(0xFFFDE047), Color(0xFFF97316)))),
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    OutlinedGameText(
                        text = stringResource(R.string.choose_avatar),
                        fontSize = 13.5.sp,
                        fillColor = Color(0xFFBAE6FD),
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Prefs.AVATARS.forEach { av ->
                            val selected = vm.playerAvatar == av
                            Box(
                                Modifier
                                    .size(46.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (selected) Color(0xFF78350F) else Color(0xFF061336))
                                    .border(if (selected) 2.5.dp else 1.dp, if (selected) LudoColors.GoldLight else Color(0xFF1D4ED8), RoundedCornerShape(14.dp))
                                    .clickable { vm.updatePlayerAvatar(av) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(av, fontSize = 23.sp)
                            }
                        }
                    }
                }
            }

            val statItems = listOf(
                stringResource(R.string.stat_matches) to st.gamesPlayed.formatLocalized(bengaliDigits),
                stringResource(R.string.stat_wins) to st.wins.formatLocalized(bengaliDigits),
                stringResource(R.string.stat_team_wins) to st.teamWins.formatLocalized(bengaliDigits),
                stringResource(R.string.stat_win_rate) to "${st.winRatePercent.formatLocalized(bengaliDigits)}%",
                stringResource(R.string.stat_captures) to "${st.totalCaptures.formatLocalized(bengaliDigits)} ⚔️",
                stringResource(R.string.stat_sixes) to "${st.totalSixes.formatLocalized(bengaliDigits)} 🎲",
                stringResource(R.string.stat_best_streak) to "${st.bestStreak.formatLocalized(bengaliDigits)} 🔥",
            )
            statItems.chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    pair.forEach { (label, value) ->
                        Royal3DPanel(
                            modifier = Modifier.weight(1f),
                            cornerRadius = 16.dp,
                            contentPadding = PaddingValues(14.dp),
                        ) {
                            OutlinedGameText(
                                text = value,
                                fontSize = 23.sp,
                                fillColor = Color(0xFFFFF59D),
                                textAlign = TextAlign.Start,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(label, fontSize = 12.5.sp, color = Color(0xFFBAE6FD), fontWeight = FontWeight.SemiBold)
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }

            Glossy3DButton(
                text = stringResource(R.string.reset_stats),
                onClick = vm::resetStats,
                modifier = Modifier.fillMaxWidth(),
                topColor = Color(0xFFFB7185),
                bottomColor = Color(0xFFE11D48),
                lipColor = Color(0xFF881337),
                borderColor = Color(0xFFFECDD3),
                textOutlineColor = Color(0xFF4C0519),
                height = 46.dp,
            )
        }
    }
}

// =================================================================== 3D Rules Screen

@Composable
fun RulesScreen(vm: GameViewModel) {
    val r = vm.rules
    val editable = vm.canEditRules
    fun set(f: (RuleSet) -> RuleSet) {
        if (editable) vm.updateRules(f(r))
    }
    val bengali = isBanglaLocale()

    ScreenScaffold(
        title = stringResource(R.string.rules_title),
        onBack = vm::closeRules,
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!editable) {
                Royal3DPanel(modifier = Modifier.fillMaxWidth(), borderColor = LudoColors.GoldLight) {
                    Text(
                        stringResource(R.string.rules_readonly),
                        color = Color(0xFFFFF59D),
                        fontWeight = FontWeight.Bold,
                    )
                }
            } else {
                Royal3DPanel(modifier = Modifier.fillMaxWidth()) {
                    OutlinedGameText(
                        text = stringResource(R.string.preset_label),
                        fontSize = 14.5.sp,
                        fillColor = Color(0xFFFFF59D),
                        textAlign = TextAlign.Start,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf(
                            RulePreset.BANGLA_TEAM to R.string.preset_bangla_team,
                            RulePreset.QUICK_RUSH to R.string.preset_quick,
                            RulePreset.CLASSIC_SOLO to R.string.preset_classic,
                            RulePreset.HARDCORE_REGIONAL to R.string.preset_hardcore,
                        ).forEach { (preset, labelRes) ->
                            Royal3DChip(
                                label = stringResource(labelRes),
                                selected = r == preset.toRuleSet(),
                                onClick = { vm.applyPreset(preset) },
                            )
                        }
                    }
                }
            }

            Royal3DPanel(modifier = Modifier.fillMaxWidth()) {
                OutlinedGameText(
                    text = stringResource(R.string.regional_rules),
                    fontSize = 16.5.sp,
                    fillColor = Color(0xFFFFF59D),
                    textAlign = TextAlign.Start,
                )
                Spacer(Modifier.height(6.dp))
                RuleSwitch3D(stringResource(R.string.rule_team_play), r.teamPlay, editable) { v -> set { it.copy(teamPlay = v) } }
                RuleSwitch3D(stringResource(R.string.rule_partner_shared), r.partnerSharedControl, editable && r.teamPlay) { v ->
                    set { it.copy(partnerSharedControl = v) }
                }
                RegionalRules.all.forEach { hook ->
                    RuleSwitch3D(if (bengali) hook.nameBn else hook.nameEn, hook.id in r.customRules, editable) { v ->
                        set { it.copy(customRules = if (v) it.customRules + hook.id else it.customRules - hook.id) }
                    }
                }
            }

            Royal3DPanel(modifier = Modifier.fillMaxWidth()) {
                OutlinedGameText(
                    text = stringResource(R.string.modern_rules_section),
                    fontSize = 16.5.sp,
                    fillColor = Color(0xFFFFF59D),
                    textAlign = TextAlign.Start,
                )
                Spacer(Modifier.height(6.dp))
                RuleSwitch3D(stringResource(R.string.rule_quick_mode), r.quickMode, editable) { v -> set { it.copy(quickMode = v) } }
                RuleSwitch3D(stringResource(R.string.rule_start_one_out), r.startWithOneOut, editable) { v -> set { it.copy(startWithOneOut = v) } }
                Spacer(Modifier.height(6.dp))
                Text(stringResource(R.string.rule_turn_timer), fontWeight = FontWeight.Bold, color = Color(0xFFBAE6FD), fontSize = 13.5.sp)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0, 15, 30, 45).forEach { sec ->
                        val lbl = if (sec == 0) {
                            stringResource(R.string.timer_off)
                        } else {
                            stringResource(R.string.timer_seconds, sec).toLocalizedDigits(bengali)
                        }
                        Royal3DChip(
                            label = lbl,
                            selected = r.turnTimerSeconds == sec,
                            enabled = editable,
                            onClick = { set { it.copy(turnTimerSeconds = sec) } },
                        )
                    }
                }
            }

            Royal3DPanel(modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.rule_release), fontWeight = FontWeight.Bold, color = Color(0xFFBAE6FD), fontSize = 13.5.sp)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (1..6).forEach { v ->
                        Royal3DChip(
                            label = v.formatLocalized(bengali),
                            selected = v in r.releaseValues,
                            enabled = editable,
                            onClick = {
                                set {
                                    val s = if (v in it.releaseValues) it.releaseValues - v else it.releaseValues + v
                                    if (s.isEmpty()) it else it.copy(releaseValues = s)
                                }
                            },
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                HorizontalDivider(color = Color.White.copy(alpha = 0.14f))
                RuleSwitch3D(stringResource(R.string.rule_six_extra), r.sixGivesExtraTurn, editable) { v -> set { it.copy(sixGivesExtraTurn = v) } }
                Spacer(Modifier.height(4.dp))
                Text(stringResource(R.string.rule_max_sixes), fontWeight = FontWeight.Bold, color = Color(0xFFBAE6FD), fontSize = 13.5.sp)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0, 2, 3, 4).forEach { v ->
                        Royal3DChip(
                            label = if (v == 0) stringResource(R.string.rule_max_sixes_off) else v.formatLocalized(bengali),
                            selected = r.maxConsecutiveSixes == v,
                            enabled = editable,
                            onClick = { set { it.copy(maxConsecutiveSixes = v) } },
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                HorizontalDivider(color = Color.White.copy(alpha = 0.14f))
                RuleSwitch3D(stringResource(R.string.rule_capture_extra), r.captureGivesExtraTurn, editable) { v -> set { it.copy(captureGivesExtraTurn = v) } }
                RuleSwitch3D(stringResource(R.string.rule_home_extra), r.homeGivesExtraTurn, editable) { v -> set { it.copy(homeGivesExtraTurn = v) } }
                RuleSwitch3D(stringResource(R.string.rule_safe), r.safeSquares, editable) { v -> set { it.copy(safeSquares = v) } }
                RuleSwitch3D(stringResource(R.string.rule_star_safe), r.starSquaresSafe, editable && r.safeSquares) { v -> set { it.copy(starSquaresSafe = v) } }
                RuleSwitch3D(stringResource(R.string.rule_blockade), r.blockadeEnabled, editable) { v -> set { it.copy(blockadeEnabled = v) } }
                RuleSwitch3D(stringResource(R.string.rule_double_safe), r.doubleIsSafe, editable) { v -> set { it.copy(doubleIsSafe = v) } }
                RuleSwitch3D(stringResource(R.string.rule_must_capture), r.mustCaptureToEnterHome, editable) { v -> set { it.copy(mustCaptureToEnterHome = v) } }
                RuleSwitch3D(stringResource(R.string.rule_exact), r.exactRollToFinish, editable) { v -> set { it.copy(exactRollToFinish = v) } }
            }

            if (editable) {
                Glossy3DButton(
                    text = stringResource(R.string.reset_defaults),
                    onClick = vm::resetRules,
                    modifier = Modifier.fillMaxWidth(),
                    topColor = Color(0xFFFB923C),
                    bottomColor = Color(0xFFEA580C),
                    lipColor = Color(0xFF9A3412),
                    borderColor = Color(0xFFFED7AA),
                    textOutlineColor = Color(0xFF431407),
                    height = 48.dp,
                )
            }
        }
    }
}

@Composable
private fun RuleSwitch3D(title: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            modifier = Modifier
                .weight(1f)
                .padding(end = 10.dp),
            color = Color.White,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Medium,
            lineHeight = 18.sp,
        )
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            enabled = enabled,
            colors = royalSwitchColors(),
        )
    }
}

// =================================================================== 3D Settings Screen

@Composable
fun SettingsScreen(vm: GameViewModel, currentLanguage: String, onLanguage: (String) -> Unit) {
    ScreenScaffold(
        title = stringResource(R.string.settings),
        onBack = vm::goHome,
        bottomNavTab = BottomNavTab.SETTINGS,
        onBottomNav = { handleBottomNav(it, vm) },
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Royal3DPanel(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = vm.playerName,
                    onValueChange = { vm.updatePlayerName(it.take(16)) },
                    label = { Text(stringResource(R.string.your_name)) },
                    singleLine = true,
                    colors = royalTextFieldColors(),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                )

                Spacer(Modifier.height(14.dp))
                OutlinedGameText(
                    text = stringResource(R.string.board_skin_label),
                    fontSize = 15.sp,
                    fillColor = Color(0xFFFFF59D),
                    textAlign = TextAlign.Start,
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(
                        BoardSkin.ROYAL_CLASSIC to R.string.skin_royal,
                        BoardSkin.MIDNIGHT_ARENA to R.string.skin_midnight,
                        BoardSkin.WOODEN_HERITAGE to R.string.skin_wooden,
                    ).forEach { (skin, labelRes) ->
                        Royal3DChip(
                            label = stringResource(labelRes),
                            selected = vm.boardSkin == skin,
                            onClick = { vm.updateBoardSkin(skin) },
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))
                OutlinedGameText(
                    text = stringResource(R.string.ai_difficulty_label),
                    fontSize = 15.sp,
                    fillColor = Color(0xFFFFF59D),
                    textAlign = TextAlign.Start,
                )
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        AiDifficulty.EASY to R.string.ai_easy,
                        AiDifficulty.MEDIUM to R.string.ai_medium,
                        AiDifficulty.HARD to R.string.ai_hard,
                    ).forEach { (diff, labelRes) ->
                        Royal3DChip(
                            label = stringResource(labelRes),
                            selected = vm.aiDifficulty == diff,
                            onClick = { vm.updateAiDifficulty(diff) },
                        )
                    }
                }
            }

            Royal3DPanel(modifier = Modifier.fillMaxWidth()) {
                RuleSwitch3D(stringResource(R.string.sound_effects), vm.soundEnabled, true, vm::updateSound)
                RuleSwitch3D(stringResource(R.string.haptic_vibration), vm.hapticsEnabled, true, vm::updateHaptics)
                RuleSwitch3D(stringResource(R.string.auto_move), vm.autoMove, true, vm::updateAutoMove)
            }

            Royal3DPanel(modifier = Modifier.fillMaxWidth()) {
                OutlinedGameText(
                    text = stringResource(R.string.language),
                    fontSize = 15.sp,
                    fillColor = Color(0xFFFFF59D),
                    textAlign = TextAlign.Start,
                )
                Spacer(Modifier.height(6.dp))
                val effectiveLang = currentLanguage.ifEmpty { "bn" }
                listOf("bn" to "বাংলা (ডিফল্ট)", "en" to "English", "" to stringResource(R.string.lang_system)).forEach { (tag, label) ->
                    val isSelected = if (tag == "bn") (currentLanguage == "bn" || effectiveLang == "bn" && currentLanguage.isNotEmpty()) else currentLanguage == tag
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onLanguage(tag) }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = isSelected,
                            onClick = { onLanguage(tag) },
                            colors = RadioButtonDefaults.colors(
                                selectedColor = LudoColors.GoldLight,
                                unselectedColor = Color(0xFF93C5FD),
                            ),
                        )
                        Text(label, color = Color.White, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            var confirmClearData by remember { mutableStateOf(false) }
            Royal3DPanel(modifier = Modifier.fillMaxWidth(), borderColor = Color(0xFFFB7185)) {
                OutlinedGameText(
                    text = stringResource(R.string.clear_local_data_section),
                    fontSize = 15.sp,
                    fillColor = Color(0xFFFECDD3),
                    textAlign = TextAlign.Start,
                )
                Spacer(Modifier.height(8.dp))
                Glossy3DButton(
                    text = stringResource(R.string.clear_local_data_btn),
                    onClick = { confirmClearData = true },
                    modifier = Modifier.fillMaxWidth(),
                    topColor = Color(0xFFFB7185),
                    bottomColor = Color(0xFFE11D48),
                    lipColor = Color(0xFF881337),
                    borderColor = Color(0xFFFECDD3),
                    textOutlineColor = Color(0xFF4C0519),
                    height = 46.dp,
                    fontSize = 13.5.sp,
                )
            }

            if (confirmClearData) {
                Dialog(onDismissRequest = { confirmClearData = false }) {
                    Royal3DPanel(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 24.dp,
                        contentPadding = PaddingValues(20.dp),
                    ) {
                        OutlinedGameText(
                            text = stringResource(R.string.clear_local_data_title),
                            fontSize = 19.sp,
                            fillColor = Color(0xFFFFF59D),
                            textAlign = TextAlign.Start,
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(stringResource(R.string.clear_local_data_msg), color = Color(0xFFE0F2FE), fontSize = 13.5.sp)
                        Spacer(Modifier.height(16.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Glossy3DButton(
                                text = stringResource(R.string.cancel),
                                onClick = { confirmClearData = false },
                                modifier = Modifier.weight(1f),
                                topColor = Color(0xFF38BDF8),
                                bottomColor = Color(0xFF0284C7),
                                lipColor = Color(0xFF075985),
                                borderColor = Color(0xFFBAE6FD),
                                textOutlineColor = Color(0xFF082F49),
                                height = 44.dp,
                            )
                            Glossy3DButton(
                                text = stringResource(R.string.clear_local_data_confirm),
                                onClick = {
                                    confirmClearData = false
                                    vm.clearLocalSessionAndMatchData()
                                },
                                modifier = Modifier.weight(1f),
                                topColor = Color(0xFFFB7185),
                                bottomColor = Color(0xFFE11D48),
                                lipColor = Color(0xFF881337),
                                borderColor = Color(0xFFFECDD3),
                                textOutlineColor = Color(0xFF4C0519),
                                height = 44.dp,
                            )
                        }
                    }
                }
            }
        }
    }
}
