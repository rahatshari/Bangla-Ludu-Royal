package com.ludu.game.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.LocationOff
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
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
import androidx.core.os.ConfigurationCompat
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

// =================================================================== common components & micro-interactions

@Composable
private fun rememberPressScale(interactionSource: MutableInteractionSource, pressedScale: Float = 0.965f): Float {
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) pressedScale else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "pressScale",
    )
    return scale
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScreenScaffold(
    title: String,
    onBack: () -> Unit,
    actions: @Composable () -> Unit = {},
    content: @Composable () -> Unit,
) {
    val palette = LocalBoardPalette.current
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        TopAppBar(
            title = { Text(title, fontWeight = FontWeight.Bold, color = palette.textPrimary) },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back), tint = palette.textPrimary)
                }
            },
            actions = { actions() },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
            modifier = Modifier.widthIn(max = 680.dp),
        )
        Box(
            Modifier.weight(1f).fillMaxWidth(),
            contentAlignment = Alignment.TopCenter,
        ) {
            Box(Modifier.widthIn(max = 680.dp).fillMaxSize()) {
                content()
            }
        }
    }
}

@Composable
private fun HeroModeCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    gradient: List<Color>,
    badge: String? = null,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val scale = rememberPressScale(interactionSource)
    Card(
        onClick = onClick,
        interactionSource = interactionSource,
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer { scaleX = scale; scaleY = scale },
        shape = RoundedCornerShape(20.dp),
        elevation = CardDefaults.cardElevation(6.dp),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .background(Brush.horizontalGradient(gradient))
                .padding(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.White.copy(alpha = 0.20f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(icon, null, tint = Color.White, modifier = Modifier.size(28.dp))
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(title, color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
                        if (badge != null) {
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(Color.White.copy(alpha = 0.24f))
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                            ) {
                                Text(badge, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(subtitle, color = Color.White.copy(alpha = 0.90f), fontSize = 12.5.sp, lineHeight = 16.sp)
                }
            }
        }
    }
}

@Composable
private fun CompactActionTile(
    title: String,
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onClick: () -> Unit,
) {
    val palette = LocalBoardPalette.current
    val interactionSource = remember { MutableInteractionSource() }
    val scale = rememberPressScale(interactionSource)
    Card(
        onClick = onClick,
        interactionSource = interactionSource,
        modifier = modifier.graphicsLayer { scaleX = scale; scaleY = scale },
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = palette.cardBg),
        border = BorderStroke(1.dp, palette.cardBorder),
        elevation = CardDefaults.cardElevation(2.dp),
    ) {
        Column(Modifier.padding(13.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(tint.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(icon, null, tint = tint, modifier = Modifier.size(20.dp))
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    title,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.5.sp,
                    color = palette.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 17.sp,
                )
            }
            if (subtitle != null) {
                Spacer(Modifier.height(6.dp))
                Text(subtitle, fontSize = 11.5.sp, color = palette.textSecondary, maxLines = 2, lineHeight = 15.sp)
            }
        }
    }
}

@Composable
private fun ColorDot(color: Color, size: Int = 20) {
    Box(
        Modifier
            .size(size.dp)
            .clip(CircleShape)
            .background(color)
            .border(2.dp, Color.White, CircleShape),
    )
}

/** Compact dual-color badge illustrating Team 2v2 corner partnership (`RED ↔ YELLOW` or `GREEN ↔ BLUE`). */
@Composable
private fun TeamLinkBadge(color: PlayerColor, label: String, highlighted: Boolean) {
    val palette = LocalBoardPalette.current
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(
                if (highlighted) color.ui.copy(alpha = 0.18f) else palette.cardBorder.copy(alpha = 0.35f),
            )
            .padding(horizontal = 5.dp, vertical = 1.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(color.ui))
        Text("↔", fontSize = 8.sp, color = palette.textSecondary, lineHeight = 9.sp)
        Box(Modifier.size(6.dp).clip(CircleShape).background(color.partner.ui))
        Text(
            label,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (highlighted) palette.textPrimary else palette.textSecondary,
            lineHeight = 11.sp,
        )
    }
}

// =================================================================== Home Screen

