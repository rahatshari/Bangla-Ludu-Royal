package com.ludu.game

import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.os.LocaleListCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.ludu.game.net.Bt
import com.ludu.game.ui.GameScreen
import com.ludu.game.ui.GameViewModel
import com.ludu.game.ui.HomeScreen
import com.ludu.game.ui.JoinScreen
import com.ludu.game.ui.LeaveDialog
import com.ludu.game.ui.LobbyScreen
import com.ludu.game.ui.LocalBoardPalette
import com.ludu.game.ui.LudoTheme
import com.ludu.game.ui.Mode
import com.ludu.game.ui.RulesScreen
import com.ludu.game.ui.Screen
import com.ludu.game.ui.SettingsScreen
import com.ludu.game.ui.StatsScreen
import com.ludu.game.ui.Status
import com.ludu.game.ui.TransportKind

class MainActivity : AppCompatActivity() {
    private val vm: GameViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        // Ensure Bangla ("bn") is applied by default on fresh installs while respecting optional user choice
        val desiredLang = com.ludu.game.data.Prefs(this).languageTag
        val currentTags = AppCompatDelegate.getApplicationLocales().toLanguageTags()
        if (desiredLang.isNotEmpty() && currentTags.isEmpty()) {
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(desiredLang))
        }
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            LudoTheme(skin = vm.boardSkin) {
                val palette = LocalBoardPalette.current
                val lifecycleOwner = LocalLifecycleOwner.current

                // BUG-07 Fix: Dynamically synchronize status & navigation bar icon contrast
                SideEffect {
                    val barStyle = if (palette.isDark) {
                        SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                    }
                    enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)
                    WindowCompat.getInsetsController(window, window.decorView).apply {
                        isAppearanceLightStatusBars = !palette.isDark
                        isAppearanceLightNavigationBars = !palette.isDark
                    }
                }

                // Lifecycle observer for Turn Timer pause/resume when backgrounding/foregrounding the app
                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        when (event) {
                            Lifecycle.Event.ON_START, Lifecycle.Event.ON_RESUME -> vm.onAppForegroundChanged(true)
                            Lifecycle.Event.ON_STOP -> vm.onAppForegroundChanged(false)
                            else -> {}
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                }

                // BUG-09 Fix: Keep screen awake during Lobby and active Game; clear on Home/Settings/Stats or disposal
                val keepAwake = vm.shouldKeepScreenOn
                DisposableEffect(keepAwake) {
                    if (keepAwake) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    }
                    onDispose {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    }
                }

                com.ludu.game.ui.RoyalTexturedBackground(Modifier.fillMaxSize()) {
                    App(vm)
                }
            }
        }
    }
}

