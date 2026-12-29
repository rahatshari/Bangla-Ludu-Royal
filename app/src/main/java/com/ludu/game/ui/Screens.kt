package com.ludu.game.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.LocationOff
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NorthEast
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Timer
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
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
import com.ludu.game.engine.EventType
import com.ludu.game.engine.GameState
import com.ludu.game.engine.OfflineVariation
import com.ludu.game.engine.Phase
import com.ludu.game.engine.PlayerColor
import com.ludu.game.engine.RegionalRules
import com.ludu.game.engine.RulePreset
import com.ludu.game.engine.RuleSet
import com.ludu.game.net.Seat
import com.ludu.game.net.SeatType
import com.ludu.game.updater.ApkDownloadManager
import com.ludu.game.updater.ApkDownloadStage
import kotlinx.coroutines.delay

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
        Surface(
            color = Color.Transparent,
            modifier = Modifier
                .fillMaxWidth()
                .shadow(8.dp, RoundedCornerShape(bottomStart = 20.dp, bottomEnd = 20.dp))
                .clip(RoundedCornerShape(bottomStart = 20.dp, bottomEnd = 20.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xFF134E4A), Color(0xFF0A2D38), Color(0xFF042F2E)),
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
                homeLabel = stringResource(R.string.nav_home),
                statsLabel = stringResource(R.string.nav_stats),
                rulesLabel = stringResource(R.string.nav_rules),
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
        BottomNavTab.HOME -> vm.goHome()
        BottomNavTab.STATS -> vm.openStats()
        BottomNavTab.RULES -> vm.openRules()
        BottomNavTab.SETTINGS -> vm.openSettings()
    }
}

// =================================================================== Home Screen (Phase 2.2: Zero Duplicates, 5 Distinct Modes)

private enum class HomeHubModal { NONE, NEARBY_WIFI_BT, WIFI, BLUETOOTH }

@Composable
fun HomeScreen(
    vm: GameViewModel,
    onHostWifi: () -> Unit,
    onHostBt: () -> Unit,
    onJoinWifi: () -> Unit,
    onJoinBt: () -> Unit,
    onOpenOnlineHub: () -> Unit = { vm.openOnlineHub() },
    onHostOnline: () -> Unit = { vm.startHosting(TransportKind.ONLINE) },
    onJoinOnline: () -> Unit = { vm.openJoin(TransportKind.ONLINE) },
) {
    val stats = vm.stats
    val bengaliDigits = isBanglaLocale()
    var activeModal by rememberSaveable { mutableStateOf(HomeHubModal.NONE) }
    var showProfilePopup by rememberSaveable { mutableStateOf(false) }
    var showTeamRulesFromHome by rememberSaveable { mutableStateOf(false) }

    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(
            Modifier
                .weight(1f)
                .widthIn(max = 600.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Top Bar: Sleek Alpona Profile + Level/XP Pill (left) & Trophy Wins Pill (right)
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                AlponaProfileXpPill(
                    playerName = vm.playerName,
                    playerAvatar = vm.playerAvatar,
                    level = stats.level,
                    xpInLevel = stats.xpInLevel,
                    bengaliDigits = bengaliDigits,
                    onClick = { showProfilePopup = true },
                )
                AlponaWinsPill(
                    wins = stats.wins,
                    bengaliDigits = bengaliDigits,
                    onClick = vm::openStats,
                )
            }

            // Hero Brand Logo
            BanglaLuduRoyal3DLogo(
                topRibbonText = stringResource(R.string.brand_title_top),
                mainLogoText = stringResource(R.string.brand_title_main),
            )

            if (vm.apkUpdater.stage == ApkDownloadStage.READY_TO_INSTALL && !vm.apkUpdater.showUpdatePopup) {
                Royal3DPanel(
                    modifier = Modifier.fillMaxWidth(),
                    topColor = Color(0xFF065F46),
                    bottomColor = Color(0xFF064E3B),
                    borderColor = LudoColors.GoldLight,
                    cornerRadius = 18.dp,
                    contentPadding = PaddingValues(12.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.SystemUpdate, null, tint = LudoColors.GoldLight, modifier = Modifier.size(22.dp))
                        Text(
                            stringResource(R.string.apk_manager_section),
                            color = Color.White,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 13.sp,
                            modifier = Modifier.weight(1f),
                        )
                        Glossy3DButton(
                            text = stringResource(R.string.apk_install_btn),
                            onClick = { vm.apkUpdater.installDownloadedApk() },
                            height = 36.dp,
                            fontSize = 12.sp,
                            cornerRadius = 12.dp,
                            modifier = Modifier.width(136.dp),
                        )
                    }
                }
            }

            if (vm.recoverableHostSession != null) {
                HostRecoveryBanner(vm = vm, bengaliDigits = bengaliDigits)
            }
            if (vm.reconnectTarget != null) {
                ReconnectMatchBanner(vm = vm, bengaliDigits = bengaliDigits)
            }
            if (vm.savedMatch != null) {
                SavedLocalMatch3DBanner(vm = vm)
            }

            // Featured Hero Card: Online Multiplayer (Teal-Emerald Alpona + Live Online Count + Voice)
            Glossy3DModeCard(
                title = stringResource(R.string.mode_card_online),
                subtitleText = stringResource(R.string.mode_card_online_sub),
                kind = ModeIllustrationKind.WIFI,
                topColor = Color(0xFF14B8A6),
                bottomColor = Color(0xFF0F766E),
                lipColor = Color(0xFF134E4A),
                borderColor = Color(0xFF99F6E4),
                textOutlineColor = Color(0xFF042F2E),
                badgeText = "🟢 ${vm.onlineFriends.size.formatLocalized(bengaliDigits)} ${stringResource(R.string.online_friends_btn)}",
                horizontalLayout = true,
                onClick = onOpenOnlineHub,
                modifier = Modifier.fillMaxWidth(),
            )

            // Row 1: Computer | Pass & Play (Friends)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Glossy3DModeCard(
                    title = stringResource(R.string.mode_card_computer),
                    kind = ModeIllustrationKind.COMPUTER,
                    topColor = Color(0xFFFBBF24),
                    bottomColor = Color(0xFFD97706),
                    lipColor = Color(0xFF92400E),
                    borderColor = Color(0xFFFEF3C7),
                    textOutlineColor = Color(0xFF451A03),
                    onClick = vm::startVsComputer,
                    modifier = Modifier.weight(1f),
                )
                Glossy3DModeCard(
                    title = stringResource(R.string.mode_card_friends),
                    kind = ModeIllustrationKind.PASS_PLAY,
                    topColor = Color(0xFF38BDF8),
                    bottomColor = Color(0xFF0369A1),
                    lipColor = Color(0xFF0C4A6E),
                    borderColor = Color(0xFFBAE6FD),
                    textOutlineColor = Color(0xFF082F49),
                    onClick = vm::startPassAndPlay,
                    modifier = Modifier.weight(1f),
                )
            }

            // Row 2: Combined Wi-Fi & Bluetooth (Left) | Exclusive Custom Team Ludo 2v2 (Right)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Glossy3DModeCard(
                    title = stringResource(R.string.mode_card_wifi_bt),
                    kind = ModeIllustrationKind.WIFI,
                    topColor = Color(0xFFF97316),
                    bottomColor = Color(0xFFC2410C),
                    lipColor = Color(0xFF7C2D12),
                    borderColor = Color(0xFFFED7AA),
                    textOutlineColor = Color(0xFF431407),
                    onClick = { vm.prepareStandardMultiplayerRules(); activeModal = HomeHubModal.NEARBY_WIFI_BT },
                    modifier = Modifier.weight(1f),
                )
                Glossy3DModeCard(
                    title = stringResource(R.string.mode_card_team_2v2),
                    kind = ModeIllustrationKind.TEAM_2V2,
                    topColor = Color(0xFFB91C1C),
                    bottomColor = Color(0xFF7F1D1D),
                    lipColor = Color(0xFF450A0A),
                    borderColor = Color(0xFFFBBF24),
                    textOutlineColor = Color(0xFF450A0A),
                    badgeText = "★ ${"2v2".toLocalizedDigits(bengaliDigits)}",
                    onClick = vm::startBanglaTeam,
                    modifier = Modifier.weight(1f),
                )
            }

            Spacer(Modifier.height(4.dp))
        }

        Royal3DBottomNavBar(
            activeTab = BottomNavTab.HOME,
            homeLabel = stringResource(R.string.nav_home),
            statsLabel = stringResource(R.string.nav_stats),
            rulesLabel = stringResource(R.string.nav_rules),
            settingsLabel = stringResource(R.string.nav_settings),
            onSelect = { tab -> handleBottomNav(tab, vm) },
        )
    }

    when (activeModal) {
        HomeHubModal.NEARBY_WIFI_BT -> LocalNearbyHub3DDialog(
            onWifi = {
                vm.prepareStandardMultiplayerRules()
                activeModal = HomeHubModal.WIFI
            },
            onBluetooth = {
                vm.prepareStandardMultiplayerRules()
                activeModal = HomeHubModal.BLUETOOTH
            },
            onDismiss = { activeModal = HomeHubModal.NONE },
        )
        HomeHubModal.WIFI -> MultiplayerHub3DDialog(
            title = stringResource(R.string.mp_hub_wifi_title),
            subtitle = stringResource(R.string.join_wifi_help),
            isWifi = true,
            onHost = { activeModal = HomeHubModal.NONE; onHostWifi() },
            onJoin = { activeModal = HomeHubModal.NONE; onJoinWifi() },
            onDismiss = { activeModal = HomeHubModal.NONE },
        )
        HomeHubModal.BLUETOOTH -> MultiplayerHub3DDialog(
            title = stringResource(R.string.mp_hub_bt_title),
            subtitle = stringResource(R.string.bt_help),
            isWifi = false,
            onHost = { activeModal = HomeHubModal.NONE; onHostBt() },
            onJoin = { activeModal = HomeHubModal.NONE; onJoinBt() },
            onDismiss = { activeModal = HomeHubModal.NONE },
        )
        HomeHubModal.NONE -> {}
    }

    if (showTeamRulesFromHome) {
        TeamLuduRegionalRulesDialog(
            vm = vm,
            editable = true,
            onDismiss = { showTeamRulesFromHome = false },
        )
    }

    if (showProfilePopup) {
        ProfilePopupDialog(
            vm = vm,
            level = stats.level,
            xpInLevel = stats.xpInLevel,
            wins = stats.wins,
            totalXp = stats.xp,
            bengaliDigits = bengaliDigits,
            onViewStats = { showProfilePopup = false; vm.openStats() },
            onDismiss = { showProfilePopup = false },
        )
    }
}

@Composable
private fun AlponaProfileXpPill(
    playerName: String,
    playerAvatar: String,
    level: Int,
    xpInLevel: Int,
    bengaliDigits: Boolean,
    onClick: () -> Unit,
) {
    val xpFrac = (xpInLevel / 100f).coerceIn(0.08f, 1f)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .shadow(6.dp, RoundedCornerShape(999.dp))
            .clip(RoundedCornerShape(999.dp))
            .background(Brush.verticalGradient(listOf(Color(0xFF134E4A), Color(0xFF042F2E))))
            .border(1.6.dp, Color(0xFFFBBF24), RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
            .padding(start = 5.dp, end = 12.dp, top = 5.dp, bottom = 5.dp),
    ) {
        Box(
            Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(Brush.verticalGradient(listOf(Color(0xFFF59E0B), Color(0xFFB45309))))
                .border(2.dp, Color(0xFFFEF08A), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(playerAvatar, fontSize = 18.sp)
        }
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = "$playerName · Lv.${level.formatLocalized(bengaliDigits)}",
                color = Color.White,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 120.dp),
            )
            Box(
                Modifier
                    .width(72.dp)
                    .height(5.dp)
                    .clip(RoundedCornerShape(99.dp))
                    .background(Color.Black.copy(alpha = 0.45f)),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(xpFrac)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(99.dp))
                        .background(Brush.horizontalGradient(listOf(Color(0xFF4ADE80), Color(0xFFFACC15)))),
                )
            }
        }
    }
}

@Composable
private fun AlponaWinsPill(
    wins: Int,
    bengaliDigits: Boolean,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        modifier = Modifier
            .shadow(6.dp, RoundedCornerShape(999.dp))
            .clip(RoundedCornerShape(999.dp))
            .background(Brush.verticalGradient(listOf(Color(0xFF134E4A), Color(0xFF042F2E))))
            .border(1.6.dp, Color(0xFFFBBF24), RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
    ) {
        Text("🏆", fontSize = 14.sp)
        Text(
            text = stringResource(R.string.home_wins_pill, wins.formatLocalized(bengaliDigits)),
            color = Color(0xFFFDE047),
            fontWeight = FontWeight.ExtraBold,
            fontSize = 12.5.sp,
        )
    }
}

@Composable
private fun HomeSectionHeader(
    title: String,
    badge: String,
    vip: Boolean,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = title,
            color = if (vip) Color(0xFFFEF08A) else Color(0xFF99F6E4),
            fontWeight = FontWeight.ExtraBold,
            fontSize = 11.5.sp,
        )
        Box(
            Modifier
                .clip(RoundedCornerShape(99.dp))
                .background(
                    if (vip) Brush.horizontalGradient(listOf(Color(0xFFF59E0B), Color(0xFFEAB308)))
                    else Brush.horizontalGradient(listOf(Color(0x33FFFFFF), Color(0x22FFFFFF))),
                )
                .padding(horizontal = 8.dp, vertical = 2.5.dp),
        ) {
            Text(
                text = badge,
                color = if (vip) Color(0xFF451A03) else Color(0xFFE2E8F0),
                fontWeight = FontWeight.Black,
                fontSize = 10.sp,
            )
        }
    }
}

@Composable
private fun TeamLuduExclusiveAlponaCard(
    bengaliDigits: Boolean,
    onPlayTeam: () -> Unit,
    onMyRules: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .shadow(10.dp, RoundedCornerShape(22.dp))
            .clip(RoundedCornerShape(22.dp))
            .background(Brush.verticalGradient(listOf(Color(0xFF7F1D1D), Color(0xFF450A0A))))
            .border(2.2.dp, Color(0xFFFBBF24), RoundedCornerShape(22.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                OutlinedGameText(
                    text = "👑 ${stringResource(R.string.mode_card_team_2v2)}",
                    fontSize = 16.5.sp,
                    fillColor = Color(0xFFFEF08A),
                    outlineColor = Color(0xFF450A0A),
                    outlineWidthPx = 4.5f,
                    textAlign = TextAlign.Start,
                )
                Text(
                    text = "${stringResource(R.string.team_a)}  •  ${stringResource(R.string.team_b)}",
                    color = Color(0xFFFDE68A),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Box(
                Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFFFBBF24))
                    .padding(horizontal = 9.dp, vertical = 4.dp),
            ) {
                Text(
                    text = "2v2".toLocalizedDigits(bengaliDigits),
                    color = Color(0xFF450A0A),
                    fontWeight = FontWeight.Black,
                    fontSize = 12.sp,
                )
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Glossy3DButton(
                text = stringResource(R.string.team_play_btn),
                onClick = onPlayTeam,
                modifier = Modifier.weight(1.3f),
                topColor = Color(0xFFFDE047),
                bottomColor = Color(0xFFD97706),
                lipColor = Color(0xFF92400E),
                borderColor = Color(0xFFFEF9C3),
                textOutlineColor = Color(0xFF451A03),
                height = 44.dp,
                fontSize = 13.sp,
                cornerRadius = 14.dp,
            )
            Glossy3DButton(
                text = stringResource(R.string.team_my_rules_short),
                onClick = onMyRules,
                modifier = Modifier.weight(1f),
                topColor = Color(0xFF991B1B),
                bottomColor = Color(0xFF7F1D1D),
                lipColor = Color(0xFF450A0A),
                borderColor = Color(0xFFFBBF24),
                textOutlineColor = Color(0xFF450A0A),
                height = 44.dp,
                fontSize = 12.5.sp,
                cornerRadius = 14.dp,
            )
        }
    }
}