@Composable
fun HomeScreen(
    vm: GameViewModel,
    onHostWifi: () -> Unit,
    onHostBt: () -> Unit,
    onJoinWifi: () -> Unit,
    onJoinBt: () -> Unit,
) {
    val palette = LocalBoardPalette.current
    val stats = vm.stats

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier
                .widthIn(max = 640.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 1. Modern Player Profile Header Bar
            Card(
                onClick = vm::openStats,
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = palette.cardBg),
                border = BorderStroke(1.dp, palette.cardBorder),
                elevation = CardDefaults.cardElevation(3.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .size(46.dp)
                            .clip(CircleShape)
                            .background(LudoColors.Gold.copy(alpha = 0.22f))
                            .border(2.dp, LudoColors.Gold, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(vm.playerAvatar, fontSize = 24.sp)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(vm.playerName, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp, color = palette.textPrimary)
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(LudoColors.Gold.copy(alpha = 0.2f))
                                    .padding(horizontal = 7.dp, vertical = 1.dp),
                            ) {
                                Text(
                                    stringResource(R.string.level_badge, stats.level),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = palette.accentGold,
                                )
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        LinearProgressIndicator(
                            progress = { stats.xpInLevel / 150f },
                            modifier = Modifier.fillMaxWidth(0.85f).height(5.dp).clip(RoundedCornerShape(50)),
                            color = LudoColors.Gold,
                            trackColor = palette.cardBorder,
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            "${stringResource(R.string.wins_short, stats.wins)}  ·  ${stringResource(R.string.streak_short, stats.currentStreak)}",
                            fontSize = 11.5.sp,
                            color = palette.textSecondary,
                        )
                    }
                    IconButton(onClick = vm::cycleBoardSkin) {
                        Icon(Icons.Filled.Palette, stringResource(R.string.board_skin_label), tint = palette.accentGold)
                    }
                    IconButton(onClick = vm::toggleSoundQuick) {
                        Icon(
                            if (vm.soundEnabled) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                            stringResource(R.string.sound_effects),
                            tint = palette.textPrimary,
                        )
                    }
                    IconButton(onClick = vm::openSettings) {
                        Icon(Icons.Filled.Settings, stringResource(R.string.settings), tint = palette.textPrimary)
                    }
                }
            }

            // 2. Emblem & App Title
            Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(LudoColors.Red, LudoColors.Green, LudoColors.Yellow, LudoColors.Blue).forEach {
                        ColorDot(it, 20)
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    stringResource(R.string.app_name),
                    fontSize = 34.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = palette.textPrimary,
                    textAlign = TextAlign.Center,
                )
                Text(
                    stringResource(R.string.home_subtitle),
                    fontSize = 13.sp,
                    color = palette.textSecondary,
                    textAlign = TextAlign.Center,
                )
            }

            // 3a. Mid-Game Wi-Fi Reconnection Banner (Phase 3 Section 8)
            if (vm.reconnectTarget != null) {
                ReconnectMatchBanner(vm = vm)
            }

            // 3b. Resume Saved Local Match Banner
            if (vm.savedMatch != null) {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = LudoColors.Emerald.copy(alpha = 0.14f)),
                    border = BorderStroke(1.5.dp, LudoColors.Emerald),
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                stringResource(R.string.resume_game),
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                color = palette.textPrimary,
                            )
                            Text(
                                stringResource(R.string.resume_game_desc),
                                fontSize = 12.sp,
                                color = palette.textSecondary,
                            )
                        }
                        TextButton(onClick = vm::discardSavedMatch) {
                            Text(stringResource(R.string.discard_saved), fontSize = 12.sp)
                        }
                        Button(
                            onClick = vm::resumeSavedMatch,
                            colors = ButtonDefaults.buttonColors(containerColor = LudoColors.Emerald, contentColor = Color.White),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(Icons.Filled.PlayArrow, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Play", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // 4. Primary Game Modes
            Text(stringResource(R.string.section_quick_play), fontWeight = FontWeight.Bold, fontSize = 14.sp, color = palette.textSecondary)

            HeroModeCard(
                title = stringResource(R.string.mode_bangla_team),
                subtitle = stringResource(R.string.mode_bangla_team_desc),
                icon = Icons.Filled.Groups,
                gradient = listOf(Color(0xFFC62828), Color(0xFFD97706)),
                badge = "2v2 জুটি",
                onClick = vm::startBanglaTeam,
            )

            HeroModeCard(
                title = stringResource(R.string.mode_quick_rush),
                subtitle = stringResource(R.string.mode_quick_rush_desc),
                icon = Icons.Filled.Bolt,
                gradient = listOf(Color(0xFF0F766E), Color(0xFF2E9E4F)),
                badge = "FAST",
                onClick = vm::startQuickRush,
            )

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CompactActionTile(
                    title = stringResource(R.string.mode_classic_solo),
                    subtitle = stringResource(R.string.mode_classic_solo_desc),
                    icon = Icons.Filled.EmojiEvents,
                    tint = LudoColors.YellowDark,
                    modifier = Modifier.weight(1f),
                    onClick = vm::startClassicSolo,
                )
                CompactActionTile(
                    title = stringResource(R.string.play_local),
                    subtitle = stringResource(R.string.play_local_desc),
                    icon = Icons.Filled.Smartphone,
                    tint = LudoColors.Blue,
                    modifier = Modifier.weight(1f),
                    onClick = vm::startLocal,
                )
            }

            // 5. Offline Multiplayer Section (WiFi Hotspot / LAN & Bluetooth)
            Text(
                stringResource(R.string.section_multiplayer),
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                color = palette.textSecondary,
                modifier = Modifier.padding(top = 4.dp),
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CompactActionTile(
                    title = stringResource(R.string.host_wifi),
                    icon = Icons.Filled.WifiTethering,
                    tint = LudoColors.Green,
                    modifier = Modifier.weight(1f),
                    onClick = onHostWifi,
                )
                CompactActionTile(
                    title = stringResource(R.string.join_wifi),
                    icon = Icons.Filled.Wifi,
                    tint = LudoColors.Emerald,
                    modifier = Modifier.weight(1f),
                    onClick = onJoinWifi,
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CompactActionTile(
                    title = stringResource(R.string.host_bt),
                    icon = Icons.Filled.Bluetooth,
                    tint = LudoColors.Blue,
                    modifier = Modifier.weight(1f),
                    onClick = onHostBt,
                )
                CompactActionTile(
                    title = stringResource(R.string.join_bt),
                    icon = Icons.Filled.Bluetooth,
                    tint = Color(0xFF0284C7),
                    modifier = Modifier.weight(1f),
                    onClick = onJoinBt,
                )
            }

            // 6. Bottom Utility Buttons
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = vm::openRules, modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp)) {
                    Icon(Icons.AutoMirrored.Filled.MenuBook, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.rules))
                }
                OutlinedButton(onClick = vm::openStats, modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp)) {
                    Icon(Icons.Filled.EmojiEvents, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.stats_title))
                }
            }
        }
    }
}

