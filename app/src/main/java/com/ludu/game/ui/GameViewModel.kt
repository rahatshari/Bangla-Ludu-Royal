package com.ludu.game.ui

import android.app.Application
import android.os.SystemClock
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ludu.game.R
import com.ludu.game.audio.SoundEffects
import com.ludu.game.audio.VoiceChatManager
import com.ludu.game.data.BoardSkin
import com.ludu.game.data.PersistedClientReconnect
import com.ludu.game.data.PersistedHostSession
import com.ludu.game.data.PlayerStats
import com.ludu.game.data.Prefs
import com.ludu.game.data.SavedLocalMatch
import com.ludu.game.data.SecureSessionStore
import com.ludu.game.engine.Ai
import com.ludu.game.engine.AiDifficulty
import com.ludu.game.engine.Board
import com.ludu.game.engine.EventType
import com.ludu.game.engine.GameEngine
import com.ludu.game.engine.GameState
import com.ludu.game.engine.MoveChoice
import com.ludu.game.engine.OfflineVariation
import com.ludu.game.engine.Phase
import com.ludu.game.engine.PlayerColor
import com.ludu.game.engine.RulePreset
import com.ludu.game.engine.RuleSet
import com.ludu.game.net.Bt
import com.ludu.game.net.CAP_DELTA_SYNC
import com.ludu.game.net.HandshakeFailureException
import com.ludu.game.net.HostSessionRegistry
import com.ludu.game.net.HostTransport
import com.ludu.game.net.Lan
import com.ludu.game.net.Link
import com.ludu.game.net.Msg
import com.ludu.game.net.Online
import com.ludu.game.net.OnlineFriend
import com.ludu.game.net.OnlineInvite
import com.ludu.game.net.ProtocolValidator
import com.ludu.game.net.RejectReason
import com.ludu.game.net.RoomSecurity
import com.ludu.game.net.Seat
import com.ludu.game.net.SeatType
import com.ludu.game.updater.ApkDownloadManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

enum class Screen { HOME, ONLINE_HUB, LOBBY, JOIN, GAME, RULES, SETTINGS, STATS }
enum class Mode { LOCAL, HOST, CLIENT }
enum class TransportKind { WIFI, BLUETOOTH, ONLINE }
enum class LobbyFlavor { VS_COMPUTER, PASS_AND_PLAY, TEAM_2V2, MULTIPLAYER }

data class Status(@StringRes val res: Int, val arg: String = "")

data class ReconnectTarget(
    val roomId: String = "",
    val host: String,
    val port: Int,
    val pin: String,
    val clientId: String = "",
    val reconnectToken: String,
    val expiresAtEpochMs: Long = 0L,
    val onlineRoomCode: String = "",
) {
    val isOnline: Boolean get() = onlineRoomCode.isNotEmpty()

    override fun toString(): String =
        "ReconnectTarget(roomId=$roomId, host=$host, port=$port, onlineRoomCode=$onlineRoomCode, clientId=$clientId, expiresAtEpochMs=$expiresAtEpochMs, pin=****, reconnectToken=****)"
}

data class ConnectedClientUi(
    val clientId: String,
    val name: String,
    val avatar: String,
    val color: PlayerColor,
    val connected: Boolean,
)

data class ChatBubble(
    val color: PlayerColor,
    val senderName: String,
    val emoji: String,
    val text: String,
    val id: Long = System.currentTimeMillis(),
)

/**
 * Authorization helper for 2v2 live partner co-op token & queued-die control.
 * - Dice rolling remains strictly owned by the active seat.
 * - During [Phase.MOVE], in any 2v2 team match (`rules.teamPlay`), both the active human player
 *   AND their live human partner on the same team can legally move tokens or select queued dice.
 * - Opponents and AI seats are never cross-authorized.
 */
object TeamCoopAuth {
    fun canClientActOnMove(
        rules: RuleSet,
        seats: List<Seat>,
        currentPlayerIndex: Int,
        clientId: String,
    ): Boolean {
        if (clientId.isEmpty()) return false
        val activeSeat = seats.getOrNull(currentPlayerIndex) ?: return false
        val ownedByClient: (Seat) -> Boolean = { it.type == SeatType.REMOTE && it.owner == clientId }
        if (ownedByClient(activeSeat)) return true
        if (!rules.teamPlay || activeSeat.type == SeatType.AI) return false
        val activeTeamId = activeSeat.color.teamId
        return seats.any { seat -> seat.color.teamId == activeTeamId && ownedByClient(seat) }
    }

    fun canDeviceActOnMove(
        mode: Mode,
        rules: RuleSet,
        seats: List<Seat>,
        currentPlayerIndex: Int,
        myClientId: String,
    ): Boolean {
        val activeSeat = seats.getOrNull(currentPlayerIndex) ?: return false
        val ownsSeat: (Seat) -> Boolean = { seat ->
            when (mode) {
                Mode.LOCAL, Mode.HOST -> seat.type == SeatType.LOCAL
                Mode.CLIENT -> seat.type == SeatType.REMOTE && seat.owner == myClientId
            }
        }
        if (ownsSeat(activeSeat)) return true
        if (!rules.teamPlay || activeSeat.type == SeatType.AI) return false
        val activeTeamId = activeSeat.color.teamId
        return seats.any { seat -> seat.color.teamId == activeTeamId && ownsSeat(seat) }
    }
}

/**
 * Immutable snapshot driving Compose-side smooth [androidx.compose.animation.core.Animatable]
 * progress and 1-Hz integer second countdown without 100ms ViewModel polling (Phase 2 Pillar 2).
 */
data class TurnTimerState(
    val active: Boolean = false,
    val totalMs: Long = 0L,
    val remainingAtStartMs: Long = 0L,
    val turnVersion: Int = -1,
    val paused: Boolean = false,
    val epoch: Int = 0,
) {
    val initialFraction: Float
        get() = if (!active || totalMs <= 0L) 0f else (remainingAtStartMs.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)
}

/**
 * Pure, deterministic turn timer state machine supporting Start, Turn Change, Pause, Resume,
 * Screen Navigation, and Game Over without main-thread polling loops.
 */
internal class TurnTimerController {
    var state: TurnTimerState = TurnTimerState()
        private set

    private var anchorTimeMs: Long = 0L

    fun startTurn(limitSeconds: Int, turnVersion: Int, paused: Boolean, nowMs: Long): TurnTimerState {
        if (limitSeconds <= 0) {
            state = TurnTimerState(active = false, epoch = state.epoch + 1)
            return state
        }
        val total = limitSeconds * 1000L
        anchorTimeMs = nowMs
        state = TurnTimerState(
            active = true,
            totalMs = total,
            remainingAtStartMs = total,
            turnVersion = turnVersion,
            paused = paused,
            epoch = state.epoch + 1,
        )
        return state
    }

    fun currentRemainingMs(nowMs: Long): Long {
        val s = state
        if (!s.active) return 0L
        if (s.paused) return s.remainingAtStartMs
        val elapsed = (nowMs - anchorTimeMs).coerceAtLeast(0L)
        return (s.remainingAtStartMs - elapsed).coerceIn(0L, s.totalMs)
    }

    fun pause(nowMs: Long): TurnTimerState {
        val s = state
        if (!s.active || s.paused) return s
        val rem = currentRemainingMs(nowMs)
        state = s.copy(remainingAtStartMs = rem, paused = true, epoch = s.epoch + 1)
        return state
    }

    fun resume(nowMs: Long): TurnTimerState {
        val s = state
        if (!s.active || !s.paused) return s
        anchorTimeMs = nowMs
        state = s.copy(paused = false, epoch = s.epoch + 1)
        return state
    }

    fun stop(): TurnTimerState {
        if (!state.active) return state
        state = TurnTimerState(active = false, epoch = state.epoch + 1)
        return state
    }
}

/**
 * Pure, deterministic statistics calculator for the primary profile seat (fixes BUG-02).
 */
internal object MatchStatsCalculator {
    fun resolvePrimaryProfileIndex(
        mode: Mode,
        myClientId: String,
        playerName: String,
        seats: List<Seat>,
    ): Int? = when (mode) {
        Mode.CLIENT -> seats.indexOfFirst { it.type == SeatType.REMOTE && it.owner == myClientId }.takeIf { it >= 0 }
        Mode.LOCAL, Mode.HOST -> {
            seats.indexOfFirst { it.type == SeatType.LOCAL && it.isProfile }.takeIf { it >= 0 }
                ?: seats.indexOfFirst { it.type == SeatType.LOCAL && it.name == playerName }.takeIf { it >= 0 }
                ?: seats.indexOfFirst { it.type == SeatType.LOCAL }.takeIf { it >= 0 }
        }
    }

    fun computeUpdatedStats(
        current: PlayerStats,
        state: GameState,
        rules: RuleSet,
        seats: List<Seat>,
        mode: Mode,
        myClientId: String,
        playerName: String,
    ): PlayerStats? {
        val primaryIdx = resolvePrimaryProfileIndex(mode, myClientId, playerName, seats) ?: return null
        if (primaryIdx !in state.players.indices) return null

        val won = if (rules.teamPlay) {
            val winningTeamId = state.ranking.firstOrNull()?.let { state.players.getOrNull(it)?.color?.teamId }
            winningTeamId != null && winningTeamId == state.players[primaryIdx].color.teamId
        } else {
            state.ranking.firstOrNull() == primaryIdx
        }

        val myCaptures = state.players[primaryIdx].captures
        val mySixes = state.players[primaryIdx].sixes
        val newStreak = if (won) current.currentStreak + 1 else 0
        val gainedXp = (if (won) 60 else 25) + myCaptures * 8 + mySixes * 3

        return current.copy(
            gamesPlayed = current.gamesPlayed + 1,
            wins = current.wins + if (won) 1 else 0,
            teamWins = current.teamWins + if (won && rules.teamPlay) 1 else 0,
            totalCaptures = current.totalCaptures + myCaptures,
            totalSixes = current.totalSixes + mySixes,
            currentStreak = newStreak,
            bestStreak = maxOf(current.bestStreak, newStreak),
            xp = current.xp + gainedXp,
        )
    }
}

/**
 * Strict single-step undo manager for local human moves (fixes BUG-04).
 */
internal class UndoController {
    private data class Snapshot(val stateBeforeMove: GameState, val postMoveVersion: Int)

    private var snapshot: Snapshot? = null

    fun recordHumanMove(before: GameState, after: GameState) {
        if (before.phase != Phase.MOVE || after.phase == Phase.OVER) {
            snapshot = null
            return
        }
        snapshot = Snapshot(stateBeforeMove = before, postMoveVersion = after.version)
    }

    fun clear() {
        snapshot = null
    }

    fun canUndo(mode: Mode, currentGame: GameState?): Boolean {
        if (mode != Mode.LOCAL || currentGame == null || currentGame.phase == Phase.OVER) return false
        val snap = snapshot ?: return false
        return snap.postMoveVersion == currentGame.version
    }

    fun popUndo(mode: Mode, currentGame: GameState?): GameState? {
        if (!canUndo(mode, currentGame)) return null
        val restored = snapshot?.stateBeforeMove
        snapshot = null
        return restored
    }
}

/**
 * Central controller for all modern & regional Ludo game modes.
 */
class GameViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = Prefs(app)
    private val sessionStore = SecureSessionStore(app)
    private val persistenceMutex = Mutex()
    private val sfx = SoundEffects(app).apply {
        soundEnabled = prefs.soundEnabled
        hapticsEnabled = prefs.hapticsEnabled
    }
    val apkUpdater = ApkDownloadManager(app.applicationContext, viewModelScope)

    var screen by mutableStateOf(Screen.HOME); private set
    private var screenBeforeRules = Screen.HOME
    var mode by mutableStateOf(Mode.LOCAL); private set
    var transportKind by mutableStateOf(TransportKind.WIFI); private set
    var lobbyFlavor by mutableStateOf(LobbyFlavor.PASS_AND_PLAY); private set

    var seats by mutableStateOf(defaultSeats()); private set
    var swapSelection by mutableStateOf<Int?>(null); private set
    var isTeamLuduSession by mutableStateOf(false); private set
    var offlineVariation by mutableStateOf(OfflineVariation.CLASSIC); private set
    var offlineTeamUp by mutableStateOf(false); private set
    var standardTurnTimerSeconds by mutableIntStateOf(prefs.standardTurnTimerSeconds); private set
    var teamRules by mutableStateOf(prefs.teamRules); private set
    var rules by mutableStateOf(RuleSet.standardLudo(prefs.standardTurnTimerSeconds)); private set
    var game by mutableStateOf<GameState?>(null); private set
    var gameSeats by mutableStateOf<List<Seat>>(emptyList()); private set

    var status by mutableStateOf<Status?>(null)
    var hostInfo by mutableStateOf(""); private set
    var onlineRoomCode by mutableStateOf(""); private set
    var connecting by mutableStateOf(false); private set
    var connectedCount by mutableIntStateOf(0); private set
    val voiceChat = VoiceChatManager(app)

    // PUBG-style Online Friends Presence & 10-second Live Invites
    val myOnlineUid: String = prefs.playerUid
    var onlineFriends by mutableStateOf<List<OnlineFriend>>(emptyList()); private set
    var incomingInvite by mutableStateOf<OnlineInvite?>(null); private set
    var inviteSecondsLeft by mutableIntStateOf(0); private set
    var recentlyInvitedUids by mutableStateOf<Set<String>>(emptySet()); private set
    var showFriendsDrawer by mutableStateOf(false)
    var rematchReadyIds by mutableStateOf<Set<String>>(emptySet()); private set
    var rematchTotalCount by mutableIntStateOf(0); private set
    val hasVotedRematch: Boolean get() = myClientId.isNotEmpty() && myClientId in rematchReadyIds
    val offlinePlayerNames: List<String>
        get() = if (mode == Mode.LOCAL) {
            emptyList()
        } else {
            gameSeats
                .filter { it.type == SeatType.AI && it.owner.startsWith("c") }
                .map { it.name.substringBefore(" (").trim().ifBlank { it.name } }
        }
    private var presenceJob: Job? = null
    private var inviteListenerJob: Job? = null
    private var inviteCountdownJob: Job? = null
    private var lastHandledInviteId: String = ""

    var needsInitialNameSetup by mutableStateOf(!prefs.hasCompletedProfileSetup); private set
    var playerName by mutableStateOf(prefs.playerName.ifBlank { app.getString(R.string.default_player_name) }); private set
    var playerAvatar by mutableStateOf(prefs.playerAvatar); private set
    var autoMove by mutableStateOf(prefs.autoMove); private set
    var soundEnabled by mutableStateOf(prefs.soundEnabled); private set
    var hapticsEnabled by mutableStateOf(prefs.hapticsEnabled); private set
    var boardSkin by mutableStateOf(prefs.boardSkin); private set
    var aiDifficulty by mutableStateOf(prefs.aiDifficulty); private set
    var stats by mutableStateOf(prefs.stats); private set
    var savedMatch by mutableStateOf(prefs.savedMatch); private set

    // Event-driven zero-polling Turn Timer state (Phase 2 Pillar 2)
    private val timerController = TurnTimerController()
    var turnTimer by mutableStateOf(TurnTimerState()); private set
    private var appInForeground = true

    // Strict single-move Undo controller (BUG-04)
    private val undoController = UndoController()
    val canUndo: Boolean get() = undoController.canUndo(mode, game)

    /** Keep device screen awake while waiting in any Lobby or playing an active Game (BUG-09). */
    val shouldKeepScreenOn: Boolean
        get() = screen == Screen.LOBBY ||
            screen == Screen.GAME ||
            (screen == Screen.RULES && (screenBeforeRules == Screen.LOBBY || screenBeforeRules == Screen.GAME))

    /** Require confirmation before leaving an active Game or a Multiplayer (Host/Client) Lobby (BUG-08). */
    val shouldConfirmLeave: Boolean
        get() = screen == Screen.GAME || (screen == Screen.LOBBY && (mode == Mode.HOST || mode == Mode.CLIENT))

    // Live floating emoji / quick-chat bubbles per player corner
    val chatBubbles = mutableStateMapOf<PlayerColor, ChatBubble>()
    private val chatExpiryJobs = mutableMapOf<PlayerColor, Job>()

    val foundLan = mutableStateListOf<Lan.FoundHost>()
    val foundBt = mutableStateListOf<Bt.Device>()

    // Phase 3 & Phase 4 Multiplayer Security, Persistent Reconnection & Host Recovery
    var roomPin by mutableStateOf(""); private set
    var joinPin by mutableStateOf(""); private set
    var reconnectTarget by mutableStateOf<ReconnectTarget?>(null); private set
    var recoverableHostSession by mutableStateOf<PersistedHostSession?>(null); private set
    var connectedPlayers by mutableStateOf<List<ConnectedClientUi>>(emptyList()); private set
    var btLocationOffWarning by mutableStateOf(false); private set
    var btScanning by mutableStateOf(false); private set

    private var engine = GameEngine(rules)
    var myClientId by mutableStateOf(HOST_ID); private set
    private var sessionRegistry = HostSessionRegistry()
    private var activeHostRoomId: String = ""
    private var hostTransport: HostTransport? = null
    private var acceptJob: Job? = null
    private var keepaliveJob: Job? = null
    private val links = mutableListOf<Link>()
    private var clientLink: Link? = null
    private var pendingClientEndpoint: Pair<String, Int>? = null
    private var hostSentBye = false
    private var clientRejectedOrKicked = false
    var rushRemainingSeconds by mutableIntStateOf(0); private set
    /** Non-null while a remote client has tapped Roll and is awaiting the host's authoritative dice value. */
    var optimisticRollingColor by mutableStateOf<PlayerColor?>(null); private set
    /** Smoothed live network round-trip time (ms) in Wi-Fi / Online multiplayer (`0` = not measured yet). */
    var networkPingMs by mutableLongStateOf(0L); private set
    /** True while an Online match is silently auto-reconnecting in the background after a brief network drop. */
    var isResyncingNetwork by mutableStateOf(false); private set
    private var onlineReconnectToken: String = ""
    private var onlineAutoReconnectJob: Job? = null
    private var realtimePingJob: Job? = null
    private var optimisticRollTimeoutJob: Job? = null
    private var optimisticRollBaseRollId: Int = -1
    private var optimisticRollPlayer: Int = -1
    private var suppressNextRollSfxForRollId: Boolean = false
    private var pendingOptimisticBaseVersion: Int = -1
    private var pendingOptimisticUntilMs: Long = 0L
    private var lastCoopMoveAtMs: Long = 0L
    private var lastCoopMoveActorId: String = ""
    private var lastCoopMoveChoice: MoveChoice? = null
    private var lastBroadcastGameSeats: List<Seat> = emptyList()
    private var autoJob: Job? = null
    private var timerJob: Job? = null
    private var rushTimerJob: Job? = null
    private var sfxJob: Job? = null
    private var lanDiscovery: Lan.Discovery? = null
    private var btScanner: Bt.Scanner? = null
    private var matchStatsRecorded = false

    init {
        startOnlinePresence()
        viewModelScope.launch(Dispatchers.IO) {
            val loadedClient = persistenceMutex.withLock { sessionStore.loadClientReconnect() }
            val loadedHost = persistenceMutex.withLock { sessionStore.loadHostSession() }
            withContext(Dispatchers.Main) {
                if (mode == Mode.LOCAL && game == null) {
                    if (loadedClient != null && reconnectTarget == null) {
                        reconnectTarget = ReconnectTarget(
                            roomId = loadedClient.roomId,
                            host = loadedClient.host,
                            port = loadedClient.port,
                            pin = loadedClient.pin,
                            clientId = loadedClient.clientId,
                            reconnectToken = loadedClient.reconnectToken,
                            expiresAtEpochMs = loadedClient.expiresAtEpochMs,
                            onlineRoomCode = loadedClient.onlineRoomCode,
                        )
                        if (loadedClient.onlineRoomCode.isNotEmpty()) {
                            onlineReconnectToken = loadedClient.reconnectToken
                        }
                    }
                    if (loadedHost != null && recoverableHostSession == null) {
                        recoverableHostSession = loadedHost
                    }
                }
            }
        }
    }

    private fun str(@StringRes id: Int) = getApplication<Application>().getString(id)
    private fun nowElapsedMs(): Long = SystemClock.elapsedRealtime()
    private fun defaultSeats() = PlayerColor.entries.map { Seat(it) }

    // =================================================================== navigation & lifecycle

    fun openRules() {
        screenBeforeRules = screen
        screen = Screen.RULES
        syncTimerPauseState()
    }

    fun closeRules() {
        screen = screenBeforeRules
        syncTimerPauseState()
    }

    fun openSettings() {
        screen = Screen.SETTINGS
        syncTimerPauseState()
    }

    fun openStats() {
        screen = Screen.STATS
        syncTimerPauseState()
    }

    fun openOnlineHub() {
        prepareStandardMultiplayerRules()
        refreshOnlineFriends()
        screen = Screen.ONLINE_HUB
        syncTimerPauseState()
    }

    fun goHome() {
        val canRejoinActiveClientMatch = mode == Mode.CLIENT &&
            game != null &&
            game?.phase != Phase.OVER &&
            !hostSentBye &&
            !clientRejectedOrKicked &&
            reconnectTarget != null
        val keepReconnect = screen == Screen.JOIN || screen == Screen.ONLINE_HUB || canRejoinActiveClientMatch
        leave(preserveReconnect = keepReconnect, wipeDiskSession = !keepReconnect)
    }

    fun dismissReconnectTarget() {
        onlineReconnectToken = ""
        clearClientReconnectState()
    }

    fun discardHostRecovery() {
        clearHostRecoveryState()
    }

    fun clearLocalSessionAndMatchData() {
        discardSavedMatch()
        onlineReconnectToken = ""
        clearClientReconnectState()
        clearHostRecoveryState()
        status = Status(R.string.local_data_cleared)
    }

    private fun persistClientReconnectAsync(target: ReconnectTarget) {
        val now = System.currentTimeMillis()
        val expiry = if (target.expiresAtEpochMs > 0L) {
            target.expiresAtEpochMs
        } else {
            now + HostSessionRegistry.DEFAULT_TOKEN_TTL_MS
        }
        val record = PersistedClientReconnect(
            roomId = target.roomId,
            host = target.host,
            port = target.port,
            pin = target.pin,
            clientId = target.clientId.ifBlank { myClientId.ifBlank { "client" } },
            reconnectToken = target.reconnectToken,
            expiresAtEpochMs = expiry,
            savedAtEpochMs = now,
            onlineRoomCode = target.onlineRoomCode,
        )
        viewModelScope.launch(Dispatchers.IO) {
            persistenceMutex.withLock {
                sessionStore.saveClientReconnect(record)
            }
        }
    }

    private fun clearClientReconnectState() {
        reconnectTarget = null
        viewModelScope.launch(Dispatchers.IO) {
            persistenceMutex.withLock {
                sessionStore.clearClientReconnect()
            }
        }
    }

    private fun clearHostRecoveryState() {
        recoverableHostSession = null
        viewModelScope.launch(Dispatchers.IO) {
            persistenceMutex.withLock {
                sessionStore.clearHostSession()
            }
        }
    }

    fun updateJoinPin(raw: String) {
        joinPin = raw.mapNotNull { ch ->
            when (ch) {
                in '0'..'9' -> ch
                in '০'..'৯' -> ('0'.code + (ch.code - '০'.code)).toChar()
                else -> null
            }
        }.joinToString("").take(4)
    }

    fun updateLanguagePref(tag: String) {
        prefs.languageTag = tag.ifEmpty { "bn" }
    }

    fun refreshBtEnvironmentState() {
        btLocationOffWarning = Bt.requiresLocationToggleForScan() && !Bt.isLocationServicesEnabled(getApplication())
    }

    fun onAppForegroundChanged(inForeground: Boolean) {
        if (appInForeground == inForeground) return
        appInForeground = inForeground
        if (inForeground) {
            apkUpdater.onAppResumed()
            startOnlinePresence()
            if (mode != Mode.LOCAL && (transportKind == TransportKind.ONLINE || transportKind == TransportKind.WIFI)) {
                startRealtimePingLoop()
            }
            if (screen == Screen.JOIN && transportKind == TransportKind.BLUETOOTH) {
                refreshBtEnvironmentState()
            }
        } else {
            stopOnlinePresence()
        }
        syncTimerPauseState()
    }

    fun openJoin(kind: TransportKind) {
        leave(preserveReconnect = true)
        lobbyFlavor = LobbyFlavor.MULTIPLAYER
        transportKind = kind
        foundLan.clear(); foundBt.clear()
        btScanning = false
        if (kind == TransportKind.BLUETOOTH) {
            refreshBtEnvironmentState()
            foundBt.addAll(Bt.pairedDevices(getApplication()))
        } else {
            btLocationOffWarning = false
            reconnectTarget?.let { target ->
                if (joinPin.isEmpty()) joinPin = target.pin
            }
        }
        screen = Screen.JOIN
    }

    // =================================================================== profile & settings

    /** Mandatory first-launch name onboarding: requires a non-blank player name before entering the game. */
    fun completeInitialNameSetup(rawName: String, chosenAvatar: String = playerAvatar): Boolean {
        val clean = rawName.trim().take(16)
        if (clean.isEmpty()) return false
        playerName = clean
        playerAvatar = chosenAvatar
        prefs.playerName = clean
        prefs.playerAvatar = chosenAvatar
        prefs.hasCompletedProfileSetup = true
        needsInitialNameSetup = false
        seats = seats.map {
            if (it.isProfile && it.type == SeatType.LOCAL) it.copy(name = clean, avatar = chosenAvatar) else it
        }
        return true
    }

    fun updatePlayerName(name: String) {
        val trimmed = name.take(16)
        playerName = trimmed
        if (trimmed.isNotBlank()) {
            prefs.playerName = trimmed.trim()
            prefs.hasCompletedProfileSetup = true
        }
        val effective = trimmed.trim().ifBlank { str(R.string.default_player_name) }
        seats = seats.map { if (it.isProfile && it.type == SeatType.LOCAL) it.copy(name = effective) else it }
    }

    fun updatePlayerAvatar(avatar: String) {
        playerAvatar = avatar
        prefs.playerAvatar = avatar
        seats = seats.map { if (it.isProfile && it.type == SeatType.LOCAL) it.copy(avatar = avatar) else it }
    }

    fun updateAutoMove(v: Boolean) { autoMove = v; prefs.autoMove = v }

    fun updateSound(v: Boolean) {
        soundEnabled = v
        prefs.soundEnabled = v
        sfx.soundEnabled = v
        if (!v) sfxJob?.cancel()
    }

    fun toggleSoundQuick() = updateSound(!soundEnabled)

    fun updateHaptics(v: Boolean) {
        hapticsEnabled = v
        prefs.hapticsEnabled = v
        sfx.hapticsEnabled = v
    }

    fun updateBoardSkin(skin: BoardSkin) {
        boardSkin = skin
        prefs.boardSkin = skin
    }

    fun cycleBoardSkin() {
        val next = BoardSkin.entries[(boardSkin.ordinal + 1) % BoardSkin.entries.size]
        updateBoardSkin(next)
    }

    fun updateAiDifficulty(diff: AiDifficulty) {
        aiDifficulty = diff
        prefs.aiDifficulty = diff
    }

    fun resetStats() {
        stats = PlayerStats()
        prefs.stats = stats
    }

    val canEditRules: Boolean get() = mode != Mode.CLIENT && screenBeforeRules != Screen.GAME

    /** Updates optional turn timer for all Standard Ludo modes without adding any regional rules. */
    fun updateStandardTurnTimer(seconds: Int) {
        if (mode == Mode.CLIENT) return
        standardTurnTimerSeconds = seconds
        prefs.standardTurnTimerSeconds = seconds
        if (!isTeamLuduSession) {
            rules = RuleSet.standardLudo(seconds)
            prefs.rules = rules
            if (mode == Mode.HOST) broadcastLobby()
        }
    }

    /** Updates regional 2v2 rules strictly scoped to Team Ludo (2v2) — never affects standard modes. */
    fun updateTeamRules(r: RuleSet) {
        if (mode == Mode.CLIENT) return
        val enforcedTeam = r.copy(teamPlay = true)
        teamRules = enforcedTeam
        prefs.teamRules = enforcedTeam
        if (isTeamLuduSession) {
            rules = enforcedTeam
            prefs.rules = enforcedTeam
            if (mode == Mode.HOST) broadcastLobby()
        }
    }

    fun resetTeamRules() = updateTeamRules(RuleSet(teamPlay = true, partnerSharedControl = true))

    // =================================================================== lobby / seats & distinct non-overlapping modes

    private fun aiSeat(color: PlayerColor, index: Int): Seat {
        val aiAvatars = listOf("🤖", "🦁", "🐯", "🦅")
        return Seat(color, "${str(R.string.computer)} $index", SeatType.AI, HOST_ID, avatar = aiAvatars[index % aiAvatars.size], isProfile = false)
    }

    private fun humanSeat(color: PlayerColor, index: Int): Seat {
        val localAvatars = listOf(playerAvatar, "🌟", "🔥", "💎")
        val assignProfile = seats.noneIndexed { i, existing -> i != index && existing.type == SeatType.LOCAL && existing.isProfile }
        val displayProfileName = playerName.trim().ifBlank { str(R.string.default_player_name) }
        return Seat(
            color = color,
            name = if (assignProfile) displayProfileName else "${str(R.string.player)} ${index + 1}",
            type = SeatType.LOCAL,
            owner = HOST_ID,
            avatar = if (assignProfile) playerAvatar else localAvatars[index % localAvatars.size],
            isProfile = assignProfile,
        )
    }

    /**
     * Mode 1: "কম্পিউটারের সাথে খেলুন" — Play against Computer (AI) opponents with
     * Classic/Arrow/Blitz/Master variations, 2P/3P/4P selection, color picker, and optional Team Up (2v2).
     */
    fun startVsComputer() {
        leave()
        mode = Mode.LOCAL
        isTeamLuduSession = false
        lobbyFlavor = LobbyFlavor.VS_COMPUTER
        offlineVariation = OfflineVariation.CLASSIC
        offlineTeamUp = false
        configureVsComputer(playerCount = 2)
        screen = Screen.LOBBY
    }

    fun configureVsComputer(playerCount: Int) {
        if (lobbyFlavor != LobbyFlavor.VS_COMPUTER) return
        swapSelection = null
        isTeamLuduSession = false
        val effectiveCount = playerCount.coerceIn(2, 4)
        if (effectiveCount < 4) offlineTeamUp = false
        rules = RuleSet.forOfflineVariation(offlineVariation, offlineTeamUp, standardTurnTimerSeconds)
        prefs.rules = rules
        val profileDisplayName = seats.firstOrNull { it.type == SeatType.LOCAL }
            ?.name?.takeIf { it.isNotBlank() }
            ?: playerName.trim().ifBlank { str(R.string.default_player_name) }
        seats = when (effectiveCount) {
            2 -> listOf(
                Seat(PlayerColor.RED, profileDisplayName, SeatType.LOCAL, HOST_ID, playerAvatar, isProfile = true),
                Seat(PlayerColor.GREEN),
                aiSeat(PlayerColor.YELLOW, 1),
                Seat(PlayerColor.BLUE),
            )
            3 -> listOf(
                Seat(PlayerColor.RED, profileDisplayName, SeatType.LOCAL, HOST_ID, playerAvatar, isProfile = true),
                aiSeat(PlayerColor.GREEN, 1),
                aiSeat(PlayerColor.YELLOW, 2),
                Seat(PlayerColor.BLUE),
            )
            else -> listOf(
                Seat(PlayerColor.RED, profileDisplayName, SeatType.LOCAL, HOST_ID, playerAvatar, isProfile = true),
                aiSeat(PlayerColor.GREEN, 1),
                aiSeat(PlayerColor.YELLOW, 2),
                aiSeat(PlayerColor.BLUE, 3),
            )
        }
    }

    /**
     * Mode 2: "বন্ধুদের সাথে খেলুন" — Offline Pass & Play with Classic/Arrow/Blitz/Master variations,
     * 2P/3P/4P selection, custom player names & colors, and optional Team Up (2v2) mode.
     */
    fun startPassAndPlay() {
        leave()
        mode = Mode.LOCAL
        isTeamLuduSession = false
        lobbyFlavor = LobbyFlavor.PASS_AND_PLAY
        offlineVariation = OfflineVariation.CLASSIC
        offlineTeamUp = false
        configurePassAndPlay(humanCount = 2)
        screen = Screen.LOBBY
    }

    fun selectOfflineVariation(variation: OfflineVariation) {
        if (lobbyFlavor != LobbyFlavor.PASS_AND_PLAY && lobbyFlavor != LobbyFlavor.VS_COMPUTER) return
        offlineVariation = variation
        rules = RuleSet.forOfflineVariation(offlineVariation, teamUp = offlineTeamUp, turnTimerSeconds = standardTurnTimerSeconds)
        prefs.rules = rules
    }

    fun updateOfflineTeamUp(enabled: Boolean) {
        if (lobbyFlavor != LobbyFlavor.PASS_AND_PLAY && lobbyFlavor != LobbyFlavor.VS_COMPUTER) return
        offlineTeamUp = enabled
        if (enabled && seats.count { it.type != SeatType.EMPTY } < 4) {
            if (lobbyFlavor == LobbyFlavor.VS_COMPUTER) configureVsComputer(playerCount = 4)
            else configurePassAndPlay(humanCount = 4)
        } else {
            rules = RuleSet.forOfflineVariation(offlineVariation, offlineTeamUp, standardTurnTimerSeconds)
            prefs.rules = rules
        }
    }

    fun updateSeatName(color: PlayerColor, newName: String) {
        if (mode == Mode.CLIENT) return
        val clean = newName.take(16)
        seats = seats.map { if (it.color == color) it.copy(name = clean) else it }
    }

    fun cycleSeatColor(color: PlayerColor) {
        if (mode == Mode.CLIENT) return
        val order = listOf(PlayerColor.RED, PlayerColor.GREEN, PlayerColor.YELLOW, PlayerColor.BLUE)
        val fromIdx = order.indexOf(color)
        if (fromIdx < 0) return
        val nextColor = order[(fromIdx + 1) % order.size]
        val fromSeat = seats.firstOrNull { it.color == color } ?: return
        val toSeat = seats.firstOrNull { it.color == nextColor } ?: return
        seats = seats.map { s ->
            when (s.color) {
                color -> toSeat.copy(color = color)
                nextColor -> fromSeat.copy(color = nextColor)
                else -> s
            }
        }
    }

    fun configurePassAndPlay(humanCount: Int) {
        if (lobbyFlavor != LobbyFlavor.PASS_AND_PLAY) return
        swapSelection = null
        isTeamLuduSession = false
        val count = humanCount.coerceIn(2, 4)
        if (count < 4) offlineTeamUp = false
        rules = RuleSet.forOfflineVariation(offlineVariation, offlineTeamUp, standardTurnTimerSeconds)
        prefs.rules = rules
        val pLabel = str(R.string.player)
        val profileDisplayName = playerName.trim().ifBlank { str(R.string.default_player_name) }
        val existingActive = seats.filter { it.type == SeatType.LOCAL }
        fun nameFor(idx: Int, fallback: String): String =
            existingActive.getOrNull(idx)?.name?.takeIf { it.isNotBlank() } ?: fallback
        seats = when (count) {
            2 -> listOf(
                Seat(PlayerColor.RED, nameFor(0, profileDisplayName), SeatType.LOCAL, HOST_ID, playerAvatar, isProfile = true),
                Seat(PlayerColor.GREEN),
                Seat(PlayerColor.YELLOW, nameFor(1, "$pLabel 2"), SeatType.LOCAL, HOST_ID, "🔥", isProfile = false),
                Seat(PlayerColor.BLUE),
            )
            3 -> listOf(
                Seat(PlayerColor.RED, nameFor(0, profileDisplayName), SeatType.LOCAL, HOST_ID, playerAvatar, isProfile = true),
                Seat(PlayerColor.GREEN, nameFor(1, "$pLabel 2"), SeatType.LOCAL, HOST_ID, "🌟", isProfile = false),
                Seat(PlayerColor.YELLOW, nameFor(2, "$pLabel 3"), SeatType.LOCAL, HOST_ID, "🔥", isProfile = false),
                Seat(PlayerColor.BLUE),
            )
            else -> listOf(
                Seat(PlayerColor.RED, nameFor(0, profileDisplayName), SeatType.LOCAL, HOST_ID, playerAvatar, isProfile = true),
                Seat(PlayerColor.GREEN, nameFor(1, "$pLabel 2"), SeatType.LOCAL, HOST_ID, "🌟", isProfile = false),
                Seat(PlayerColor.YELLOW, nameFor(2, "$pLabel 3"), SeatType.LOCAL, HOST_ID, "🔥", isProfile = false),
                Seat(PlayerColor.BLUE, nameFor(3, "$pLabel 4"), SeatType.LOCAL, HOST_ID, "💎", isProfile = false),
            )
        }
    }

    /** Pre-configures pure Standard Classic Ludo rules for normal Wi-Fi / Hotspot or Bluetooth multiplayer. */
    fun prepareStandardMultiplayerRules() {
        isTeamLuduSession = false
        offlineVariation = OfflineVariation.CLASSIC
        offlineTeamUp = false
        rules = RuleSet.standardLudo(standardTurnTimerSeconds)
        prefs.rules = rules
    }

    /** Host switches between normal Standard Ludo and regional Team Ludo (2v2) inside Wi-Fi / Bluetooth lobby. */
    fun selectMultiplayerTeamLudu(enabled: Boolean) {
        if (mode != Mode.HOST) return
        isTeamLuduSession = enabled
        if (enabled) {
            offlineTeamUp = false
            rules = teamRules.copy(teamPlay = true)
        } else {
            rules = RuleSet.forOfflineVariation(offlineVariation, offlineTeamUp, standardTurnTimerSeconds)
        }
        prefs.rules = rules
        broadcastLobby()
    }

    /** Host selects Classic / Quick / Rush / Arrow / Master variation in normal Online, Wi-Fi or Bluetooth lobby. */
    fun selectMultiplayerVariation(variation: OfflineVariation) {
        if (mode != Mode.HOST) return
        isTeamLuduSession = false
        offlineVariation = variation
        rules = RuleSet.forOfflineVariation(variation, teamUp = offlineTeamUp, turnTimerSeconds = standardTurnTimerSeconds)
        prefs.rules = rules
        broadcastLobby()
    }

    /** Host toggles optional Team Up (2v2) mode in normal Wi-Fi or Bluetooth lobby. */
    fun updateMultiplayerTeamUp(enabled: Boolean) {
        if (mode != Mode.HOST || isTeamLuduSession) return
        offlineTeamUp = enabled
        rules = RuleSet.forOfflineVariation(offlineVariation, offlineTeamUp, standardTurnTimerSeconds)
        prefs.rules = rules
        broadcastLobby()
    }

    /** Pre-configures Regional 2v2 Team Ludo rules exclusively when entering from the Team Ludo (2v2) card. */
    fun prepareTeamMultiplayerRules() {
        isTeamLuduSession = true
        rules = teamRules.copy(teamPlay = true)
        prefs.rules = rules
    }

    /**
     * Mode 3: "টিম লুডু (২ বনাম ২)" — Exclusive home of Bangla Regional 2v2 Partnership rules (Red+Yellow vs Green+Blue).
     */
    fun startBanglaTeam() {
        leave()
        mode = Mode.LOCAL
        isTeamLuduSession = true
        lobbyFlavor = LobbyFlavor.TEAM_2V2
        rules = teamRules.copy(teamPlay = true)
        prefs.rules = rules
        val pLabel = str(R.string.player)
        val profileDisplayName = playerName.trim().ifBlank { str(R.string.default_player_name) }
        seats = listOf(
            Seat(PlayerColor.RED, profileDisplayName, SeatType.LOCAL, HOST_ID, playerAvatar, isProfile = true),
            Seat(PlayerColor.GREEN, "$pLabel 2", SeatType.LOCAL, HOST_ID, "🌟", isProfile = false),
            Seat(PlayerColor.YELLOW, "$pLabel 3", SeatType.LOCAL, HOST_ID, "🔥", isProfile = false),
            Seat(PlayerColor.BLUE, "$pLabel 4", SeatType.LOCAL, HOST_ID, "💎", isProfile = false),
        )
        screen = Screen.LOBBY
    }

    fun resumeSavedMatch() {
        val saved = savedMatch ?: return
        leave()
        mode = Mode.LOCAL
        val isCustomTeam = saved.rules.isCustomTeamLudu()
        isTeamLuduSession = isCustomTeam
        offlineVariation = saved.rules.detectVariation()
        offlineTeamUp = saved.rules.teamPlay && !isCustomTeam
        lobbyFlavor = when {
            saved.seats.any { it.type == SeatType.AI } -> LobbyFlavor.VS_COMPUTER
            isCustomTeam -> LobbyFlavor.TEAM_2V2
            else -> LobbyFlavor.PASS_AND_PLAY
        }
        rules = saved.rules
        engine = GameEngine(rules)
        gameSeats = saved.seats
        game = saved.state
        matchStatsRecorded = saved.state.phase == Phase.OVER
        undoController.clear()
        screen = Screen.GAME
        startTurnTimer()
        startRushTimer()
        runAutomation()
    }

    fun discardSavedMatch() {
        prefs.savedMatch = null
        savedMatch = null
    }

    /**
     * Mode-Specific Seat Toggle:
     * - VS_COMPUTER: Human profile seat stays LOCAL; opponent seats toggle strictly AI <-> EMPTY.
     * - PASS_AND_PLAY ("বন্ধুদের সাথে খেলুন"): Seats toggle strictly LOCAL (human) <-> EMPTY (never AI!).
     * - TEAM_2V2: All 4 seats are human LOCAL; tapping triggers court/team swap selection.
     * - MULTIPLAYER (Wi-Fi / Bluetooth HOST): Non-profile non-remote seats toggle EMPTY (for remote phones) <-> LOCAL (extra human on host phone) so 2v2 Team Ludo works across 2, 3, or 4 phones — never AI!
     */
    fun cycleSeat(index: Int) {
        if (mode == Mode.CLIENT) return
        if (swapSelection != null) {
            onSwapSeatClicked(index)
            return
        }
        val s = seats[index]
        if (s.type == SeatType.REMOTE) return

        when (lobbyFlavor) {
            LobbyFlavor.VS_COMPUTER -> {
                if (s.isProfile) return
                val next = if (s.type == SeatType.EMPTY) aiSeat(s.color, index) else Seat(s.color)
                seats = seats.toMutableList().also { it[index] = next }
            }
            LobbyFlavor.PASS_AND_PLAY -> {
                if (rules.teamPlay) {
                    onSwapSeatClicked(index)
                    return
                }
                val next = if (s.type == SeatType.EMPTY) humanSeat(s.color, index) else Seat(s.color)
                seats = seats.toMutableList().also { it[index] = next }
            }
            LobbyFlavor.TEAM_2V2 -> {
                onSwapSeatClicked(index)
            }
            LobbyFlavor.MULTIPLAYER -> {
                if (s.isProfile) return
                val next = if (s.type == SeatType.EMPTY) humanSeat(s.color, index) else Seat(s.color)
                seats = seats.toMutableList().also { it[index] = next }
            }
        }
        if (mode == Mode.HOST) broadcastLobby()
    }

    /** Selects a seat to swap or swaps two seats' occupants (preserving [Seat.isProfile]) while keeping board colour order. */
    fun onSwapSeatClicked(index: Int) {
        if (mode == Mode.CLIENT) return
        val first = swapSelection
        if (first == null) {
            swapSelection = index
        } else if (first == index) {
            swapSelection = null
        } else {
            val a = seats[first]
            val b = seats[index]
            seats = seats.toMutableList().also {
                it[first] = b.copy(color = a.color)
                it[index] = a.copy(color = b.color)
            }
            swapSelection = null
            if (mode == Mode.HOST) {
                sessionRegistry.syncLobbySeatColors(seats)
                refreshConnectedPlayers()
                broadcastLobby()
            }
        }
    }

    fun startGame() {
        if (mode == Mode.CLIENT) return
        swapSelection = null
        val active = seats.filter { it.type != SeatType.EMPTY }
        if (rules.teamPlay && active.size < 4) {
            status = Status(R.string.need_four_for_team)
            return
        }
        if (active.size < 2) {
            status = Status(R.string.need_two_players)
            return
        }
        // In any 2-player match (Online, Wi-Fi, Bluetooth, Local), always place players on diagonally opposite courts
        val positionedActive = if (active.size == 2 && active[1].color != active[0].color.partner) {
            val first = active[0]
            val oppositeColor = first.color.partner
            val secondMoved = active[1].copy(color = oppositeColor)
            val updatedSeats = PlayerColor.entries.map { c ->
                when (c) {
                    first.color -> first
                    oppositeColor -> secondMoved
                    else -> Seat(c)
                }
            }
            seats = updatedSeats
            if (mode == Mode.HOST) {
                sessionRegistry.syncLobbySeatColors(updatedSeats)
                refreshConnectedPlayers()
            }
            updatedSeats.filter { it.type != SeatType.EMPTY }
        } else {
            active
        }
        val pLabel = str(R.string.player)
        val sanitizedActive = positionedActive.mapIndexed { idx, s ->
            val cleanName = s.name.trim().ifBlank { "$pLabel ${idx + 1}" }
            if (cleanName == s.name) s else s.copy(name = cleanName)
        }
        engine = GameEngine(rules)
        val state = engine.newGame(sanitizedActive.map { it.color }, sanitizedActive.map { it.name })
        gameSeats = sanitizedActive
        game = state
        matchStatsRecorded = false
        rematchReadyIds = emptySet()
        rematchTotalCount = 0
        undoController.clear()
        chatBubbles.clear()
        screen = Screen.GAME
        persistLocalMatchIfNeeded(state)
        persistHostSessionIfNeeded(state)
        if (mode == Mode.HOST) {
            lastBroadcastGameSeats = sanitizedActive
            broadcast(Msg.Start(sanitizedActive, rules, state))
        }
        startTurnTimer()
        startRushTimer()
        runAutomation()
    }

    private fun activeRematchVoterIds(): Set<String> {
        val ids = linkedSetOf(HOST_ID)
        val liveClientIds = links.filter { !it.isClosed && it.clientId.isNotEmpty() }.map { it.clientId }.toSet()
        for (seat in gameSeats) {
            if (seat.type == SeatType.REMOTE && seat.owner in liveClientIds) {
                ids += seat.owner
            }
        }
        return ids
    }

    private fun registerRematchVote(voterId: String) {
        if (mode != Mode.HOST || game?.phase != Phase.OVER) return
        val required = activeRematchVoterIds()
        val updated = (rematchReadyIds + voterId).intersect(required)
        rematchReadyIds = updated
        rematchTotalCount = required.size
        broadcast(Msg.RematchStatus(updated.toList(), required.size))
        if (required.isNotEmpty() && updated.containsAll(required)) {
            rematch()
        }
    }

    /**
     * Play Again action from the Victory screen:
     * - LOCAL: starts rematch immediately.
     * - HOST / CLIENT: everyone stays connected (including Voice Chat!) and votes Play Again;
     *   once all connected players press Play Again, the Host launches the next match automatically.
     */
    fun votePlayAgain() {
        when (mode) {
            Mode.LOCAL -> rematch()
            Mode.HOST -> registerRematchVote(HOST_ID)
            Mode.CLIENT -> {
                if (game?.phase != Phase.OVER) return
                if (myClientId.isNotEmpty()) {
                    rematchReadyIds = rematchReadyIds + myClientId
                }
                sendToHost(Msg.RematchVote)
            }
        }
    }

    fun rematch() {
        if (mode == Mode.CLIENT) return
        seats = PlayerColor.entries.mapIndexed { idx, c ->
            val prev = gameSeats.firstOrNull { it.color == c } ?: return@mapIndexed Seat(c)
            if (mode == Mode.HOST && prev.owner.startsWith("c")) {
                val sess = sessionRegistry.sessionFor(prev.owner)
                if (sess != null && sess.connected && !sess.kicked) {
                    Seat(c, sess.name, SeatType.REMOTE, sess.clientId, sess.avatar, isProfile = false)
                } else {
                    aiSeat(c, idx)
                }
            } else {
                prev
            }
        }
        startGame()
    }

    // =================================================================== game actions (UI)

    fun canControl(player: Int): Boolean {
        val seat = gameSeats.getOrNull(player) ?: return false
        return when (mode) {
            Mode.LOCAL, Mode.HOST -> seat.type == SeatType.LOCAL
            Mode.CLIENT -> seat.type == SeatType.REMOTE && seat.owner == myClientId
        }
    }

    val isMyTurn: Boolean get() = game?.let { it.phase != Phase.OVER && canControl(it.current) } ?: false

    /**
     * True when this device can move tokens or pick queued dice right now:
     * - Always true for the active turn owner (`canControl(g.current)`).
     * - In 2v2 Team Play (`rules.teamPlay`), ALSO true for the active human player's live human partner
     *   so partners can seamlessly help move each other's tokens online ("আমিও চালতে পারব আমার পার্টনার চাইলেও চেলে দিতে পারবে")!
     */
    val canMoveCurrentTurn: Boolean
        get() {
            val g = game ?: return false
            if (g.phase != Phase.MOVE) return false
            return TeamCoopAuth.canDeviceActOnMove(
                mode = mode,
                rules = rules,
                seats = gameSeats,
                currentPlayerIndex = g.current,
                myClientId = myClientId,
            )
        }

    /** Returns which queued dice indices in [GameState.pendingDice] currently have at least one legal move. */
    fun playablePendingDieIndices(): Set<Int> {
        val g = game ?: return emptySet()
        return engine.playablePendingDieIndices(g)
    }

    /** The primary player's own court colour on this device — always anchored at Bottom-Right (`ডান পাশের নিচে`). */
    val myPrimaryCourtColor: PlayerColor
        get() {
            val profileIdx = MatchStatsCalculator.resolvePrimaryProfileIndex(mode, myClientId, playerName, gameSeats)
            if (profileIdx != null) {
                gameSeats.getOrNull(profileIdx)?.color?.let { return it }
            }
            return gameSeats.firstOrNull {
                when (mode) {
                    Mode.LOCAL, Mode.HOST -> it.type == SeatType.LOCAL
                    Mode.CLIENT -> it.type == SeatType.REMOTE && it.owner == myClientId
                }
            }?.color ?: PlayerColor.YELLOW
        }

    fun onRollClicked() {
        val g = game ?: return
        if (!isMyTurn || g.phase != Phase.ROLL) return
        if (mode == Mode.CLIENT) {
            if (optimisticRollingColor != null) return
            optimisticRollingColor = g.currentPlayer.color
            optimisticRollBaseRollId = g.rollId
            optimisticRollPlayer = g.current
            suppressNextRollSfxForRollId = true
            sfx.playDiceRoll()
            optimisticRollTimeoutJob?.cancel()
            optimisticRollTimeoutJob = viewModelScope.launch {
                delay(3_600L)
                optimisticRollingColor = null
                optimisticRollBaseRollId = -1
                optimisticRollPlayer = -1
                suppressNextRollSfxForRollId = false
            }
            sendToHost(Msg.Roll)
        } else {
            applyRoll()
        }
    }

    fun onTokenClicked(choice: MoveChoice) {
        val g = game ?: return
        if (!canMoveCurrentTurn || g.phase != Phase.MOVE || choice !in g.movable) return
        autoJob?.cancel()
        if (mode == Mode.CLIENT) {
            val now = System.currentTimeMillis()
            pendingOptimisticBaseVersion = g.version
            pendingOptimisticUntilMs = now + 2_600L
            val predicted = engine.move(g, choice)
            game = predicted
            playEventFeedback(predicted, rolledNow = false)
            startTurnTimer()
            sendToHost(Msg.Move(choice))
        } else {
            if (mode == Mode.HOST && isSimultaneousPartnerDuplicate("host", choice)) return
            applyMove(choice, byHuman = true, actorId = "host")
        }
    }

    fun onSelectPendingDie(index: Int) {
        val g = game ?: return
        if (!canMoveCurrentTurn || g.phase != Phase.MOVE || index !in g.pendingDice.indices) return
        autoJob?.cancel()
        if (mode == Mode.CLIENT) {
            val now = System.currentTimeMillis()
            val predicted = engine.selectPendingDie(g, index)
            if (predicted !== g) {
                pendingOptimisticBaseVersion = g.version
                pendingOptimisticUntilMs = now + 2_200L
                game = predicted
            }
            sendToHost(Msg.SelectDie(index))
        } else {
            applySelectPendingDie(index)
        }
    }

    private fun applySelectPendingDie(index: Int) {
        val g = game ?: return
        if (g.phase != Phase.MOVE || index !in g.pendingDice.indices) return
        val updated = engine.selectPendingDie(g, index)
        if (updated !== g) {
            setState(updated)
        }
    }

    fun undoLastMove() {
        val restored = undoController.popUndo(mode, game) ?: return
        autoJob?.cancel()
        timerJob?.cancel()
        sfxJob?.cancel()
        game = restored
        persistLocalMatchIfNeeded(restored)
        startTurnTimer()
    }

    // =================================================================== live chat & emoji reactions

    fun myActiveSeat(): Seat? {
        val g = game
        if (g != null && canControl(g.current)) return gameSeats.getOrNull(g.current)
        val profileIdx = MatchStatsCalculator.resolvePrimaryProfileIndex(mode, myClientId, playerName, gameSeats)
        if (profileIdx != null) return gameSeats.getOrNull(profileIdx)
        return gameSeats.firstOrNull {
            when (mode) {
                Mode.LOCAL, Mode.HOST -> it.type == SeatType.LOCAL
                Mode.CLIENT -> it.type == SeatType.REMOTE && it.owner == myClientId
            }
        }
    }

    fun sendReaction(emoji: String, text: String = "") {
        val seat = myActiveSeat() ?: return
        val msg = Msg.Chat(senderColor = seat.color, senderName = seat.name, emoji = emoji, text = text)
        when (mode) {
            Mode.LOCAL -> showChatBubble(msg)
            Mode.HOST -> {
                showChatBubble(msg)
                broadcast(msg)
            }
            Mode.CLIENT -> sendToHost(msg)
        }
    }

    private fun showChatBubble(msg: Msg.Chat) {
        val bubble = ChatBubble(
            color = msg.senderColor,
            senderName = msg.senderName,
            emoji = msg.emoji,
            text = msg.text,
        )
        chatBubbles[msg.senderColor] = bubble
        sfx.playChatPop()
        chatExpiryJobs[msg.senderColor]?.cancel()
        val displayMs = if (msg.text.isNotBlank()) 4500L else 3800L
        chatExpiryJobs[msg.senderColor] = viewModelScope.launch {
            delay(displayMs)
            if (chatBubbles[msg.senderColor]?.id == bubble.id) {
                chatBubbles.remove(msg.senderColor)
            }
        }
    }

    // =================================================================== authoritative logic

    private fun applyRoll() {
        val g = game ?: return
        if (g.phase != Phase.ROLL) return
        undoController.clear()
        setState(engine.roll(g, engine.rollDice(g)))
    }

    private fun isSimultaneousPartnerDuplicate(actorId: String, choice: MoveChoice): Boolean {
        val now = System.currentTimeMillis()
        return rules.teamPlay &&
            lastCoopMoveChoice == choice &&
            lastCoopMoveActorId.isNotEmpty() &&
            lastCoopMoveActorId != actorId &&
            (now - lastCoopMoveAtMs) < 450L
    }

    private fun applyMove(choice: MoveChoice, byHuman: Boolean = false, actorId: String = "") {
        val g = game ?: return
        if (g.phase != Phase.MOVE || choice !in g.movable) return
        if (actorId.isNotEmpty()) {
            lastCoopMoveAtMs = System.currentTimeMillis()
            lastCoopMoveActorId = actorId
            lastCoopMoveChoice = choice
        }
        val next = engine.move(g, choice)
        if (byHuman && mode == Mode.LOCAL && g.movable.size > 1) {
            undoController.recordHumanMove(before = g, after = next)
        } else {
            undoController.clear()
        }
        setState(next)
    }

    private fun setState(rawState: GameState) {
        val shouldAutoFinishBots = rawState.phase != Phase.OVER &&
            mode != Mode.CLIENT &&
            !rules.teamPlay &&
            gameSeats.any { it.type == SeatType.AI } &&
            gameSeats.any { it.type != SeatType.AI } &&
            rawState.players.indices.none { idx ->
                idx !in rawState.ranking && gameSeats.getOrNull(idx)?.type != SeatType.AI
            }
        val s = if (shouldAutoFinishBots) engine.finishRemainingByProgress(rawState) else rawState

        val prevRollId = game?.rollId ?: 0
        val prevVersion = game?.version ?: -1
        game = s
        if (s.version != prevVersion) {
            playEventFeedback(s, rolledNow = s.rollId != prevRollId)
        }
        persistLocalMatchIfNeeded(s)
        persistHostSessionIfNeeded(s)
        if (s.phase == Phase.OVER && !matchStatsRecorded) {
            matchStatsRecorded = true
            undoController.clear()
            recordMatchStats(s)
        }
        if (mode == Mode.HOST) broadcastGameState(s)
        startTurnTimer()
        runAutomation()
    }

    private fun playEventFeedback(s: GameState, rolledNow: Boolean) {
        sfxJob?.cancel()
        val ev = s.lastEvent
        when (ev.type) {
            EventType.ROLLED -> if (rolledNow) sfx.playDiceRoll()
            EventType.NO_MOVE -> {
                if (rolledNow) sfx.playDiceRoll()
                sfxJob = viewModelScope.launch {
                    delay(170L)
                    sfx.playNoMove()
                }
            }
            EventType.THREE_SIXES -> {
                if (rolledNow) sfx.playDiceRoll()
                sfxJob = viewModelScope.launch {
                    delay(170L)
                    sfx.playThreeSixes()
                    maybeTriggerAiReaction(s)
                }
            }
            EventType.RELEASED,
            EventType.MOVED,
            EventType.CAPTURED,
            EventType.REACHED_HOME,
            EventType.PLAYER_FINISHED,
            EventType.GAME_OVER,
            -> {
                val steps = hopStepsFor(ev)
                sfxJob = viewModelScope.launch {
                    if (ev.fromPos == Board.YARD) {
                        sfx.playRelease()
                        if (steps > 0) delay(steps * HOP_MS_PER_STEP)
                    } else if (steps > 0) {
                        for (step in 0 until steps) {
                            sfx.playStepHop(step)
                            delay(HOP_MS_PER_STEP)
                        }
                    } else {
                        sfx.playMove()
                    }
                    val hadCapture = ev.capturedTokens.isNotEmpty() || ev.type == EventType.CAPTURED
                    when {
                        ev.type == EventType.GAME_OVER -> {
                            if (hadCapture) sfx.playCapture()
                            sfx.playWinFanfare()
                        }
                        hadCapture -> {
                            sfx.playCapture()
                            maybeTriggerAiReaction(s)
                        }
                        ev.type == EventType.REACHED_HOME || ev.type == EventType.PLAYER_FINISHED -> {
                            sfx.playHomeReach()
                            maybeTriggerAiReaction(s)
                        }
                    }
                }
            }
            EventType.NONE -> {}
        }
    }

    private fun maybeTriggerAiReaction(s: GameState) {
        if (mode == Mode.CLIENT) return
        val ev = s.lastEvent
        val rng = kotlin.random.Random.Default
        val actorSeat = if (ev.player >= 0) gameSeats.getOrNull(ev.player) else null
        val victimSeat = if (ev.victim >= 0) gameSeats.getOrNull(ev.victim) else null

        when {
            ev.type == EventType.CAPTURED || ev.capturedTokens.isNotEmpty() -> {
                if (actorSeat?.type == SeatType.AI && rng.nextFloat() < 0.68f) {
                    val reaction = listOf("😂", "😎", "🤣").random(rng)
                    showChatBubble(Msg.Chat(actorSeat.color, actorSeat.name, reaction, ""))
                } else if (victimSeat?.type == SeatType.AI && rng.nextFloat() < 0.78f) {
                    val reaction = listOf("😭", "😱", "😡").random(rng)
                    showChatBubble(Msg.Chat(victimSeat.color, victimSeat.name, reaction, ""))
                }
            }
            ev.type == EventType.THREE_SIXES -> {
                if (actorSeat?.type == SeatType.AI && rng.nextFloat() < 0.72f) {
                    val reaction = if (rng.nextBoolean()) "😢" else "😡"
                    showChatBubble(Msg.Chat(actorSeat.color, actorSeat.name, reaction, ""))
                }
            }
            ev.type == EventType.REACHED_HOME -> {
                if (actorSeat?.type == SeatType.AI && rng.nextFloat() < 0.42f) {
                    val reaction = if (rng.nextBoolean()) "😍" else "😎"
                    showChatBubble(Msg.Chat(actorSeat.color, actorSeat.name, reaction, ""))
                }
            }
        }
    }

    private fun persistLocalMatchIfNeeded(s: GameState) {
        if (mode != Mode.LOCAL) return
        if (s.phase == Phase.OVER) {
            savedMatch = null
            viewModelScope.launch(Dispatchers.IO) { prefs.savedMatch = null }
        } else {
            val snapshot = SavedLocalMatch(seats = gameSeats, rules = rules, state = s)
            savedMatch = snapshot
            viewModelScope.launch(Dispatchers.IO) { prefs.savedMatch = snapshot }
        }
    }

    /**
     * Atomically persists encrypted Wi-Fi & Online Host recovery state off the Main Thread (Phase 4 Section 3).
     * Automatically wipes the snapshot when the match concludes ([Phase.OVER]).
     */
    private fun persistHostSessionIfNeeded(s: GameState) {
        if (mode != Mode.HOST || (transportKind != TransportKind.WIFI && transportKind != TransportKind.ONLINE)) return
        if (transportKind == TransportKind.ONLINE && onlineRoomCode.isEmpty()) return
        if (s.phase == Phase.OVER) {
            clearHostRecoveryState()
            return
        }
        val now = System.currentTimeMillis()
        val snapshot = PersistedHostSession(
            registry = sessionRegistry.exportSnapshot(),
            rules = rules,
            lobbySeats = seats,
            gameSeats = gameSeats,
            gameState = s,
            savedAtEpochMs = now,
            expiresAtEpochMs = now + SecureSessionStore.HOST_SNAPSHOT_TTL_MS,
            onlineRoomCode = if (transportKind == TransportKind.ONLINE) onlineRoomCode else "",
        )
        recoverableHostSession = null
        viewModelScope.launch(Dispatchers.IO) {
            persistenceMutex.withLock {
                sessionStore.saveHostSession(snapshot)
            }
        }
    }

    private fun recordMatchStats(s: GameState) {
        val updated = MatchStatsCalculator.computeUpdatedStats(
            current = stats,
            state = s,
            rules = rules,
            seats = gameSeats,
            mode = mode,
            myClientId = myClientId,
            playerName = playerName,
        ) ?: return
        stats = updated
        prefs.stats = updated
    }

    // =================================================================== Zero-Polling Turn Timer & Automation

    private fun shouldPauseTimerNow(): Boolean =
        mode == Mode.LOCAL && (!appInForeground || screen != Screen.GAME)

    private fun startTurnTimer() {
        timerJob?.cancel()
        val limitSec = rules.turnTimerSeconds
        val s = game
        if (limitSec <= 0 || s == null || s.phase == Phase.OVER) {
            turnTimer = timerController.stop()
            return
        }
        val shouldPause = shouldPauseTimerNow()
        turnTimer = timerController.startTurn(
            limitSeconds = limitSec,
            turnVersion = s.version,
            paused = shouldPause,
            nowMs = nowElapsedMs(),
        )
        if (!shouldPause) {
            scheduleTimerCompletion(trackedVersion = s.version, remainingMs = turnTimer.remainingAtStartMs)
        }
    }

    private fun syncTimerPauseState() {
        val s = game
        if (s == null || s.phase == Phase.OVER || !timerController.state.active) return
        if (shouldPauseTimerNow()) {
            timerJob?.cancel()
            turnTimer = timerController.pause(nowElapsedMs())
        } else if (timerController.state.paused) {
            turnTimer = timerController.resume(nowElapsedMs())
            if (turnTimer.remainingAtStartMs <= 0L) {
                triggerTimeoutAction(s.version)
            } else {
                scheduleTimerCompletion(trackedVersion = s.version, remainingMs = turnTimer.remainingAtStartMs)
            }
        }
    }

    /**
     * Event-driven sleep schedule without 100ms UI state polling:
     * sleeps directly until the final 7 whole-second audio warning ticks, then plays timeout chime & triggers timeout once.
     */
    private fun scheduleTimerCompletion(trackedVersion: Int, remainingMs: Long) {
        timerJob?.cancel()
        if (remainingMs <= 0L) {
            triggerTimeoutAction(trackedVersion)
            return
        }
        timerJob = viewModelScope.launch {
            var rem = remainingMs
            val warningWindowMs = 7000L
            // Sleep smoothly until the 7-second warning window (zero Main Thread wakeups before 7s!)
            if (rem > warningWindowMs) {
                val preWarningWait = rem - warningWindowMs
                delay(preWarningWait)
                rem = warningWindowMs
            }
            // Final 7 integer-second escalating audio warning ticks (zero UI state mutations!)
            for (sec in 7 downTo 1) {
                val thresholdMs = (sec - 1) * 1000L
                if (rem > thresholdMs) {
                    if (game?.version != trackedVersion) return@launch
                    if (isMyTurn) sfx.playTimerTick(secondsLeft = sec)
                    val stepWait = rem - thresholdMs
                    delay(stepWait)
                    rem = thresholdMs
                }
            }
            if (rem > 0L) delay(rem)
            if (game?.version == trackedVersion && isMyTurn) {
                sfx.playTimerExpired()
            }
            // Clock-skew & low-network grace buffer on Host: give remote Online/Wi-Fi players an extra
            // transit window so last-second taps on high-ping mobile data are never unfairly auto-skipped.
            if (mode == Mode.HOST && game?.version == trackedVersion) {
                val activeIdx = game?.current ?: -1
                if (gameSeats.getOrNull(activeIdx)?.type == SeatType.REMOTE) {
                    val graceMs = if (transportKind == TransportKind.ONLINE) {
                        ONLINE_REMOTE_TIMER_GRACE_MS
                    } else {
                        WIFI_REMOTE_TIMER_GRACE_MS
                    }
                    delay(graceMs)
                }
            }
            triggerTimeoutAction(trackedVersion)
        }
    }

    private fun startRushTimer() {
        rushTimerJob?.cancel()
        val duration = rules.rushDurationSeconds
        if (duration <= 0) {
            rushRemainingSeconds = 0
            return
        }
        rushRemainingSeconds = duration
        rushTimerJob = viewModelScope.launch {
            while (isActive && rushRemainingSeconds > 0) {
                delay(1_000L)
                val cur = game
                if (cur == null || cur.phase == Phase.OVER) {
                    return@launch
                }
                if (shouldPauseTimerNow()) continue
                rushRemainingSeconds = (rushRemainingSeconds - 1).coerceAtLeast(0)
            }
            val cur = game
            if (cur != null && cur.phase != Phase.OVER && mode != Mode.CLIENT) {
                autoJob?.cancel()
                timerJob?.cancel()
                setState(engine.finishByRushScore(cur))
            }
        }
    }

    private fun triggerTimeoutAction(trackedVersion: Int) {
        if (mode == Mode.CLIENT || game?.version != trackedVersion) return
        var cur = game ?: return
        if (cur.phase == Phase.OVER) return
        val seat = gameSeats.getOrNull(cur.current)
        val timedOutName = seat?.name ?: cur.currentPlayer.name
        val willAutoMoveOnTimeout = !rules.stackedDiceRoll && cur.phase == Phase.MOVE && cur.movable.isNotEmpty()
        var aiTookOver = false
        if (rules.maxMissedTurns > 0 && seat != null && (seat.type == SeatType.LOCAL || seat.type == SeatType.REMOTE)) {
            val (updated, exceeded) = engine.recordMissedTurn(cur, cur.current)
            cur = updated
            if (exceeded) {
                aiTookOver = true
                val aiSuffix = str(R.string.computer)
                gameSeats = gameSeats.mapIndexed { idx, s ->
                    if (idx == cur.current) s.copy(type = SeatType.AI, name = "${s.name} ($aiSuffix)", avatar = "🤖") else s
                }
                status = Status(R.string.missed_turns_ai_takeover, timedOutName)
            }
        }
        if (!aiTookOver) {
            status = if (willAutoMoveOnTimeout) {
                Status(R.string.turn_timeout_auto_moved, timedOutName)
            } else {
                Status(R.string.turn_skipped_timeout, timedOutName)
            }
        }
        undoController.clear()
        if (willAutoMoveOnTimeout) {
            val autoChoice = Ai.chooseMove(engine, cur, AiDifficulty.MEDIUM)
            setState(engine.move(cur, autoChoice))
        } else {
            setState(engine.skipTurn(cur))
        }
    }

    /** Plays computer turns (Host/Local) and auto-moves single distinct legal moves strictly on the controlling device. */
    private fun runAutomation(disconnectGraceMs: Long = 0L) {
        autoJob?.cancel()
        val s = game ?: return
        if (s.phase == Phase.OVER) return
        val seat = gameSeats.getOrNull(s.current) ?: return
        val version = s.version
        val justRolled = s.phase == Phase.MOVE
        val prevAnimMs = hopStepsFor(s.lastEvent) * HOP_MS_PER_STEP +
            captureReturnMsFor(s.lastEvent.capturedTokens.size)
        val rollWaitMs = maxOf(ROLL_DELAY, prevAnimMs + 360L)

        if (mode != Mode.CLIENT && seat.type == SeatType.AI) {
            val rng = kotlin.random.Random.Default
            val baseDelay = if (justRolled) {
                val distinctChoices = s.movable.map { it.player to s.players[it.player].tokens[it.token] }.distinct().size
                if (distinctChoices <= 1) {
                    370L + rng.nextLong(0L, 75L)
                } else {
                    510L + (distinctChoices.coerceAtMost(4) * 65L) + rng.nextLong(0L, 105L)
                }
            } else {
                rollWaitMs + rng.nextLong(0L, 90L)
            }
            val waitMs = maxOf(baseDelay, disconnectGraceMs)
            autoJob = viewModelScope.launch {
                delay(waitMs)
                if (game?.version != version) return@launch
                if (gameSeats.getOrNull(s.current)?.type != SeatType.AI) return@launch
                if (s.phase == Phase.ROLL) {
                    applyRoll()
                } else {
                    if (s.pendingDice.size > 1) {
                        val bestDieIdx = Ai.chooseBestDieIndex(engine, s, aiDifficulty)
                        if (bestDieIdx != s.activeDieIndex && bestDieIdx in s.pendingDice.indices) {
                            applySelectPendingDie(bestDieIdx)
                            return@launch
                        }
                    }
                    applyMove(Ai.chooseMove(engine, s, aiDifficulty))
                }
            }
        } else if (s.phase == Phase.MOVE && autoMove && canControl(s.current)) {
            // Never auto-choose between own token and partner's token, never hijack a remote client's seat,
            // and never hijack a multi-die choice (e.g. [6, 3] or [6, 6, 3]) when more than one distinct die value is playable!
            val distinctPlayableDieValues = if (s.pendingDice.size > 1) {
                engine.playablePendingDieIndices(s).map { s.pendingDice[it] }.distinct().size
            } else {
                1
            }
            val distinct = s.movable.map { it.player to s.players[it.player].tokens[it.token] }.distinct()
            if (distinct.size == 1 && distinctPlayableDieValues <= 1) {
                val choice = s.movable.first()
                autoJob = viewModelScope.launch {
                    delay(MOVE_DELAY)
                    val cur = game ?: return@launch
                    if (cur.version != version || cur.phase != Phase.MOVE || !canControl(cur.current)) return@launch
                    if (mode == Mode.CLIENT) {
                        onTokenClicked(choice)
                    } else {
                        applyMove(choice)
                    }
                }
            }
        }
    }

    // =================================================================== hosting, player control & keepalive

    private fun isInActiveMultiplayerGame(): Boolean =
        game != null && (screen == Screen.GAME || (screen == Screen.RULES && screenBeforeRules == Screen.GAME))

    private fun refreshConnectedPlayers() {
        connectedPlayers = sessionRegistry.activeRemoteSessions().map {
            ConnectedClientUi(
                clientId = it.clientId,
                name = it.name,
                avatar = it.avatar,
                color = it.color,
                connected = it.connected,
            )
        }
        connectedCount = links.count { !it.isClosed && it.clientId.isNotEmpty() }
    }

    fun startHosting(kind: TransportKind) {
        val teamSession = isTeamLuduSession
        clearHostRecoveryState()
        leave(preserveReconnect = false, wipeDiskSession = true)
        isTeamLuduSession = teamSession
        rules = if (teamSession) teamRules.copy(teamPlay = true) else RuleSet.standardLudo(standardTurnTimerSeconds)
        prefs.rules = rules
        mode = Mode.HOST
        lobbyFlavor = LobbyFlavor.MULTIPLAYER
        transportKind = kind
        myClientId = HOST_ID
        roomPin = if (kind == TransportKind.WIFI) RoomSecurity.generatePin() else ""
        sessionRegistry = HostSessionRegistry(roomPin = roomPin)
        activeHostRoomId = sessionRegistry.roomId
        connectedPlayers = emptyList()
        val profileDisplayName = playerName.trim().ifBlank { str(R.string.default_player_name) }
        seats = listOf(
            Seat(PlayerColor.RED, profileDisplayName, SeatType.LOCAL, HOST_ID, playerAvatar, isProfile = true),
            Seat(PlayerColor.GREEN),
            Seat(PlayerColor.YELLOW),
            Seat(PlayerColor.BLUE),
        )
        screen = Screen.LOBBY
        hostInfo = ""
        networkPingMs = 0L
        isResyncingNetwork = false
        if (kind == TransportKind.ONLINE) {
            Online.resetPingMetrics()
        }
        if (kind == TransportKind.WIFI || kind == TransportKind.ONLINE) {
            startKeepaliveLoop()
            startRealtimePingLoop()
        }
        launchHostAcceptLoop(kind, roomPin)
    }

    /**
     * Restores an interrupted Wi-Fi or Online hosted match after Android process death (Phase 4 Section 3).
     * Guards against duplicate sessions via [activeHostRoomId], re-validates snapshot integrity,
     * preserves the original 4-digit [roomPin] / 5-digit [onlineRoomCode] & client reconnection tokens,
     * and temporarily places disconnected remote seats on AI grace standby until clients reconnect.
     */
    fun restoreHostSession() {
        val snap = recoverableHostSession ?: return
        if (mode == Mode.HOST && activeHostRoomId == snap.registry.roomId && hostTransport != null) {
            // Prevent duplicate host sessions for the same roomId
            screen = Screen.GAME
            return
        }
        val now = System.currentTimeMillis()
        if (!sessionStore.isValidHostSnapshot(snap) || now > snap.expiresAtEpochMs) {
            clearHostRecoveryState()
            status = Status(R.string.reject_token_expired)
            return
        }

        val isOnlineSnap = snap.onlineRoomCode.isNotEmpty()
        leave(preserveReconnect = false, wipeDiskSession = false)
        mode = Mode.HOST
        lobbyFlavor = LobbyFlavor.MULTIPLAYER
        transportKind = if (isOnlineSnap) TransportKind.ONLINE else TransportKind.WIFI
        myClientId = HOST_ID
        roomPin = snap.registry.roomPin
        onlineRoomCode = snap.onlineRoomCode
        sessionRegistry = HostSessionRegistry.fromSnapshot(snap.registry)
        activeHostRoomId = sessionRegistry.roomId

        val aiSuffix = str(R.string.computer)
        val restoredGameSeats = snap.gameSeats.map { seat ->
            if (seat.owner.startsWith("c")) {
                val sess = sessionRegistry.sessionFor(seat.owner)
                if (sess != null && !sess.kicked) {
                    seat.copy(
                        type = SeatType.AI,
                        owner = sess.clientId,
                        name = "${sess.name} ($aiSuffix)",
                        avatar = "🤖",
                        isProfile = false,
                    )
                } else {
                    seat.copy(type = SeatType.AI, owner = HOST_ID, isProfile = false)
                }
            } else {
                seat
            }
        }

        val isCustomTeam = snap.rules.isCustomTeamLudu()
        isTeamLuduSession = isCustomTeam
        offlineVariation = snap.rules.detectVariation()
        offlineTeamUp = snap.rules.teamPlay && !isCustomTeam
        rules = snap.rules
        engine = GameEngine(rules)
        seats = snap.lobbySeats
        gameSeats = restoredGameSeats
        game = snap.gameState
        matchStatsRecorded = false
        recoverableHostSession = null
        undoController.clear()
        chatBubbles.clear()
        refreshConnectedPlayers()
        hostInfo = snap.onlineRoomCode
        screen = Screen.GAME
        status = if (isOnlineSnap) {
            Online.resetPingMetrics()
            Status(R.string.online_host_recovered_status, snap.onlineRoomCode)
        } else {
            Status(R.string.host_recovered_status, roomPin)
        }

        startKeepaliveLoop()
        startRealtimePingLoop()
        launchHostAcceptLoop(transportKind, roomPin, preferredOnlineCode = snap.onlineRoomCode)
        startTurnTimer()
        startRushTimer()
        runAutomation(disconnectGraceMs = HOST_RECOVERY_GRACE_MS)
    }

    private fun refreshWifiHostPing() {
        if (mode != Mode.HOST || transportKind != TransportKind.WIFI) return
        val maxPeerRtt = links.asSequence()
            .filter { !it.isClosed && it.lastRttMs > 0L }
            .maxOfOrNull { it.lastRttMs } ?: 0L
        if (maxPeerRtt > 0L) {
            viewModelScope.launch(Dispatchers.Main.immediate) {
                if (mode == Mode.HOST && transportKind == TransportKind.WIFI) {
                    networkPingMs = maxPeerRtt
                }
            }
        }
    }

    private fun launchHostAcceptLoop(
        kind: TransportKind,
        pinForWifi: String,
        preferredOnlineCode: String = "",
    ) {
        acceptJob?.cancel()
        acceptJob = viewModelScope.launch {
            val transport = try {
                withContext(Dispatchers.IO) {
                    when (kind) {
                        TransportKind.WIFI -> Lan.Host(getApplication(), playerName, pinForWifi)
                        TransportKind.BLUETOOTH -> Bt.Host(getApplication())
                        TransportKind.ONLINE -> Online.Host.create(playerName, preferredOnlineCode)
                    }
                }
            } catch (e: Exception) {
                status = Status(R.string.host_failed, e.message ?: "")
                leave(preserveReconnect = false, wipeDiskSession = false)
                return@launch
            }
            hostTransport = transport
            hostInfo = transport.info
            if (kind == TransportKind.ONLINE) {
                onlineRoomCode = transport.info
                game?.let { persistHostSessionIfNeeded(it) }
            }
            while (isActive) {
                val link = try { transport.accept() } catch (_: Exception) { break }
                if (kind == TransportKind.WIFI) {
                    link.onRttUpdated = { refreshWifiHostPing() }
                }
                links += link
                link.startReading(viewModelScope, { onHostMessage(link, it) }, { onLinkClosed(link) })
            }
        }
    }

    /** Host-only player kick control (Phase 3 Section 6). Preserves active seats & teams mid-game. */
    fun kickPlayer(clientId: String) {
        if (mode != Mode.HOST || clientId.isEmpty()) return
        val session = sessionRegistry.sessionFor(clientId) ?: return
        val kickedName = session.name
        val inGame = isInActiveMultiplayerGame()
        val updated = sessionRegistry.kickClient(
            clientId = clientId,
            inActiveGame = inGame,
            aiSuffix = str(R.string.computer),
            lobbySeats = seats,
            gameSeats = gameSeats,
        ) ?: return

        val matchingLinks = links.filter { it.clientId == clientId }
        matchingLinks.forEach {
            it.clientId = ""
            links.remove(it)
        }
        seats = updated.first
        if (inGame) {
            gameSeats = updated.second
        }
        refreshConnectedPlayers()
        status = Status(R.string.player_kicked, kickedName)

        viewModelScope.launch {
            matchingLinks.forEach {
                it.send(Msg.Kicked(RejectReason.KICKED))
                it.close("kicked")
            }
        }

        val curGame = game
        if (inGame && curGame != null) {
            persistHostSessionIfNeeded(curGame)
            lastBroadcastGameSeats = gameSeats
            broadcast(Msg.State(gameSeats, curGame))
            runAutomation()
        } else {
            broadcastLobby()
        }
    }

    /**
     * Real-time, low-overhead live network RTT sampler for [networkPingMs]:
     *  - Online: measures true 1-RTT server latency directly against the active Firebase RTDB server
     *    over warm Keep-Alive TLS sockets (reusing recent gameplay request timings or a 4-byte probe every 3s).
     *  - Wi-Fi LAN: sends lightweight 24-byte TCP [Msg.Ping] every 2.5s in-game for instant LAN latency updates.
     */
    private fun startRealtimePingLoop() {
        realtimePingJob?.cancel()
        realtimePingJob = viewModelScope.launch {
            var firstPass = true
            while (isActive && mode != Mode.LOCAL && (transportKind == TransportKind.WIFI || transportKind == TransportKind.ONLINE)) {
                if (!appInForeground) {
                    delay(4_000L)
                    continue
                }
                if (transportKind == TransportKind.ONLINE) {
                    if (!isResyncingNetwork) {
                        val rtt = Online.probeServerPingMs(onlineRoomCode)
                        if (!isActive || mode == Mode.LOCAL || transportKind != TransportKind.ONLINE) break
                        if (rtt > 0L) {
                            networkPingMs = rtt
                        } else if (rtt < 0L && networkPingMs > 0L) {
                            networkPingMs = 999L
                        }
                    }
                    firstPass = false
                    val waitMs = if (screen == Screen.GAME) ONLINE_REALTIME_PING_GAME_MS else ONLINE_REALTIME_PING_LOBBY_MS
                    delay(waitMs)
                } else if (transportKind == TransportKind.WIFI) {
                    if (firstPass) {
                        firstPass = false
                        delay(280L)
                    }
                    if (!isActive || mode == Mode.LOCAL || transportKind != TransportKind.WIFI) break
                    if (mode == Mode.HOST) {
                        val snapshot = links.toList()
                        for (l in snapshot) {
                            if (!l.isClosed && l.clientId.isNotEmpty()) {
                                l.send(Msg.Ping(l.nowClockMs()))
                            }
                        }
                    } else if (mode == Mode.CLIENT) {
                        val l = clientLink
                        if (l != null && !l.isClosed) {
                            l.send(Msg.Ping(l.nowClockMs()))
                        }
                    }
                    val waitMs = if (screen == Screen.GAME) WIFI_REALTIME_PING_GAME_MS else WIFI_REALTIME_PING_LOBBY_MS
                    delay(waitMs)
                }
            }
        }
    }

    /**
     * Balanced LAN & Online Ping/Pong peer-liveness watchdog:
     *  - Wi-Fi: 10s foreground / 20s background ping; 28s / 45s dead-peer timeout.
     *  - Online: ultra-light 14s foreground / 26s background ping (~25 bytes); 42s / 65s dead-peer timeout.
     */
    private fun startKeepaliveLoop() {
        keepaliveJob?.cancel()
        keepaliveJob = viewModelScope.launch {
            while (isActive && mode != Mode.LOCAL && (transportKind == TransportKind.WIFI || transportKind == TransportKind.ONLINE)) {
                val isOnline = transportKind == TransportKind.ONLINE
                val intervalMs = when {
                    isOnline && appInForeground -> ONLINE_KEEPALIVE_FG_INTERVAL_MS
                    isOnline -> ONLINE_KEEPALIVE_BG_INTERVAL_MS
                    appInForeground -> KEEPALIVE_FG_INTERVAL_MS
                    else -> KEEPALIVE_BG_INTERVAL_MS
                }
                delay(intervalMs)
                if (!isActive || mode == Mode.LOCAL || (transportKind != TransportKind.WIFI && transportKind != TransportKind.ONLINE)) break

                val timeoutMs = when {
                    isOnline && appInForeground -> ONLINE_KEEPALIVE_FG_TIMEOUT_MS
                    isOnline -> ONLINE_KEEPALIVE_BG_TIMEOUT_MS
                    appInForeground -> KEEPALIVE_FG_TIMEOUT_MS
                    else -> KEEPALIVE_BG_TIMEOUT_MS
                }

                if (mode == Mode.HOST) {
                    val snapshot = links.toList()
                    for (l in snapshot) {
                        if (l.isClosed) continue
                        val now = l.nowClockMs()
                        if (now - l.lastSeenMs > timeoutMs) {
                            l.close(Link.REASON_TIMEOUT)
                        } else if (l.clientId.isNotEmpty()) {
                            l.send(Msg.Ping(now))
                        }
                    }
                    if (!isOnline) refreshWifiHostPing()
                } else if (mode == Mode.CLIENT) {
                    val l = clientLink ?: continue
                    if (l.isClosed) continue
                    if (!isOnline && l.lastRttMs > 0L) networkPingMs = l.lastRttMs
                    val now = l.nowClockMs()
                    if (now - l.lastSeenMs > timeoutMs) {
                        l.close(Link.REASON_TIMEOUT)
                    } else {
                        l.send(Msg.Ping(now))
                    }
                }
            }
        }
    }

    private suspend fun onHostMessage(link: Link, msg: Msg) {
        if (!ProtocolValidator.isAllowedFromClient(msg)) {
            link.close("unexpected_msg")
            return
        }
        when (msg) {
            is Msg.Ping, is Msg.Pong -> {
                if (transportKind == TransportKind.WIFI && link.lastRttMs > 0L) {
                    refreshWifiHostPing()
                }
            }
            is Msg.Hello -> {
                if (link.clientId.isNotEmpty()) return
                val inGame = isInActiveMultiplayerGame()
                val outcome = sessionRegistry.handleHello(
                    msg = msg,
                    inActiveGame = inGame,
                    gamePhase = game?.phase,
                    lobbySeats = seats,
                    gameSeats = gameSeats,
                )
                when (outcome) {
                    is HostSessionRegistry.HelloOutcome.Rejected -> reject(link, outcome.reason)
                    is HostSessionRegistry.HelloOutcome.JoinedLobby -> {
                        closeStaleLinksForClient(outcome.session.clientId, keep = link)
                        link.clientId = outcome.session.clientId
                        link.peerCaps = msg.caps
                        seats = outcome.updatedLobbySeats
                        refreshConnectedPlayers()
                        link.send(
                            Msg.Welcome(
                                clientId = outcome.session.clientId,
                                reconnectToken = outcome.session.reconnectToken,
                                reconnected = false,
                                roomId = sessionRegistry.roomId,
                                tokenExpiresAtMs = outcome.session.tokenExpiresAtMs,
                            ),
                        )
                        status = Status(R.string.player_joined, outcome.session.name)
                        broadcastLobby()
                    }
                    is HostSessionRegistry.HelloOutcome.ReconnectedGame -> {
                        closeStaleLinksForClient(outcome.session.clientId, keep = link)
                        if (game?.current == outcome.seatIndex) {
                            autoJob?.cancel()
                        }
                        link.clientId = outcome.session.clientId
                        link.peerCaps = msg.caps
                        seats = outcome.updatedLobbySeats
                        gameSeats = outcome.updatedGameSeats
                        refreshConnectedPlayers()
                        link.send(
                            Msg.Welcome(
                                clientId = outcome.session.clientId,
                                reconnectToken = outcome.session.reconnectToken,
                                reconnected = true,
                                roomId = sessionRegistry.roomId,
                                tokenExpiresAtMs = outcome.session.tokenExpiresAtMs,
                            ),
                        )
                        val curGame = game
                        if (curGame != null) {
                            persistHostSessionIfNeeded(curGame)
                            lastBroadcastGameSeats = gameSeats
                            link.send(Msg.Start(seats = gameSeats, rules = rules, state = curGame))
                            val others = links.filter { it !== link && !it.isClosed && it.clientId.isNotEmpty() }
                            val stateMsg = Msg.State(gameSeats, curGame)
                            others.forEach { it.send(stateMsg) }
                        }
                        status = Status(R.string.player_reconnected, outcome.session.name)
                    }
                }
            }
            is Msg.Roll -> {
                val cid = link.clientId
                if (cid.isEmpty()) { link.close("unauthenticated"); return }
                val g = game ?: return
                if (g.phase == Phase.ROLL && gameSeats.getOrNull(g.current)?.ownedBy(cid) == true) {
                    applyRoll()
                }
            }
            is Msg.Move -> {
                val cid = link.clientId
                if (cid.isEmpty()) { link.close("unauthenticated"); return }
                val g = game ?: return
                if (!ProtocolValidator.isValidMoveChoice(msg.choice, g.players.size)) {
                    link.close("invalid_move")
                    return
                }
                val authorized = TeamCoopAuth.canClientActOnMove(rules, gameSeats, g.current, cid)
                if (g.phase == Phase.MOVE && authorized && msg.choice in g.movable && !isSimultaneousPartnerDuplicate(cid, msg.choice)) {
                    applyMove(msg.choice, actorId = cid)
                }
            }
            is Msg.SelectDie -> {
                val cid = link.clientId
                if (cid.isEmpty()) { link.close("unauthenticated"); return }
                val g = game ?: return
                val authorized = TeamCoopAuth.canClientActOnMove(rules, gameSeats, g.current, cid)
                if (g.phase == Phase.MOVE && authorized && msg.index in g.pendingDice.indices) {
                    applySelectPendingDie(msg.index)
                }
            }
            is Msg.Chat -> {
                val cid = link.clientId
                if (cid.isEmpty()) { link.close("unauthenticated"); return }
                val ownedSeat = gameSeats.firstOrNull { it.ownedBy(cid) } ?: seats.firstOrNull { it.ownedBy(cid) } ?: return
                val sanitized = ProtocolValidator.sanitizeChat(msg, ownedSeat)
                if (sanitized.emoji.isNotEmpty() || sanitized.text.isNotEmpty()) {
                    showChatBubble(sanitized)
                    broadcast(sanitized)
                }
            }
            is Msg.RematchVote -> {
                val cid = link.clientId
                if (cid.isEmpty()) { link.close("unauthenticated"); return }
                registerRematchVote(cid)
            }
            is Msg.Bye -> link.close("bye")
            else -> {}
        }
    }

    private fun closeStaleLinksForClient(clientId: String, keep: Link) {
        val stale = links.filter { it !== keep && it.clientId == clientId }
        stale.forEach {
            it.clientId = ""
            links.remove(it)
            it.close("replaced")
        }
    }

    private suspend fun reject(link: Link, reason: String) {
        link.send(Msg.Reject(reason))
        link.close("rejected")
    }

    private fun onLinkClosed(link: Link) {
        links.remove(link)
        val id = link.clientId
        if (mode != Mode.HOST || id.isEmpty()) {
            refreshConnectedPlayers()
            return
        }
        val session = sessionRegistry.sessionFor(id)
        if (session == null || session.kicked) {
            refreshConnectedPlayers()
            return
        }
        val inGame = isInActiveMultiplayerGame()
        val (newLobby, newGameSeats) = sessionRegistry.onClientDisconnected(
            clientId = id,
            inActiveGame = inGame,
            aiSuffix = str(R.string.computer),
            lobbySeats = seats,
            gameSeats = gameSeats,
        )
        seats = newLobby
        refreshConnectedPlayers()

        if (inGame) {
            gameSeats = newGameSeats
            val curGame = game
            if (curGame != null) {
                persistHostSessionIfNeeded(curGame)
                lastBroadcastGameSeats = gameSeats
                broadcast(Msg.State(gameSeats, curGame))
                if (curGame.phase == Phase.OVER && rematchReadyIds.isNotEmpty()) {
                    val required = activeRematchVoterIds()
                    val filtered = rematchReadyIds.intersect(required)
                    rematchReadyIds = filtered
                    rematchTotalCount = required.size
                    broadcast(Msg.RematchStatus(filtered.toList(), required.size))
                    if (required.isNotEmpty() && filtered.containsAll(required)) {
                        rematch()
                    }
                } else {
                    runAutomation(disconnectGraceMs = RECONNECT_AI_GRACE_MS)
                }
            }
        } else {
            status = Status(R.string.player_left, session.name)
            broadcastLobby()
        }
    }

    private fun Seat.ownedBy(clientId: String) = type == SeatType.REMOTE && owner == clientId

    private fun broadcastLobby() = broadcast(Msg.Lobby(seats, rules))

    /**
     * Broadcasts turn updates as ultra-compact [Msg.Delta] (~120–210 bytes) to peers supporting [CAP_DELTA_SYNC]
     * whenever [gameSeats] has not changed, falling back to full [Msg.State] on seat changes or legacy peers.
     */
    private fun broadcastGameState(s: GameState) {
        val targets = links.filter { !it.isClosed && it.clientId.isNotEmpty() }
        val seatsUnchanged = gameSeats.isNotEmpty() && gameSeats == lastBroadcastGameSeats
        lastBroadcastGameSeats = gameSeats
        if (targets.isEmpty()) return

        val deltaMsg = if (seatsUnchanged) Msg.Delta.from(s) else null
        var cachedFullMsg: Msg.State? = null
        fun fullState(): Msg.State {
            cachedFullMsg?.let { return it }
            return Msg.State(gameSeats, s).also { cachedFullMsg = it }
        }

        viewModelScope.launch(Dispatchers.IO) {
            if (targets.size == 1) {
                val link = targets[0]
                val msg = if (deltaMsg != null && (link.peerCaps and CAP_DELTA_SYNC) != 0) deltaMsg else fullState()
                link.send(msg)
            } else {
                targets.forEach { link ->
                    val msg = if (deltaMsg != null && (link.peerCaps and CAP_DELTA_SYNC) != 0) deltaMsg else fullState()
                    launch { link.send(msg) }
                }
            }
        }
    }

    private fun broadcast(msg: Msg) {
        val targets = links.filter { !it.isClosed && it.clientId.isNotEmpty() }
        if (targets.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            if (targets.size == 1) {
                targets[0].send(msg)
            } else {
                targets.forEach { link -> launch { link.send(msg) } }
            }
        }
    }

    // =================================================================== joining & mid-game reconnection

    fun startLanDiscovery() {
        if (lanDiscovery == null) {
            lanDiscovery = Lan.Discovery(
                context = getApplication(),
                onFound = { found ->
                    viewModelScope.launch(Dispatchers.Main) {
                        val existingIdx = foundLan.indexOfFirst { it.host == found.host || it.serviceName == found.serviceName }
                        if (existingIdx >= 0) {
                            foundLan[existingIdx] = found
                        } else {
                            foundLan += found
                        }
                    }
                },
                onLost = { lostServiceName ->
                    viewModelScope.launch(Dispatchers.Main) {
                        foundLan.removeAll { it.serviceName == lostServiceName }
                    }
                },
            )
        }
        lanDiscovery?.start()
    }

    fun startBtScan() {
        refreshBtEnvironmentState()
        if (btScanner == null) {
            btScanner = Bt.Scanner(
                context = getApplication(),
                onFound = { d ->
                    viewModelScope.launch(Dispatchers.Main) {
                        if (foundBt.none { it.address == d.address }) foundBt += d
                    }
                },
                onScanFinished = {
                    viewModelScope.launch(Dispatchers.Main) {
                        btScanning = false
                    }
                },
            )
        }
        foundBt.removeAll { !it.paired }
        Bt.pairedDevices(getApplication()).forEach { d -> if (foundBt.none { it.address == d.address }) foundBt += d }
        when (btScanner?.start()) {
            Bt.ScanStatus.STARTED -> {
                btLocationOffWarning = false
                btScanning = true
            }
            Bt.ScanStatus.LOCATION_SERVICES_OFF -> {
                btScanning = false
                btLocationOffWarning = true
                status = Status(R.string.bt_location_off_warning)
            }
            Bt.ScanStatus.BLUETOOTH_OFF -> {
                btScanning = false
                status = Status(R.string.bt_turned_off_hint)
            }
            Bt.ScanStatus.PERMISSION_MISSING -> {
                btScanning = false
                status = Status(
                    if (Bt.requiresLocationToggleForScan()) R.string.bt_perm_location_needed else R.string.bt_perm_android12_needed,
                )
            }
            Bt.ScanStatus.UNAVAILABLE -> {
                btScanning = false
                status = Status(R.string.bt_unavailable)
            }
            Bt.ScanStatus.START_FAILED, null -> {
                btScanning = false
                status = Status(R.string.bt_scan_failed)
            }
        }
    }

    fun hotspotGateway(): String? = Lan.gatewayAddress(getApplication())

    fun joinLan(host: String, port: Int = Lan.PORT) {
        val cleanHost = host.trim()
        if (cleanHost.isEmpty()) return
        val pinToUse = joinPin.trim()
        if (!RoomSecurity.isWellFormedPin(pinToUse)) {
            status = Status(R.string.pin_required_hint)
            return
        }
        val now = System.currentTimeMillis()
        val matchingToken = reconnectTarget?.takeIf {
            !it.isOnline &&
                (it.expiresAtEpochMs <= 0L || now <= it.expiresAtEpochMs) &&
                ((it.host == cleanHost && it.port == port) || it.pin == pinToUse)
        }?.reconnectToken.orEmpty()
        pendingClientEndpoint = cleanHost to port
        transportKind = TransportKind.WIFI
        join(
            pin = pinToUse,
            reconnectToken = matchingToken,
            connect = { Lan.connect(cleanHost, port, pinToUse) },
        )
    }

    fun reconnectToMatch() {
        val target = reconnectTarget ?: return
        if (target.expiresAtEpochMs > 0L && System.currentTimeMillis() > target.expiresAtEpochMs) {
            onlineReconnectToken = ""
            clearClientReconnectState()
            status = Status(R.string.reject_token_expired)
            return
        }
        if (target.isOnline) {
            if (screen == Screen.HOME) {
                screen = Screen.ONLINE_HUB
            }
            joinOnline(target.onlineRoomCode)
            return
        }
        transportKind = TransportKind.WIFI
        joinPin = target.pin
        pendingClientEndpoint = target.host to target.port
        if (screen == Screen.HOME) {
            screen = Screen.JOIN
        }
        join(
            pin = target.pin,
            reconnectToken = target.reconnectToken,
            connect = { Lan.connect(target.host, target.port, target.pin) },
        )
    }

    fun joinBt(address: String) {
        pendingClientEndpoint = null
        transportKind = TransportKind.BLUETOOTH
        join(
            pin = "",
            reconnectToken = "",
            connect = { Bt.connect(getApplication(), address) },
        )
    }

    fun joinOnline(roomCode: String) {
        val clean = roomCode.filter { it.isDigit() }
        if (clean.length !in 4..6) {
            status = Status(R.string.online_invalid_code)
            return
        }
        onlineAutoReconnectJob?.cancel()
        isResyncingNetwork = false
        pendingClientEndpoint = null
        val now = System.currentTimeMillis()
        val persistedOnlineToken = reconnectTarget?.takeIf {
            it.onlineRoomCode == clean && (it.expiresAtEpochMs <= 0L || now <= it.expiresAtEpochMs)
        }?.reconnectToken.orEmpty()
        val tokenToReuse = when {
            onlineRoomCode == clean && onlineReconnectToken.isNotEmpty() -> onlineReconnectToken
            persistedOnlineToken.isNotEmpty() -> persistedOnlineToken
            else -> ""
        }
        if (reconnectTarget != null && reconnectTarget?.onlineRoomCode != clean) {
            clearClientReconnectState()
        }
        onlineReconnectToken = tokenToReuse
        Online.resetPingMetrics()
        transportKind = TransportKind.ONLINE
        onlineRoomCode = clean
        join(
            pin = "",
            reconnectToken = tokenToReuse,
            connect = { Online.connect(clean) },
        )
    }

    fun joinVoiceChat() {
        val code = onlineRoomCode.ifBlank { hostInfo }
        if (code.isNotBlank()) voiceChat.joinChannel(code)
    }

    fun toggleVoiceMute() = voiceChat.toggleMute()
    fun toggleVoiceSpeaker() = voiceChat.toggleSpeaker()
    fun leaveVoiceChat() = voiceChat.leaveChannel()

    // =================================================================== PUBG-style Online Friends & 10s Live Invites

    private fun currentPresenceStatus(): String = when {
        screen == Screen.GAME -> "IN_GAME"
        screen == Screen.LOBBY && mode != Mode.LOCAL -> "IN_LOBBY"
        else -> "ONLINE"
    }

    private fun currentInviteModeLabel(): String = when {
        isTeamLuduSession -> str(R.string.mp_tab_team_ludu)
        else -> when (rules.detectVariation()) {
            OfflineVariation.CLASSIC -> str(R.string.variation_classic)
            OfflineVariation.QUICK -> str(R.string.variation_quick)
            OfflineVariation.RUSH -> str(R.string.variation_rush)
            OfflineVariation.ARROW -> str(R.string.variation_arrow)
            OfflineVariation.BLITZ -> str(R.string.variation_blitz)
            OfflineVariation.MASTER -> str(R.string.variation_master)
        }
    }

    fun startOnlinePresence() {
        if (presenceJob?.isActive == true) return
        presenceJob = viewModelScope.launch {
            while (isActive && appInForeground) {
                val inGame = screen == Screen.GAME
                if (!needsInitialNameSetup) {
                    val me = OnlineFriend(
                        uid = myOnlineUid,
                        name = playerName.trim().ifBlank { str(R.string.default_player_name) },
                        avatar = playerAvatar,
                        status = currentPresenceStatus(),
                        roomCode = if (transportKind == TransportKind.ONLINE) onlineRoomCode else "",
                    )
                    Online.updatePresence(me)
                    if (!inGame) {
                        onlineFriends = Online.fetchOnlineFriends(myOnlineUid)
                    }
                }
                // Throttle presence updates to 52s during active matches so zero bandwidth competes with turns
                delay(if (inGame) 52_000L else 14_000L)
            }
        }
        inviteListenerJob?.cancel()
        inviteListenerJob = viewModelScope.launch {
            while (isActive && appInForeground) {
                // Suspend background invite SSE stream during active gameplay to save bandwidth on 2G/3G networks
                if (screen == Screen.GAME) {
                    delay(2_500L)
                    continue
                }
                Online.observeInvites(
                    myUid = myOnlineUid,
                    isAlive = { isActive && appInForeground && screen != Screen.GAME },
                    onInvite = { inv ->
                        viewModelScope.launch(Dispatchers.Main) {
                            handleIncomingInvite(inv)
                        }
                    },
                )
                delay(1_200L)
            }
        }
    }

    fun stopOnlinePresence() {
        presenceJob?.cancel()
        presenceJob = null
        inviteListenerJob?.cancel()
        inviteListenerJob = null
        Online.setOfflineAsync(myOnlineUid)
    }

    fun refreshOnlineFriends() {
        viewModelScope.launch {
            if (!needsInitialNameSetup) {
                val me = OnlineFriend(
                    uid = myOnlineUid,
                    name = playerName.trim().ifBlank { str(R.string.default_player_name) },
                    avatar = playerAvatar,
                    status = currentPresenceStatus(),
                    roomCode = if (transportKind == TransportKind.ONLINE) onlineRoomCode else "",
                )
                Online.updatePresence(me)
            }
            onlineFriends = Online.fetchOnlineFriends(myOnlineUid)
        }
    }

    fun inviteFriend(friend: OnlineFriend) {
        if (friend.uid.isBlank() || friend.uid in recentlyInvitedUids) return
        recentlyInvitedUids = recentlyInvitedUids + friend.uid
        viewModelScope.launch {
            // Auto-create an Online room if not already hosting one
            if (!(mode == Mode.HOST && transportKind == TransportKind.ONLINE)) {
                prepareStandardMultiplayerRules()
                startHosting(TransportKind.ONLINE)
                var waited = 0
                while (onlineRoomCode.isBlank() && waited < 6000) {
                    delay(150L)
                    waited += 150
                }
            }
            val code = onlineRoomCode
            if (code.isBlank()) {
                recentlyInvitedUids = recentlyInvitedUids - friend.uid
                return@launch
            }
            val inv = OnlineInvite(
                id = "inv_${System.currentTimeMillis()}_${myOnlineUid.takeLast(4)}",
                fromUid = myOnlineUid,
                fromName = playerName.trim().ifBlank { str(R.string.default_player_name) },
                fromAvatar = playerAvatar,
                roomCode = code,
                modeLabel = currentInviteModeLabel(),
            )
            val ok = Online.sendInvite(friend.uid, inv)
            if (ok) {
                status = Status(R.string.invite_sent_toast, friend.name)
                showFriendsDrawer = false
            } else {
                status = Status(R.string.invite_failed_toast)
            }
            delay(Online.INVITE_TTL_MS)
            recentlyInvitedUids = recentlyInvitedUids - friend.uid
        }
    }

    private fun handleIncomingInvite(inv: OnlineInvite) {
        if (inv.id == lastHandledInviteId || inv.fromUid == myOnlineUid) return
        if (screen == Screen.GAME || needsInitialNameSetup) return
        val ageMs = System.currentTimeMillis() - inv.sentAt
        if (ageMs > 25_000L) {
            lastHandledInviteId = inv.id
            viewModelScope.launch { Online.clearInvite(myOnlineUid) }
            return
        }
        incomingInvite = inv
        inviteSecondsLeft = 10
        inviteCountdownJob?.cancel()
        inviteCountdownJob = viewModelScope.launch {
            for (sec in 10 downTo 1) {
                inviteSecondsLeft = sec
                delay(1_000L)
            }
            inviteSecondsLeft = 0
            if (incomingInvite?.id == inv.id) {
                lastHandledInviteId = inv.id
                incomingInvite = null
                Online.clearInvite(myOnlineUid)
            }
        }
    }

    fun acceptIncomingInvite() {
        val inv = incomingInvite ?: return
        lastHandledInviteId = inv.id
        inviteCountdownJob?.cancel()
        incomingInvite = null
        inviteSecondsLeft = 0
        showFriendsDrawer = false
        viewModelScope.launch { Online.clearInvite(myOnlineUid) }
        if (mode != Mode.LOCAL || screen == Screen.LOBBY) {
            leave(preserveReconnect = false, wipeDiskSession = true, targetScreen = Screen.LOBBY)
        } else {
            screen = Screen.LOBBY
        }
        status = Status(R.string.auto_joining_lobby_toast, inv.fromName)
        joinOnline(inv.roomCode)
    }

    fun declineIncomingInvite() {
        val inv = incomingInvite ?: return
        lastHandledInviteId = inv.id
        inviteCountdownJob?.cancel()
        incomingInvite = null
        inviteSecondsLeft = 0
        viewModelScope.launch { Online.clearInvite(myOnlineUid) }
    }

    private fun join(
        pin: String,
        reconnectToken: String,
        connect: suspend () -> Link,
    ) {
        if (connecting) return
        connecting = true
        hostSentBye = false
        clientRejectedOrKicked = false
        networkPingMs = 0L
        stopDiscovery()
        viewModelScope.launch {
            val link = try {
                connect()
            } catch (e: HandshakeFailureException) {
                connecting = false
                clientRejectedOrKicked = true
                status = Status(
                    when (e.reason) {
                        RejectReason.BAD_PIN -> R.string.reject_bad_pin
                        RejectReason.VERSION -> R.string.reject_version
                        RejectReason.AUTH_FAILED -> R.string.reject_auth_failed
                        RejectReason.RATE_LIMITED -> R.string.reject_rate_limited
                        else -> R.string.connect_failed
                    },
                    if (e.reason in setOf(RejectReason.BAD_PIN, RejectReason.VERSION, RejectReason.AUTH_FAILED, RejectReason.RATE_LIMITED)) "" else e.reason,
                )
                if (screen == Screen.JOIN && transportKind == TransportKind.WIFI) startLanDiscovery()
                return@launch
            } catch (e: Exception) {
                connecting = false
                status = Status(R.string.connect_failed, e.message ?: "")
                if (screen == Screen.JOIN && transportKind == TransportKind.WIFI) {
                    startLanDiscovery()
                } else if (screen == Screen.LOBBY && mode == Mode.LOCAL) {
                    screen = Screen.ONLINE_HUB
                }
                return@launch
            }
            mode = Mode.CLIENT
            clientLink = link
            myClientId = ""
            seats = defaultSeats()
            if (transportKind == TransportKind.WIFI) {
                link.onRttUpdated = { rtt ->
                    viewModelScope.launch(Dispatchers.Main.immediate) {
                        if (mode == Mode.CLIENT && transportKind == TransportKind.WIFI) {
                            networkPingMs = rtt
                        }
                    }
                }
            }
            if (transportKind == TransportKind.WIFI || transportKind == TransportKind.ONLINE) {
                startKeepaliveLoop()
                startRealtimePingLoop()
            }
            link.startReading(viewModelScope, { onClientMessage(it) }, { onClientClosed(link) })
            link.send(
                Msg.Hello(
                    name = playerName,
                    avatar = playerAvatar,
                    pin = pin,
                    reconnectToken = reconnectToken,
                    caps = CAP_DELTA_SYNC,
                ),
            )
        }
    }

    private fun onClientMessage(msg: Msg) {
        if (!ProtocolValidator.isAllowedFromHost(msg)) {
            clientLink?.close("unexpected_host_msg")
            return
        }
        when (msg) {
            is Msg.Ping, is Msg.Pong -> {
                if (transportKind == TransportKind.WIFI) {
                    clientLink?.lastRttMs?.takeIf { it > 0L }?.let { networkPingMs = it }
                }
            }
            is Msg.Welcome -> {
                connecting = false
                myClientId = msg.clientId
                val wasSilentResync = isResyncingNetwork
                isResyncingNetwork = false
                onlineAutoReconnectJob?.cancel()
                onlineAutoReconnectJob = null
                if (transportKind == TransportKind.ONLINE && msg.reconnectToken.isNotEmpty()) {
                    onlineReconnectToken = msg.reconnectToken
                    if (onlineRoomCode.isNotEmpty()) {
                        val expiry = if (msg.tokenExpiresAtMs > 0L) {
                            msg.tokenExpiresAtMs
                        } else {
                            System.currentTimeMillis() + HostSessionRegistry.DEFAULT_TOKEN_TTL_MS
                        }
                        val updatedTarget = ReconnectTarget(
                            roomId = msg.roomId,
                            host = "",
                            port = 0,
                            pin = "",
                            clientId = msg.clientId,
                            reconnectToken = msg.reconnectToken,
                            expiresAtEpochMs = expiry,
                            onlineRoomCode = onlineRoomCode,
                        )
                        reconnectTarget = updatedTarget
                        persistClientReconnectAsync(updatedTarget)
                    }
                } else if (transportKind == TransportKind.WIFI && msg.reconnectToken.isNotEmpty()) {
                    val ep = pendingClientEndpoint ?: reconnectTarget?.let { it.host to it.port }
                    val pinToSave = joinPin.ifEmpty { reconnectTarget?.pin.orEmpty() }
                    if (ep != null && RoomSecurity.isWellFormedPin(pinToSave)) {
                        val expiry = if (msg.tokenExpiresAtMs > 0L) {
                            msg.tokenExpiresAtMs
                        } else {
                            System.currentTimeMillis() + HostSessionRegistry.DEFAULT_TOKEN_TTL_MS
                        }
                        val updatedTarget = ReconnectTarget(
                            roomId = msg.roomId,
                            host = ep.first,
                            port = ep.second,
                            pin = pinToSave,
                            clientId = msg.clientId,
                            reconnectToken = msg.reconnectToken,
                            expiresAtEpochMs = expiry,
                        )
                        reconnectTarget = updatedTarget
                        persistClientReconnectAsync(updatedTarget)
                    }
                }
                if (wasSilentResync) {
                    status = Status(R.string.net_resynced_toast)
                } else if (msg.reconnected) {
                    status = Status(R.string.player_reconnected, playerName)
                } else if (screen != Screen.GAME && screen != Screen.RULES) {
                    screen = Screen.LOBBY
                }
            }
            is Msg.Lobby -> {
                if (!ProtocolValidator.isValidLobbySeats(msg.seats) || !ProtocolValidator.isValidRuleSet(msg.rules)) {
                    clientLink?.close("invalid_lobby")
                    return
                }
                connecting = false
                isResyncingNetwork = false
                seats = msg.seats
                isTeamLuduSession = msg.rules.isCustomTeamLudu()
                offlineVariation = msg.rules.detectVariation()
                offlineTeamUp = msg.rules.teamPlay && !isTeamLuduSession
                rules = msg.rules
                if (screen != Screen.LOBBY && screen != Screen.RULES) screen = Screen.LOBBY
            }
            is Msg.Start -> {
                if (!ProtocolValidator.isValidActiveSeats(msg.seats) ||
                    !ProtocolValidator.isValidRuleSet(msg.rules) ||
                    !ProtocolValidator.isValidGameState(msg.state, msg.seats.size)
                ) {
                    clientLink?.close("invalid_start")
                    return
                }
                connecting = false
                isResyncingNetwork = false
                optimisticRollTimeoutJob?.cancel()
                optimisticRollingColor = null
                optimisticRollBaseRollId = -1
                optimisticRollPlayer = -1
                suppressNextRollSfxForRollId = false
                pendingOptimisticBaseVersion = -1
                lastCoopMoveAtMs = 0L
                lastCoopMoveActorId = ""
                lastCoopMoveChoice = null
                isTeamLuduSession = msg.rules.isCustomTeamLudu()
                offlineVariation = msg.rules.detectVariation()
                offlineTeamUp = msg.rules.teamPlay && !isTeamLuduSession
                rules = msg.rules
                engine = GameEngine(msg.rules)
                gameSeats = msg.seats
                game = msg.state
                matchStatsRecorded = msg.state.phase == Phase.OVER
                rematchReadyIds = emptySet()
                rematchTotalCount = 0
                if (msg.state.phase == Phase.OVER) {
                    onlineReconnectToken = ""
                    clearClientReconnectState()
                }
                undoController.clear()
                chatBubbles.clear()
                if (screen != Screen.RULES) screen = Screen.GAME else screenBeforeRules = Screen.GAME
                startTurnTimer()
                startRushTimer()
                runAutomation()
            }
            is Msg.State -> {
                if (!ProtocolValidator.isValidActiveSeats(msg.seats) ||
                    !ProtocolValidator.isValidGameState(msg.state, msg.seats.size)
                ) {
                    clientLink?.close("invalid_state")
                    return
                }
                applyAuthoritativeClientState(newSeats = msg.seats, authState = msg.state)
            }
            is Msg.Delta -> {
                val activeSeats = gameSeats
                if (!ProtocolValidator.isValidActiveSeats(activeSeats)) return
                val reconstructed = msg.toGameState(seats = activeSeats, previousPlayers = game?.players)
                if (reconstructed == null || !ProtocolValidator.isValidGameState(reconstructed, activeSeats.size)) {
                    clientLink?.close("invalid_delta")
                    return
                }
                applyAuthoritativeClientState(newSeats = activeSeats, authState = reconstructed)
            }
            is Msg.Chat -> {
                showChatBubble(
                    msg.copy(
                        senderName = msg.senderName.take(24),
                        emoji = msg.emoji.take(12),
                        text = msg.text.take(80),
                    ),
                )
            }
            is Msg.Kicked -> {
                connecting = false
                isResyncingNetwork = false
                onlineReconnectToken = ""
                clientRejectedOrKicked = true
                clearClientReconnectState()
                status = Status(R.string.kicked_by_host)
                clientLink?.close("kicked")
            }
            is Msg.Reject -> {
                connecting = false
                isResyncingNetwork = false
                clientRejectedOrKicked = true
                if (msg.reason in TERMINAL_REJECT_REASONS) {
                    onlineReconnectToken = ""
                    clearClientReconnectState()
                }
                status = Status(
                    when (msg.reason) {
                        RejectReason.FULL -> R.string.reject_full
                        RejectReason.STARTED -> R.string.reject_started
                        RejectReason.BAD_PIN -> R.string.reject_bad_pin
                        RejectReason.KICKED -> R.string.kicked_by_host
                        RejectReason.RECONNECT_FAILED -> R.string.reject_reconnect_failed
                        RejectReason.GAME_ENDED -> R.string.reject_game_ended
                        RejectReason.TOKEN_EXPIRED -> R.string.reject_token_expired
                        RejectReason.TOKEN_REVOKED -> R.string.reject_token_revoked
                        RejectReason.AUTH_FAILED -> R.string.reject_auth_failed
                        else -> R.string.reject_version
                    },
                )
                clientLink?.close("rejected_${msg.reason}")
            }
            is Msg.RematchStatus -> {
                rematchReadyIds = msg.readyIds.toSet()
                rematchTotalCount = msg.totalCount
            }
            is Msg.Bye -> {
                hostSentBye = true
                isResyncingNetwork = false
                onlineReconnectToken = ""
                clearClientReconnectState()
                status = Status(R.string.host_left)
            }
            else -> {}
        }
    }

    /**
     * Reconciles an incoming authoritative [GameState] (from [Msg.State] or [Msg.Delta]) with any
     * local optimistic prediction so matching moves never replay hop animations or duplicate audio.
     */
    private fun applyAuthoritativeClientState(newSeats: List<Seat>, authState: GameState) {
        val now = System.currentTimeMillis()
        // Ignore stale pre-move or older intermediate echoes that were already in transit during rapid two-sixes play
        if (pendingOptimisticBaseVersion >= 0 &&
            authState.version <= pendingOptimisticBaseVersion &&
            now < pendingOptimisticUntilMs
        ) {
            return
        }
        if (authState.version > pendingOptimisticBaseVersion || now >= pendingOptimisticUntilMs) {
            pendingOptimisticBaseVersion = -1
        }

        if (transportKind == TransportKind.ONLINE) {
            Online.lastServerRttMs.takeIf { it > 0L }?.let { networkPingMs = it }
        } else if (transportKind == TransportKind.WIFI) {
            clientLink?.lastRttMs?.takeIf { it > 0L }?.let { networkPingMs = it }
        }

        val wasOptimisticRolling = optimisticRollingColor != null
        val rollResolved = !wasOptimisticRolling ||
            authState.rollId > optimisticRollBaseRollId ||
            authState.current != optimisticRollPlayer ||
            authState.phase != Phase.ROLL
        if (rollResolved) {
            optimisticRollTimeoutJob?.cancel()
            optimisticRollingColor = null
            optimisticRollBaseRollId = -1
            optimisticRollPlayer = -1
        }

        val prevGame = game
        val prevRollId = prevGame?.rollId ?: 0
        val prevVer = prevGame?.version ?: -1
        val seatsChanged = newSeats != gameSeats
        val predictionMismatch = authState.version == prevVer && prevGame != null && (
            authState.current != prevGame.current ||
                authState.phase != prevGame.phase ||
                authState.dice != prevGame.dice ||
                authState.activeDieIndex != prevGame.activeDieIndex ||
                authState.players.map { it.tokens } != prevGame.players.map { it.tokens }
            )

        gameSeats = newSeats
        game = authState

        val rolledNow = authState.rollId != prevRollId
        val playRollAudio = rolledNow && !suppressNextRollSfxForRollId
        if (rolledNow || (rollResolved && !wasOptimisticRolling)) {
            suppressNextRollSfxForRollId = false
        }

        if (authState.version != prevVer || predictionMismatch) {
            playEventFeedback(authState, rolledNow = playRollAudio)
            startTurnTimer()
            runAutomation()
        } else if (seatsChanged) {
            startTurnTimer()
            runAutomation()
        }

        if (authState.phase == Phase.OVER) {
            onlineReconnectToken = ""
            clearClientReconnectState()
            if (!matchStatsRecorded) {
                matchStatsRecorded = true
                recordMatchStats(authState)
            }
        }
    }

    private fun onClientClosed(link: Link) {
        if (clientLink !== link) return
        clientLink = null
        // If a silent Online auto-reconnect loop is already managing retries, let it continue undisturbed
        if (onlineAutoReconnectJob?.isActive == true) return

        val wasJoined = myClientId.isNotEmpty()
        val canAutoReconnectOnline = wasJoined &&
            transportKind == TransportKind.ONLINE &&
            onlineRoomCode.isNotEmpty() &&
            onlineReconnectToken.isNotEmpty() &&
            !hostSentBye &&
            !clientRejectedOrKicked &&
            game?.phase != Phase.OVER &&
            (screen == Screen.GAME || screen == Screen.LOBBY || screen == Screen.RULES)

        if (canAutoReconnectOnline) {
            startSilentOnlineAutoReconnect()
            return
        }

        val canOfferWifiReconnect = wasJoined &&
            transportKind == TransportKind.WIFI &&
            reconnectTarget != null &&
            !hostSentBye &&
            !clientRejectedOrKicked

        val canOfferOnlineReconnect = wasJoined &&
            transportKind == TransportKind.ONLINE &&
            reconnectTarget != null &&
            !hostSentBye &&
            !clientRejectedOrKicked &&
            game?.phase != Phase.OVER

        if (!wasJoined && clientRejectedOrKicked && screen == Screen.JOIN) {
            // Stay on JoinScreen so user can correct PIN or pick another host immediately
            keepaliveJob?.cancel()
            realtimePingJob?.cancel()
            connecting = false
            mode = Mode.LOCAL
            myClientId = HOST_ID
            if (transportKind == TransportKind.WIFI) startLanDiscovery()
            return
        }

        if (canOfferWifiReconnect) {
            status = Status(
                if (link.closeReason == Link.REASON_TIMEOUT) R.string.connection_timeout else R.string.disconnected_can_reconnect,
            )
            leave(preserveReconnect = true, wipeDiskSession = false, targetScreen = Screen.JOIN)
            transportKind = TransportKind.WIFI
            startLanDiscovery()
        } else if (canOfferOnlineReconnect) {
            status = Status(
                if (link.closeReason == Link.REASON_TIMEOUT) R.string.connection_timeout else R.string.disconnected_can_reconnect,
            )
            leave(preserveReconnect = true, wipeDiskSession = false, targetScreen = Screen.ONLINE_HUB)
            transportKind = TransportKind.ONLINE
        } else {
            if (status == null) {
                status = Status(
                    if (link.closeReason == Link.REASON_TIMEOUT) R.string.connection_timeout else R.string.disconnected,
                )
            }
            leave(preserveReconnect = false, wipeDiskSession = true)
        }
    }

    /**
     * Silently re-establishes an Online match connection in the background across mobile data drops
     * or Wi-Fi <-> 4G/3G handoffs without kicking the player off the board!
     */
    private fun startSilentOnlineAutoReconnect() {
        val code = onlineRoomCode
        if (code.isEmpty() || onlineReconnectToken.isEmpty()) return
        keepaliveJob?.cancel()
        isResyncingNetwork = true
        onlineAutoReconnectJob?.cancel()
        onlineAutoReconnectJob = viewModelScope.launch {
            for (waitMs in ONLINE_AUTO_RECONNECT_DELAYS_MS) {
                delay(waitMs)
                if (!isActive || mode != Mode.CLIENT || hostSentBye || clientRejectedOrKicked) break
                val tokenToUse = onlineReconnectToken
                if (tokenToUse.isEmpty()) break

                val newLink = try {
                    Online.connect(code)
                } catch (_: Exception) {
                    null
                } ?: continue

                if (!isActive || mode != Mode.CLIENT) {
                    newLink.close("cancelled")
                    break
                }
                clientLink = newLink
                startKeepaliveLoop()
                startRealtimePingLoop()
                newLink.startReading(viewModelScope, { onClientMessage(it) }, { onClientClosed(newLink) })
                newLink.send(
                    Msg.Hello(
                        name = playerName,
                        avatar = playerAvatar,
                        pin = "",
                        reconnectToken = tokenToUse,
                        caps = CAP_DELTA_SYNC,
                    ),
                )

                // Wait up to 4.5s for Host's rotated Msg.Welcome (which clears isResyncingNetwork)
                var waited = 0L
                while (isActive && isResyncingNetwork && !newLink.isClosed && !clientRejectedOrKicked && waited < 4_500L) {
                    delay(180L)
                    waited += 180L
                }
                if (!isResyncingNetwork) {
                    return@launch
                }
                if (clientLink === newLink) clientLink = null
                newLink.close("resync_retry")
                if (clientRejectedOrKicked || hostSentBye) break
            }

            if (isResyncingNetwork) {
                isResyncingNetwork = false
                if (status == null) {
                    status = Status(R.string.connection_timeout)
                }
                val keepTicket = reconnectTarget != null && !hostSentBye && !clientRejectedOrKicked && game?.phase != Phase.OVER
                leave(preserveReconnect = keepTicket, wipeDiskSession = !keepTicket, targetScreen = Screen.ONLINE_HUB)
            }
        }
    }

    private fun sendToHost(msg: Msg) {
        val l = clientLink ?: return
        viewModelScope.launch { l.send(msg) }
    }

    fun stopDiscovery() {
        lanDiscovery?.stop()
        btScanner?.stop()
        btScanning = false
    }

    // =================================================================== teardown

    fun leave(
        preserveReconnect: Boolean = false,
        wipeDiskSession: Boolean = !preserveReconnect,
        targetScreen: Screen = Screen.HOME,
    ) {
        val wasHost = mode == Mode.HOST
        onlineAutoReconnectJob?.cancel()
        onlineAutoReconnectJob = null
        realtimePingJob?.cancel()
        realtimePingJob = null
        optimisticRollTimeoutJob?.cancel()
        optimisticRollTimeoutJob = null
        optimisticRollingColor = null
        optimisticRollBaseRollId = -1
        optimisticRollPlayer = -1
        suppressNextRollSfxForRollId = false
        pendingOptimisticBaseVersion = -1
        lastCoopMoveAtMs = 0L
        lastCoopMoveActorId = ""
        lastCoopMoveChoice = null
        lastBroadcastGameSeats = emptyList()
        isResyncingNetwork = false
        networkPingMs = 0L
        if (!preserveReconnect) {
            onlineReconnectToken = ""
        }
        autoJob?.cancel()
        timerJob?.cancel()
        rushTimerJob?.cancel()
        rushRemainingSeconds = 0
        turnTimer = timerController.stop()
        sfxJob?.cancel()
        acceptJob?.cancel()
        keepaliveJob?.cancel()
        chatExpiryJobs.values.forEach { it.cancel() }
        chatExpiryJobs.clear()
        chatBubbles.clear()
        undoController.clear()
        voiceChat.leaveChannel()
        onlineRoomCode = ""
        stopDiscovery()
        swapSelection = null
        val toClose = links.toList() + listOfNotNull(clientLink)
        links.clear()
        clientLink = null
        hostTransport?.close()
        hostTransport = null
        if (toClose.isNotEmpty()) {
            viewModelScope.launch {
                toClose.forEach {
                    if (!it.isClosed) {
                        it.send(Msg.Bye)
                        it.close("leave")
                    }
                }
            }
        }
        sessionRegistry.clear()
        activeHostRoomId = ""
        connectedPlayers = emptyList()
        connectedCount = 0
        connecting = false
        roomPin = ""
        if (wipeDiskSession) {
            if (wasHost) {
                clearHostRecoveryState()
            }
            if (!preserveReconnect) {
                clearClientReconnectState()
            }
        } else if (!preserveReconnect) {
            reconnectTarget = null
        }
        game = null
        gameSeats = emptyList()
        rematchReadyIds = emptySet()
        rematchTotalCount = 0
        isTeamLuduSession = false
        rules = RuleSet.standardLudo(standardTurnTimerSeconds)
        mode = Mode.LOCAL
        myClientId = HOST_ID
        screen = targetScreen
    }

    override fun onCleared() {
        // Do NOT wipe encrypted disk sessions or delete Online room node on ViewModel disposal / OS process kill
        // so persistent client reconnection & Online/Wi-Fi host process recovery succeed on next launch!
        (hostTransport as? Online.Host)?.preserveRoomOnClose = true
        leave(preserveReconnect = true, wipeDiskSession = false)
        stopOnlinePresence()
        voiceChat.destroy()
        sfx.release()
        super.onCleared()
    }

    companion object {
        const val HOST_ID = "host"
        private const val ROLL_DELAY = 760L
        private const val MOVE_DELAY = 820L
        private const val RECONNECT_AI_GRACE_MS = 3_500L
        private const val HOST_RECOVERY_GRACE_MS = 8_000L
        private const val ONLINE_REMOTE_TIMER_GRACE_MS = 1_800L
        private const val WIFI_REMOTE_TIMER_GRACE_MS = 500L
        private const val ONLINE_REALTIME_PING_GAME_MS = 3_000L
        private const val ONLINE_REALTIME_PING_LOBBY_MS = 6_000L
        private const val WIFI_REALTIME_PING_GAME_MS = 2_500L
        private const val WIFI_REALTIME_PING_LOBBY_MS = 5_000L
        private const val KEEPALIVE_FG_INTERVAL_MS = 10_000L
        private const val KEEPALIVE_BG_INTERVAL_MS = 20_000L
        private const val KEEPALIVE_FG_TIMEOUT_MS = 28_000L
        private const val KEEPALIVE_BG_TIMEOUT_MS = 45_000L
        private const val ONLINE_KEEPALIVE_FG_INTERVAL_MS = 14_000L
        private const val ONLINE_KEEPALIVE_BG_INTERVAL_MS = 26_000L
        private const val ONLINE_KEEPALIVE_FG_TIMEOUT_MS = 42_000L
        private const val ONLINE_KEEPALIVE_BG_TIMEOUT_MS = 65_000L
        private val ONLINE_AUTO_RECONNECT_DELAYS_MS = longArrayOf(650L, 1_400L, 2_500L, 4_000L, 6_000L, 8_000L)
        private val TERMINAL_REJECT_REASONS = setOf(
            RejectReason.KICKED,
            RejectReason.RECONNECT_FAILED,
            RejectReason.GAME_ENDED,
            RejectReason.TOKEN_EXPIRED,
            RejectReason.TOKEN_REVOKED,
        )
    }
}

private inline fun <T> List<T>.anyIndexed(predicate: (Int, T) -> Boolean): Boolean {
    forEachIndexed { i, t -> if (predicate(i, t)) return true }
    return false
}

private inline fun <T> List<T>.noneIndexed(predicate: (Int, T) -> Boolean): Boolean = !anyIndexed(predicate)