/** Dedicated "অনলাইন খেলুন" (Play Online) hub page with side-by-side compact Create Room & Join by Code buttons and spacious live Online Friends list. */
@Composable
fun OnlineHubScreen(vm: GameViewModel) {
    val bengaliDigits = isBanglaLocale()
    var showJoinCodeDialog by rememberSaveable { mutableStateOf(false) }

    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            Modifier
                .widthIn(max = 600.dp)
                .fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 1. Clean single-line top bar: Back + Title + Live Online Count pill
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                IconButton(
                    onClick = vm::goHome,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF134E4A))
                        .border(1.8.dp, LudoColors.GoldLight, CircleShape),
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, tint = Color.White)
                }
                OutlinedGameText(
                    text = stringResource(R.string.online_hub_title),
                    fontSize = 19.sp,
                    fillColor = Color(0xFFFFF59D),
                    textAlign = TextAlign.Start,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color(0xFF042F2E))
                        .border(1.4.dp, if (vm.onlineFriends.isNotEmpty()) Color(0xFF4ADE80) else LudoColors.GoldLight, RoundedCornerShape(999.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Box(
                        Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (vm.onlineFriends.isNotEmpty()) Color(0xFF4ADE80) else Color(0xFF94A3B8)),
                    )
                    Text(
                        text = stringResource(R.string.online_count_badge, vm.onlineFriends.size.formatLocalized(bengaliDigits)),
                        color = if (vm.onlineFriends.isNotEmpty()) Color(0xFF86EFAC) else Color(0xFFCBD5E1),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                }
            }

            if (vm.recoverableHostSession?.onlineRoomCode?.isNotEmpty() == true) {
                HostRecoveryBanner(vm = vm, bengaliDigits = bengaliDigits)
            }
            if (vm.reconnectTarget?.isOnline == true) {
                ReconnectMatchBanner(vm = vm, bengaliDigits = bengaliDigits)
            }

            // 2. Compact Side-by-Side Action Buttons: Create Room | Join by Code
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Glossy3DButton(
                    text = stringResource(R.string.online_create_room_btn),
                    onClick = {
                        vm.prepareStandardMultiplayerRules()
                        vm.startHosting(TransportKind.ONLINE)
                    },
                    topColor = Color(0xFF4ADE80),
                    bottomColor = Color(0xFF16A34A),
                    lipColor = Color(0xFF14532D),
                    borderColor = Color(0xFFBBF7D0),
                    textOutlineColor = Color(0xFF052E16),
                    height = 44.dp,
                    fontSize = 12.5.sp,
                    cornerRadius = 15.dp,
                    modifier = Modifier.weight(1f),
                )
                Glossy3DButton(
                    text = stringResource(R.string.online_code_btn_short),
                    onClick = { showJoinCodeDialog = true },
                    topColor = Color(0xFF38BDF8),
                    bottomColor = Color(0xFF0284C7),
                    lipColor = Color(0xFF075985),
                    borderColor = Color(0xFFBAE6FD),
                    textOutlineColor = Color(0xFF082F49),
                    height = 44.dp,
                    fontSize = 12.5.sp,
                    cornerRadius = 15.dp,
                    modifier = Modifier.weight(1f),
                )
            }

            // 3. Spacious Hero Card: Live Online Friends List with 1-tap Invite
            Royal3DPanel(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                topColor = Color(0xFF134E4A),
                bottomColor = Color(0xFF042F2E),
                borderColor = LudoColors.GoldLight,
                cornerRadius = 22.dp,
                contentPadding = PaddingValues(14.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                        Box(
                            Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(Brush.verticalGradient(listOf(Color(0xFF10B981), Color(0xFF047857))))
                                .border(1.6.dp, Color(0xFF6EE7B7), CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Filled.Groups, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                        }
                        Column {
                            OutlinedGameText(
                                text = stringResource(R.string.online_friends_title),
                                fontSize = 16.sp,
                                fillColor = Color(0xFFFFF59D),
                                textAlign = TextAlign.Start,
                            )
                            Text(
                                text = stringResource(R.string.online_auto_lobby_tip),
                                color = Color(0xFF99F6E4),
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Royal3DChip(
                        label = "↻",
                        selected = false,
                        onClick = vm::refreshOnlineFriends,
                    )
                }

                Spacer(Modifier.height(10.dp))
                HorizontalDivider(color = Color.White.copy(alpha = 0.14f))
                Spacer(Modifier.height(10.dp))

                if (vm.onlineFriends.isEmpty()) {
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(16.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            // Radar-style layered Alpona emblem
                            Box(contentAlignment = Alignment.Center) {
                                Box(
                                    Modifier
                                        .size(104.dp)
                                        .clip(CircleShape)
                                        .border(1.2.dp, LudoColors.GoldLight.copy(alpha = 0.22f), CircleShape),
                                )
                                Box(
                                    Modifier
                                        .size(78.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFF06181F).copy(alpha = 0.65f))
                                        .border(1.5.dp, Color(0xFF2DD4BF).copy(alpha = 0.45f), CircleShape),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(Icons.Filled.Groups, contentDescription = null, tint = Color(0xFF99F6E4), modifier = Modifier.size(36.dp))
                                }
                            }
                            Text(
                                text = stringResource(R.string.online_friends_empty),
                                color = Color(0xFFCCFBF1),
                                fontSize = 13.5.sp,
                                textAlign = TextAlign.Center,
                                lineHeight = 20.sp,
                            )
                        }
                    }
                } else {
                    Column(
                        Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(9.dp),
                    ) {
                        vm.onlineFriends.forEach { friend ->
                            OnlineFriendRowCard(friend = friend, vm = vm)
                        }
                    }
                }
            }
        }
    }

    if (showJoinCodeDialog) {
        OnlineJoinCode3DDialog(
            vm = vm,
            onDismiss = { showJoinCodeDialog = false },
        )
    }
}

@Composable
private fun OnlineFriendRowCard(
    friend: com.ludu.game.net.OnlineFriend,
    vm: GameViewModel,
) {
    val isInGame = friend.status == "IN_GAME"
    val alreadyInvited = friend.uid in vm.recentlyInvitedUids
    val statusColor = when (friend.status) {
        "IN_GAME" -> Color(0xFFF87171)
        "IN_LOBBY" -> Color(0xFFFBBF24)
        else -> Color(0xFF4ADE80)
    }
    val statusTextRes = when (friend.status) {
        "IN_GAME" -> R.string.friend_status_game
        "IN_LOBBY" -> R.string.friend_status_lobby
        else -> R.string.friend_status_online
    }
    Row(
        Modifier
            .fillMaxWidth()
            .shadow(4.dp, RoundedCornerShape(16.dp))
            .clip(RoundedCornerShape(16.dp))
            .background(Brush.horizontalGradient(listOf(Color(0xFF06181F), Color(0xFF0A2D38))))
            .border(1.3.dp, LudoColors.GoldLight.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(contentAlignment = Alignment.BottomEnd) {
            Box(
                Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(Brush.verticalGradient(listOf(Color(0xFF134E4A), Color(0xFF042F2E))))
                    .border(2.dp, LudoColors.GoldLight, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(friend.avatar, fontSize = 22.sp)
            }
            Box(
                Modifier
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(statusColor)
                    .border(1.5.dp, Color(0xFF06181F), CircleShape),
            )
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = friend.name,
                color = Color.White,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(Modifier.size(6.dp).clip(CircleShape).background(statusColor))
                Text(
                    text = stringResource(statusTextRes),
                    color = statusColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
        Royal3DChip(
            label = stringResource(if (alreadyInvited) R.string.invited_btn else R.string.invite_btn),
            selected = !alreadyInvited && !isInGame,
            enabled = !alreadyInvited && !isInGame,
            onClick = { vm.inviteFriend(friend) },
        )
    }
}

@Composable
private fun OnlineJoinCode3DDialog(
    vm: GameViewModel,
    onDismiss: () -> Unit,
) {
    var joinCode by rememberSaveable { mutableStateOf("") }
    Dialog(onDismissRequest = onDismiss) {
        Royal3DPanel(
            modifier = Modifier.fillMaxWidth(),
            topColor = Color(0xFF134E4A),
            bottomColor = Color(0xFF042F2E),
            borderColor = LudoColors.GoldLight,
            cornerRadius = 24.dp,
            contentPadding = PaddingValues(18.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                OutlinedGameText(
                    text = stringResource(R.string.online_join_code_title),
                    fontSize = 17.sp,
                    fillColor = Color(0xFFFFF59D),
                    textAlign = TextAlign.Start,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Filled.Close, contentDescription = null, tint = Color.White)
                }
            }
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = joinCode,
                onValueChange = { joinCode = it.filter { ch -> ch.isDigit() }.take(6) },
                singleLine = true,
                placeholder = { Text(stringResource(R.string.online_room_code_hint), fontSize = 12.5.sp) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedBorderColor = LudoColors.GoldLight,
                    unfocusedBorderColor = Color(0xFF38BDF8),
                    cursorColor = LudoColors.GoldLight,
                ),
            )
            Spacer(Modifier.height(14.dp))
            Glossy3DButton(
                text = stringResource(R.string.online_join_btn),
                enabled = !vm.connecting && joinCode.length in 4..6,
                onClick = {
                    onDismiss()
                    vm.joinOnline(joinCode)
                },
                topColor = Color(0xFF4ADE80),
                bottomColor = Color(0xFF16A34A),
                lipColor = Color(0xFF14532D),
                borderColor = Color(0xFFBBF7D0),
                textOutlineColor = Color(0xFF052E16),
                height = 48.dp,
                fontSize = 15.sp,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** Round circular online friends trigger placed in the top-right corner of the Online Lobby header. */
@Composable
private fun LobbyOnlineFriendsCircleButton(
    onlineCount: Int,
    bengaliDigits: Boolean,
    onClick: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(46.dp)
            .clickable(onClick = onClick),
    ) {
        Box(
            Modifier
                .size(40.dp)
                .shadow(6.dp, CircleShape)
                .clip(CircleShape)
                .background(Brush.verticalGradient(listOf(Color(0xFF10B981), Color(0xFF047857))))
                .border(2.dp, LudoColors.GoldLight, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.Groups, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
        }
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .size(20.dp)
                .clip(CircleShape)
                .background(if (onlineCount > 0) Color(0xFF22C55E) else Color(0xFF475569))
                .border(1.5.dp, Color.White, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = onlineCount.formatLocalized(bengaliDigits),
                color = Color.White,
                fontSize = 9.5.sp,
                fontWeight = FontWeight.ExtraBold,
            )
        }
    }
}

/** Polished PUBG-style slide-out side panel listing online friends with 1-tap Invite buttons (used from Online Lobby). */
@Composable
fun OnlineFriendsSideDrawer(vm: GameViewModel) {
    val bengaliDigits = isBanglaLocale()
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.58f))
            .clickable { vm.showFriendsDrawer = false },
    ) {
        Column(
            Modifier
                .align(Alignment.CenterStart)
                .fillMaxHeight()
                .width(304.dp)
                .shadow(20.dp, RoundedCornerShape(topEnd = 26.dp, bottomEnd = 26.dp))
                .clip(RoundedCornerShape(topEnd = 26.dp, bottomEnd = 26.dp))
                .background(Brush.verticalGradient(listOf(Color(0xFF0F4C5C), Color(0xFF0A2D38), Color(0xFF06181F))))
                .border(2.2.dp, LudoColors.GoldLight, RoundedCornerShape(topEnd = 26.dp, bottomEnd = 26.dp))
                .clickable(enabled = false) {}
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(Brush.verticalGradient(listOf(Color(0xFF10B981), Color(0xFF047857))))
                            .border(1.5.dp, Color(0xFF6EE7B7), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Filled.Groups, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                    Column {
                        OutlinedGameText(
                            text = stringResource(R.string.online_friends_title),
                            fontSize = 14.5.sp,
                            fillColor = Color(0xFFFFF59D),
                            textAlign = TextAlign.Start,
                        )
                        Text(
                            text = stringResource(R.string.online_count_badge, vm.onlineFriends.size.formatLocalized(bengaliDigits)),
                            color = if (vm.onlineFriends.isNotEmpty()) Color(0xFF86EFAC) else Color(0xFFCBD5E1),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Royal3DChip(
                        label = "↻",
                        selected = false,
                        onClick = vm::refreshOnlineFriends,
                    )
                    IconButton(onClick = { vm.showFriendsDrawer = false }, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Filled.Close, contentDescription = null, tint = Color.White)
                    }
                }
            }

            HorizontalDivider(color = LudoColors.GoldLight.copy(alpha = 0.28f))

            if (vm.onlineFriends.isEmpty()) {
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(
                            Modifier
                                .size(56.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF042F2E))
                                .border(1.5.dp, Color(0xFF2DD4BF).copy(alpha = 0.5f), CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Filled.Groups, contentDescription = null, tint = Color(0xFF99F6E4), modifier = Modifier.size(28.dp))
                        }
                        Text(
                            text = stringResource(R.string.online_friends_empty),
                            color = Color(0xFFCCFBF1),
                            fontSize = 13.sp,
                            textAlign = TextAlign.Center,
                            lineHeight = 19.sp,
                        )
                    }
                }
            } else {
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    vm.onlineFriends.forEach { friend ->
                        OnlineFriendRowCard(friend = friend, vm = vm)
                    }
                }
            }
        }
    }
}

/** PUBG-style 10-second live incoming invite overlay with Accept / Decline and countdown progress bar. */
@Composable
fun IncomingInvitePopup(vm: GameViewModel) {
    val inv = vm.incomingInvite ?: return
    val secLeft = vm.inviteSecondsLeft.coerceIn(0, 10)
    val bengaliDigits = isBanglaLocale()
    val frac = (secLeft / 10f).coerceIn(0f, 1f)

    Box(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp, vertical = 14.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        Royal3DPanel(
            modifier = Modifier
                .widthIn(max = 420.dp)
                .fillMaxWidth(),
            topColor = Color(0xFF1E3A8A),
            bottomColor = Color(0xFF0A1D47),
            borderColor = LudoColors.GoldLight,
            cornerRadius = 20.dp,
            contentPadding = PaddingValues(14.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF091533))
                        .border(2.dp, LudoColors.GoldLight, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(inv.fromAvatar, fontSize = 24.sp)
                }
                Column(Modifier.weight(1f)) {
                    OutlinedGameText(
                        text = stringResource(R.string.incoming_invite_title),
                        fontSize = 14.5.sp,
                        fillColor = Color(0xFFFFF59D),
                        textAlign = TextAlign.Start,
                    )
                    Text(
                        text = stringResource(R.string.incoming_invite_msg, inv.fromName),
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (inv.modeLabel.isNotBlank()) {
                        Text(
                            text = "🎲 ${inv.modeLabel}",
                            color = Color(0xFF7DD3FC),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
                Box(
                    Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF78350F))
                        .border(1.5.dp, LudoColors.GoldLight, RoundedCornerShape(10.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = stringResource(R.string.invite_seconds_left, secLeft.formatLocalized(bengaliDigits)),
                        color = Color(0xFFFFF59D),
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 12.5.sp,
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            // Live 10-second shrinking countdown bar
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xFF040D26)),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(frac)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(50))
                        .background(Brush.horizontalGradient(listOf(Color(0xFF4ADE80), Color(0xFFFACC15), Color(0xFFEF4444)))),
                )
            }

            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Glossy3DButton(
                    text = stringResource(R.string.invite_decline_btn),
                    onClick = vm::declineIncomingInvite,
                    modifier = Modifier.weight(1f),
                    topColor = Color(0xFFF87171),
                    bottomColor = Color(0xFFDC2626),
                    lipColor = Color(0xFF991B1B),
                    borderColor = Color(0xFFFECACA),
                    textOutlineColor = Color(0xFF450A0A),
                    height = 44.dp,
                    fontSize = 14.sp,
                )
                Glossy3DButton(
                    text = stringResource(R.string.invite_accept_btn),
                    onClick = vm::acceptIncomingInvite,
                    modifier = Modifier.weight(1f),
                    topColor = Color(0xFF4ADE80),
                    bottomColor = Color(0xFF16A34A),
                    lipColor = Color(0xFF14532D),
                    borderColor = Color(0xFFBBF7D0),
                    textOutlineColor = Color(0xFF052E16),
                    height = 44.dp,
                    fontSize = 14.sp,
                )
            }
        }
    }
}

@Composable
private fun AvatarPickerRow(selectedAvatar: String, onSelect: (String) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Prefs.AVATARS.forEach { av ->
            val selected = selectedAvatar == av
            Box(
                Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(if (selected) Color(0xFF78350F) else Color(0xFF061336))
                    .border(if (selected) 2.5.dp else 1.dp, if (selected) LudoColors.GoldLight else Color(0xFF1D4ED8), CircleShape)
                    .clickable { onSelect(av) },
                contentAlignment = Alignment.Center,
            ) {
                Text(av, fontSize = 22.sp)
            }
        }
    }
}

@Composable
private fun ProfilePopupDialog(
    vm: GameViewModel,
    level: Int,
    xpInLevel: Int,
    wins: Int,
    totalXp: Int,
    bengaliDigits: Boolean,
    onViewStats: () -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Royal3DPanel(modifier = Modifier.fillMaxWidth(), borderColor = LudoColors.GoldLight) {
            OutlinedGameText(
                text = stringResource(R.string.profile_popup_title),
                fontSize = 17.sp,
                fillColor = Color(0xFFFFF59D),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))) {
                Royal3DTopHud(
                    playerName = vm.playerName,
                    playerAvatar = vm.playerAvatar,
                    level = level,
                    xpInLevel = xpInLevel,
                    wins = wins,
                    totalXp = totalXp,
                    bengaliDigits = bengaliDigits,
                )
            }
            Spacer(Modifier.height(12.dp))
            OutlinedGameText(
                text = stringResource(R.string.choose_avatar),
                fontSize = 13.5.sp,
                fillColor = Color(0xFFBAE6FD),
            )
            Spacer(Modifier.height(8.dp))
            AvatarPickerRow(selectedAvatar = vm.playerAvatar, onSelect = vm::updatePlayerAvatar)
            Spacer(Modifier.height(14.dp))
            Glossy3DButton(
                text = stringResource(R.string.profile_view_all_stats),
                onClick = onViewStats,
                modifier = Modifier.fillMaxWidth(),
                height = 46.dp,
            )
            Spacer(Modifier.height(8.dp))
            Glossy3DButton(
                text = stringResource(R.string.profile_close_btn),
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
                topColor = Color(0xFFFB923C),
                bottomColor = Color(0xFFEA580C),
                lipColor = Color(0xFF9A3412),
                borderColor = Color(0xFFFED7AA),
                textOutlineColor = Color(0xFF431407),
                height = 44.dp,
            )
        }
    }
}

/** First-launch, non-dismissable name entry. The player cannot enter the game without a name. */
@Composable
fun InitialNameSetupDialog(vm: GameViewModel) {
    var name by rememberSaveable { mutableStateOf("") }
    var avatar by rememberSaveable { mutableStateOf(vm.playerAvatar) }
    var showError by rememberSaveable { mutableStateOf(false) }
    Dialog(
        onDismissRequest = {},
        properties = androidx.compose.ui.window.DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
        ),
    ) {
        Royal3DPanel(modifier = Modifier.fillMaxWidth(), borderColor = LudoColors.GoldLight) {
            OutlinedGameText(
                text = stringResource(R.string.onboarding_title),
                fontSize = 18.sp,
                fillColor = Color(0xFFFFF59D),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(6.dp))
            Text(
                stringResource(R.string.onboarding_subtitle),
                color = Color(0xFFBAE6FD),
                fontSize = 13.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(14.dp))
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Box(
                    Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(Brush.verticalGradient(listOf(Color(0xFF1E3A8A), Color(0xFF0B1E4D))))
                        .border(3.dp, LudoColors.GoldLight, CircleShape),
                    contentAlignment = Alignment.Center,
                ) { Text(avatar, fontSize = 36.sp) }
            }
            Spacer(Modifier.height(10.dp))
            AvatarPickerRow(selectedAvatar = avatar, onSelect = { avatar = it })
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(16); if (it.isNotBlank()) showError = false },
                singleLine = true,
                label = { Text(stringResource(R.string.your_name)) },
                placeholder = { Text(stringResource(R.string.onboarding_name_hint)) },
                isError = showError,
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedBorderColor = LudoColors.GoldLight,
                    unfocusedBorderColor = Color(0xFF60A5FA),
                    focusedLabelColor = LudoColors.GoldLight,
                    unfocusedLabelColor = Color(0xFFBAE6FD),
                    cursorColor = LudoColors.GoldLight,
                ),
            )
            if (showError) {
                Spacer(Modifier.height(4.dp))
                Text(stringResource(R.string.onboarding_name_error), color = Color(0xFFFCA5A5), fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(14.dp))
            Glossy3DButton(
                text = stringResource(R.string.onboarding_continue_btn),
                onClick = { if (!vm.completeInitialNameSetup(name, avatar)) showError = true },
                modifier = Modifier.fillMaxWidth(),
                height = 48.dp,
            )
        }
    }
}