@Composable
private fun ReconnectMatchBanner(vm: GameViewModel) {
    val target = vm.reconnectTarget ?: return
    val palette = LocalBoardPalette.current
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = LudoColors.Blue.copy(alpha = 0.14f)),
        border = BorderStroke(1.5.dp, LudoColors.Blue),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.reconnect_banner_title),
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = palette.textPrimary,
                )
                Text(
                    stringResource(R.string.reconnect_banner_desc, target.host),
                    fontSize = 12.sp,
                    color = palette.textSecondary,
                )
            }
            TextButton(onClick = vm::dismissReconnectTarget, enabled = !vm.connecting) {
                Text(stringResource(R.string.discard_saved), fontSize = 12.sp)
            }
            Button(
                onClick = vm::reconnectToMatch,
                enabled = !vm.connecting,
                colors = ButtonDefaults.buttonColors(containerColor = LudoColors.Blue, contentColor = Color.White),
                shape = RoundedCornerShape(12.dp),
            ) {
                Icon(Icons.Filled.Refresh, null, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.reconnect_btn), fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun ConnectedPlayerListSection(
    players: List<ConnectedClientUi>,
    onKick: (String) -> Unit,
) {
    val palette = LocalBoardPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        players.forEach { p ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.cardBorder.copy(alpha = 0.22f))
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ColorDot(p.color.ui, 16)
                Spacer(Modifier.width(8.dp))
                Text(p.avatar, fontSize = 16.sp)
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(p.name, fontWeight = FontWeight.Bold, fontSize = 13.5.sp, color = palette.textPrimary)
                    Text(
                        stringResource(if (p.connected) R.string.status_online else R.string.status_offline_reconnectable),
                        fontSize = 11.sp,
                        color = if (p.connected) LudoColors.Green else palette.accentGold,
                    )
                }
                OutlinedButton(
                    onClick = { onKick(p.clientId) },
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, LudoColors.Red.copy(alpha = 0.65f)),
                ) {
                    Icon(Icons.Filled.Close, null, tint = LudoColors.Red, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.kick_player), color = LudoColors.Red, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

// =================================================================== Lobby Screen

@Composable
fun LobbyScreen(vm: GameViewModel, onBackRequest: () -> Unit = vm::goHome) {
    val palette = LocalBoardPalette.current
    val title = when (vm.mode) {
        Mode.LOCAL -> stringResource(R.string.lobby_local)
        Mode.HOST -> stringResource(R.string.lobby_host)
        Mode.CLIENT -> stringResource(R.string.lobby_client)
    }
    ScreenScaffold(title, onBack = onBackRequest) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (vm.mode == Mode.HOST) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = LudoColors.Blue.copy(alpha = 0.12f)),
                    border = BorderStroke(1.dp, LudoColors.Blue.copy(alpha = 0.5f)),
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (vm.hostInfo.isEmpty()) {
                            Text(stringResource(R.string.host_starting), color = palette.textPrimary)
                        } else {
                            Text(
                                if (vm.transportKind == TransportKind.WIFI) stringResource(R.string.host_wifi_help, vm.hostInfo)
                                else stringResource(R.string.host_bt_help, vm.hostInfo),
                                color = palette.textPrimary,
                                fontSize = 13.sp,
                            )
                        }
                        if (vm.transportKind == TransportKind.WIFI && vm.roomPin.isNotEmpty()) {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(LudoColors.Gold.copy(alpha = 0.18f))
                                    .border(1.dp, LudoColors.Gold.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Filled.Lock, null, tint = palette.accentGold, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(8.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(stringResource(R.string.room_pin_label), fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = palette.accentGold)
                                    Text(stringResource(R.string.room_pin_share_hint), fontSize = 11.sp, color = palette.textSecondary)
                                }
                                Text(
                                    vm.roomPin.toCharArray().joinToString(" "),
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = palette.textPrimary,
                                )
                            }
                        }
                        Text(
                            stringResource(R.string.connected_count, vm.connectedCount),
                            fontWeight = FontWeight.Bold,
                            color = LudoColors.Blue,
                        )
                        if (vm.connectedPlayers.isNotEmpty()) {
                            HorizontalDivider(color = LudoColors.Blue.copy(alpha = 0.25f))
                            Text(
                                stringResource(R.string.connected_players_title),
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = palette.textPrimary,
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
                Text(stringResource(R.string.preset_label), fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = palette.textSecondary)
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val presets = listOf(
                        RulePreset.BANGLA_TEAM to R.string.preset_bangla_team,
                        RulePreset.QUICK_RUSH to R.string.preset_quick,
                        RulePreset.CLASSIC_SOLO to R.string.preset_classic,
                        RulePreset.HARDCORE_REGIONAL to R.string.preset_hardcore,
                    )
                    presets.forEach { (preset, labelRes) ->
                        FilterChip(
                            selected = vm.rules == preset.toRuleSet(),
                            onClick = { vm.applyPreset(preset) },
                            label = { Text(stringResource(labelRes), fontSize = 12.sp) },
                        )
                    }
                }
            }

            Card(
                colors = CardDefaults.cardColors(containerColor = palette.cardBg),
                border = BorderStroke(1.dp, palette.cardBorder),
            ) {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(R.string.rule_team_play),
                            modifier = Modifier.weight(1f).padding(end = 8.dp),
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.5.sp,
                            color = palette.textPrimary,
                        )
                        Switch(
                            checked = vm.rules.teamPlay,
                            enabled = vm.mode != Mode.CLIENT,
                            onCheckedChange = { vm.updateRules(vm.rules.copy(teamPlay = it)) },
                        )
                    }
                    if (vm.rules.teamPlay) {
                        Row(
                            Modifier.fillMaxWidth().padding(bottom = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            TeamLinkBadge(PlayerColor.RED, stringResource(R.string.team_a), highlighted = true)
                            TeamLinkBadge(PlayerColor.GREEN, stringResource(R.string.team_b), highlighted = true)
                        }
                    }
                }
            }

            if (vm.mode != Mode.CLIENT) {
                Text(
                    stringResource(if (vm.swapSelection != null) R.string.swap_seat_hint else R.string.tap_seat_hint),
                    color = if (vm.swapSelection != null) palette.accentGold else palette.textSecondary,
                    fontWeight = if (vm.swapSelection != null) FontWeight.Bold else FontWeight.Normal,
                    fontSize = 12.5.sp,
                )
            }

            vm.seats.forEachIndexed { i, seat ->
                SeatRow(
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

            OutlinedButton(onClick = vm::openRules, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                Icon(Icons.AutoMirrored.Filled.MenuBook, null)
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.rules))
            }

            if (vm.mode == Mode.CLIENT) {
                Row(
                    Modifier.fillMaxWidth().padding(8.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(10.dp))
                    Text(stringResource(R.string.waiting_host), color = palette.textPrimary)
                }
            } else {
                val startInteraction = remember { MutableInteractionSource() }
                val startScale = rememberPressScale(startInteraction)
                Button(
                    onClick = vm::startGame,
                    interactionSource = startInteraction,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .graphicsLayer { scaleX = startScale; scaleY = startScale },
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Text(stringResource(R.string.start_game), fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun SeatRow(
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
    val palette = LocalBoardPalette.current
    val typeLabel = when (seat.type) {
        SeatType.EMPTY -> R.string.seat_empty
        SeatType.LOCAL -> R.string.seat_local
        SeatType.AI -> R.string.seat_ai
        SeatType.REMOTE -> R.string.seat_remote
    }
    val active = seat.type != SeatType.EMPTY
    val border = when {
        swapSelected -> BorderStroke(2.5.dp, palette.accentGold)
        mine -> BorderStroke(2.5.dp, seat.color.ui)
        else -> BorderStroke(1.dp, palette.cardBorder)
    }
    Card(
        modifier = Modifier.fillMaxWidth().then(if (clickable) Modifier.clickable(onClick = onClick) else Modifier),
        colors = CardDefaults.cardColors(
            containerColor = if (active) palette.cardBg else palette.cardBg.copy(alpha = 0.55f),
        ),
        border = border,
        shape = RoundedCornerShape(14.dp),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(if (active) seat.color.ui else seat.color.ui.copy(alpha = 0.25f))
                    .border(2.dp, Color.White.copy(alpha = 0.8f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                if (active) Text(seat.avatar, fontSize = 19.sp)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    if (active) seat.name + if (mine) " (${stringResource(R.string.you)})" else "" else stringResource(seat.color.label),
                    fontWeight = FontWeight.Bold,
                    color = palette.textPrimary,
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (teamPlay) {
                        TeamLinkBadge(
                            color = seat.color,
                            label = stringResource(if (seat.color.teamId == 0) R.string.team_short_a else R.string.team_short_b),
                            highlighted = active,
                        )
                    }
                    Text(stringResource(typeLabel), color = palette.textSecondary, fontSize = 12.5.sp)
                }
            }
            if (canEdit) {
                IconButton(onClick = onSwap) {
                    Icon(
                        Icons.Filled.SwapVert,
                        contentDescription = stringResource(R.string.swap_seat),
                        tint = if (swapSelected) palette.accentGold else palette.textSecondary,
                    )
                }
            }
            if (canKick) {
                IconButton(onClick = onKick) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = stringResource(R.string.kick_player),
                        tint = LudoColors.Red,
                    )
                }
            }
        }
    }
}

// =================================================================== Join Screen

@Composable
fun JoinScreen(vm: GameViewModel, onScanBt: () -> Unit) {
    val palette = LocalBoardPalette.current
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
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (vm.connecting) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(10.dp))
                    Text(stringResource(R.string.connecting), color = palette.textPrimary)
                }
            }
            if (wifi) WifiJoin(vm) else BtJoin(vm, onScanBt)
        }
    }
}

