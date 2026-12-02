package com.ludu.game

import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.os.LocaleListCompat
import com.ludu.game.net.Bt
import com.ludu.game.ui.GameScreen
import com.ludu.game.ui.GameViewModel
import com.ludu.game.ui.HomeScreen
import com.ludu.game.ui.JoinScreen
import com.ludu.game.ui.LeaveDialog
import com.ludu.game.ui.LobbyScreen
import com.ludu.game.ui.LocalBoardPalette
import com.ludu.game.ui.LudoTheme
import com.ludu.game.ui.RulesScreen
import com.ludu.game.ui.Screen
import com.ludu.game.ui.SettingsScreen
import com.ludu.game.ui.StatsScreen
import com.ludu.game.ui.Status
import com.ludu.game.ui.TransportKind

class MainActivity : AppCompatActivity() {
    private val vm: GameViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            LudoTheme(skin = vm.boardSkin) {
                val palette = LocalBoardPalette.current
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Brush.verticalGradient(listOf(palette.appBgTop, palette.appBgBottom))),
                ) {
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
            vm.status = Status(R.string.permission_needed)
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
        if (res.values.all { it }) continueBt() else { pendingBt = null; vm.status = Status(R.string.permission_needed) }
    }
    fun withBluetooth(discoverable: Boolean, action: () -> Unit) {
        if (Bt.adapter(context) == null) { vm.status = Status(R.string.bt_unavailable); return }
        pendingBt = action
        wantDiscoverable = discoverable
        val missing = Bt.requiredPermissions().filter {
            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty()) continueBt() else btPerms.launch(missing.toTypedArray())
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

    BackHandler(enabled = vm.screen != Screen.HOME) {
        when (vm.screen) {
            Screen.GAME -> showLeave = true
            Screen.RULES -> vm.closeRules()
            else -> vm.goHome()
        }
    }

    Box(Modifier.fillMaxSize().safeDrawingPadding()) {
        when (vm.screen) {
            Screen.HOME -> HomeScreen(
                vm = vm,
                onHostWifi = { vm.startHosting(TransportKind.WIFI) },
                onHostBt = { withBluetooth(discoverable = true) { vm.startHosting(TransportKind.BLUETOOTH) } },
                onJoinWifi = { vm.openJoin(TransportKind.WIFI) },
                onJoinBt = { withBluetooth(discoverable = false) { vm.openJoin(TransportKind.BLUETOOTH); vm.startBtScan() } },
            )
            Screen.LOBBY -> LobbyScreen(vm)
            Screen.JOIN -> JoinScreen(vm, onScanBt = { withBluetooth(discoverable = false) { vm.startBtScan() } })
            Screen.GAME -> GameScreen(vm, onLeaveRequest = { showLeave = true })
            Screen.RULES -> RulesScreen(vm)
            Screen.STATS -> StatsScreen(vm)
            Screen.SETTINGS -> SettingsScreen(
                vm,
                currentLanguage = AppCompatDelegate.getApplicationLocales().toLanguageTags(),
                onLanguage = { tag ->
                    AppCompatDelegate.setApplicationLocales(
                        if (tag.isEmpty()) LocaleListCompat.getEmptyLocaleList() else LocaleListCompat.forLanguageTags(tag),
                    )
                },
            )
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(16.dp))
    }

    if (showLeave) {
        LeaveDialog(
            onConfirm = { showLeave = false; vm.goHome() },
            onDismiss = { showLeave = false },
        )
    }
}