@Composable
private fun LocalNearbyHub3DDialog(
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
                Icon(Icons.Filled.Wifi, contentDescription = null, tint = LudoColors.GoldLight, modifier = Modifier.size(26.dp))
                Spacer(Modifier.width(10.dp))
                OutlinedGameText(
                    text = stringResource(R.string.mp_hub_nearby_title),
                    fontSize = 18.sp,
                    fillColor = Color(0xFFFFF59D),
                    textAlign = TextAlign.Start,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Filled.Close, stringResource(R.string.cancel), tint = Color.White)
                }
            }
            Spacer(Modifier.height(14.dp))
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
                    leadingContent = {
                        Icon(Icons.Filled.Wifi, null, tint = Color.White, modifier = Modifier.size(20.dp))
                    },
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
                    leadingContent = {
                        Icon(Icons.Filled.Bluetooth, null, tint = Color.White, modifier = Modifier.size(20.dp))
                    },
                )
            }
        }
    }
}

@Composable
private fun TeamLuduMode3DDialog(
    onSamePhone: () -> Unit,
    onOnlineTeam: () -> Unit,
    onWifiTeam: () -> Unit,
    onBtTeam: () -> Unit,
    onMyRules: () -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Royal3DPanel(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 24.dp,
            contentPadding = PaddingValues(18.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Groups, contentDescription = null, tint = LudoColors.GoldLight, modifier = Modifier.size(26.dp))
                Spacer(Modifier.width(10.dp))
                OutlinedGameText(
                    text = stringResource(R.string.team_ludu_hub_title),
                    fontSize = 18.sp,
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
                    text = stringResource(R.string.team_ludu_online),
                    onClick = onOnlineTeam,
                    modifier = Modifier.fillMaxWidth(),
                    topColor = Color(0xFF14B8A6),
                    bottomColor = Color(0xFF0F766E),
                    lipColor = Color(0xFF134E4A),
                    borderColor = Color(0xFF99F6E4),
                    textOutlineColor = Color(0xFF042F2E),
                )
                Glossy3DButton(
                    text = stringResource(R.string.team_ludu_same_phone),
                    onClick = onSamePhone,
                    modifier = Modifier.fillMaxWidth(),
                    topColor = Color(0xFF4ADE80),
                    bottomColor = Color(0xFF16A34A),
                    lipColor = Color(0xFF14532D),
                    borderColor = Color(0xFFBBF7D0),
                    textOutlineColor = Color(0xFF052E16),
                )
                Glossy3DButton(
                    text = stringResource(R.string.team_ludu_wifi),
                    onClick = onWifiTeam,
                    modifier = Modifier.fillMaxWidth(),
                    topColor = Color(0xFFFB923C),
                    bottomColor = Color(0xFFEA580C),
                    lipColor = Color(0xFF9A3412),
                    borderColor = Color(0xFFFED7AA),
                    textOutlineColor = Color(0xFF431407),
                    leadingContent = {
                        Icon(Icons.Filled.Wifi, null, tint = Color.White, modifier = Modifier.size(20.dp))
                    },
                )
                Glossy3DButton(
                    text = stringResource(R.string.team_ludu_bt),
                    onClick = onBtTeam,
                    modifier = Modifier.fillMaxWidth(),
                    topColor = Color(0xFFA78BFA),
                    bottomColor = Color(0xFF7C3AED),
                    lipColor = Color(0xFF4C1D95),
                    borderColor = Color(0xFFDDD6FE),
                    textOutlineColor = Color(0xFF2E1065),
                    leadingContent = {
                        Icon(Icons.Filled.Bluetooth, null, tint = Color.White, modifier = Modifier.size(20.dp))
                    },
                )
                HorizontalDivider(color = Color.White.copy(alpha = 0.16f))
                Glossy3DButton(
                    text = stringResource(R.string.team_ludu_rules_btn),
                    onClick = onMyRules,
                    modifier = Modifier.fillMaxWidth(),
                    topColor = Color(0xFFFDE047),
                    bottomColor = Color(0xFFD97706),
                    lipColor = Color(0xFF92400E),
                    borderColor = Color(0xFFFEF9C3),
                    textOutlineColor = Color(0xFF451A03),
                    height = 44.dp,
                    fontSize = 13.5.sp,
                )
            }
        }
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
    val descText = if (target.isOnline) {
        stringResource(R.string.reconnect_online_banner_desc, target.onlineRoomCode.toLocalizedDigits(bengaliDigits))
    } else {
        stringResource(R.string.reconnect_banner_desc, target.host.toLocalizedDigits(bengaliDigits))
    }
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
                    descText,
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
    val descText = if (snap.onlineRoomCode.isNotEmpty()) {
        stringResource(R.string.host_recovery_online_desc, snap.onlineRoomCode.toLocalizedDigits(bengaliDigits))
    } else {
        stringResource(R.string.host_recovery_desc, snap.registry.roomPin.toLocalizedDigits(bengaliDigits))
    }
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
                    descText,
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

// =================================================================== Offline "বন্ধুদের সাথে খেলুন" Setup Screen (Classic / Arrow / Blitz / Master + Name & Color + Team Up)