@Composable
private fun WifiJoin(vm: GameViewModel) {
    val palette = LocalBoardPalette.current
    val pinReady = vm.joinPin.length == 4

    if (vm.reconnectTarget != null) {
        ReconnectMatchBanner(vm = vm)
    }

    Text(stringResource(R.string.join_wifi_help), color = palette.textSecondary, fontSize = 13.5.sp)

    OutlinedTextField(
        value = vm.joinPin,
        onValueChange = vm::updateJoinPin,
        label = { Text(stringResource(R.string.enter_pin_label)) },
        placeholder = { Text("0000") },
        leadingIcon = { Icon(Icons.Filled.Lock, null, tint = palette.accentGold) },
        supportingText = {
            if (!pinReady) {
                Text(stringResource(R.string.pin_required_hint), fontSize = 11.5.sp)
            }
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        modifier = Modifier.fillMaxWidth(),
    )

    val gateway = remember { vm.hotspotGateway() }
    if (gateway != null) {
        Button(
            onClick = { vm.joinLan(gateway) },
            enabled = !vm.connecting && pinReady,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.Filled.WifiTethering, null)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.join_hotspot_owner, gateway))
        }
    }
    Text(stringResource(R.string.found_games), fontWeight = FontWeight.Bold, color = palette.textPrimary)
    if (vm.foundLan.isEmpty()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.searching), color = palette.textSecondary)
        }
    }
    vm.foundLan.forEach { h ->
        Card(
            Modifier.fillMaxWidth().clickable(enabled = !vm.connecting) { vm.joinLan(h.host, h.port) },
            colors = CardDefaults.cardColors(containerColor = palette.cardBg),
            border = BorderStroke(1.dp, palette.cardBorder),
        ) {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Groups, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(h.name, fontWeight = FontWeight.Bold, color = palette.textPrimary)
                    Text(h.host, color = palette.textSecondary, fontSize = 13.sp)
                }
                Icon(
                    Icons.Filled.Lock,
                    null,
                    tint = if (pinReady) LudoColors.Green else palette.textSecondary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
    HorizontalDivider(Modifier.padding(vertical = 6.dp))
    var ip by rememberSaveable { mutableStateOf("") }
    OutlinedTextField(
        value = ip,
        onValueChange = { ip = it },
        label = { Text(stringResource(R.string.manual_ip)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
        modifier = Modifier.fillMaxWidth(),
    )
    Button(
        onClick = { vm.joinLan(ip) },
        enabled = ip.isNotBlank() && pinReady && !vm.connecting,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(stringResource(R.string.connect))
    }
}

@Composable
private fun BtJoin(vm: GameViewModel, onScan: () -> Unit) {
    val context = LocalContext.current
    val palette = LocalBoardPalette.current

    LaunchedEffect(Unit) {
        vm.refreshBtEnvironmentState()
    }

    Text(stringResource(R.string.bt_help), color = palette.textSecondary, fontSize = 13.5.sp)

    if (vm.btLocationOffWarning) {
        Card(
            colors = CardDefaults.cardColors(containerColor = LudoColors.Red.copy(alpha = 0.13f)),
            border = BorderStroke(1.5.dp, LudoColors.Red.copy(alpha = 0.75f)),
            shape = RoundedCornerShape(14.dp),
        ) {
            Column(Modifier.fillMaxWidth().padding(13.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.LocationOff, null, tint = LudoColors.Red, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        stringResource(R.string.bt_location_off_warning),
                        color = palette.textPrimary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = 17.sp,
                    )
                }
                OutlinedButton(
                    onClick = {
                        try {
                            context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                        } catch (_: Exception) {}
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text(stringResource(R.string.open_location_settings), fontWeight = FontWeight.Bold)
                }
            }
        }
    }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.bt_devices), fontWeight = FontWeight.Bold, color = palette.textPrimary, modifier = Modifier.weight(1f))
        TextButton(onClick = onScan) { Text(stringResource(R.string.scan)) }
    }
    if (vm.btScanning) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.bt_scanning), color = palette.textSecondary, fontSize = 12.5.sp)
        }
    }
    vm.foundBt.forEach { d ->
        Card(
            Modifier.fillMaxWidth().clickable(enabled = !vm.connecting) { vm.joinBt(d.address) },
            colors = CardDefaults.cardColors(containerColor = palette.cardBg),
            border = BorderStroke(1.dp, palette.cardBorder),
        ) {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Bluetooth, null, tint = LudoColors.Blue)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(d.name, fontWeight = FontWeight.Bold, color = palette.textPrimary)
                    Text(d.address, color = palette.textSecondary, fontSize = 12.sp)
                }
                if (d.paired) Text(stringResource(R.string.paired), color = palette.textSecondary, fontSize = 12.sp)
            }
        }
    }
}

// =================================================================== Adaptive Responsive 4-Corner Game Arena (Pillar 2, 3, 4)