@Composable
private fun App(vm: GameViewModel) {
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    var showLeave by remember { mutableStateOf(false) }
    var pendingBt by remember { mutableStateOf<(() -> Unit)?>(null) }
    var wantDiscoverable by remember { mutableStateOf(false) }

    // ---- Bluetooth: permissions -> enable / discoverable -> action
    val enableBt = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val adapter = Bt.adapter(context)
        val action = pendingBt
        pendingBt = null
        if (adapter?.isEnabled == true || result.resultCode != Activity.RESULT_CANCELED) {
            action?.invoke()
        } else {
            vm.status = Status(R.string.bt_turned_off_hint)
        }
    }
    fun continueBt() {
        val adapter = Bt.adapter(context)
        if (adapter == null) { vm.status = Status(R.string.bt_unavailable); pendingBt = null; return }
        when {
            wantDiscoverable -> enableBt.launch(
                Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE).putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 300),
            )
            !adapter.isEnabled -> enableBt.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
            else -> { val a = pendingBt; pendingBt = null; a?.invoke() }
        }
    }
    val btPerms = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        if (res.values.all { it }) {
            continueBt()
        } else {
            pendingBt = null
            vm.status = Status(
                if (Bt.requiresLocationToggleForScan()) R.string.bt_perm_location_needed else R.string.bt_perm_android12_needed,
            )
        }
    }
    fun withBluetooth(discoverable: Boolean, action: () -> Unit) {
        if (Bt.adapter(context) == null) { vm.status = Status(R.string.bt_unavailable); return }
        pendingBt = action
        wantDiscoverable = discoverable
        val missing = Bt.requiredPermissions(forHosting = discoverable).filter {
            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty()) continueBt() else btPerms.launch(missing.toTypedArray())
    }

    // ---- Voice Chat: RECORD_AUDIO runtime permission helper
    var pendingVoice by remember { mutableStateOf<(() -> Unit)?>(null) }
    val micPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val action = pendingVoice
        pendingVoice = null
        if (granted) {
            action?.invoke()
        } else {
            vm.status = Status(R.string.voice_permission_needed)
        }
    }
    fun withMicrophone(action: () -> Unit) {
        if (ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            action()
        } else {
            pendingVoice = action
            micPerm.launch(android.Manifest.permission.RECORD_AUDIO)
        }
    }

    // ---- status messages
    val status = vm.status
    val statusText = status?.let { context.getString(it.res, it.arg) }
    LaunchedEffect(status) {
        if (statusText != null) {
            snackbar.showSnackbar(statusText)
            vm.status = null
        }
    }

    // BUG-08 Fix: Confirm before leaving an active Game OR a Wi-Fi/Bluetooth Multiplayer Lobby
    BackHandler(enabled = vm.screen != Screen.HOME) {
        when {
            vm.screen == Screen.RULES -> vm.closeRules()
            vm.shouldConfirmLeave -> showLeave = true
            else -> vm.goHome()
        }
    }

    Box(Modifier.fillMaxSize().safeDrawingPadding()) {
        // Smooth screen transition micro-interaction (Phase 2 Pillar 4)
        AnimatedContent(
            targetState = vm.screen,
            transitionSpec = {
                (fadeIn(tween(210, easing = FastOutSlowInEasing)) +
                    scaleIn(initialScale = 0.98f, animationSpec = tween(210, easing = FastOutSlowInEasing)))
                    .togetherWith(fadeOut(tween(150)))
            },
            label = "screenTransition",
            modifier = Modifier.fillMaxSize(),
        ) { targetScreen ->
            when (targetScreen) {
                Screen.HOME -> HomeScreen(
                    vm = vm,
                    onHostWifi = { vm.startHosting(TransportKind.WIFI) },
                    onHostBt = { withBluetooth(discoverable = true) { vm.startHosting(TransportKind.BLUETOOTH) } },
                    onJoinWifi = { vm.openJoin(TransportKind.WIFI) },
                    onJoinBt = { withBluetooth(discoverable = false) { vm.openJoin(TransportKind.BLUETOOTH); vm.startBtScan() } },
                    onOpenOnlineHub = { vm.openOnlineHub() },
                    onHostOnline = { vm.startHosting(TransportKind.ONLINE) },
                    onJoinOnline = { vm.openJoin(TransportKind.ONLINE) },
                )
                Screen.ONLINE_HUB -> com.ludu.game.ui.OnlineHubScreen(vm = vm)
                Screen.LOBBY -> LobbyScreen(
                    vm = vm,
                    onBackRequest = {
                        if (vm.shouldConfirmLeave) showLeave = true else vm.goHome()
                    },
                    onRequestVoiceJoin = { withMicrophone { vm.joinVoiceChat() } },
                )
                Screen.JOIN -> JoinScreen(vm, onScanBt = { withBluetooth(discoverable = false) { vm.startBtScan() } })
                Screen.GAME -> GameScreen(
                    vm = vm,
                    onLeaveRequest = { showLeave = true },
                    onRequestVoiceJoin = { withMicrophone { vm.joinVoiceChat() } },
                )
                Screen.RULES -> RulesScreen(vm)
                Screen.STATS -> StatsScreen(vm)
                Screen.SETTINGS -> SettingsScreen(
                    vm,
                    currentLanguage = AppCompatDelegate.getApplicationLocales().toLanguageTags().ifEmpty { "bn" },
                    onLanguage = { tag ->
                        vm.updateLanguagePref(tag)
                        AppCompatDelegate.setApplicationLocales(
                            if (tag.isEmpty()) LocaleListCompat.getEmptyLocaleList() else LocaleListCompat.forLanguageTags(tag),
                        )
                    },
                )
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(16.dp))
        if (vm.showFriendsDrawer) {
            com.ludu.game.ui.OnlineFriendsSideDrawer(vm)
        }
        if (vm.incomingInvite != null && !vm.needsInitialNameSetup) {
            com.ludu.game.ui.IncomingInvitePopup(vm)
        }
    }

    if (vm.needsInitialNameSetup) {
        com.ludu.game.ui.InitialNameSetupDialog(vm)
    } else if (vm.apkUpdater.showUpdatePopup && vm.screen != Screen.GAME) {
        com.ludu.game.ui.AutoUpdate3DDialog(updater = vm.apkUpdater)
    }

    if (showLeave) {
        val titleRes = when {
            vm.screen == Screen.LOBBY && vm.mode == Mode.HOST -> R.string.leave_lobby_host_title
            vm.screen == Screen.LOBBY && vm.mode == Mode.CLIENT -> R.string.leave_lobby_client_title
            else -> R.string.leave_title
        }
        val msgRes = when {
            vm.screen == Screen.LOBBY && vm.mode == Mode.HOST -> R.string.leave_lobby_host_msg
            vm.screen == Screen.LOBBY && vm.mode == Mode.CLIENT -> R.string.leave_lobby_client_msg
            else -> R.string.leave_msg
        }
        LeaveDialog(
            titleRes = titleRes,
            msgRes = msgRes,
            onConfirm = { showLeave = false; vm.goHome() },
            onDismiss = { showLeave = false },
        )
    }
}