@Composable
private fun PassAndPlaySetupScreen(
    vm: GameViewModel,
    onBackRequest: () -> Unit,
) {
    val isVsComputer = vm.lobbyFlavor == LobbyFlavor.VS_COMPUTER
    val activeSeats = vm.seats.filter { it.type != SeatType.EMPTY }
    val activeCount = activeSeats.size
    val variationDescRes = when (vm.offlineVariation) {
        OfflineVariation.CLASSIC -> R.string.variation_classic_desc
        OfflineVariation.QUICK -> R.string.variation_quick_desc
        OfflineVariation.RUSH -> R.string.variation_rush_desc
        OfflineVariation.ARROW -> R.string.variation_arrow_desc
        OfflineVariation.BLITZ -> R.string.variation_blitz_desc
        OfflineVariation.MASTER -> R.string.variation_master_desc
    }
    fun selectPlayerCount(count: Int) {
        if (isVsComputer) vm.configureVsComputer(playerCount = count)
        else vm.configurePassAndPlay(humanCount = count)
    }

    ScreenScaffold(
        title = stringResource(
            if (isVsComputer) R.string.vs_computer_lobby_title
            else R.string.friends_local_lobby_title,
        ),
        onBack = onBackRequest,
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(
                Modifier
                    .widthIn(max = 520.dp)
                    .fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // 1. SELECT VARIATION (Ludo King Commercial Modes: Classic / Quick / Rush / Arrow / Master)
                OutlinedGameText(
                    text = stringResource(R.string.select_variation),
                    fontSize = 15.5.sp,
                    fillColor = Color(0xFFFFF59D),
                    outlineWidthPx = 4.5f,
                )

                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.Top,
                ) {
                    listOf(
                        OfflineVariation.CLASSIC to R.string.variation_classic,
                        OfflineVariation.QUICK to R.string.variation_quick,
                        OfflineVariation.RUSH to R.string.variation_rush,
                        OfflineVariation.ARROW to R.string.variation_arrow,
                        OfflineVariation.MASTER to R.string.variation_master,
                    ).forEach { (variation, labelRes) ->
                        VariationBadge3D(
                            variation = variation,
                            label = stringResource(labelRes),
                            selected = vm.offlineVariation == variation,
                            onClick = { vm.selectOfflineVariation(variation) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                Text(
                    text = stringResource(variationDescRes),
                    color = Color(0xFFBAE6FD),
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )

                // 2. CHOOSE NAME AND COLOR
                OutlinedGameText(
                    text = stringResource(R.string.choose_name_and_color),
                    fontSize = 15.5.sp,
                    fillColor = Color(0xFFFFF59D),
                    outlineWidthPx = 4.5f,
                )

                Royal3DPanel(
                    modifier = Modifier.fillMaxWidth(),
                    borderColor = LudoColors.GoldLight,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                ) {
                    // 2P / 3P / 4P Checkboxes Row
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        listOf(
                            2 to R.string.players_short_2p,
                            3 to R.string.players_short_3p,
                            4 to R.string.players_short_4p,
                        ).forEach { (count, labelRes) ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { selectPlayerCount(count) }
                                    .padding(horizontal = 4.dp, vertical = 2.dp),
                            ) {
                                OutlinedGameText(
                                    text = stringResource(labelRes),
                                    fontSize = 15.sp,
                                    fillColor = Color.White,
                                    outlineWidthPx = 4f,
                                )
                                RoyalSquareCheckbox(
                                    checked = activeCount == count,
                                    onClick = { selectPlayerCount(count) },
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.tap_color_to_change_hint),
                        color = Color(0xFF93C5FD),
                        fontSize = 11.5.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(10.dp))

                    // Player Rows (Color Token + Name Input for human / AI badge for Computer)
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        activeSeats.forEachIndexed { idx, seat ->
                            val isAiSeat = seat.type == SeatType.AI
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                ColorTokenBadge3D(
                                    color = seat.color,
                                    onClick = { vm.cycleSeatColor(seat.color) },
                                )
                                Box(
                                    Modifier
                                        .weight(1f)
                                        .height(44.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (isAiSeat) Color(0xFF0A1D47) else Color(0xFF071638))
                                        .border(1.4.dp, seat.color.ui.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
                                        .padding(horizontal = 14.dp),
                                    contentAlignment = Alignment.CenterStart,
                                ) {
                                    if (isAiSeat) {
                                        Row(
                                            Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                        ) {
                                            Text(
                                                text = "🤖 ${seat.name}",
                                                color = Color(0xFFE0F2FE),
                                                fontSize = 15.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f),
                                            )
                                            Text(
                                                text = "AI",
                                                color = LudoColors.GoldLight,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(Color(0xFF1E3A8A))
                                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                                            )
                                        }
                                    } else {
                                        if (seat.name.isEmpty()) {
                                            Text(
                                                text = "${stringResource(R.string.player)} ${idx + 1}",
                                                color = Color.White.copy(alpha = 0.45f),
                                                fontSize = 15.sp,
                                            )
                                        }
                                        BasicTextField(
                                            value = seat.name,
                                            onValueChange = { vm.updateSeatName(seat.color, it) },
                                            singleLine = true,
                                            textStyle = TextStyle(
                                                color = Color.White,
                                                fontSize = 15.sp,
                                                fontWeight = FontWeight.SemiBold,
                                            ),
                                            cursorBrush = SolidColor(LudoColors.GoldLight),
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    }
                                }
                                if (vm.offlineTeamUp) {
                                    val isTeamA = seat.color == PlayerColor.RED || seat.color == PlayerColor.YELLOW
                                    Text(
                                        text = if (isTeamA) "T1" else "T2",
                                        color = Color.White,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 11.5.sp,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(if (isTeamA) Color(0xFFB91C1C) else Color(0xFF15803D))
                                            .border(1.dp, LudoColors.GoldLight, RoundedCornerShape(8.dp))
                                            .padding(horizontal = 7.dp, vertical = 4.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                // 3. Play TEAM UP mode (জোড়া খেলা / ২ বনাম ২) checkbox
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { vm.updateOfflineTeamUp(!vm.offlineTeamUp) }
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    OutlinedGameText(
                        text = stringResource(R.string.play_team_up_mode),
                        fontSize = 15.sp,
                        fillColor = Color.White,
                        outlineWidthPx = 4f,
                    )
                    RoyalSquareCheckbox(
                        checked = vm.offlineTeamUp,
                        onClick = { vm.updateOfflineTeamUp(!vm.offlineTeamUp) },
                        size = 32.dp,
                    )
                }

                if (vm.offlineTeamUp) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        TeamLinkBadge(PlayerColor.RED, stringResource(R.string.team_a), highlighted = true)
                        TeamLinkBadge(PlayerColor.GREEN, stringResource(R.string.team_b), highlighted = true)
                    }
                }

                // 4. Glossy Green START Button with Gold Rim
                Glossy3DButton(
                    text = stringResource(R.string.start_game),
                    onClick = vm::startGame,
                    modifier = Modifier
                        .fillMaxWidth(0.78f)
                        .padding(top = 2.dp),
                    topColor = Color(0xFF22C55E),
                    bottomColor = Color(0xFF15803D),
                    lipColor = Color(0xFF14532D),
                    borderColor = LudoColors.GoldLight,
                    textOutlineColor = Color(0xFF052E16),
                    height = 56.dp,
                    cornerRadius = 28.dp,
                    fontSize = 19.sp,
                )
            }
        }
    }
}

@Composable
private fun VariationBadge3D(
    variation: OfflineVariation,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(if (selected) 56.dp else 48.dp)
                .shadow(if (selected) 8.dp else 2.dp, CircleShape)
                .clip(CircleShape)
                .background(
                    if (selected) {
                        Brush.verticalGradient(listOf(Color(0xFFFDE047), Color(0xFFF59E0B), Color(0xFFB45309)))
                    } else {
                        Brush.verticalGradient(listOf(Color(0xFF334155), Color(0xFF1E293B)))
                    },
                )
                .border(
                    width = if (selected) 2.6.dp else 1.6.dp,
                    color = if (selected) Color.White else Color(0xFF64748B),
                    shape = CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            when (variation) {
                OfflineVariation.CLASSIC -> Icon(
                    imageVector = Icons.Filled.Star,
                    contentDescription = label,
                    tint = if (selected) Color(0xFFDB2777) else Color(0xFFCBD5E1),
                    modifier = Modifier.size(if (selected) 28.dp else 24.dp),
                )
                OfflineVariation.QUICK -> Icon(
                    imageVector = Icons.Filled.Bolt,
                    contentDescription = label,
                    tint = if (selected) Color(0xFF0F766E) else Color(0xFFCBD5E1),
                    modifier = Modifier.size(if (selected) 28.dp else 24.dp),
                )
                OfflineVariation.RUSH -> Icon(
                    imageVector = Icons.Filled.Timer,
                    contentDescription = label,
                    tint = if (selected) Color(0xFFB91C1C) else Color(0xFFCBD5E1),
                    modifier = Modifier.size(if (selected) 26.dp else 22.dp),
                )
                OfflineVariation.ARROW -> Icon(
                    imageVector = Icons.Filled.NorthEast,
                    contentDescription = label,
                    tint = if (selected) Color(0xFF065F46) else Color(0xFFCBD5E1),
                    modifier = Modifier.size(if (selected) 26.dp else 22.dp),
                )
                OfflineVariation.BLITZ -> Icon(
                    imageVector = Icons.Filled.Bolt,
                    contentDescription = label,
                    tint = if (selected) Color(0xFF1E3A8A) else Color(0xFFCBD5E1),
                    modifier = Modifier.size(if (selected) 28.dp else 24.dp),
                )
                OfflineVariation.MASTER -> OutlinedGameText(
                    text = "M",
                    fontSize = if (selected) 22.sp else 18.sp,
                    fillColor = if (selected) Color.White else Color(0xFFCBD5E1),
                    outlineColor = if (selected) Color(0xFF78350F) else Color(0xFF0F172A),
                    outlineWidthPx = 4.5f,
                )
            }
        }
        Spacer(Modifier.height(5.dp))
        OutlinedGameText(
            text = label,
            fontSize = 11.sp,
            fillColor = if (selected) Color.White else Color(0xFF94A3B8),
            outlineColor = if (selected) Color(0xFF091533) else Color(0xFF0F172A),
            outlineWidthPx = if (selected) 3.5f else 2f,
            maxLines = 1,
        )
    }
}

@Composable
private fun RoyalSquareCheckbox(
    checked: Boolean,
    onClick: () -> Unit,
    size: Dp = 28.dp,
) {
    Box(
        Modifier
            .size(size)
            .shadow(3.dp, RoundedCornerShape(6.dp))
            .clip(RoundedCornerShape(6.dp))
            .background(Color(0xFF581C87))
            .border(2.dp, LudoColors.GoldLight, RoundedCornerShape(6.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = null,
                tint = Color(0xFF4ADE80),
                modifier = Modifier.size(size * 0.78f),
            )
        }
    }
}

@Composable
private fun ColorTokenBadge3D(
    color: PlayerColor,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .size(40.dp)
            .shadow(5.dp, CircleShape)
            .clip(CircleShape)
            .background(Brush.verticalGradient(listOf(color.uiLight, color.ui, color.uiDark)))
            .border(2.5.dp, LudoColors.GoldLight, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(20.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.92f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Filled.Star,
                contentDescription = null,
                tint = color.ui,
                modifier = Modifier.size(14.dp),
            )
        }
    }
}

// =================================================================== Mode-Specific 3D Lobby Screen (Solo & 2v2 Team across Friends, Wi-Fi & Bluetooth!)

@Composable
fun LobbyScreen(
    vm: GameViewModel,
    onBackRequest: () -> Unit = vm::goHome,
    onRequestVoiceJoin: () -> Unit = {},
) {
    if (vm.mode == Mode.LOCAL && (vm.lobbyFlavor == LobbyFlavor.PASS_AND_PLAY || vm.lobbyFlavor == LobbyFlavor.VS_COMPUTER)) {
        PassAndPlaySetupScreen(vm = vm, onBackRequest = onBackRequest)
        return
    }
    val bengaliDigits = isBanglaLocale()
    val title = when {
        vm.mode == Mode.HOST -> stringResource(R.string.lobby_host)
        vm.mode == Mode.CLIENT -> stringResource(R.string.lobby_client)
        vm.lobbyFlavor == LobbyFlavor.VS_COMPUTER -> stringResource(R.string.vs_computer_lobby_title)
        vm.lobbyFlavor == LobbyFlavor.TEAM_2V2 -> stringResource(R.string.team_2v2_lobby_title)
        else -> stringResource(R.string.friends_local_lobby_title)
    }

    val activeCount = vm.seats.count { it.type != SeatType.EMPTY }
    var showTeamRulesDialog by rememberSaveable { mutableStateOf(false) }

    ScreenScaffold(
        title = title,
        onBack = onBackRequest,
        actions = {
            if (vm.transportKind == TransportKind.ONLINE && (vm.mode == Mode.HOST || vm.mode == Mode.CLIENT)) {
                LobbyOnlineFriendsCircleButton(
                    onlineCount = vm.onlineFriends.size,
                    bengaliDigits = bengaliDigits,
                    onClick = {
                        vm.refreshOnlineFriends()
                        vm.showFriendsDrawer = true
                    },
                )
            }
        },
    ) {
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
                        } else if (vm.transportKind == TransportKind.ONLINE) {
                            Text(
                                stringResource(R.string.online_host_help),
                                color = Color(0xFFE0F2FE),
                                fontSize = 13.sp,
                            )
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(Brush.horizontalGradient(listOf(Color(0xFF0C4A6E), Color(0xFF0369A1), Color(0xFF0C4A6E))))
                                    .border(1.8.dp, LudoColors.GoldLight, RoundedCornerShape(16.dp))
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                OutlinedGameText(
                                    text = stringResource(R.string.online_room_code_label),
                                    fontSize = 13.sp,
                                    fillColor = Color(0xFFFFF59D),
                                    textAlign = TextAlign.Start,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                    vm.hostInfo.toLocalizedDigits(bengaliDigits).forEach { ch ->
                                        Box(
                                            Modifier
                                                .size(32.dp, 38.dp)
                                                .clip(RoundedCornerShape(9.dp))
                                                .background(Color(0xFF091533))
                                                .border(1.5.dp, LudoColors.Gold, RoundedCornerShape(9.dp)),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            OutlinedGameText(text = ch.toString(), fontSize = 17.sp, fillColor = LudoColors.GoldLight)
                                        }
                                    }
                                }
                            }
                            Glossy3DButton(
                                text = stringResource(R.string.invite_friends_lobby_btn),
                                onClick = {
                                    vm.refreshOnlineFriends()
                                    vm.showFriendsDrawer = true
                                },
                                modifier = Modifier.fillMaxWidth(),
                                topColor = Color(0xFF34D399),
                                bottomColor = Color(0xFF059669),
                                lipColor = Color(0xFF065F46),
                                borderColor = Color(0xFFA7F3D0),
                                textOutlineColor = Color(0xFF043927),
                                height = 42.dp,
                                fontSize = 13.5.sp,
                            )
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

            when {
                vm.mode == Mode.LOCAL && vm.lobbyFlavor == LobbyFlavor.VS_COMPUTER -> {
                    Royal3DPanel(modifier = Modifier.fillMaxWidth()) {
                        OutlinedGameText(
                            text = stringResource(R.string.player_count_label),
                            fontSize = 13.5.sp,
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
                            Royal3DChip(
                                label = stringResource(R.string.players_2),
                                selected = activeCount == 2,
                                onClick = { vm.configureVsComputer(playerCount = 2) },
                            )
                            Royal3DChip(
                                label = stringResource(R.string.players_3),
                                selected = activeCount == 3,
                                onClick = { vm.configureVsComputer(playerCount = 3) },
                            )
                            Royal3DChip(
                                label = stringResource(R.string.players_4),
                                selected = activeCount == 4,
                                onClick = { vm.configureVsComputer(playerCount = 4) },
                            )
                        }
                    }
                }

                vm.mode == Mode.LOCAL && vm.lobbyFlavor == LobbyFlavor.PASS_AND_PLAY -> {
                    // "বন্ধুদের সাথে খেলুন" — Supports 2, 3, 4 Solo AND 2v2 Team Play!
                    Royal3DPanel(modifier = Modifier.fillMaxWidth()) {
                        OutlinedGameText(
                            text = stringResource(R.string.player_count_label),
                            fontSize = 13.5.sp,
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
                            Royal3DChip(
                                label = stringResource(R.string.players_2),
                                selected = activeCount == 2,
                                onClick = { vm.configurePassAndPlay(humanCount = 2) },
                            )
                            Royal3DChip(
                                label = stringResource(R.string.players_3),
                                selected = activeCount == 3,
                                onClick = { vm.configurePassAndPlay(humanCount = 3) },
                            )
                            Royal3DChip(
                                label = stringResource(R.string.players_4),
                                selected = activeCount == 4,
                                onClick = { vm.configurePassAndPlay(humanCount = 4) },
                            )
                        }
                    }
                }

                vm.mode == Mode.LOCAL && vm.lobbyFlavor == LobbyFlavor.TEAM_2V2 -> {
                    Royal3DPanel(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                    ) {
                        OutlinedGameText(
                            text = stringResource(R.string.rule_team_play),
                            fontSize = 13.5.sp,
                            fillColor = Color(0xFFFFF59D),
                            textAlign = TextAlign.Start,
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            TeamLinkBadge(PlayerColor.RED, stringResource(R.string.team_a), highlighted = true)
                            TeamLinkBadge(PlayerColor.GREEN, stringResource(R.string.team_b), highlighted = true)
                        }
                        Spacer(Modifier.height(10.dp))
                        Glossy3DButton(
                            text = stringResource(R.string.team_ludu_rules_btn),
                            onClick = { showTeamRulesDialog = true },
                            modifier = Modifier.fillMaxWidth(),
                            topColor = Color(0xFFF59E0B),
                            bottomColor = Color(0xFFD97706),
                            lipColor = Color(0xFF92400E),
                            borderColor = Color(0xFFFDE68A),
                            textOutlineColor = Color(0xFF451A03),
                            height = 44.dp,
                            fontSize = 14.sp,
                        )
                    }
                }

                vm.mode != Mode.LOCAL -> {
                    if (vm.transportKind == TransportKind.ONLINE) {
                        VoiceChatBar3D(
                            vm = vm,
                            onRequestJoin = onRequestVoiceJoin,
                            compact = false,
                        )
                    }
                    val isHost = vm.mode == Mode.HOST
                    val currentVar = vm.rules.detectVariation()
                    val varDescRes = when (currentVar) {
                        OfflineVariation.CLASSIC -> R.string.variation_classic_desc
                        OfflineVariation.QUICK -> R.string.variation_quick_desc
                        OfflineVariation.RUSH -> R.string.variation_rush_desc
                        OfflineVariation.ARROW -> R.string.variation_arrow_desc
                        OfflineVariation.BLITZ -> R.string.variation_blitz_desc
                        OfflineVariation.MASTER -> R.string.variation_master_desc
                    }
                    Royal3DPanel(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                    ) {
                        // Separate mode selector inside Online, Wi-Fi & Bluetooth lobbies:
                        // Standard Ludo vs User's Custom Team Ludo (2v2)
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color(0xFF051821).copy(alpha = 0.72f))
                                .border(1.dp, LudoColors.Gold.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                                .padding(4.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            val stdSelected = !vm.isTeamLuduSession
                            val teamSelected = vm.isTeamLuduSession
                            Box(
                                Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        if (stdSelected) {
                                            Brush.verticalGradient(listOf(Color(0xFF0F766E), Color(0xFF115E59)))
                                        } else {
                                            Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent))
                                        },
                                    )
                                    .border(
                                        width = if (stdSelected) 1.4.dp else 0.dp,
                                        color = if (stdSelected) Color(0xFF5EEAD4) else Color.Transparent,
                                        shape = RoundedCornerShape(10.dp),
                                    )
                                    .clickable(enabled = isHost && !stdSelected) { vm.selectMultiplayerTeamLudu(false) }
                                    .padding(vertical = 9.dp, horizontal = 6.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "🎲 ${stringResource(R.string.mp_tab_standard)}",
                                    color = if (stdSelected) Color.White else Color(0xFF94A3B8),
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Box(
                                Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        if (teamSelected) {
                                            Brush.verticalGradient(listOf(Color(0xFFB91C1C), Color(0xFF7F1D1D)))
                                        } else {
                                            Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent))
                                        },
                                    )
                                    .border(
                                        width = if (teamSelected) 1.5.dp else 0.dp,
                                        color = if (teamSelected) LudoColors.GoldLight else Color.Transparent,
                                        shape = RoundedCornerShape(10.dp),
                                    )
                                    .clickable(enabled = isHost && !teamSelected) { vm.selectMultiplayerTeamLudu(true) }
                                    .padding(vertical = 9.dp, horizontal = 6.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "★ ${stringResource(R.string.mode_card_team_2v2)}",
                                    color = if (teamSelected) Color(0xFFFEF08A) else Color(0xFF94A3B8),
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        if (vm.isTeamLuduSession) {
                            OutlinedGameText(
                                text = stringResource(R.string.team_2v2_only_rules_title),
                                fontSize = 13.5.sp,
                                fillColor = Color(0xFFFFF59D),
                                textAlign = TextAlign.Start,
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                TeamLinkBadge(PlayerColor.RED, stringResource(R.string.team_a), highlighted = true)
                                TeamLinkBadge(PlayerColor.GREEN, stringResource(R.string.team_b), highlighted = true)
                            }
                            Spacer(Modifier.height(10.dp))
                            Glossy3DButton(
                                text = stringResource(R.string.team_ludu_rules_btn),
                                onClick = { showTeamRulesDialog = true },
                                modifier = Modifier.fillMaxWidth(),
                                topColor = Color(0xFFF59E0B),
                                bottomColor = Color(0xFFD97706),
                                lipColor = Color(0xFF92400E),
                                borderColor = Color(0xFFFDE68A),
                                textOutlineColor = Color(0xFF451A03),
                                height = 44.dp,
                                fontSize = 14.sp,
                            )
                        } else {
                            OutlinedGameText(
                                text = stringResource(R.string.select_variation),
                                fontSize = 14.sp,
                                fillColor = Color(0xFFFFF59D),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.Top,
                            ) {
                                listOf(
                                    OfflineVariation.CLASSIC to R.string.variation_classic,
                                    OfflineVariation.QUICK to R.string.variation_quick,
                                    OfflineVariation.RUSH to R.string.variation_rush,
                                    OfflineVariation.ARROW to R.string.variation_arrow,
                                    OfflineVariation.MASTER to R.string.variation_master,
                                ).forEach { (variation, labelRes) ->
                                    VariationBadge3D(
                                        variation = variation,
                                        label = stringResource(labelRes),
                                        selected = currentVar == variation,
                                        onClick = { if (isHost) vm.selectMultiplayerVariation(variation) },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = stringResource(varDescRes),
                                color = Color(0xFFBAE6FD),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(10.dp))
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable(enabled = isHost) { vm.updateMultiplayerTeamUp(!vm.rules.teamPlay) }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                OutlinedGameText(
                                    text = stringResource(R.string.play_team_up_mode),
                                    fontSize = 14.sp,
                                    fillColor = Color.White,
                                    outlineWidthPx = 3.5f,
                                )
                                Spacer(Modifier.width(10.dp))
                                RoyalSquareCheckbox(
                                    checked = vm.rules.teamPlay,
                                    onClick = { if (isHost) vm.updateMultiplayerTeamUp(!vm.rules.teamPlay) },
                                    size = 28.dp,
                                )
                            }
                            if (vm.rules.teamPlay) {
                                Spacer(Modifier.height(8.dp))
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    TeamLinkBadge(PlayerColor.RED, stringResource(R.string.team_a), highlighted = true)
                                    TeamLinkBadge(PlayerColor.GREEN, stringResource(R.string.team_b), highlighted = true)
                                }
                            }
                        }
                    }
                }
            }

            if (vm.mode != Mode.CLIENT) {
                val hintRes = when {
                    vm.swapSelection != null -> R.string.swap_seat_hint
                    vm.mode == Mode.HOST -> R.string.tap_seat_mp_hint
                    vm.lobbyFlavor == LobbyFlavor.VS_COMPUTER -> R.string.tap_seat_ai_only_hint
                    vm.lobbyFlavor == LobbyFlavor.PASS_AND_PLAY && !vm.rules.teamPlay -> R.string.tap_seat_human_only_hint
                    else -> R.string.tap_seat_swap_only_hint
                }
                Text(
                    stringResource(hintRes),
                    color = if (vm.swapSelection != null) LudoColors.GoldLight else Color(0xFFBAE6FD),
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.5.sp,
                )
            }

            vm.seats.forEachIndexed { i, seat ->
                val seatClickable = vm.mode != Mode.CLIENT && when (vm.lobbyFlavor) {
                    LobbyFlavor.VS_COMPUTER -> vm.swapSelection != null || !seat.isProfile
                    LobbyFlavor.PASS_AND_PLAY -> true
                    LobbyFlavor.TEAM_2V2 -> true
                    LobbyFlavor.MULTIPLAYER -> vm.swapSelection != null || (!seat.isProfile && seat.type != SeatType.REMOTE)
                }
                SeatRow3D(
                    seat = seat,
                    teamPlay = vm.rules.teamPlay,
                    mine = (vm.mode == Mode.CLIENT && seat.type == SeatType.REMOTE && seat.owner == vm.myClientId) ||
                        (vm.mode != Mode.CLIENT && seat.isProfile && seat.type == SeatType.LOCAL),
                    swapSelected = vm.swapSelection == i,
                    canEdit = vm.mode != Mode.CLIENT,
                    canKick = vm.mode == Mode.HOST && seat.type == SeatType.REMOTE && seat.owner.isNotEmpty(),
                    clickable = seatClickable,
                    onClick = { vm.cycleSeat(i) },
                    onSwap = { vm.onSwapSeatClicked(i) },
                    onKick = { vm.kickPlayer(seat.owner) },
                )
            }

            Spacer(Modifier.height(4.dp))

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

    if (showTeamRulesDialog) {
        TeamLuduRegionalRulesDialog(
            vm = vm,
            editable = vm.mode != Mode.CLIENT,
            onDismiss = { showTeamRulesDialog = false },
        )
    }
}

/**
 * Dedicated Regional Rules Dialog exclusively inside Team Ludo (2v2 — Local, Wi-Fi, or Bluetooth).
 * Kept completely separate from standard Ludo rules so future regional rules can be toggled here cleanly.
 */
@Composable
private fun TeamLuduRegionalRulesDialog(
    vm: GameViewModel,
    editable: Boolean,
    onDismiss: () -> Unit,
) {
    val bengali = isBanglaLocale()
    val r = if (!editable) vm.rules else vm.teamRules
    fun set(f: (RuleSet) -> RuleSet) {
        if (editable) vm.updateTeamRules(f(r))
    }

    Dialog(onDismissRequest = onDismiss) {
        Royal3DPanel(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 580.dp),
            borderColor = LudoColors.GoldLight,
            contentPadding = PaddingValues(14.dp),
        ) {
            OutlinedGameText(
                text = stringResource(R.string.team_2v2_only_rules_title),
                fontSize = 15.5.sp,
                fillColor = Color(0xFFFFF59D),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(
                    if (editable) R.string.team_2v2_only_rules_note else R.string.rules_readonly,
                ),
                color = Color(0xFFBAE6FD),
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            HorizontalDivider(color = Color.White.copy(alpha = 0.16f))

            Column(
                Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                RuleSwitch3D(stringResource(R.string.rule_partner_shared), r.partnerSharedControl, editable) { v ->
                    set { it.copy(partnerSharedControl = v) }
                }
                RegionalRules.all.forEach { hook ->
                    RuleSwitch3D(if (bengali) hook.nameBn else hook.nameEn, hook.id in r.customRules, editable) { v ->
                        set { it.copy(customRules = if (v) it.customRules + hook.id else it.customRules - hook.id) }
                    }
                }
                HorizontalDivider(color = Color.White.copy(alpha = 0.14f), modifier = Modifier.padding(vertical = 4.dp))
                Text(stringResource(R.string.rule_release), fontWeight = FontWeight.Bold, color = Color(0xFFBAE6FD), fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(vertical = 4.dp)) {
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
                RuleSwitch3D(stringResource(R.string.rule_six_extra), r.sixGivesExtraTurn, editable) { v -> set { it.copy(sixGivesExtraTurn = v) } }
                RuleSwitch3D(stringResource(R.string.rule_capture_extra), r.captureGivesExtraTurn, editable) { v -> set { it.copy(captureGivesExtraTurn = v) } }
                RuleSwitch3D(stringResource(R.string.rule_home_extra), r.homeGivesExtraTurn, editable) { v -> set { it.copy(homeGivesExtraTurn = v) } }
                RuleSwitch3D(stringResource(R.string.rule_safe), r.safeSquares, editable) { v -> set { it.copy(safeSquares = v) } }
                RuleSwitch3D(stringResource(R.string.rule_star_safe), r.starSquaresSafe, editable && r.safeSquares) { v -> set { it.copy(starSquaresSafe = v) } }
                RuleSwitch3D(stringResource(R.string.rule_blockade), r.blockadeEnabled, editable) { v -> set { it.copy(blockadeEnabled = v) } }
                RuleSwitch3D(stringResource(R.string.rule_double_safe), r.doubleIsSafe, editable) { v -> set { it.copy(doubleIsSafe = v) } }
                RuleSwitch3D(stringResource(R.string.rule_stacked_dice), r.stackedDiceRoll, editable) { v -> set { it.copy(stackedDiceRoll = v) } }
                RuleSwitch3D(stringResource(R.string.rule_last_token_capture_bonus), r.lastTokenCaptureNeedsBonus, editable) { v -> set { it.copy(lastTokenCaptureNeedsBonus = v) } }
                RuleSwitch3D(stringResource(R.string.rule_must_capture), r.mustCaptureToEnterHome, editable) { v -> set { it.copy(mustCaptureToEnterHome = v) } }
                RuleSwitch3D(stringResource(R.string.rule_exact), r.exactRollToFinish, editable) { v -> set { it.copy(exactRollToFinish = v) } }
                RuleSwitch3D(stringResource(R.string.rule_quick_mode), r.quickMode, editable) { v -> set { it.copy(quickMode = v) } }
                RuleSwitch3D(stringResource(R.string.rule_start_one_out), r.startWithOneOut, editable) { v -> set { it.copy(startWithOneOut = v) } }
            }

            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (editable) {
                    Glossy3DButton(
                        text = stringResource(R.string.reset_defaults),
                        onClick = vm::resetTeamRules,
                        modifier = Modifier.weight(1f),
                        topColor = Color(0xFFFB923C),
                        bottomColor = Color(0xFFEA580C),
                        lipColor = Color(0xFF9A3412),
                        borderColor = Color(0xFFFED7AA),
                        textOutlineColor = Color(0xFF431407),
                        height = 44.dp,
                        fontSize = 13.5.sp,
                    )
                }
                Glossy3DButton(
                    text = stringResource(R.string.profile_close_btn),
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                    height = 44.dp,
                    fontSize = 14.sp,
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
    val online = vm.transportKind == TransportKind.ONLINE
    ScreenScaffold(
        stringResource(
            when {
                online -> R.string.online_join_title
                wifi -> R.string.join_title_wifi
                else -> R.string.join_title_bt
            },
        ),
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
            when {
                online -> OnlineJoin3D(vm)
                wifi -> WifiJoin3D(vm)
                else -> BtJoin3D(vm, onScanBt)
            }
        }
    }
}

@Composable
private fun OnlineJoin3D(vm: GameViewModel) {
    var code by rememberSaveable { mutableStateOf("") }
    Royal3DPanel(modifier = Modifier.fillMaxWidth(), borderColor = Color(0xFF22D3EE)) {
        OutlinedGameText(
            text = stringResource(R.string.online_room_code_label),
            fontSize = 15.5.sp,
            fillColor = Color(0xFFFFF59D),
            textAlign = TextAlign.Start,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            stringResource(R.string.online_help),
            color = Color(0xFFBAE6FD),
            fontSize = 12.5.sp,
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = code,
            onValueChange = { code = it.filter { ch -> ch.isDigit() }.take(6) },
            singleLine = true,
            label = { Text(stringResource(R.string.online_room_code_label)) },
            placeholder = { Text(stringResource(R.string.online_room_code_hint)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = Color.White,
                unfocusedTextColor = Color.White,
                focusedBorderColor = LudoColors.GoldLight,
                unfocusedBorderColor = Color(0xFF38BDF8),
                focusedLabelColor = LudoColors.GoldLight,
                unfocusedLabelColor = Color(0xFFBAE6FD),
                cursorColor = LudoColors.GoldLight,
            ),
        )
        Spacer(Modifier.height(14.dp))
        Glossy3DButton(
            text = stringResource(R.string.online_join_btn),
            enabled = !vm.connecting && code.length in 4..6,
            onClick = { vm.joinOnline(code) },
            modifier = Modifier.fillMaxWidth(),
            topColor = Color(0xFF4ADE80),
            bottomColor = Color(0xFF16A34A),
            lipColor = Color(0xFF14532D),
            borderColor = Color(0xFFBBF7D0),
            textOutlineColor = Color(0xFF052E16),
            height = 52.dp,
            fontSize = 17.sp,
        )
    }
}

@Composable
private fun VoiceChatBar3D(
    vm: GameViewModel,
    onRequestJoin: () -> Unit,
    compact: Boolean,
) {
    val vc = vm.voiceChat
    val bengaliDigits = isBanglaLocale()
    Royal3DPanel(
        modifier = Modifier.fillMaxWidth(),
        topColor = Color(0xFF0C4A6E),
        bottomColor = Color(0xFF082F49),
        borderColor = if (vc.isJoined) Color(0xFF4ADE80) else Color(0xFF38BDF8),
        cornerRadius = if (compact) 14.dp else 18.dp,
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = if (compact) 6.dp else 10.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(Modifier.weight(1f)) {
                OutlinedGameText(
                    text = if (vc.isJoined) {
                        "🎤 ${stringResource(R.string.voice_live_count, (vc.remotePeerCount + 1).formatLocalized(bengaliDigits))}"
                    } else if (vc.isConnecting) {
                        "🎤 ${stringResource(R.string.voice_connecting)}"
                    } else {
                        "🎤 ${stringResource(R.string.voice_chat_title)}"
                    },
                    fontSize = if (compact) 12.sp else 13.5.sp,
                    fillColor = if (vc.isJoined) Color(0xFF86EFAC) else Color(0xFFFFF59D),
                    textAlign = TextAlign.Start,
                )
                vc.errorMessage?.let { err ->
                    Text(err, color = Color(0xFFFCA5A5), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (!vc.isJoined) {
                Royal3DChip(
                    label = stringResource(R.string.voice_join_btn),
                    selected = true,
                    enabled = !vc.isConnecting,
                    onClick = onRequestJoin,
                )
            } else {
                Royal3DChip(
                    label = if (vc.isMuted) "🔇 ${stringResource(R.string.voice_mic_muted)}" else "🎤 ${stringResource(R.string.voice_mic_on)}",
                    selected = !vc.isMuted,
                    onClick = vm::toggleVoiceMute,
                )
                Royal3DChip(
                    label = if (vc.isSpeakerOn) "🔊" else "🔈",
                    selected = vc.isSpeakerOn,
                    onClick = vm::toggleVoiceSpeaker,
                )
                Royal3DChip(
                    label = "✕",
                    selected = false,
                    onClick = vm::leaveVoiceChat,
                )
            }
        }
    }
}

@Composable
private fun WifiJoin3D(vm: GameViewModel) {
    val bengaliDigits = isBanglaLocale()
    val pinReady = vm.joinPin.length == 4

    if (vm.reconnectTarget?.isOnline == false) {
        ReconnectMatchBanner(vm = vm, bengaliDigits = bengaliDigits)
    }

    Royal3DPanel(modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.join_wifi_help), color = Color(0xFFBAE6FD), fontSize = 13.sp, lineHeight = 18.sp)
        Spacer(Modifier.height(10.dp))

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

// =================================================================== Clean Per-Court 3D Dice Game Arena (Zero Turn-Transfer Animation!)

private class PerCourtDiceTracker(initialState: GameState) {
    private var lastGlobalRollId: Int = initialState.rollId
    private val faces = IntArray(PlayerColor.entries.size) { 6 }
    private val rollSeqs = IntArray(PlayerColor.entries.size) { 0 }

    init {
        if (initialState.rollId > 0) {
            val rolledVal = if (initialState.lastEvent.dice in 1..6) initialState.lastEvent.dice else initialState.dice
            if (rolledVal in 1..6) {
                val rollerIdx = if (initialState.lastEvent.player in initialState.players.indices) {
                    initialState.lastEvent.player
                } else {
                    initialState.current
                }
                initialState.players.getOrNull(rollerIdx)?.color?.let { c ->
                    faces[c.ordinal] = rolledVal
                }
            }
        }
    }

    fun sync(state: GameState) {
        if (state.rollId == 0 && lastGlobalRollId != 0) {
            lastGlobalRollId = 0
            faces.fill(6)
            rollSeqs.fill(0)
            return
        }
        if (state.rollId != lastGlobalRollId && state.rollId > 0) {
            lastGlobalRollId = state.rollId
            val rolledVal = if (state.lastEvent.dice in 1..6) state.lastEvent.dice else state.dice
            if (rolledVal in 1..6) {
                val rollerIdx = if (state.lastEvent.player in state.players.indices) {
                    state.lastEvent.player
                } else {
                    state.current
                }
                state.players.getOrNull(rollerIdx)?.color?.let { c ->
                    faces[c.ordinal] = rolledVal
                    rollSeqs[c.ordinal] += 1
                }
            }
        } else if (state.phase == Phase.MOVE && state.pendingDice.isNotEmpty() && state.dice in 1..6 && state.lastEvent.type != EventType.ROLLED) {
            // After moving a queued die or selecting another die in [6, 6, X], update displayed face cleanly without re-spinning
            state.players.getOrNull(state.current)?.color?.let { c ->
                faces[c.ordinal] = state.dice
            }
        }
    }

    fun diceValue(color: PlayerColor): Int = faces[color.ordinal]
    fun rollId(color: PlayerColor): Int = rollSeqs[color.ordinal]
}

@Composable
fun GameScreen(
    vm: GameViewModel,
    onLeaveRequest: () -> Unit,
    onRequestVoiceJoin: () -> Unit = {},
) {
    val state = vm.game ?: return
    val seats = vm.gameSeats
    val bengaliDigits = isBanglaLocale()
    var showChatSheet by remember { mutableStateOf(false) }
    var showHostPlayersDialog by remember { mutableStateOf(false) }
    var showPauseDialog by remember { mutableStateOf(false) }

    // Synchronous per-court dice value & roll counter: zero 1-frame LaunchedEffect desync on optimistic Client rolls!
    val diceTracker = remember { PerCourtDiceTracker(state) }.also { it.sync(state) }
    fun courtDiceValue(color: PlayerColor): Int = diceTracker.diceValue(color)
    fun courtRollId(color: PlayerColor): Int = diceTracker.rollId(color)

    fun nameOf(i: Int) = seats.getOrNull(i)?.name ?: state.players.getOrNull(i)?.name ?: "?"

    val turnTimer = vm.turnTimer
    val turnTimerAnim = remember { Animatable(0f) }
    LaunchedEffect(turnTimer.epoch, turnTimer.active, turnTimer.paused) {
        if (!turnTimer.active || turnTimer.totalMs <= 0L) {
            turnTimerAnim.snapTo(0f)
        } else {
            val startFrac = turnTimer.initialFraction
            turnTimerAnim.snapTo(startFrac)
            if (!turnTimer.paused && turnTimer.remainingAtStartMs > 0L) {
                turnTimerAnim.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(
                        durationMillis = turnTimer.remainingAtStartMs.toInt().coerceAtLeast(1),
                        easing = LinearEasing,
                    ),
                )
            }
        }
    }
    val timerFractionProvider: () -> Float = { if (vm.turnTimer.active) turnTimerAnim.value else 0f }

    // Brief 3-second auto-dismissing notification OUTSIDE the board whenever a player newly goes offline
    val offlineNames = vm.offlinePlayerNames
    var seenOfflineNames by remember { mutableStateOf(offlineNames.toSet()) }
    var offlineToastNames by remember { mutableStateOf<List<String>>(emptyList()) }
    LaunchedEffect(offlineNames) {
        val currentSet = offlineNames.toSet()
        val newlyOffline = offlineNames.filter { it !in seenOfflineNames }
        seenOfflineNames = currentSet
        if (newlyOffline.isNotEmpty()) {
            offlineToastNames = newlyOffline
        } else {
            offlineToastNames = offlineToastNames.filter { it in currentSet }
        }
    }
    LaunchedEffect(offlineToastNames) {
        if (offlineToastNames.isNotEmpty()) {
            delay(3_200L)
            offlineToastNames = emptyList()
        }
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 6.dp, vertical = 6.dp),
    ) {
        val isLandscapeWide = maxWidth > maxHeight * 1.12f
        val isCompact = if (isLandscapeWide) maxHeight < 420.dp else (maxHeight < 680.dp || maxWidth < 360.dp)

        if (isLandscapeWide) {
            val boardSide = minOf(maxHeight - 8.dp, (maxWidth - 20.dp) * 0.56f, 660.dp).coerceAtLeast(180.dp)
            Row(
                Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(boardSide)) {
                    LudoBoard(
                        state = state,
                        rules = vm.rules,
                        interactive = vm.canMoveCurrentTurn,
                        onToken = vm::onTokenClicked,
                        turnTimerFraction = timerFractionProvider,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                Column(
                    Modifier
                        .weight(1f)
                        .widthIn(max = 460.dp)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.SpaceEvenly,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    GameTopCrestBar3D(
                        state = state,
                        vm = vm,
                        compact = isCompact,
                        bengaliDigits = bengaliDigits,
                        nameOf = ::nameOf,
                        onOpenPause = { showPauseDialog = true },
                        onOpenChat = { showChatSheet = true },
                        onOpenHostPlayers = { showHostPlayersDialog = true },
                    )
                    if (vm.mode != Mode.LOCAL && vm.transportKind == TransportKind.ONLINE) {
                        VoiceChatBar3D(vm = vm, onRequestJoin = onRequestVoiceJoin, compact = true)
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CourtDicePod3D(
                            courtColor = PlayerColor.RED,
                            isRightSide = false,
                            isTopRow = true,
                            diceVal = courtDiceValue(PlayerColor.RED),
                            courtRollId = courtRollId(PlayerColor.RED),
                            state = state,
                            vm = vm,
                            compact = isCompact,
                            turnTimerFraction = timerFractionProvider,
                            modifier = Modifier.weight(1f),
                        )
                        CourtDicePod3D(
                            courtColor = PlayerColor.GREEN,
                            isRightSide = true,
                            isTopRow = true,
                            diceVal = courtDiceValue(PlayerColor.GREEN),
                            courtRollId = courtRollId(PlayerColor.GREEN),
                            state = state,
                            vm = vm,
                            compact = isCompact,
                            turnTimerFraction = timerFractionProvider,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CourtDicePod3D(
                            courtColor = PlayerColor.BLUE,
                            isRightSide = false,
                            isTopRow = false,
                            diceVal = courtDiceValue(PlayerColor.BLUE),
                            courtRollId = courtRollId(PlayerColor.BLUE),
                            state = state,
                            vm = vm,
                            compact = isCompact,
                            turnTimerFraction = timerFractionProvider,
                            modifier = Modifier.weight(1f),
                        )
                        CourtDicePod3D(
                            courtColor = PlayerColor.YELLOW,
                            isRightSide = true,
                            isTopRow = false,
                            diceVal = courtDiceValue(PlayerColor.YELLOW),
                            courtRollId = courtRollId(PlayerColor.YELLOW),
                            state = state,
                            vm = vm,
                            compact = isCompact,
                            turnTimerFraction = timerFractionProvider,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        } else {
            val baseReserved = if (isCompact) 172.dp else 198.dp
            val trayClearance = if (vm.rules.stackedDiceRoll) (if (isCompact) 48.dp else 54.dp) else 0.dp
            val reservedVertical = baseReserved + trayClearance * 2
            val boardSide = minOf(
                maxWidth - 2.dp,
                (maxHeight - reservedVertical).coerceAtLeast(200.dp),
                620.dp,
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
                    state = state,
                    vm = vm,
                    compact = isCompact,
                    bengaliDigits = bengaliDigits,
                    nameOf = ::nameOf,
                    onOpenPause = { showPauseDialog = true },
                    onOpenChat = { showChatSheet = true },
                    onOpenHostPlayers = { showHostPlayersDialog = true },
                )
                if (vm.mode != Mode.LOCAL && vm.transportKind == TransportKind.ONLINE) {
                    VoiceChatBar3D(vm = vm, onRequestJoin = onRequestVoiceJoin, compact = true)
                }

                val viewQuarterTurns = quarterTurnsToBottomRight(vm.myPrimaryCourtColor)
                val topLeftColor = courtColorAtCorner(ScreenCorner.TOP_LEFT, viewQuarterTurns)
                val topRightColor = courtColorAtCorner(ScreenCorner.TOP_RIGHT, viewQuarterTurns)
                val bottomLeftColor = courtColorAtCorner(ScreenCorner.BOTTOM_LEFT, viewQuarterTurns)
                val bottomRightColor = courtColorAtCorner(ScreenCorner.BOTTOM_RIGHT, viewQuarterTurns)

                Column(
                    Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CourtDicePod3D(
                            courtColor = topLeftColor,
                            isRightSide = false,
                            isTopRow = true,
                            diceVal = courtDiceValue(topLeftColor),
                            courtRollId = courtRollId(topLeftColor),
                            state = state,
                            vm = vm,
                            compact = isCompact,
                            turnTimerFraction = timerFractionProvider,
                            modifier = Modifier.weight(1f),
                        )
                        CourtDicePod3D(
                            courtColor = topRightColor,
                            isRightSide = true,
                            isTopRow = true,
                            diceVal = courtDiceValue(topRightColor),
                            courtRollId = courtRollId(topRightColor),
                            state = state,
                            vm = vm,
                            compact = isCompact,
                            turnTimerFraction = timerFractionProvider,
                            modifier = Modifier.weight(1f),
                        )
                    }

                    Box(Modifier.size(boardSide)) {
                        LudoBoard(
                            state = state,
                            rules = vm.rules,
                            interactive = vm.canMoveCurrentTurn,
                            onToken = vm::onTokenClicked,
                            viewQuarterTurns = viewQuarterTurns,
                            turnTimerFraction = timerFractionProvider,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CourtDicePod3D(
                            courtColor = bottomLeftColor,
                            isRightSide = false,
                            isTopRow = false,
                            diceVal = courtDiceValue(bottomLeftColor),
                            courtRollId = courtRollId(bottomLeftColor),
                            state = state,
                            vm = vm,
                            compact = isCompact,
                            turnTimerFraction = timerFractionProvider,
                            modifier = Modifier.weight(1f),
                        )
                        CourtDicePod3D(
                            courtColor = bottomRightColor,
                            isRightSide = true,
                            isTopRow = false,
                            diceVal = courtDiceValue(bottomRightColor),
                            courtRollId = courtRollId(bottomRightColor),
                            state = state,
                            vm = vm,
                            compact = isCompact,
                            turnTimerFraction = timerFractionProvider,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                Spacer(Modifier.height(2.dp))
            }
        }

        AnimatedVisibility(
            visible = offlineToastNames.isNotEmpty(),
            enter = slideInVertically(initialOffsetY = { -it }) + fadeIn(tween(180)),
            exit = slideOutVertically(targetOffsetY = { -it }) + fadeOut(tween(200)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 4.dp, start = 12.dp, end = 12.dp),
        ) {
            OfflinePlayersBoardBanner(
                offlineNames = offlineToastNames,
                onDismiss = { offlineToastNames = emptyList() },
            )
        }
    }

    if (showPauseDialog) {
        PauseMenu3DDialog(
            vm = vm,
            onResume = { showPauseDialog = false },
            onQuitToHome = {
                showPauseDialog = false
                onLeaveRequest()
            },
        )
    }

    if (showChatSheet) {
        QuickChat3DDialog(
            teamPlay = vm.rules.teamPlay,
            allowCustomText = vm.mode != Mode.LOCAL && vm.transportKind == TransportKind.ONLINE,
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
            vm = vm,
            state = state,
            seats = seats,
            teamPlay = vm.rules.teamPlay,
            bengaliDigits = bengaliDigits,
            nameOf = ::nameOf,
            onRematch = vm::votePlayAgain,
            onRequestVoiceJoin = onRequestVoiceJoin,
            onHome = vm::goHome,
        )
    }
}

@Composable
private fun GameTopCrestBar3D(
    state: GameState,
    vm: GameViewModel,
    compact: Boolean,
    bengaliDigits: Boolean,
    nameOf: (Int) -> String,
    onOpenPause: () -> Unit,
    onOpenChat: () -> Unit,
    onOpenHostPlayers: () -> Unit = {},
) {
    val btnSize = if (compact) 36.dp else 40.dp
    val ev = state.lastEvent
    val partnerCanAssistNow = vm.canMoveCurrentTurn && !vm.isMyTurn
    val eventSubtitle = if (partnerCanAssistNow) {
        stringResource(R.string.partner_coop_can_move)
    } else when (ev.type) {
        EventType.CAPTURED -> stringResource(R.string.ev_captured, nameOf(ev.player), nameOf(ev.victim))
        EventType.REACHED_HOME -> stringResource(R.string.ev_home, nameOf(ev.player))
        EventType.PLAYER_FINISHED -> stringResource(R.string.ev_finished, nameOf(ev.player))
        EventType.NO_MOVE -> if (ev.dice in 1..6) {
            stringResource(R.string.ev_no_move, nameOf(ev.player), ev.dice).toLocalizedDigits(bengaliDigits)
        } else {
            stringResource(R.string.turn_skipped_timeout, nameOf(ev.player))
        }
        EventType.THREE_SIXES -> stringResource(R.string.ev_three_sixes, nameOf(ev.player))
        else -> buildList {
            if (vm.rules.rushDurationSeconds > 0) {
                val mins = vm.rushRemainingSeconds / 60
                val secs = vm.rushRemainingSeconds % 60
                val clock = "%02d:%02d".format(mins, secs).toLocalizedDigits(bengaliDigits)
                add("⏱ $clock")
            }
            if (vm.rules.teamPlay) add("2v2".toLocalizedDigits(bengaliDigits))
            if (vm.rules.turnTimerSeconds > 0) {
                add(stringResource(R.string.timer_seconds, vm.rules.turnTimerSeconds).toLocalizedDigits(bengaliDigits))
            }
        }.joinToString(" · ")
    }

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
            if (eventSubtitle.isNotEmpty()) {
                Text(
                    eventSubtitle,
                    fontSize = 10.5.sp,
                    color = if (partnerCanAssistNow) Color(0xFF86EFAC) else Color(0xFFBAE6FD),
                    fontWeight = FontWeight.Bold,
                    lineHeight = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        if (vm.mode != Mode.LOCAL && (vm.transportKind == TransportKind.ONLINE || vm.transportKind == TransportKind.WIFI)) {
            NetworkSignalBadge3D(vm = vm, bengaliDigits = bengaliDigits, compact = compact)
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
            kind = QuickIconKind.CHAT,
            contentDescription = stringResource(R.string.quick_chat),
            onClick = onOpenChat,
            size = btnSize,
        )
    }
}

/**
 * Isolated composable scope for live network signal bars & silent Online resync badge so Ping/RTT updates
 * never trigger recomposition of [GameTopCrestBar3D] or [GameScreen].
 */
@Composable
private fun NetworkSignalBadge3D(
    vm: GameViewModel,
    bengaliDigits: Boolean,
    compact: Boolean,
) {
    val resyncing = vm.isResyncingNetwork
    val pingMs = vm.networkPingMs
    val barsActive = when {
        resyncing -> 1
        pingMs <= 0L -> 2
        pingMs < 100L -> 4
        pingMs < 180L -> 3
        pingMs < 320L -> 2
        else -> 1
    }
    val signalColor = when {
        resyncing -> Color(0xFFFACC15)
        pingMs <= 0L -> Color(0xFF93C5FD)
        barsActive == 4 -> Color(0xFF4ADE80)
        barsActive == 3 -> Color(0xFF86EFAC)
        barsActive == 2 -> Color(0xFFFACC15)
        else -> Color(0xFFEF4444)
    }

    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF061539).copy(alpha = 0.82f))
            .border(1.dp, signalColor.copy(alpha = 0.68f), RoundedCornerShape(10.dp))
            .padding(horizontal = if (compact) 5.dp else 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Canvas(Modifier.size(width = 14.dp, height = 11.dp)) {
            val barW = size.width * 0.19f
            val gap = (size.width - barW * 4f) / 3f
            val heights = floatArrayOf(0.34f, 0.56f, 0.78f, 1.0f)
            for (i in 0..3) {
                val bh = size.height * heights[i]
                val bx = i * (barW + gap)
                val by = size.height - bh
                drawRoundRect(
                    color = if (i < barsActive) signalColor else Color.White.copy(alpha = 0.20f),
                    topLeft = Offset(bx, by),
                    size = Size(barW, bh),
                    cornerRadius = CornerRadius(barW * 0.45f, barW * 0.45f),
                )
            }
        }
        val labelText = when {
            resyncing -> stringResource(R.string.net_resyncing_short)
            pingMs <= 0L -> "…"
            pingMs > 999L -> "${999.formatLocalized(bengaliDigits)}+ms"
            else -> "${pingMs.toInt().formatLocalized(bengaliDigits)}ms"
        }
        Text(
            text = labelText,
            color = if (resyncing) Color(0xFFFEF08A) else signalColor,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1,
        )
    }
}

/**
 * Ultra-Clean Per-Court 3D Dock:
 * Contains ONLY the Player's Name and that Court's 3D Dice — zero extra text, symbols, dots, or turn-transfer animations!
 */
@Composable
private fun CourtDicePod3D(
    courtColor: PlayerColor,
    isRightSide: Boolean,
    isTopRow: Boolean = true,
    diceVal: Int,
    courtRollId: Int,
    state: GameState,
    vm: GameViewModel,
    compact: Boolean = false,
    turnTimerFraction: () -> Float = { 0f },
    modifier: Modifier = Modifier,
) {
    val playerIdx = state.players.indexOfFirst { it.color == courtColor }
    val podShape = RoundedCornerShape(16.dp)
    val podHeight = if (compact) 58.dp else 64.dp
    val diceSize = if (compact) 44.dp else 50.dp
    val trayTotalHeight = if (compact) 45.dp else 50.dp

    if (playerIdx < 0) {
        Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
            if (vm.rules.stackedDiceRoll && isTopRow) {
                Spacer(Modifier.height(trayTotalHeight + 2.dp))
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(podHeight)
                    .clip(podShape)
                    .background(Color(0xFF07163E).copy(alpha = 0.28f))
                    .border(1.dp, courtColor.ui.copy(alpha = 0.20f), podShape),
            )
            if (vm.rules.stackedDiceRoll && !isTopRow) {
                Spacer(Modifier.height(trayTotalHeight + 2.dp))
            }
        }
        return
    }

    val p = state.players[playerIdx]
    val seat = vm.gameSeats.getOrNull(playerIdx)
    val bengaliDigits = isBanglaLocale()
    val isCurrent = playerIdx == state.current && state.phase != Phase.OVER
    val canRollHere = isCurrent && vm.isMyTurn && state.phase == Phase.ROLL
    val bubble = vm.chatBubbles[courtColor]
    val isMyPod = courtColor == vm.myPrimaryCourtColor
    val isOfflineAi = vm.mode != Mode.LOCAL && seat?.type == SeatType.AI && seat.owner.startsWith("c")

    val bgBrush = if (isCurrent) {
        Brush.verticalGradient(listOf(Color(0xFF0F766E), Color(0xFF134E4A)))
    } else {
        Brush.verticalGradient(listOf(Color(0xFF0A2D38), Color(0xFF06181F)))
    }
    val borderBrush = if (isCurrent) {
        Brush.verticalGradient(listOf(Color(0xFFFEF08A), LudoColors.Gold, Color(0xFF4ADE80)))
    } else if (isOfflineAi) {
        Brush.verticalGradient(listOf(Color(0xFFF87171).copy(alpha = 0.78f), Color(0xFF991B1B).copy(alpha = 0.85f)))
    } else {
        Brush.verticalGradient(listOf(courtColor.ui.copy(alpha = 0.7f), LudoColors.GoldDeep.copy(alpha = 0.75f)))
    }

    @Composable
    fun CourtDiceSlot() {
        val isOptimisticSpinning = isCurrent && vm.optimisticRollingColor == courtColor
        Box(contentAlignment = Alignment.Center) {
            Dice(
                value = diceVal,
                rollId = courtRollId,
                color = courtColor.ui,
                enabled = canRollHere && !isOptimisticSpinning,
                onClick = vm::onRollClicked,
                size = diceSize,
                isOptimisticRolling = isOptimisticSpinning,
                isCurrentTurn = isCurrent,
            )
        }
    }

    @Composable
    fun PlayerAvatarWithVoiceRing() {
        // Read voiceChat state strictly inside this tiny leaf composable so speaking callbacks never recompose CourtDicePod3D!
        val isSpeaking = vm.voiceChat.isJoined && (
            (isMyPod && vm.voiceChat.isLocalSpeaking) ||
                (!isMyPod && seat?.type == SeatType.REMOTE && vm.voiceChat.isRemoteSpeaking)
            )
        val avSize = if (compact) 30.dp else 34.dp
        val ringBoxSize = avSize + 10.dp
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(ringBoxSize)) {
            if (isSpeaking) {
                val pulse = rememberInfiniteTransition(label = "voicePulse")
                val ringScale by pulse.animateFloat(
                    initialValue = 0.92f,
                    targetValue = 1.26f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(750, easing = FastOutSlowInEasing),
                        repeatMode = RepeatMode.Restart,
                    ),
                    label = "voiceRingScale",
                )
                val ringAlpha by pulse.animateFloat(
                    initialValue = 0.85f,
                    targetValue = 0f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(750, easing = FastOutSlowInEasing),
                        repeatMode = RepeatMode.Restart,
                    ),
                    label = "voiceRingAlpha",
                )
                Box(
                    Modifier
                        .size(avSize)
                        .graphicsLayer {
                            scaleX = ringScale
                            scaleY = ringScale
                            alpha = ringAlpha
                        }
                        .border(2.2.dp, Color(0xFF4ADE80), CircleShape),
                )
            }
            if (isCurrent && vm.rules.turnTimerSeconds > 0) {
                Canvas(Modifier.fillMaxSize()) {
                    val frac = turnTimerFraction().coerceIn(0f, 1f)
                    if (frac > 0.005f) {
                        val strokePx = 3.2.dp.toPx()
                        val inset = strokePx / 2f
                        val arcSize = Size(size.width - strokePx, size.height - strokePx)
                        val timerColor = when {
                            frac > 0.50f -> Color(0xFF4ADE80)
                            frac > 0.25f -> Color(0xFFFACC15)
                            else -> Color(0xFFEF4444)
                        }
                        drawArc(
                            color = Color.Black.copy(alpha = 0.40f),
                            startAngle = 0f,
                            sweepAngle = 360f,
                            useCenter = false,
                            topLeft = Offset(inset, inset),
                            size = arcSize,
                            style = Stroke(width = strokePx),
                        )
                        drawArc(
                            color = timerColor,
                            startAngle = -90f,
                            sweepAngle = 360f * frac,
                            useCenter = false,
                            topLeft = Offset(inset, inset),
                            size = arcSize,
                            style = Stroke(width = strokePx, cap = StrokeCap.Round),
                        )
                    }
                }
            }
            Box(
                Modifier
                    .size(avSize)
                    .clip(CircleShape)
                    .background(if (isOfflineAi) Color(0xFF3F1219) else Color(0xFF042F2E))
                    .border(
                        width = if (isSpeaking) 2.2.dp else 1.5.dp,
                        color = when {
                            isSpeaking -> Color(0xFF4ADE80)
                            isOfflineAi -> Color(0xFFF87171)
                            else -> LudoColors.GoldLight
                        },
                        shape = CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(seat?.avatar ?: "🎲", fontSize = if (compact) 14.sp else 16.sp)
            }
        }
    }

    @Composable
    fun PlayerPodInfo(alignEnd: Boolean, infoModifier: Modifier) {
        val rawName = seat?.name ?: p.name
        val displayName = if (isOfflineAi) rawName.substringBefore(" (").trim().ifBlank { rawName } else rawName
        val showLifeHearts = !isOfflineAi && vm.rules.maxMissedTurns > 0 && seat?.type != SeatType.AI
        val remainingLives = (vm.rules.maxMissedTurns - p.missedTurns).coerceIn(0, vm.rules.maxMissedTurns)
        val showSixWarning = !isOfflineAi &&
            isCurrent &&
            state.phase != Phase.OVER &&
            vm.rules.maxConsecutiveSixes == 3 &&
            state.consecutiveSixes >= 2
        val sideCaptures = if (vm.rules.teamPlay) {
            state.players.filter { it.color.teamId == p.color.teamId }.sumOf { it.captures }
        } else {
            p.captures
        }
        val showHomeLock = !isOfflineAi && vm.rules.mustCaptureToEnterHome && sideCaptures == 0
        val showRushScore = !isOfflineAi && vm.rules.rushDurationSeconds > 0
        val hasStatusRow = showLifeHearts || showSixWarning || showHomeLock || showRushScore

        Column(
            modifier = infoModifier,
            horizontalAlignment = if (alignEnd) Alignment.End else Alignment.Start,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            OutlinedGameText(
                text = displayName,
                fontSize = if (compact || isOfflineAi || hasStatusRow) 12.sp else 14.sp,
                fillColor = if (isCurrent) Color(0xFFFFF59D) else Color.White,
                outlineWidthPx = 3.5f,
                textAlign = if (alignEnd) TextAlign.End else TextAlign.Start,
                maxLines = 1,
            )
            if (isOfflineAi) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xAA7F1D1D))
                        .border(0.8.dp, Color(0xFFF87171).copy(alpha = 0.85f), RoundedCornerShape(6.dp))
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Box(
                        Modifier
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFEF4444)),
                    )
                    Text(
                        text = stringResource(R.string.player_offline_ai_badge),
                        color = Color(0xFFFECACA),
                        fontSize = 8.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        lineHeight = 10.sp,
                        maxLines = 1,
                    )
                }
            } else if (hasStatusRow) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (showRushScore) {
                        Text(
                            text = "★${p.score.formatLocalized(bengaliDigits)}",
                            color = Color(0xFFFDE047),
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            lineHeight = 11.sp,
                            maxLines = 1,
                        )
                    }
                    if (showLifeHearts) {
                        Row(horizontalArrangement = Arrangement.spacedBy(1.5.dp), verticalAlignment = Alignment.CenterVertically) {
                            for (lifeIdx in 0 until vm.rules.maxMissedTurns) {
                                val alive = lifeIdx < remainingLives
                                Text(
                                    text = "♥",
                                    color = if (alive) Color(0xFFFB7185) else Color(0xFF64748B).copy(alpha = 0.45f),
                                    fontSize = 9.5.sp,
                                    lineHeight = 11.sp,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                    if (showHomeLock) {
                        Text(
                            text = "🔒",
                            fontSize = 8.5.sp,
                            lineHeight = 11.sp,
                            maxLines = 1,
                        )
                    }
                    if (showSixWarning) {
                        Text(
                            text = stringResource(R.string.six_streak_warn),
                            color = Color(0xFFFEF08A),
                            fontSize = 8.sp,
                            fontWeight = FontWeight.ExtraBold,
                            lineHeight = 10.sp,
                            maxLines = 1,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color(0xCCB45309))
                                .border(0.7.dp, Color(0xFFFACC15), RoundedCornerShape(4.dp))
                                .padding(horizontal = 3.5.dp, vertical = 0.5.dp),
                        )
                    }
                }
            }
        }
    }

    val showPlayerDiceTray = vm.rules.stackedDiceRoll &&
        isCurrent &&
        state.phase != Phase.OVER &&
        state.pendingDice.isNotEmpty() &&
        (state.pendingDice.size > 1 || state.phase == Phase.ROLL || state.lastEvent.type != EventType.ROLLED)
    val playablePendingIndices = if (showPlayerDiceTray && state.phase == Phase.MOVE) {
        vm.playablePendingDieIndices()
    } else {
        emptySet()
    }

    @Composable
    fun StackedDiceTraySlot() {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(trayTotalHeight + 2.dp),
            contentAlignment = if (isTopRow) Alignment.BottomCenter else Alignment.TopCenter,
        ) {
            AnimatedVisibility(
                visible = showPlayerDiceTray,
                enter = scaleIn(
                    initialScale = 0.55f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMediumLow,
                    ),
                ) + fadeIn(tween(150)),
                exit = scaleOut(targetScale = 0.65f, animationSpec = tween(140)) + fadeOut(tween(140)),
            ) {
                LudoStarPlayerDiceTray(
                    pendingDice = state.pendingDice,
                    activeDieIndex = state.activeDieIndex,
                    playableIndices = playablePendingIndices,
                    isMovePhase = state.phase == Phase.MOVE,
                    isTopRow = isTopRow,
                    interactive = vm.canMoveCurrentTurn,
                    compact = compact,
                    trayTotalHeight = trayTotalHeight,
                    onSelectDie = vm::onSelectPendingDie,
                )
            }
        }
    }

    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        if (vm.rules.stackedDiceRoll && isTopRow) {
            StackedDiceTraySlot()
        }
        Box(Modifier.fillMaxWidth()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(podHeight)
                    .shadow(if (isCurrent) 8.dp else 3.dp, podShape)
                    .clip(podShape)
                    .background(bgBrush)
                    .border(width = if (isCurrent) 2.6.dp else 1.5.dp, brush = borderBrush, shape = podShape)
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (isRightSide) {
                    CourtDiceSlot()
                    PlayerPodInfo(alignEnd = true, infoModifier = Modifier.weight(1f))
                    PlayerAvatarWithVoiceRing()
                } else {
                    PlayerAvatarWithVoiceRing()
                    PlayerPodInfo(alignEnd = false, infoModifier = Modifier.weight(1f))
                    CourtDiceSlot()
                }
            }

            val bubbleOffset = if (showPlayerDiceTray) (trayTotalHeight + 62.dp) else 64.dp
            androidx.compose.animation.AnimatedVisibility(
                visible = bubble != null,
            enter = scaleIn(
                initialScale = 0.35f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMedium,
                ),
            ) + fadeIn(tween(180)),
            exit = scaleOut(targetScale = 0.65f, animationSpec = tween(180)) + fadeOut(tween(180)),
            modifier = Modifier
                .align(if (isTopRow) Alignment.TopCenter else Alignment.BottomCenter)
                .offset(y = if (isTopRow) -bubbleOffset else bubbleOffset),
        ) {
            if (bubble != null) {
                val kind3D = Emoji3DKind.fromEmoji(bubble.emoji)
                if (bubble.text.isEmpty() && kind3D != null) {
                    // Authentic 60fps 3D Animated Emoji floating above/below player's name
                    Animated3DEmoji(
                        kind = kind3D,
                        size = if (compact) 58.dp else 66.dp,
                    )
                } else {
                    val emojiAnim = rememberInfiniteTransition(label = "emojiReactionAnim")
                    val emojiScale by emojiAnim.animateFloat(
                        initialValue = 0.92f,
                        targetValue = 1.16f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(480, easing = FastOutSlowInEasing),
                            repeatMode = RepeatMode.Reverse,
                        ),
                        label = "emojiScale",
                    )
                    val emojiWiggle by emojiAnim.animateFloat(
                        initialValue = -10f,
                        targetValue = 10f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(380, easing = FastOutSlowInEasing),
                            repeatMode = RepeatMode.Reverse,
                        ),
                        label = "emojiWiggle",
                    )
                    val floatY by emojiAnim.animateFloat(
                        initialValue = -3f,
                        targetValue = 3f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(560, easing = FastOutSlowInEasing),
                            repeatMode = RepeatMode.Reverse,
                        ),
                        label = "emojiFloatY",
                    )

                    if (bubble.text.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .graphicsLayer { translationY = floatY }
                                .size(52.dp)
                                .shadow(10.dp, CircleShape)
                                .clip(CircleShape)
                                .background(
                                    Brush.radialGradient(
                                        listOf(Color(0xFF155E75), Color(0xFF0A2E38), Color(0xFF06181F)),
                                    ),
                                )
                                .border(2.2.dp, LudoColors.GoldLight, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = bubble.emoji,
                                fontSize = 30.sp,
                                modifier = Modifier.graphicsLayer {
                                    scaleX = emojiScale
                                    scaleY = emojiScale
                                    rotationZ = emojiWiggle
                                },
                            )
                        }
                    } else {
                        // Crisp floating speech pill for quick phrases & Online typed chat messages
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = Color(0xFFFFFBEB),
                            border = BorderStroke(2.dp, LudoColors.Gold),
                            shadowElevation = 9.dp,
                            modifier = Modifier
                                .graphicsLayer { translationY = floatY }
                                .widthIn(max = 180.dp),
                        ) {
                            Row(
                                Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                if (kind3D != null) {
                                    Animated3DEmoji(kind = kind3D, size = 28.dp)
                                } else if (bubble.emoji.isNotEmpty()) {
                                    Text(
                                        text = bubble.emoji,
                                        fontSize = 18.sp,
                                        modifier = Modifier.graphicsLayer {
                                            scaleX = emojiScale
                                            scaleY = emojiScale
                                            rotationZ = emojiWiggle * 0.7f
                                        },
                                    )
                                }
                                Text(
                                    text = bubble.text,
                                    color = Color(0xFF0F172A),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
        }
        if (vm.rules.stackedDiceRoll && !isTopRow) {
            StackedDiceTraySlot()
        }
    }
}

// =================================================================== 3D Pause Menu, Quick Chat, Victory Podium & Leave Dialogs

@Composable
private fun PauseMenu3DDialog(
    vm: GameViewModel,
    onResume: () -> Unit,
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
    allowCustomText: Boolean = false,
    onSend: (emoji: String, text: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val emojis3D = Emoji3DKind.pickerOrder
    val phrases = buildList {
        if (teamPlay) add("🤝" to stringResource(R.string.chat_partner_move))
        add("⏳" to stringResource(R.string.chat_hurry))
        add("😍" to stringResource(R.string.chat_nice))
        add("😱" to stringResource(R.string.chat_oh_no))
        add("😎" to stringResource(R.string.chat_gg))
        if (teamPlay) add("🙏" to stringResource(R.string.chat_thanks))
    }
    var customMsg by remember { mutableStateOf("") }
    fun submitCustomMessage() {
        val cleaned = customMsg.trim().take(80)
        if (cleaned.isNotEmpty()) {
            onSend("💬", cleaned)
        }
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
            Column(
                Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                emojis3D.chunked(4).forEach { rowKinds ->
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        rowKinds.forEach { kind ->
                            Box(
                                Modifier
                                    .weight(1f)
                                    .height(58.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(
                                        Brush.radialGradient(
                                            listOf(Color(0xFF114656), Color(0xFF061A22)),
                                        ),
                                    )
                                    .border(1.5.dp, LudoColors.Gold.copy(alpha = 0.85f), RoundedCornerShape(16.dp))
                                    .clickable { onSend(kind.code, "") },
                                contentAlignment = Alignment.Center,
                            ) {
                                Animated3DEmoji(kind = kind, size = 48.dp)
                            }
                        }
                    }
                }
            }
            if (allowCustomText) {
                Spacer(Modifier.height(12.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = customMsg,
                        onValueChange = { if (it.length <= 80) customMsg = it },
                        placeholder = {
                            Text(
                                text = stringResource(R.string.chat_type_placeholder),
                                color = Color(0xFF94A3B8),
                                fontSize = 13.sp,
                            )
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { submitCustomMessage() }),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            focusedBorderColor = LudoColors.GoldLight,
                            unfocusedBorderColor = LudoColors.Gold.copy(alpha = 0.55f),
                            focusedContainerColor = Color(0xFF061A22),
                            unfocusedContainerColor = Color(0xFF061A22),
                            cursorColor = LudoColors.GoldLight,
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f),
                    )
                    val canSend = customMsg.isNotBlank()
                    Box(
                        Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(
                                if (canSend) {
                                    Brush.verticalGradient(listOf(Color(0xFF22C55E), Color(0xFF15803D)))
                                } else {
                                    Brush.verticalGradient(listOf(Color(0xFF1E3A44), Color(0xFF0F252C)))
                                },
                            )
                            .border(
                                width = 1.5.dp,
                                color = if (canSend) Color(0xFF86EFAC) else Color.White.copy(alpha = 0.2f),
                                shape = CircleShape,
                            )
                            .clickable(enabled = canSend) { submitCustomMessage() },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = stringResource(R.string.chat_send),
                            tint = if (canSend) Color.White else Color(0xFF64748B),
                            modifier = Modifier.size(21.dp),
                        )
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
private fun OfflinePlayersBoardBanner(
    offlineNames: List<String>,
    onDismiss: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    if (offlineNames.isEmpty()) return
    val joinedNames = offlineNames.joinToString(", ")
    Row(
        modifier = modifier
            .shadow(8.dp, RoundedCornerShape(999.dp))
            .clip(RoundedCornerShape(999.dp))
            .background(Brush.horizontalGradient(listOf(Color(0xF07F1D1D), Color(0xF0991B1B))))
            .border(1.4.dp, Color(0xFFFCA5A5), RoundedCornerShape(999.dp))
            .clickable(onClick = onDismiss)
            .padding(horizontal = 12.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Box(
            Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(Color(0xFFEF4444))
                .border(1.2.dp, Color.White, CircleShape),
        )
        Text(
            text = stringResource(R.string.player_offline_board_banner, joinedNames),
            color = Color.White,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 11.5.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private val miniDiePips: Map<Int, List<Offset>> = mapOf(
    1 to listOf(Offset(0.50f, 0.50f)),
    2 to listOf(Offset(0.28f, 0.28f), Offset(0.72f, 0.72f)),
    3 to listOf(Offset(0.27f, 0.27f), Offset(0.50f, 0.50f), Offset(0.73f, 0.73f)),
    4 to listOf(Offset(0.28f, 0.28f), Offset(0.72f, 0.28f), Offset(0.28f, 0.72f), Offset(0.72f, 0.72f)),
    5 to listOf(Offset(0.28f, 0.28f), Offset(0.72f, 0.28f), Offset(0.50f, 0.50f), Offset(0.28f, 0.72f), Offset(0.72f, 0.72f)),
    6 to listOf(
        Offset(0.28f, 0.23f),
        Offset(0.72f, 0.23f),
        Offset(0.28f, 0.50f),
        Offset(0.72f, 0.50f),
        Offset(0.28f, 0.77f),
        Offset(0.72f, 0.77f),
    ),
)

/**
 * Ludo Star-style per-player floating mini 3D dice capsule tray (exclusively for Custom Team Ludo 2v2 stacked rolls).
 * Attaches directly above top-row pods (with downward golden pointer) and below bottom-row pods (with upward golden pointer).
 */
@Composable
private fun LudoStarPlayerDiceTray(
    pendingDice: List<Int>,
    activeDieIndex: Int,
    playableIndices: Set<Int> = pendingDice.indices.toSet(),
    isMovePhase: Boolean,
    isTopRow: Boolean,
    interactive: Boolean,
    compact: Boolean,
    trayTotalHeight: Dp,
    onSelectDie: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val pointerHeight = 7.dp
    val capsuleHeight = (trayTotalHeight - pointerHeight).coerceAtLeast(34.dp)
    val dieSize = if (compact) 26.dp else 30.dp
    val capsuleShape = RoundedCornerShape(14.dp)
    val goldBorderBrush = Brush.verticalGradient(
        listOf(Color(0xFFFEF08A), LudoColors.Gold, Color(0xFFD97706)),
    )

    @Composable
    fun TrayPointer(pointsDown: Boolean) {
        Canvas(Modifier.size(width = 14.dp, height = pointerHeight)) {
            val w = size.width
            val h = size.height
            val tri = Path().apply {
                if (pointsDown) {
                    moveTo(0f, 0f)
                    lineTo(w, 0f)
                    lineTo(w * 0.5f, h)
                } else {
                    moveTo(0f, h)
                    lineTo(w * 0.5f, 0f)
                    lineTo(w, h)
                }
                close()
            }
            drawPath(
                path = tri,
                color = if (pointsDown) Color(0xF2051A22) else Color(0xF20B2F3B),
            )
            val strokePx = 1.8.dp.toPx()
            if (pointsDown) {
                drawLine(LudoColors.Gold, Offset(0f, 0f), Offset(w * 0.5f, h), strokeWidth = strokePx, cap = StrokeCap.Round)
                drawLine(LudoColors.Gold, Offset(w * 0.5f, h), Offset(w, 0f), strokeWidth = strokePx, cap = StrokeCap.Round)
            } else {
                drawLine(Color(0xFFFEF08A), Offset(0f, h), Offset(w * 0.5f, 0f), strokeWidth = strokePx, cap = StrokeCap.Round)
                drawLine(Color(0xFFFEF08A), Offset(w * 0.5f, 0f), Offset(w, h), strokeWidth = strokePx, cap = StrokeCap.Round)
            }
        }
    }

    Column(
        modifier = modifier.height(trayTotalHeight),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (!isTopRow) {
            TrayPointer(pointsDown = false)
        }
        Row(
            modifier = Modifier
                .height(capsuleHeight)
                .shadow(10.dp, capsuleShape)
                .clip(capsuleShape)
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xF50B2F3B), Color(0xF5051A22)),
                    ),
                )
                .border(1.8.dp, goldBorderBrush, capsuleShape)
                .padding(horizontal = if (compact) 8.dp else 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 8.dp),
        ) {
            pendingDice.forEachIndexed { idx, die ->
                val isPlayable = !isMovePhase || idx in playableIndices
                Mini3DQueuedDie(
                    value = die,
                    isSelected = isMovePhase && idx == activeDieIndex,
                    playable = isPlayable,
                    enabled = isMovePhase && interactive && isPlayable,
                    size = dieSize,
                    onClick = { onSelectDie(idx) },
                )
            }
            if (!isMovePhase) {
                Mini3DPendingRollSlot(size = dieSize)
            }
        }
        if (isTopRow) {
            TrayPointer(pointsDown = true)
        }
    }
}

@Composable
private fun Mini3DQueuedDie(
    value: Int,
    isSelected: Boolean,
    playable: Boolean = true,
    enabled: Boolean,
    size: Dp,
    onClick: () -> Unit,
) {
    val safeVal = value.coerceIn(1, 6)
    val glowAlphaState = if (isSelected) {
        val pulseAnim = rememberInfiniteTransition(label = "miniDieGlow")
        pulseAnim.animateFloat(
            initialValue = 0.55f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(560, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "miniDieGlowAlpha",
        )
    } else {
        null
    }

    Box(
        modifier = Modifier
            .size(size)
            .graphicsLayer {
                val sc = if (isSelected) 1.10f else if (playable) 0.96f else 0.90f
                scaleX = sc
                scaleY = sc
                alpha = if (playable) 1f else 0.42f
                translationY = if (isSelected) -1.5.dp.toPx() else 0f
            }
            .clip(RoundedCornerShape(8.dp))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val w = this.size.width
            val h = this.size.height
            val cr = CornerRadius(w * 0.24f, h * 0.24f)
            val lipH = h * 0.08f

            // 1. 3D bottom bevel lip
            drawRoundRect(
                color = if (isSelected) Color(0xFFB45309) else Color(0xFF94A3B8),
                topLeft = Offset(0f, lipH),
                size = Size(w, h - lipH),
                cornerRadius = cr,
            )

            // 2. Glossy white 3D die face
            val faceH = h - lipH
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = if (isSelected) {
                        listOf(Color(0xFFFFFFFF), Color(0xFFFFFBEB), Color(0xFFFEF3C7))
                    } else {
                        listOf(Color(0xFFFFFFFF), Color(0xFFF1F5F9), Color(0xFFCBD5E1))
                    },
                ),
                topLeft = Offset.Zero,
                size = Size(w, faceH),
                cornerRadius = cr,
            )

            // 3. Crisp pips (Crimson red for 1 & 6, deep slate-black for 2..5 — Ludo Star style)
            val pipColor = if (safeVal == 1 || safeVal == 6) Color(0xFFDC2626) else Color(0xFF0F172A)
            val pipR = if (safeVal == 1) w * 0.145f else w * 0.095f
            val coords = miniDiePips[safeVal] ?: miniDiePips.getValue(6)
            for (pt in coords) {
                val center = Offset(w * pt.x, faceH * pt.y)
                drawCircle(color = pipColor, radius = pipR, center = center)
                drawCircle(
                    color = Color.White.copy(alpha = 0.35f),
                    radius = pipR * 0.34f,
                    center = Offset(center.x - pipR * 0.26f, center.y - pipR * 0.26f),
                )
            }

            // 4. Active golden selection glow border (or subtle clickable hint on other playable dice)
            if (isSelected) {
                val glowAlpha = glowAlphaState?.value ?: 0.85f
                val strokeW = 2.1.dp.toPx()
                drawRoundRect(
                    color = Color(0xFFFDE047).copy(alpha = glowAlpha),
                    topLeft = Offset(strokeW * 0.5f, strokeW * 0.5f),
                    size = Size(w - strokeW, h - strokeW),
                    cornerRadius = cr,
                    style = Stroke(width = strokeW),
                )
            } else if (enabled) {
                val strokeW = 1.2.dp.toPx()
                drawRoundRect(
                    color = Color(0x88FEF08A),
                    topLeft = Offset(strokeW * 0.5f, strokeW * 0.5f),
                    size = Size(w - strokeW, h - strokeW),
                    cornerRadius = cr,
                    style = Stroke(width = strokeW),
                )
            }
        }
    }
}

@Composable
private fun Mini3DPendingRollSlot(size: Dp) {
    val pulse = rememberInfiniteTransition(label = "nextRollSlot")
    val alpha by pulse.animateFloat(
        initialValue = 0.38f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(
            animation = tween(520, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "nextRollSlotAlpha",
    )
    Canvas(Modifier.size(size * 0.88f)) {
        val w = this.size.width
        val h = this.size.height
        val cr = CornerRadius(w * 0.24f, h * 0.24f)
        val strokePx = 1.6.dp.toPx()
        val dash = PathEffect.dashPathEffect(floatArrayOf(w * 0.22f, w * 0.14f), 0f)
        drawRoundRect(
            color = Color(0xFF0F766E).copy(alpha = 0.32f * alpha),
            size = Size(w, h),
            cornerRadius = cr,
        )
        drawRoundRect(
            color = Color(0xFFFDE047).copy(alpha = alpha),
            topLeft = Offset(strokePx * 0.5f, strokePx * 0.5f),
            size = Size(w - strokePx, h - strokePx),
            cornerRadius = cr,
            style = Stroke(width = strokePx, pathEffect = dash),
        )
        val arm = w * 0.18f
        val cx = w * 0.5f
        val cy = h * 0.5f
        drawLine(
            color = Color(0xFFFEF08A).copy(alpha = alpha),
            start = Offset(cx - arm, cy),
            end = Offset(cx + arm, cy),
            strokeWidth = strokePx,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = Color(0xFFFEF08A).copy(alpha = alpha),
            start = Offset(cx, cy - arm),
            end = Offset(cx, cy + arm),
            strokeWidth = strokePx,
            cap = StrokeCap.Round,
        )
    }
}

@Composable
private fun VictoryPodium3DDialog(
    vm: GameViewModel,
    state: GameState,
    seats: List<Seat>,
    teamPlay: Boolean,
    bengaliDigits: Boolean,
    nameOf: (Int) -> String,
    onRematch: () -> Unit,
    onRequestVoiceJoin: () -> Unit,
    onHome: () -> Unit,
) {
    val isMultiplayer = vm.mode != Mode.LOCAL
    val readyCount = vm.rematchReadyIds.size
    val totalVoters = vm.rematchTotalCount.coerceAtLeast(if (isMultiplayer) seats.count { it.type == SeatType.LOCAL || it.type == SeatType.REMOTE }.coerceAtLeast(1) else 1)
    val alreadyVoted = isMultiplayer && vm.hasVotedRematch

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

                // Keep Online Voice Chat live right on the Victory screen so players stay on the line & chat!
                if (isMultiplayer && vm.transportKind == TransportKind.ONLINE) {
                    VoiceChatBar3D(vm = vm, onRequestJoin = onRequestVoiceJoin, compact = true)
                }

                // Show live Play Again readiness counter in Multiplayer
                if (isMultiplayer && readyCount > 0) {
                    Text(
                        text = stringResource(
                            R.string.rematch_ready_status,
                            readyCount.formatLocalized(bengaliDigits),
                            totalVoters.formatLocalized(bengaliDigits),
                        ),
                        color = Color(0xFF86EFAC),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF064E3B))
                            .border(1.dp, Color(0xFF4ADE80), RoundedCornerShape(10.dp))
                            .padding(horizontal = 12.dp, vertical = 5.dp),
                    )
                }

                Spacer(Modifier.height(2.dp))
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
                    Glossy3DButton(
                        text = if (alreadyVoted) stringResource(R.string.rematch_waiting_btn) else stringResource(R.string.rematch),
                        enabled = !alreadyVoted,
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
    val editable = vm.canEditRules
    // Regional rules only exist for Team Ludo (2v2). While a team session is running
    // (or as a client) show the live rules; otherwise edit the saved team preset.
    val r = if (vm.isTeamLuduSession && !editable) vm.rules else vm.teamRules
    fun set(f: (RuleSet) -> RuleSet) {
        if (editable) vm.updateTeamRules(f(r))
    }
    val bengali = isBanglaLocale()

    ScreenScaffold(
        title = stringResource(R.string.rules_title),
        onBack = vm::closeRules,
        bottomNavTab = BottomNavTab.RULES,
        onBottomNav = { handleBottomNav(it, vm) },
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
            }

            // ---------------- Standard (classic) Ludo rules: all modes except Team Ludo
            Royal3DPanel(modifier = Modifier.fillMaxWidth()) {
                OutlinedGameText(
                    text = stringResource(R.string.standard_rules_card_title),
                    fontSize = 16.5.sp,
                    fillColor = Color(0xFFFFF59D),
                    textAlign = TextAlign.Start,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    stringResource(R.string.standard_rules_summary),
                    color = Color.White,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                )
                Spacer(Modifier.height(10.dp))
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
                            selected = vm.standardTurnTimerSeconds == sec,
                            enabled = editable,
                            onClick = { vm.updateStandardTurnTimer(sec) },
                        )
                    }
                }
            }

            // ---------------- Team Ludo (2v2) only: regional rules
            Royal3DPanel(modifier = Modifier.fillMaxWidth(), borderColor = LudoColors.GoldLight) {
                OutlinedGameText(
                    text = stringResource(R.string.team_2v2_only_rules_title),
                    fontSize = 16.5.sp,
                    fillColor = Color(0xFFFFF59D),
                    textAlign = TextAlign.Start,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    stringResource(R.string.team_2v2_only_rules_note),
                    color = Color(0xFFBAE6FD),
                    fontSize = 12.5.sp,
                    lineHeight = 17.sp,
                )
                Spacer(Modifier.height(6.dp))
                RuleSwitch3D(stringResource(R.string.rule_partner_shared), r.partnerSharedControl, editable) { v ->
                    set { it.copy(partnerSharedControl = v) }
                }
                RegionalRules.all.forEach { hook ->
                    RuleSwitch3D(if (bengali) hook.nameBn else hook.nameEn, hook.id in r.customRules, editable) { v ->
                        set { it.copy(customRules = if (v) it.customRules + hook.id else it.customRules - hook.id) }
                    }
                }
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
                Spacer(Modifier.height(10.dp))
                HorizontalDivider(color = Color.White.copy(alpha = 0.14f))
                Spacer(Modifier.height(6.dp))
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
                RuleSwitch3D(stringResource(R.string.rule_stacked_dice), r.stackedDiceRoll, editable) { v -> set { it.copy(stackedDiceRoll = v) } }
                RuleSwitch3D(stringResource(R.string.rule_last_token_capture_bonus), r.lastTokenCaptureNeedsBonus, editable) { v -> set { it.copy(lastTokenCaptureNeedsBonus = v) } }
                RuleSwitch3D(stringResource(R.string.rule_must_capture), r.mustCaptureToEnterHome, editable) { v -> set { it.copy(mustCaptureToEnterHome = v) } }
                RuleSwitch3D(stringResource(R.string.rule_exact), r.exactRollToFinish, editable) { v -> set { it.copy(exactRollToFinish = v) } }
            }

            if (editable) {
                Glossy3DButton(
                    text = stringResource(R.string.reset_defaults),
                    onClick = vm::resetTeamRules,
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
    val bengaliDigits = isBanglaLocale()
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
            ApkDownloadManager3DPanel(
                updater = vm.apkUpdater,
                bengaliDigits = bengaliDigits,
            )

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

// =================================================================== Built-In 3D Auto-Update Settings & In-App Update Popup

@Composable
private fun ApkDownloadManager3DPanel(
    updater: ApkDownloadManager,
    bengaliDigits: Boolean,
) {
    fun formatMb(bytes: Long): String {
        val mb = bytes.toDouble() / (1024.0 * 1024.0)
        return String.format(java.util.Locale.US, "%.1f MB", mb).toLocalizedDigits(bengaliDigits)
    }

    Royal3DPanel(
        modifier = Modifier.fillMaxWidth(),
        borderColor = LudoColors.GoldLight,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Filled.SystemUpdate, contentDescription = null, tint = LudoColors.GoldLight, modifier = Modifier.size(24.dp))
            OutlinedGameText(
                text = stringResource(R.string.apk_manager_section),
                fontSize = 16.sp,
                fillColor = Color(0xFFFFF59D),
                textAlign = TextAlign.Start,
                modifier = Modifier.weight(1f),
            )
        }

        Spacer(Modifier.height(4.dp))
        RuleSwitch3D(
            title = stringResource(R.string.apk_auto_update_switch),
            checked = updater.autoUpdateEnabled,
            enabled = true,
            onChange = updater::setAutoUpdate,
        )

        HorizontalDivider(color = Color.White.copy(alpha = 0.14f))
        Spacer(Modifier.height(6.dp))

        Text(
            stringResource(
                R.string.apk_installed_ver,
                updater.installedVersionName.toLocalizedDigits(bengaliDigits),
            ),
            color = Color(0xFFBAE6FD),
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Bold,
        )

        val remote = updater.remoteManifest
        if (remote != null && updater.isUpdateAvailable) {
            Text(
                stringResource(R.string.apk_remote_ver, remote.versionName.toLocalizedDigits(bengaliDigits)),
                color = Color(0xFF86EFAC),
                fontSize = 12.5.sp,
                fontWeight = FontWeight.ExtraBold,
            )
        } else if (updater.checkedUpToDateNotice) {
            Text(
                stringResource(R.string.apk_up_to_date),
                color = Color(0xFF86EFAC),
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
            )
        }

        Spacer(Modifier.height(10.dp))

        when (updater.stage) {
            ApkDownloadStage.CHECKING -> {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.5.dp, color = LudoColors.GoldLight)
                    Text(stringResource(R.string.apk_check_btn), color = Color.White, fontWeight = FontWeight.Bold)
                }
            }

            ApkDownloadStage.DOWNLOADING -> {
                val pct = (updater.progressFraction * 100f).toInt().coerceIn(0, 100)
                val sizeInfo = if (updater.totalBytes > 0L) {
                    "${formatMb(updater.downloadedBytes)} / ${formatMb(updater.totalBytes)}"
                } else {
                    formatMb(updater.downloadedBytes)
                }
                Text(
                    stringResource(R.string.apk_downloading_status, pct, sizeInfo).toLocalizedDigits(bengaliDigits),
                    color = Color(0xFFFFF59D),
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
                Spacer(Modifier.height(6.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(14.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color(0xFF040D26))
                        .border(1.2.dp, Color(0xFF38BDF8), RoundedCornerShape(50))
                        .padding(2.dp),
                ) {
                    val fillFrac = if (updater.totalBytes > 0L) updater.progressFraction.coerceIn(0.04f, 1f) else 0.35f
                    Box(
                        Modifier
                            .fillMaxWidth(fillFrac)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(50))
                            .background(Brush.horizontalGradient(listOf(Color(0xFF4ADE80), Color(0xFF16A34A)))),
                    )
                }
                Spacer(Modifier.height(10.dp))
                Glossy3DButton(
                    text = stringResource(R.string.apk_cancel_btn),
                    onClick = updater::cancelDownload,
                    modifier = Modifier.fillMaxWidth(),
                    topColor = Color(0xFFFB7185),
                    bottomColor = Color(0xFFE11D48),
                    lipColor = Color(0xFF881337),
                    borderColor = Color(0xFFFECDD3),
                    textOutlineColor = Color(0xFF4C0519),
                    height = 44.dp,
                    fontSize = 13.5.sp,
                )
            }

            ApkDownloadStage.READY_TO_INSTALL -> {
                Text(
                    stringResource(R.string.apk_ready_status, formatMb(updater.downloadedBytes)),
                    color = Color(0xFF86EFAC),
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Glossy3DButton(
                        text = stringResource(R.string.apk_install_btn),
                        onClick = { updater.installDownloadedApk() },
                        modifier = Modifier.weight(1.4f),
                        topColor = Color(0xFF4ADE80),
                        bottomColor = Color(0xFF16A34A),
                        lipColor = Color(0xFF14532D),
                        borderColor = Color(0xFFBBF7D0),
                        textOutlineColor = Color(0xFF052E16),
                        height = 46.dp,
                        fontSize = 14.sp,
                    )
                    Glossy3DButton(
                        text = stringResource(R.string.apk_delete_btn),
                        onClick = updater::deleteDownloadedApk,
                        modifier = Modifier.weight(0.9f),
                        topColor = Color(0xFFFB7185),
                        bottomColor = Color(0xFFE11D48),
                        lipColor = Color(0xFF881337),
                        borderColor = Color(0xFFFECDD3),
                        textOutlineColor = Color(0xFF4C0519),
                        height = 46.dp,
                        fontSize = 13.sp,
                    )
                }
            }

            ApkDownloadStage.NEEDS_INSTALL_PERMISSION -> {
                Text(
                    stringResource(R.string.apk_perm_needed),
                    color = Color(0xFFFDE047),
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(10.dp))
                Glossy3DButton(
                    text = stringResource(R.string.apk_grant_perm_btn),
                    onClick = updater::openUnknownSourcesSettings,
                    modifier = Modifier.fillMaxWidth(),
                    topColor = Color(0xFFFDE047),
                    bottomColor = Color(0xFFEAB308),
                    lipColor = Color(0xFFA16207),
                    borderColor = Color(0xFFFEF9C3),
                    textOutlineColor = Color(0xFF422006),
                    height = 46.dp,
                    fontSize = 14.sp,
                )
            }

            ApkDownloadStage.IDLE, ApkDownloadStage.ERROR -> {
                if (updater.stage == ApkDownloadStage.ERROR && updater.errorMessage.isNotEmpty()) {
                    Text(
                        stringResource(R.string.apk_error_status, updater.errorMessage),
                        color = Color(0xFFFCA5A5),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(8.dp))
                }
                if (updater.isUpdateAvailable) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Glossy3DButton(
                            text = stringResource(R.string.apk_check_btn),
                            onClick = { updater.checkLatestVersion(silent = false) },
                            modifier = Modifier.weight(0.95f),
                            topColor = Color(0xFF38BDF8),
                            bottomColor = Color(0xFF0284C7),
                            lipColor = Color(0xFF075985),
                            borderColor = Color(0xFFBAE6FD),
                            textOutlineColor = Color(0xFF082F49),
                            height = 46.dp,
                            fontSize = 13.sp,
                        )
                        Glossy3DButton(
                            text = stringResource(R.string.apk_download_btn),
                            onClick = updater::startUpdateAndInstall,
                            modifier = Modifier.weight(1.25f),
                            topColor = Color(0xFF4ADE80),
                            bottomColor = Color(0xFF16A34A),
                            lipColor = Color(0xFF14532D),
                            borderColor = Color(0xFFBBF7D0),
                            textOutlineColor = Color(0xFF052E16),
                            height = 46.dp,
                            fontSize = 13.5.sp,
                        )
                    }
                } else {
                    Glossy3DButton(
                        text = stringResource(R.string.apk_check_btn),
                        onClick = { updater.checkLatestVersion(silent = false) },
                        modifier = Modifier.fillMaxWidth(),
                        topColor = Color(0xFF38BDF8),
                        bottomColor = Color(0xFF0284C7),
                        lipColor = Color(0xFF075985),
                        borderColor = Color(0xFFBAE6FD),
                        textOutlineColor = Color(0xFF082F49),
                        height = 46.dp,
                        fontSize = 13.5.sp,
                    )
                }
            }
        }
    }
}