@Composable
fun GameScreen(vm: GameViewModel, onLeaveRequest: () -> Unit) {
    val state = vm.game ?: return
    val seats = vm.gameSeats
    var showChatSheet by remember { mutableStateOf(false) }
    var showHostPlayersDialog by remember { mutableStateOf(false) }

    fun nameOf(i: Int) = seats.getOrNull(i)?.name ?: state.players.getOrNull(i)?.name ?: "?"

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        val isLandscapeWide = maxWidth > maxHeight * 1.12f
        val isCompact = if (isLandscapeWide) maxHeight < 420.dp else (maxHeight < 690.dp || maxWidth < 350.dp)

        if (isLandscapeWide) {
            // Side-by-side Adaptive Arena for Landscape Phones, Unfolded Wide Foldables & Landscape Tablets
            val boardSide = minOf(maxHeight - 8.dp, (maxWidth - 20.dp) * 0.54f, 640.dp).coerceAtLeast(160.dp)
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
                    GameTopBar(
                        vm = vm,
                        compact = isCompact,
                        onLeaveRequest = onLeaveRequest,
                        onOpenChat = { showChatSheet = true },
                        onOpenHostPlayers = { showHostPlayersDialog = true },
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CornerPlayerPod(PlayerColor.RED, state, vm, compact = isCompact, modifier = Modifier.weight(1f))
                        CornerPlayerPod(PlayerColor.GREEN, state, vm, compact = isCompact, modifier = Modifier.weight(1f))
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CornerPlayerPod(PlayerColor.BLUE, state, vm, compact = isCompact, modifier = Modifier.weight(1f))
                        CornerPlayerPod(PlayerColor.YELLOW, state, vm, compact = isCompact, modifier = Modifier.weight(1f))
                    }
                    GameControlDock(
                        state = state,
                        seats = seats,
                        vm = vm,
                        compact = isCompact,
                        nameOf = ::nameOf,
                    )
                }
            }
        } else {
            // Adaptive Portrait / Square Foldable / Portrait Tablet Arena (guaranteed zero vertical overflow!)
            val reservedVertical = if (isCompact) 222.dp else 258.dp
            val boardSide = minOf(
                maxWidth - 4.dp,
                (maxHeight - reservedVertical).coerceAtLeast(170.dp),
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
                GameTopBar(
                    vm = vm,
                    compact = isCompact,
                    onLeaveRequest = onLeaveRequest,
                    onOpenChat = { showChatSheet = true },
                    onOpenHostPlayers = { showHostPlayersDialog = true },
                )

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CornerPlayerPod(PlayerColor.RED, state, vm, compact = isCompact, modifier = Modifier.weight(1f))
                    CornerPlayerPod(PlayerColor.GREEN, state, vm, compact = isCompact, modifier = Modifier.weight(1f))
                }

                LudoBoard(
                    state = state,
                    rules = vm.rules,
                    interactive = vm.isMyTurn,
                    onToken = vm::onTokenClicked,
                    modifier = Modifier.size(boardSide),
                )

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CornerPlayerPod(PlayerColor.BLUE, state, vm, compact = isCompact, modifier = Modifier.weight(1f))
                    CornerPlayerPod(PlayerColor.YELLOW, state, vm, compact = isCompact, modifier = Modifier.weight(1f))
                }

                GameControlDock(
                    state = state,
                    seats = seats,
                    vm = vm,
                    compact = isCompact,
                    nameOf = ::nameOf,
                )
            }
        }
    }

    if (showChatSheet) {
        QuickChatDialog(
            teamPlay = vm.rules.teamPlay,
            onSend = { emoji, text ->
                vm.sendReaction(emoji, text)
                showChatSheet = false
            },
            onDismiss = { showChatSheet = false },
        )
    }

    if (showHostPlayersDialog && vm.mode == Mode.HOST) {
        AlertDialog(
            onDismissRequest = { showHostPlayersDialog = false },
            title = { Text(stringResource(R.string.connected_players_title), fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (vm.transportKind == TransportKind.WIFI && vm.roomPin.isNotEmpty()) {
                        Text(
                            "${stringResource(R.string.room_pin_label)}: ${vm.roomPin}",
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 15.sp,
                        )
                    }
                    ConnectedPlayerListSection(
                        players = vm.connectedPlayers,
                        onKick = { cid ->
                            vm.kickPlayer(cid)
                            if (vm.connectedPlayers.isEmpty()) showHostPlayersDialog = false
                        },
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showHostPlayersDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }

    if (state.phase == Phase.OVER) {
        VictoryPodiumDialog(
            state = state,
            seats = seats,
            teamPlay = vm.rules.teamPlay,
            nameOf = ::nameOf,
            canRematch = vm.mode != Mode.CLIENT,
            onRematch = vm::rematch,
            onHome = vm::goHome,
        )
    }
}

@Composable
private fun GameTopBar(
    vm: GameViewModel,
    compact: Boolean,
    onLeaveRequest: () -> Unit,
    onOpenChat: () -> Unit,
    onOpenHostPlayers: () -> Unit = {},
) {
    val palette = LocalBoardPalette.current
    val btnSize = if (compact) 36.dp else 42.dp
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onLeaveRequest, modifier = Modifier.size(btnSize)) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back), tint = palette.textPrimary)
        }
        Column(Modifier.weight(1f)) {
            Text(
                stringResource(R.string.app_name),
                fontWeight = FontWeight.ExtraBold,
                fontSize = if (compact) 15.sp else 17.sp,
                color = palette.textPrimary,
                maxLines = 1,
            )
            val modeBadge = buildList {
                if (vm.rules.teamPlay) add("2v2")
                if (vm.rules.quickMode) add("Quick")
                if (vm.rules.turnTimerSeconds > 0) add("${vm.rules.turnTimerSeconds}s")
            }.joinToString(" · ")
            if (modeBadge.isNotEmpty()) {
                Text(modeBadge, fontSize = 10.5.sp, color = palette.accentGold, fontWeight = FontWeight.SemiBold, lineHeight = 12.sp)
            }
        }
        if (vm.mode == Mode.HOST && vm.connectedPlayers.isNotEmpty()) {
            IconButton(onClick = onOpenHostPlayers, modifier = Modifier.size(btnSize)) {
                Icon(Icons.Filled.Groups, stringResource(R.string.connected_players_title), tint = LudoColors.Blue)
            }
        }
        if (vm.mode == Mode.LOCAL && vm.canUndo) {
            IconButton(onClick = vm::undoLastMove, modifier = Modifier.size(btnSize)) {
                Icon(Icons.AutoMirrored.Filled.Undo, stringResource(R.string.undo_move), tint = palette.accentGold)
            }
        }
        IconButton(onClick = vm::cycleBoardSkin, modifier = Modifier.size(btnSize)) {
            Icon(Icons.Filled.Palette, stringResource(R.string.board_skin_label), tint = palette.textPrimary)
        }
        IconButton(onClick = vm::toggleSoundQuick, modifier = Modifier.size(btnSize)) {
            Icon(
                if (vm.soundEnabled) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                stringResource(R.string.sound_effects),
                tint = palette.textPrimary,
            )
        }
        IconButton(onClick = onOpenChat, modifier = Modifier.size(btnSize)) {
            Icon(Icons.Filled.ChatBubbleOutline, stringResource(R.string.quick_chat), tint = palette.textPrimary)
        }
        IconButton(onClick = vm::openRules, modifier = Modifier.size(btnSize)) {
            Icon(Icons.AutoMirrored.Filled.MenuBook, stringResource(R.string.rules), tint = palette.textPrimary)
        }
    }
}

@Composable
private fun GameControlDock(
    state: GameState,
    seats: List<Seat>,
    vm: GameViewModel,
    compact: Boolean,
    nameOf: (Int) -> String,
) {
    val palette = LocalBoardPalette.current
    val ev = state.lastEvent
    val eventText = when (ev.type) {
        EventType.CAPTURED -> stringResource(R.string.ev_captured, nameOf(ev.player), nameOf(ev.victim))
        EventType.REACHED_HOME -> stringResource(R.string.ev_home, nameOf(ev.player))
        EventType.RELEASED -> stringResource(R.string.ev_released, nameOf(ev.player))
        EventType.PLAYER_FINISHED -> stringResource(R.string.ev_finished, nameOf(ev.player))
        EventType.NO_MOVE -> stringResource(R.string.ev_no_move, nameOf(ev.player), ev.dice)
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

    Card(
        modifier = Modifier.fillMaxWidth().padding(bottom = 2.dp),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = palette.cardBg),
        border = BorderStroke(1.5.dp, state.currentPlayer.color.ui.copy(alpha = 0.65f)),
        elevation = CardDefaults.cardElevation(4.dp),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = if (compact) 10.dp else 14.dp, vertical = if (compact) 6.dp else 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ColorDot(state.currentPlayer.color.ui, 13)
                    Text(
                        turnText,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = if (compact) 13.5.sp else 15.sp,
                        color = palette.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (state.consecutiveSixes > 0) {
                        Text("🔥6×${state.consecutiveSixes}", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = LudoColors.Red)
                    }
                }
                if (eventText != null) {
                    Text(
                        eventText,
                        fontSize = if (compact) 11.sp else 12.sp,
                        color = palette.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (state.diceHistory.isNotEmpty()) {
                    Spacer(Modifier.height(2.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(stringResource(R.string.dice_history), fontSize = 10.5.sp, color = palette.textSecondary)
                        state.diceHistory.takeLast(6).forEach { d ->
                            Box(
                                Modifier
                                    .size(if (compact) 17.dp else 19.dp)
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(if (d == 6) LudoColors.Gold.copy(alpha = 0.25f) else palette.cardBorder.copy(alpha = 0.5f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    "$d",
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (d == 6) palette.accentGold else palette.textPrimary,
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
                size = if (compact) 52.dp else 60.dp,
            )
        }
    }
}

/**
 * Draw-phase smooth progress indicator + 1-Hz `derivedStateOf` integer second countdown (Pillar 2).
 * Eliminates 100ms ViewModel polling and per-frame Compose recompositions.
 */
@Composable
private fun TurnCountdownBar(
    timer: TurnTimerState,
    accentColor: Color,
    trackColor: Color,
) {
    val animFrac = remember { Animatable(timer.initialFraction) }
    LaunchedEffect(timer.epoch, timer.paused, timer.active) {
        if (!timer.active || timer.totalMs <= 0L) {
            animFrac.snapTo(0f)
            return@LaunchedEffect
        }
        val startFrac = timer.initialFraction
        animFrac.snapTo(startFrac)
        if (!timer.paused && timer.remainingAtStartMs > 0L) {
            animFrac.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = timer.remainingAtStartMs.toInt(), easing = LinearEasing),
            )
        }
    }

    // Recomputes Text ONLY once per integer second change!
    val secondsLeft by remember(timer.totalMs) {
        derivedStateOf {
            ceil((animFrac.value * timer.totalMs) / 1000.0).toInt().coerceAtLeast(0)
        }
    }
    val urgent = secondsLeft in 1..5
    val barColor = if (urgent) LudoColors.Red else accentColor

    Row(
        Modifier.fillMaxWidth().padding(top = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Canvas(
            Modifier
                .weight(1f)
                .height(4.dp)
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
            text = "${secondsLeft}s",
            fontSize = 9.5.sp,
            fontWeight = FontWeight.Bold,
            color = barColor,
            lineHeight = 10.sp,
        )
    }
}

@Composable
private fun CornerPlayerPod(
    cornerColor: PlayerColor,
    state: GameState,
    vm: GameViewModel,
    compact: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val palette = LocalBoardPalette.current
    val playerIdx = state.players.indexOfFirst { it.color == cornerColor }
    val emptyHeight: Dp = if (compact) 46.dp else 54.dp
    if (playerIdx < 0) {
        Box(
            modifier
                .height(emptyHeight)
                .clip(RoundedCornerShape(14.dp))
                .background(palette.cardBg.copy(alpha = 0.35f))
                .border(1.dp, palette.cardBorder.copy(alpha = 0.4f), RoundedCornerShape(14.dp)),
        )
        return
    }

    val p = state.players[playerIdx]
    val seat = vm.gameSeats.getOrNull(playerIdx)
    val isCurrent = playerIdx == state.current && state.phase != Phase.OVER
    val isPartnerTurn = vm.rules.teamPlay && !isCurrent && state.phase != Phase.OVER &&
        p.color.teamId == state.currentPlayer.color.teamId
    val bubble = vm.chatBubbles[cornerColor]

    Box(modifier) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(
                    when {
                        isCurrent -> cornerColor.ui.copy(alpha = if (palette.isDark) 0.28f else 0.16f)
                        isPartnerTurn -> cornerColor.ui.copy(alpha = if (palette.isDark) 0.14f else 0.09f)
                        else -> palette.cardBg
                    },
                )
                .border(
                    width = when {
                        isCurrent -> 2.5.dp
                        isPartnerTurn -> 1.5.dp
                        else -> 1.dp
                    },
                    color = when {
                        isCurrent -> cornerColor.ui
                        isPartnerTurn -> state.currentPlayer.color.ui.copy(alpha = 0.65f)
                        else -> palette.cardBorder
                    },
                    shape = RoundedCornerShape(14.dp),
                )
                .padding(horizontal = 8.dp, vertical = if (compact) 4.dp else 6.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(if (compact) 24.dp else 28.dp)
                        .clip(CircleShape)
                        .background(cornerColor.ui)
                        .border(1.5.dp, Color.White, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(seat?.avatar ?: "🎲", fontSize = if (compact) 12.sp else 14.sp)
                }
                Spacer(Modifier.width(6.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        (seat?.name ?: p.name) + if (vm.mode != Mode.LOCAL && vm.canControl(playerIdx)) " ★" else "",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontSize = if (compact) 11.5.sp else 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.textPrimary,
                        lineHeight = 14.sp,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (vm.rules.teamPlay) {
                            TeamLinkBadge(
                                color = cornerColor,
                                label = stringResource(if (p.color.teamId == 0) R.string.team_short_a else R.string.team_short_b),
                                highlighted = isCurrent || isPartnerTurn,
                            )
                        }
                        if (p.captures > 0) {
                            Text("⚔️${p.captures}", fontSize = 10.sp, color = palette.accentGold, fontWeight = FontWeight.Bold, lineHeight = 11.sp)
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    p.tokens.forEach { rel ->
                        val dotColor = when (rel) {
                            Board.FINISH -> LudoColors.Gold
                            Board.YARD -> palette.cardBorder
                            else -> cornerColor.ui
                        }
                        Box(
                            Modifier
                                .size(if (compact) 7.dp else 8.dp)
                                .clip(CircleShape)
                                .background(dotColor)
                                .border(0.8.dp, cornerColor.uiDark.copy(alpha = 0.6f), CircleShape),
                        )
                    }
                }
            }

            if (isCurrent && vm.turnTimer.active) {
                TurnCountdownBar(
                    timer = vm.turnTimer,
                    accentColor = cornerColor.ui,
                    trackColor = palette.cardBorder.copy(alpha = 0.45f),
                )
            }
        }

        AnimatedVisibility(
            visible = bubble != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopEnd).padding(2.dp),
        ) {
            if (bubble != null) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = Color(0xFF0F172A),
                    shadowElevation = 6.dp,
                ) {
                    Row(
                        Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (bubble.emoji.isNotEmpty()) Text(bubble.emoji, fontSize = 15.sp)
                        if (bubble.text.isNotEmpty()) {
                            Text(bubble.text, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickChatDialog(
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

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.quick_chat), fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    emojis.forEach { em ->
                        Surface(
                            onClick = { onSend(em, "") },
                            shape = CircleShape,
                            tonalElevation = 3.dp,
                        ) {
                            Box(Modifier.size(42.dp), contentAlignment = Alignment.Center) {
                                Text(em, fontSize = 22.sp)
                            }
                        }
                    }
                }
                HorizontalDivider()
                phrases.forEach { (em, txt) ->
                    OutlinedButton(
                        onClick = { onSend(em, txt) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text(txt, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Start)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

@Composable
private fun VictoryPodiumDialog(
    state: GameState,
    seats: List<Seat>,
    teamPlay: Boolean,
    nameOf: (Int) -> String,
    canRematch: Boolean,
    onRematch: () -> Unit,
    onHome: () -> Unit,
) {
    val palette = LocalBoardPalette.current
    Dialog(onDismissRequest = {}) {
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(palette.cardBg)
                .border(2.dp, LudoColors.Gold, RoundedCornerShape(24.dp)),
        ) {
            ConfettiOverlay(Modifier.matchParentSize())
            Column(
                Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("🏆", fontSize = 44.sp)
                Text(
                    stringResource(R.string.game_over),
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 24.sp,
                    color = palette.textPrimary,
                )
                if (teamPlay && state.ranking.size >= 2) {
                    val w0 = state.ranking[0]
                    val w1 = state.ranking[1]
                    Text(
                        stringResource(R.string.winning_team, nameOf(w0), nameOf(w1)),
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = palette.accentGold,
                        textAlign = TextAlign.Center,
                    )
                } else if (state.ranking.isNotEmpty()) {
                    Text(
                        stringResource(R.string.winner_solo, nameOf(state.ranking[0])),
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = palette.accentGold,
                    )
                }
                HorizontalDivider()
                state.ranking.forEachIndexed { rank, pIdx ->
                    val pl = state.players[pIdx]
                    val isWinner = if (teamPlay) rank < 2 else rank == 0
                    val medal = when {
                        isWinner -> "🥇"
                        rank == 1 -> "🥈"
                        rank == 2 -> "🥉"
                        else -> "${rank + 1}."
                    }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isWinner) LudoColors.Gold.copy(alpha = 0.14f) else Color.Transparent)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(medal, fontSize = 18.sp, modifier = Modifier.width(30.dp))
                        Text(seats.getOrNull(pIdx)?.avatar ?: "🎲", fontSize = 17.sp)
                        Spacer(Modifier.width(8.dp))
                        ColorDot(pl.color.ui, 16)
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                nameOf(pIdx),
                                fontWeight = if (isWinner) FontWeight.ExtraBold else FontWeight.Medium,
                                color = palette.textPrimary,
                            )
                            Text(
                                stringResource(R.string.match_summary_stats, pl.captures, pl.sixes),
                                fontSize = 11.5.sp,
                                color = palette.textSecondary,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = onHome, modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp)) {
                        Text(stringResource(R.string.home))
                    }
                    if (canRematch) {
                        Button(onClick = onRematch, modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp)) {
                            Text(stringResource(R.string.rematch), fontWeight = FontWeight.Bold)
                        }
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
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(titleRes), fontWeight = FontWeight.Bold) },
        text = { Text(stringResource(msgRes)) },
        confirmButton = { Button(onClick = onConfirm) { Text(stringResource(R.string.leave)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

// =================================================================== Profile & Stats Screen

@Composable
fun StatsScreen(vm: GameViewModel) {
    val palette = LocalBoardPalette.current
    val st = vm.stats

    ScreenScaffold(stringResource(R.string.stats_title), onBack = vm::goHome) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Card(
                colors = CardDefaults.cardColors(containerColor = palette.cardBg),
                border = BorderStroke(1.dp, palette.cardBorder),
                shape = RoundedCornerShape(18.dp),
            ) {
                Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        Modifier
                            .size(72.dp)
                            .clip(CircleShape)
                            .background(LudoColors.Gold.copy(alpha = 0.22f))
                            .border(3.dp, LudoColors.Gold, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(vm.playerAvatar, fontSize = 38.sp)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(vm.playerName, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, color = palette.textPrimary)
                    Text(
                        "${stringResource(R.string.level_badge, st.level)}  ·  ${stringResource(R.string.xp_progress, st.xpInLevel)}",
                        fontSize = 13.sp,
                        color = palette.accentGold,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { st.xpInLevel / 150f },
                        modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(50)),
                        color = LudoColors.Gold,
                        trackColor = palette.cardBorder,
                    )
                    Spacer(Modifier.height(14.dp))
                    Text(stringResource(R.string.choose_avatar), fontWeight = FontWeight.Bold, fontSize = 13.sp, color = palette.textSecondary)
                    Spacer(Modifier.height(8.dp))
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Prefs.AVATARS.forEach { av ->
                            val selected = vm.playerAvatar == av
                            Box(
                                Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(if (selected) LudoColors.Gold.copy(alpha = 0.28f) else palette.cardBorder.copy(alpha = 0.3f))
                                    .border(if (selected) 2.dp else 0.dp, LudoColors.Gold, CircleShape)
                                    .clickable { vm.updatePlayerAvatar(av) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(av, fontSize = 22.sp)
                            }
                        }
                    }
                }
            }

            val statItems = listOf(
                stringResource(R.string.stat_matches) to "${st.gamesPlayed}",
                stringResource(R.string.stat_wins) to "${st.wins}",
                stringResource(R.string.stat_team_wins) to "${st.teamWins}",
                stringResource(R.string.stat_win_rate) to "${st.winRatePercent}%",
                stringResource(R.string.stat_captures) to "${st.totalCaptures} ⚔️",
                stringResource(R.string.stat_sixes) to "${st.totalSixes} 🎲",
                stringResource(R.string.stat_best_streak) to "${st.bestStreak} 🔥",
            )
            statItems.chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    pair.forEach { (label, value) ->
                        Card(
                            Modifier.weight(1f),
                            colors = CardDefaults.cardColors(containerColor = palette.cardBg),
                            border = BorderStroke(1.dp, palette.cardBorder),
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Column(Modifier.padding(14.dp)) {
                                Text(value, fontWeight = FontWeight.ExtraBold, fontSize = 22.sp, color = palette.textPrimary)
                                Text(label, fontSize = 12.5.sp, color = palette.textSecondary)
                            }
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }

            OutlinedButton(onClick = vm::resetStats, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                Text(stringResource(R.string.reset_stats))
            }
        }
    }
}

// =================================================================== Rules Screen

@Composable
fun RulesScreen(vm: GameViewModel) {
    val palette = LocalBoardPalette.current
    val r = vm.rules
    val editable = vm.canEditRules
    fun set(f: (RuleSet) -> RuleSet) { if (editable) vm.updateRules(f(r)) }
    val bengali = ConfigurationCompat.getLocales(LocalConfiguration.current)[0]?.language == "bn"

    ScreenScaffold(stringResource(R.string.rules_title), onBack = vm::closeRules) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
            if (!editable) {
                Text(
                    stringResource(R.string.rules_readonly),
                    color = palette.accentGold,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
            } else {
                Text(stringResource(R.string.preset_label), fontWeight = FontWeight.Bold, fontSize = 14.sp, color = palette.textSecondary)
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(
                        RulePreset.BANGLA_TEAM to R.string.preset_bangla_team,
                        RulePreset.QUICK_RUSH to R.string.preset_quick,
                        RulePreset.CLASSIC_SOLO to R.string.preset_classic,
                        RulePreset.HARDCORE_REGIONAL to R.string.preset_hardcore,
                    ).forEach { (preset, labelRes) ->
                        FilterChip(
                            selected = r == preset.toRuleSet(),
                            onClick = { vm.applyPreset(preset) },
                            label = { Text(stringResource(labelRes)) },
                        )
                    }
                }
                HorizontalDivider(Modifier.padding(vertical = 6.dp))
            }

            Text(stringResource(R.string.regional_rules), fontWeight = FontWeight.Bold, fontSize = 17.sp, color = palette.textPrimary)
            RuleSwitch(stringResource(R.string.rule_team_play), r.teamPlay, editable) { v -> set { it.copy(teamPlay = v) } }
            RuleSwitch(stringResource(R.string.rule_partner_shared), r.partnerSharedControl, editable && r.teamPlay) { v ->
                set { it.copy(partnerSharedControl = v) }
            }
            RegionalRules.all.forEach { hook ->
                RuleSwitch(if (bengali) hook.nameBn else hook.nameEn, hook.id in r.customRules, editable) { v ->
                    set { it.copy(customRules = if (v) it.customRules + hook.id else it.customRules - hook.id) }
                }
            }

            HorizontalDivider(Modifier.padding(vertical = 8.dp))

            Text(stringResource(R.string.modern_rules_section), fontWeight = FontWeight.Bold, fontSize = 17.sp, color = palette.textPrimary)
            RuleSwitch(stringResource(R.string.rule_quick_mode), r.quickMode, editable) { v -> set { it.copy(quickMode = v) } }
            RuleSwitch(stringResource(R.string.rule_start_one_out), r.startWithOneOut, editable) { v -> set { it.copy(startWithOneOut = v) } }
            Text(stringResource(R.string.rule_turn_timer), fontWeight = FontWeight.Medium, color = palette.textPrimary, modifier = Modifier.padding(top = 4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(0, 15, 30, 45).forEach { sec ->
                    FilterChip(
                        selected = r.turnTimerSeconds == sec,
                        enabled = editable,
                        onClick = { set { it.copy(turnTimerSeconds = sec) } },
                        label = { Text(if (sec == 0) stringResource(R.string.timer_off) else stringResource(R.string.timer_seconds, sec)) },
                    )
                }
            }

            HorizontalDivider(Modifier.padding(vertical = 8.dp))

            Text(stringResource(R.string.rule_release), fontWeight = FontWeight.Medium, color = palette.textPrimary)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                (1..6).forEach { v ->
                    FilterChip(
                        selected = v in r.releaseValues,
                        enabled = editable,
                        onClick = {
                            set {
                                val s = if (v in it.releaseValues) it.releaseValues - v else it.releaseValues + v
                                if (s.isEmpty()) it else it.copy(releaseValues = s)
                            }
                        },
                        label = { Text("$v") },
                    )
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            RuleSwitch(stringResource(R.string.rule_six_extra), r.sixGivesExtraTurn, editable) { v -> set { it.copy(sixGivesExtraTurn = v) } }
            Text(stringResource(R.string.rule_max_sixes), fontWeight = FontWeight.Medium, color = palette.textPrimary, modifier = Modifier.padding(top = 6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(0, 2, 3, 4).forEach { v ->
                    FilterChip(
                        selected = r.maxConsecutiveSixes == v,
                        enabled = editable,
                        onClick = { set { it.copy(maxConsecutiveSixes = v) } },
                        label = { Text(if (v == 0) stringResource(R.string.rule_max_sixes_off) else "$v") },
                    )
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            RuleSwitch(stringResource(R.string.rule_capture_extra), r.captureGivesExtraTurn, editable) { v -> set { it.copy(captureGivesExtraTurn = v) } }
            RuleSwitch(stringResource(R.string.rule_home_extra), r.homeGivesExtraTurn, editable) { v -> set { it.copy(homeGivesExtraTurn = v) } }
            RuleSwitch(stringResource(R.string.rule_safe), r.safeSquares, editable) { v -> set { it.copy(safeSquares = v) } }
            RuleSwitch(stringResource(R.string.rule_star_safe), r.starSquaresSafe, editable && r.safeSquares) { v -> set { it.copy(starSquaresSafe = v) } }
            RuleSwitch(stringResource(R.string.rule_blockade), r.blockadeEnabled, editable) { v -> set { it.copy(blockadeEnabled = v) } }
            RuleSwitch(stringResource(R.string.rule_double_safe), r.doubleIsSafe, editable) { v -> set { it.copy(doubleIsSafe = v) } }
            RuleSwitch(stringResource(R.string.rule_must_capture), r.mustCaptureToEnterHome, editable) { v -> set { it.copy(mustCaptureToEnterHome = v) } }
            RuleSwitch(stringResource(R.string.rule_exact), r.exactRollToFinish, editable) { v -> set { it.copy(exactRollToFinish = v) } }

            if (editable) {
                Spacer(Modifier.height(12.dp))
                OutlinedButton(onClick = vm::resetRules, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                    Text(stringResource(R.string.reset_defaults))
                }
            }
        }
    }
}

@Composable
private fun RuleSwitch(title: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    val palette = LocalBoardPalette.current
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, modifier = Modifier.weight(1f).padding(end = 8.dp), color = palette.textPrimary, fontSize = 14.sp)
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}

// =================================================================== Settings Screen

@Composable
fun SettingsScreen(vm: GameViewModel, currentLanguage: String, onLanguage: (String) -> Unit) {
    val palette = LocalBoardPalette.current
    ScreenScaffold(stringResource(R.string.settings), onBack = vm::goHome) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedTextField(
                value = vm.playerName,
                onValueChange = { vm.updatePlayerName(it.take(16)) },
                label = { Text(stringResource(R.string.your_name)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            Text(stringResource(R.string.board_skin_label), fontWeight = FontWeight.Bold, color = palette.textPrimary)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    BoardSkin.ROYAL_CLASSIC to R.string.skin_royal,
                    BoardSkin.MIDNIGHT_ARENA to R.string.skin_midnight,
                    BoardSkin.WOODEN_HERITAGE to R.string.skin_wooden,
                ).forEach { (skin, labelRes) ->
                    FilterChip(
                        selected = vm.boardSkin == skin,
                        onClick = { vm.updateBoardSkin(skin) },
                        label = { Text(stringResource(labelRes), fontSize = 12.sp) },
                    )
                }
            }

            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            Text(stringResource(R.string.ai_difficulty_label), fontWeight = FontWeight.Bold, color = palette.textPrimary)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    AiDifficulty.EASY to R.string.ai_easy,
                    AiDifficulty.MEDIUM to R.string.ai_medium,
                    AiDifficulty.HARD to R.string.ai_hard,
                ).forEach { (diff, labelRes) ->
                    FilterChip(
                        selected = vm.aiDifficulty == diff,
                        onClick = { vm.updateAiDifficulty(diff) },
                        label = { Text(stringResource(labelRes)) },
                    )
                }
            }

            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            RuleSwitch(stringResource(R.string.sound_effects), vm.soundEnabled, true, vm::updateSound)
            RuleSwitch(stringResource(R.string.haptic_vibration), vm.hapticsEnabled, true, vm::updateHaptics)
            RuleSwitch(stringResource(R.string.auto_move), vm.autoMove, true, vm::updateAutoMove)

            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            Text(stringResource(R.string.language), fontWeight = FontWeight.Bold, color = palette.textPrimary)
            listOf("" to stringResource(R.string.lang_system), "bn" to "বাংলা", "en" to "English").forEach { (tag, label) ->
                Row(
                    Modifier.fillMaxWidth().clickable { onLanguage(tag) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = currentLanguage == tag, onClick = { onLanguage(tag) })
                    Text(label, color = palette.textPrimary)
                }
            }
        }
    }
}