/**
 * Automatic 3D In-App Update Popup shown whenever [ApkDownloadManager.showUpdatePopup] is active.
 */
@Composable
fun AutoUpdate3DDialog(updater: ApkDownloadManager) {
    val bengali = isBanglaLocale()
    val manifest = updater.remoteManifest
    val newVer = (manifest?.versionName?.takeIf { it.isNotBlank() } ?: updater.installedVersionName)
        .toLocalizedDigits(bengali)
    val notes = if (bengali) {
        manifest?.notesBn?.ifBlank { manifest.notesEn }.orEmpty()
    } else {
        manifest?.notesEn?.ifBlank { manifest.notesBn }.orEmpty()
    }

    fun formatMb(bytes: Long): String {
        val mb = bytes.toDouble() / (1024.0 * 1024.0)
        return String.format(java.util.Locale.US, "%.1f MB", mb).toLocalizedDigits(bengali)
    }

    Dialog(
        onDismissRequest = {
            if (updater.stage != ApkDownloadStage.DOWNLOADING) {
                updater.dismissUpdatePopup()
            }
        },
    ) {
        Royal3DPanel(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 26.dp,
            borderColor = LudoColors.GoldLight,
            contentPadding = PaddingValues(20.dp),
        ) {
            Column(
                Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    Modifier
                        .size(62.dp)
                        .shadow(8.dp, CircleShape)
                        .clip(CircleShape)
                        .background(Brush.radialGradient(listOf(Color(0xFF86EFAC), Color(0xFF16A34A), Color(0xFF14532D))))
                        .border(2.2.dp, LudoColors.GoldLight, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Filled.SystemUpdate,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(34.dp),
                    )
                }

                OutlinedGameText(
                    text = stringResource(R.string.update_popup_title),
                    fontSize = 21.sp,
                    fillColor = Color(0xFFFFF59D),
                )

                Text(
                    stringResource(R.string.update_popup_subtitle, newVer),
                    color = Color(0xFF86EFAC),
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    textAlign = TextAlign.Center,
                )

                if (notes.isNotBlank()) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF061336).copy(alpha = 0.8f))
                            .border(1.dp, Color(0xFF38BDF8).copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                            .padding(12.dp),
                    ) {
                        Text(
                            notes,
                            color = Color(0xFFE0F2FE),
                            fontSize = 12.5.sp,
                            lineHeight = 17.sp,
                            maxLines = 6,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                when (updater.stage) {
                    ApkDownloadStage.DOWNLOADING -> {
                        val pct = (updater.progressFraction * 100f).toInt().coerceIn(0, 100)
                        val sizeInfo = if (updater.totalBytes > 0L) {
                            "${formatMb(updater.downloadedBytes)} / ${formatMb(updater.totalBytes)}"
                        } else {
                            formatMb(updater.downloadedBytes)
                        }
                        Text(
                            stringResource(R.string.apk_downloading_status, pct, sizeInfo).toLocalizedDigits(bengali),
                            color = Color(0xFFFFF59D),
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                        )
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(14.dp)
                                .clip(RoundedCornerShape(50))
                                .background(Color(0xFF040D26))
                                .border(1.2.dp, Color(0xFF38BDF8), RoundedCornerShape(50))
                                .padding(2.dp),
                        ) {
                            val fillFrac = if (updater.totalBytes > 0L) updater.progressFraction.coerceIn(0.04f, 1f) else 0.35f
                            Box(
                                Modifier
                                    .fillMaxWidth(fillFrac)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(50))
                                    .background(Brush.horizontalGradient(listOf(Color(0xFF4ADE80), Color(0xFF16A34A)))),
                            )
                        }
                        Glossy3DButton(
                            text = stringResource(R.string.apk_cancel_btn),
                            onClick = updater::cancelDownload,
                            modifier = Modifier.fillMaxWidth(),
                            topColor = Color(0xFFFB7185),
                            bottomColor = Color(0xFFE11D48),
                            lipColor = Color(0xFF881337),
                            borderColor = Color(0xFFFECDD3),
                            textOutlineColor = Color(0xFF4C0519),
                            height = 44.dp,
                            fontSize = 13.5.sp,
                        )
                    }

                    ApkDownloadStage.NEEDS_INSTALL_PERMISSION -> {
                        Text(
                            stringResource(R.string.apk_perm_needed),
                            color = Color(0xFFFDE047),
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                        )
                        Glossy3DButton(
                            text = stringResource(R.string.apk_grant_perm_btn),
                            onClick = updater::openUnknownSourcesSettings,
                            modifier = Modifier.fillMaxWidth(),
                            topColor = Color(0xFFFDE047),
                            bottomColor = Color(0xFFEAB308),
                            lipColor = Color(0xFFA16207),
                            borderColor = Color(0xFFFEF9C3),
                            textOutlineColor = Color(0xFF422006),
                            height = 46.dp,
                            fontSize = 14.sp,
                        )
                    }

                    else -> {
                        if (updater.stage == ApkDownloadStage.ERROR && updater.errorMessage.isNotEmpty()) {
                            Text(
                                stringResource(R.string.apk_error_status, updater.errorMessage),
                                color = Color(0xFFFCA5A5),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                            )
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Glossy3DButton(
                                text = stringResource(R.string.update_popup_later_btn),
                                onClick = updater::dismissUpdatePopup,
                                modifier = Modifier.weight(0.9f),
                                topColor = Color(0xFF38BDF8),
                                bottomColor = Color(0xFF0284C7),
                                lipColor = Color(0xFF075985),
                                borderColor = Color(0xFFBAE6FD),
                                textOutlineColor = Color(0xFF082F49),
                                height = 46.dp,
                                fontSize = 13.5.sp,
                            )
                            Glossy3DButton(
                                text = stringResource(
                                    if (updater.stage == ApkDownloadStage.READY_TO_INSTALL) {
                                        R.string.apk_install_btn
                                    } else {
                                        R.string.update_popup_now_btn
                                    },
                                ),
                                onClick = updater::startUpdateAndInstall,
                                modifier = Modifier.weight(1.25f),
                                topColor = Color(0xFF4ADE80),
                                bottomColor = Color(0xFF16A34A),
                                lipColor = Color(0xFF14532D),
                                borderColor = Color(0xFFBBF7D0),
                                textOutlineColor = Color(0xFF052E16),
                                height = 46.dp,
                                fontSize = 13.5.sp,
                            )
                        }
                    }
                }
            }
        }
    }
}
