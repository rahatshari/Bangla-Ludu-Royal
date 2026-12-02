package com.ludu.game.ui

import android.app.Application
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ludu.game.R
import com.ludu.game.audio.SoundEffects
import com.ludu.game.data.BoardSkin
import com.ludu.game.data.PlayerStats
import com.ludu.game.data.Prefs
import com.ludu.game.data.SavedLocalMatch
import com.ludu.game.engine.Ai
import com.ludu.game.engine.AiDifficulty
import com.ludu.game.engine.EventType
import com.ludu.game.engine.GameEngine
import com.ludu.game.engine.GameState
import com.ludu.game.engine.MoveChoice
import com.ludu.game.engine.Phase
import com.ludu.game.engine.PlayerColor
import com.ludu.game.engine.RulePreset
import com.ludu.game.engine.RuleSet
import com.ludu.game.net.Bt
import com.ludu.game.net.HostTransport
import com.ludu.game.net.Lan
import com.ludu.game.net.Link
import com.ludu.game.net.Msg
import com.ludu.game.net.PROTOCOL_VERSION
import com.ludu.game.net.Seat
import com.ludu.game.net.SeatType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Screen { HOME, LOBBY, JOIN, GAME, RULES, SETTINGS, STATS }
enum class Mode { LOCAL, HOST, CLIENT }
enum class TransportKind { WIFI, BLUETOOTH }

data class Status(@StringRes val res: Int, val arg: String = "")

data class ChatBubble(
    val color: PlayerColor,
    val senderName: String,
    val emoji: String,
    val text: String,
    val id: Long = System.currentTimeMillis(),
)

/**
 * Central controller for all modern & regional Ludo game modes.
 *
 *  - LOCAL : everything on this phone (pass & play + computer players + save/resume + undo)
 *  - HOST  : this phone runs the game and other phones connect to it (WiFi/hotspot or Bluetooth)
 *  - CLIENT: this phone is connected to a host and sends roll / move / live chat requests
 */
class GameViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = Prefs(app)
    private val sfx = SoundEffects(app).apply {
        soundEnabled = prefs.soundEnabled
        hapticsEnabled = prefs.hapticsEnabled
    }

    var screen by mutableStateOf(Screen.HOME); private set
    private var screenBeforeRules = Screen.HOME
    var mode by mutableStateOf(Mode.LOCAL); private set
    var transportKind by mutableStateOf(TransportKind.WIFI); private set

    var seats by mutableStateOf(defaultSeats()); private set
    var swapSelection by mutableStateOf<Int?>(null); private set
    var rules by mutableStateOf(prefs.rules); private set
    var game by mutableStateOf<GameState?>(null); private set
    var gameSeats by mutableStateOf<List<Seat>>(emptyList()); private set

    var status by mutableStateOf<Status?>(null)
    var hostInfo by mutableStateOf(""); private set
    var connecting by mutableStateOf(false); private set
    var connectedCount by mutableIntStateOf(0); private set

    var playerName by mutableStateOf(prefs.playerName.ifBlank { app.getString(R.string.default_player_name) }); private set
    var playerAvatar by mutableStateOf(prefs.playerAvatar); private set
    var autoMove by mutableStateOf(prefs.autoMove); private set
    var soundEnabled by mutableStateOf(prefs.soundEnabled); private set
    var hapticsEnabled by mutableStateOf(prefs.hapticsEnabled); private set
    var boardSkin by mutableStateOf(prefs.boardSkin); private set
    var aiDifficulty by mutableStateOf(prefs.aiDifficulty); private set
    var stats by mutableStateOf(prefs.stats); private set
    var savedMatch by mutableStateOf(prefs.savedMatch); private set

    // Turn timer state
    var turnTimeLeftFrac by mutableFloatStateOf(1f); private set
    var turnSecondsLeft by mutableIntStateOf(0); private set

    // Undo stack (for local human moves)
    private val undoStack = ArrayDeque<GameState>()
    var canUndo by mutableStateOf(false); private set

    // Live floating emoji / quick-chat bubbles per player corner
    val chatBubbles = mutableStateMapOf<PlayerColor, ChatBubble>()
    private val chatExpiryJobs = mutableMapOf<PlayerColor, Job>()

    val foundLan = mutableStateListOf<Lan.FoundHost>()
    val foundBt = mutableStateListOf<Bt.Device>()

    private var engine = GameEngine(rules)
    var myClientId by mutableStateOf(HOST_ID); private set
    private var hostTransport: HostTransport? = null
    private var acceptJob: Job? = null
    private val links = mutableListOf<Link>()
    private var clientLink: Link? = null
    private var autoJob: Job? = null
    private var timerJob: Job? = null
    private var clientCounter = 0
    private var lanDiscovery: Lan.Discovery? = null
    private var btScanner: Bt.Scanner? = null
    private var matchStatsRecorded = false

    private fun str(@StringRes id: Int) = getApplication<Application>().getString(id)

    private fun defaultSeats() = PlayerColor.entries.map { Seat(it) }

    // =================================================================== navigation

    fun openRules() { screenBeforeRules = screen; screen = Screen.RULES }
    fun closeRules() { screen = screenBeforeRules }
    fun openSettings() { screen = Screen.SETTINGS }
    fun openStats() { screen = Screen.STATS }
    fun goHome() { leave() }

    fun openJoin(kind: TransportKind) {
        leave()
        transportKind = kind
        foundLan.clear(); foundBt.clear()
        screen = Screen.JOIN
        if (kind == TransportKind.BLUETOOTH) foundBt.addAll(Bt.pairedDevices(getApplication()))
    }

    // =================================================================== profile & settings

    fun updatePlayerName(name: String) {
        playerName = name
        prefs.playerName = name
    }

    fun updatePlayerAvatar(avatar: String) {
        playerAvatar = avatar
        prefs.playerAvatar = avatar
    }

    fun updateAutoMove(v: Boolean) { autoMove = v; prefs.autoMove = v }

    fun updateSound(v: Boolean) {
        soundEnabled = v
        prefs.soundEnabled = v
        sfx.soundEnabled = v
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

    fun updateRules(r: RuleSet) {
        if (mode == Mode.CLIENT) return
        val enabledTeamNow = r.teamPlay && !rules.teamPlay
        rules = r
        prefs.rules = r
        if (enabledTeamNow && mode == Mode.LOCAL) {
            seats = seats.mapIndexed { i, it ->
                if (it.type == SeatType.EMPTY) aiSeat(it.color, i) else it
            }
        }
        if (mode == Mode.HOST) broadcastLobby()
    }

    fun applyPreset(preset: RulePreset) = updateRules(preset.toRuleSet())

    fun resetRules() = updateRules(RuleSet())

    // =================================================================== lobby / seats & quick modes

    private fun aiSeat(color: PlayerColor, index: Int): Seat {
        val aiAvatars = listOf("🤖", "🦁", "🐯", "🦅")
        return Seat(color, str(R.string.computer), SeatType.AI, HOST_ID, avatar = aiAvatars[index % aiAvatars.size])
    }

    fun startBanglaTeam() {
        updateRules(
            rules.copy(
                teamPlay = true,
                partnerSharedControl = true,
                quickMode = false,
                startWithOneOut = false,
            ),
        )
        startLocal()
    }

    fun startQuickRush() {
        updateRules(
            rules.copy(
                quickMode = true,
                startWithOneOut = true,
            ),
        )
        startLocal()
    }

    fun startClassicSolo() {
        updateRules(
            rules.copy(
                teamPlay = false,
                partnerSharedControl = false,
                quickMode = false,
                startWithOneOut = false,
            ),
        )
        startLocal()
    }

    fun startLocal() {
        leave()
        mode = Mode.LOCAL
        seats = if (rules.teamPlay) {
            listOf(
                Seat(PlayerColor.RED, playerName, SeatType.LOCAL, HOST_ID, playerAvatar),
                aiSeat(PlayerColor.GREEN, 1),
                aiSeat(PlayerColor.YELLOW, 2),
                aiSeat(PlayerColor.BLUE, 3),
            )
        } else {
            listOf(
                Seat(PlayerColor.RED, playerName, SeatType.LOCAL, HOST_ID, playerAvatar),
                Seat(PlayerColor.GREEN),
                aiSeat(PlayerColor.YELLOW, 2),
                Seat(PlayerColor.BLUE),
            )
        }
        screen = Screen.LOBBY
    }

    fun resumeSavedMatch() {
        val saved = savedMatch ?: return
        leave()
        mode = Mode.LOCAL
        rules = saved.rules
        engine = GameEngine(saved.rules)
        gameSeats = saved.seats
        game = saved.state
        matchStatsRecorded = saved.state.phase == Phase.OVER
        undoStack.clear()
        canUndo = false
        screen = Screen.GAME
        startTurnTimer()
        runAutomation()
    }

    fun discardSavedMatch() {
        prefs.savedMatch = null
        savedMatch = null
    }

    /** Cycles a seat EMPTY -> LOCAL (human on this phone) -> AI -> EMPTY. Remote seats can't be cycled. */
    fun cycleSeat(index: Int) {
        if (mode == Mode.CLIENT) return
        if (swapSelection != null) {
            onSwapSeatClicked(index)
            return
        }
        val s = seats[index]
        if (s.type == SeatType.REMOTE) return
        val localAvatars = listOf(playerAvatar, "🌟", "🔥", "💎")
        val next = when (s.type) {
            SeatType.EMPTY -> s.copy(
                type = SeatType.LOCAL,
                name = localSeatName(index),
                owner = HOST_ID,
                avatar = localAvatars[index % localAvatars.size],
            )
            SeatType.LOCAL -> aiSeat(s.color, index)
            else -> Seat(s.color)
        }
        seats = seats.toMutableList().also { it[index] = next }
        if (mode == Mode.HOST) broadcastLobby()
    }

    /** Selects a seat to swap or swaps two seats' occupants while preserving board colour order. */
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
            if (mode == Mode.HOST) broadcastLobby()
        }
    }

    private fun localSeatName(index: Int): String {
        val hasMain = seats.anyIndexed { i, s -> i != index && s.type == SeatType.LOCAL && s.name == playerName }
        return if (!hasMain) playerName else "${str(R.string.player)} ${index + 1}"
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
        engine = GameEngine(rules)
        val state = engine.newGame(active.map { it.color }, active.map { it.name })
        gameSeats = active
        game = state
        matchStatsRecorded = false
        undoStack.clear()
        canUndo = false
        chatBubbles.clear()
        screen = Screen.GAME
        persistLocalMatchIfNeeded(state)
        if (mode == Mode.HOST) broadcast(Msg.Start(active, rules, state))
        startTurnTimer()
        runAutomation()
    }

    fun rematch() {
        if (mode == Mode.CLIENT) return
        seats = PlayerColor.entries.map { c -> gameSeats.firstOrNull { it.color == c } ?: Seat(c) }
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

    fun onRollClicked() {
        val g = game ?: return
        if (!isMyTurn || g.phase != Phase.ROLL) return
        if (mode == Mode.CLIENT) sendToHost(Msg.Roll) else applyRoll()
    }

    fun onTokenClicked(choice: MoveChoice) {
        val g = game ?: return
        if (!isMyTurn || g.phase != Phase.MOVE || choice !in g.movable) return
        if (mode == Mode.CLIENT) sendToHost(Msg.Move(choice)) else applyMove(choice, byHuman = true)
    }

    fun undoLastMove() {
        if (mode != Mode.LOCAL || undoStack.isEmpty()) return
        autoJob?.cancel()
        val prev = undoStack.removeLast()
        canUndo = undoStack.isNotEmpty()
        game = prev
        persistLocalMatchIfNeeded(prev)
        startTurnTimer()
    }

    // =================================================================== live chat & emoji reactions

    fun myActiveSeat(): Seat? {
        val g = game
        if (g != null && canControl(g.current)) return gameSeats.getOrNull(g.current)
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
        chatExpiryJobs[msg.senderColor] = viewModelScope.launch {
            delay(3200L)
            if (chatBubbles[msg.senderColor]?.id == bubble.id) {
                chatBubbles.remove(msg.senderColor)
            }
        }
    }

    // =================================================================== authoritative logic

    private fun applyRoll() {
        val g = game ?: return
        if (g.phase != Phase.ROLL) return
        setState(engine.roll(g, engine.rollDice()))
    }

    private fun applyMove(choice: MoveChoice, byHuman: Boolean = false) {
        val g = game ?: return
        if (g.phase != Phase.MOVE || choice !in g.movable) return
        if (byHuman && mode == Mode.LOCAL && g.movable.size > 1) {
            if (undoStack.size >= 5) undoStack.removeFirst()
            undoStack.addLast(g)
            canUndo = true
        }
        setState(engine.move(g, choice))
    }

    private fun setState(s: GameState) {
        val prevRollId = game?.rollId ?: 0
        val prevVersion = game?.version ?: -1
        game = s
        if (s.version != prevVersion) {
            playEventFeedback(s, rolledNow = s.rollId != prevRollId)
            maybeTriggerAiReaction(s)
        }
        persistLocalMatchIfNeeded(s)
        if (s.phase == Phase.OVER && !matchStatsRecorded) {
            matchStatsRecorded = true
            recordMatchStats(s)
        }
        if (mode == Mode.HOST) broadcast(Msg.State(gameSeats, s))
        startTurnTimer()
        runAutomation()
    }

    private fun playEventFeedback(s: GameState, rolledNow: Boolean) {
        when (s.lastEvent.type) {
            EventType.GAME_OVER -> sfx.playWinFanfare()
            EventType.CAPTURED -> sfx.playCapture()
            EventType.REACHED_HOME, EventType.PLAYER_FINISHED -> sfx.playHomeReach()
            EventType.RELEASED -> sfx.playRelease()
            EventType.THREE_SIXES -> sfx.playThreeSixes()
            EventType.NO_MOVE -> {
                if (rolledNow) sfx.playDiceRoll()
                sfx.playNoMove()
            }
            EventType.MOVED -> sfx.playMove()
            EventType.ROLLED -> if (rolledNow) sfx.playDiceRoll()
            EventType.NONE -> {}
        }
    }

    private fun maybeTriggerAiReaction(s: GameState) {
        if (mode != Mode.LOCAL) return
        val ev = s.lastEvent
        if (ev.type == EventType.CAPTURED && ev.player >= 0) {
            val actorSeat = gameSeats.getOrNull(ev.player)
            val victimSeat = gameSeats.getOrNull(ev.victim)
            if (actorSeat?.type == SeatType.AI) {
                showChatBubble(Msg.Chat(actorSeat.color, actorSeat.name, "🔥", ""))
            } else if (victimSeat?.type == SeatType.AI) {
                showChatBubble(Msg.Chat(victimSeat.color, victimSeat.name, "😱", ""))
            }
        }
    }

    private fun persistLocalMatchIfNeeded(s: GameState) {
        if (mode != Mode.LOCAL) return
        if (s.phase == Phase.OVER) {
            prefs.savedMatch = null
            savedMatch = null
        } else {
            val snapshot = SavedLocalMatch(seats = gameSeats, rules = rules, state = s)
            prefs.savedMatch = snapshot
            savedMatch = snapshot
        }
    }

    private fun recordMatchStats(s: GameState) {
        val myIndices = gameSeats.indices.filter { canControl(it) }
        if (myIndices.isEmpty()) return
        val primaryIdx = myIndices.first()
        val won = if (rules.teamPlay) {
            s.ranking.take(2).any { it in myIndices || s.players[it].color.teamId == s.players[primaryIdx].color.teamId }
        } else {
            s.ranking.firstOrNull() in myIndices
        }
        val myCaptures = myIndices.sumOf { s.players[it].captures }
        val mySixes = myIndices.sumOf { s.players[it].sixes }
        val cur = stats
        val newStreak = if (won) cur.currentStreak + 1 else 0
        val gainedXp = (if (won) 60 else 25) + myCaptures * 8 + mySixes * 3
        val updated = cur.copy(
            gamesPlayed = cur.gamesPlayed + 1,
            wins = cur.wins + if (won) 1 else 0,
            teamWins = cur.teamWins + if (won && rules.teamPlay) 1 else 0,
            totalCaptures = cur.totalCaptures + myCaptures,
            totalSixes = cur.totalSixes + mySixes,
            currentStreak = newStreak,
            bestStreak = maxOf(cur.bestStreak, newStreak),
            xp = cur.xp + gainedXp,
        )
        stats = updated
        prefs.stats = updated
    }

    // =================================================================== turn timer & automation

    private fun startTurnTimer() {
        timerJob?.cancel()
        val limitSec = rules.turnTimerSeconds
        val s = game
        if (limitSec <= 0 || s == null || s.phase == Phase.OVER) {
            turnTimeLeftFrac = 1f
            turnSecondsLeft = 0
            return
        }
        val trackedVersion = s.version
        val totalMs = limitSec * 1000L
        turnSecondsLeft = limitSec
        turnTimeLeftFrac = 1f
        timerJob = viewModelScope.launch {
            val start = System.currentTimeMillis()
            var lastWholeSec = limitSec
            while (isActive) {
                val elapsed = System.currentTimeMillis() - start
                val remMs = (totalMs - elapsed).coerceAtLeast(0L)
                turnTimeLeftFrac = (remMs.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)
                val wholeSec = ((remMs + 999L) / 1000L).toInt()
                if (wholeSec != lastWholeSec) {
                    lastWholeSec = wholeSec
                    turnSecondsLeft = wholeSec
                    if (wholeSec in 1..4 && isMyTurn) sfx.playTimerTick()
                }
                if (remMs <= 0L) break
                delay(100L)
            }
            if (mode != Mode.CLIENT && game?.version == trackedVersion) {
                val cur = game ?: return@launch
                if (cur.phase == Phase.ROLL) applyRoll()
                else if (cur.phase == Phase.MOVE && cur.movable.isNotEmpty()) {
                    applyMove(Ai.chooseMove(engine, cur, aiDifficulty))
                }
            }
        }
    }

    /** Plays computer turns and auto-moves only when all movable options are identical (same player & position). */
    private fun runAutomation() {
        autoJob?.cancel()
        if (mode == Mode.CLIENT) return
        val s = game ?: return
        if (s.phase == Phase.OVER) return
        val seat = gameSeats.getOrNull(s.current) ?: return
        val version = s.version
        val justRolled = s.phase == Phase.MOVE
        if (seat.type == SeatType.AI) {
            autoJob = viewModelScope.launch {
                delay(if (justRolled) MOVE_DELAY else ROLL_DELAY)
                if (game?.version != version) return@launch
                if (s.phase == Phase.ROLL) applyRoll() else applyMove(Ai.chooseMove(engine, s, aiDifficulty))
            }
        } else if (s.phase == Phase.MOVE && autoMove) {
            // Never auto-choose between own token and partner's token!
            val distinct = s.movable.map { it.player to s.players[it.player].tokens[it.token] }.distinct()
            if (distinct.size == 1) {
                autoJob = viewModelScope.launch {
                    delay(MOVE_DELAY)
                    if (game?.version != version) return@launch
                    applyMove(s.movable.first())
                }
            }
        }
    }

    // =================================================================== hosting

    fun startHosting(kind: TransportKind) {
        leave()
        mode = Mode.HOST
        transportKind = kind
        myClientId = HOST_ID
        seats = listOf(
            Seat(PlayerColor.RED, playerName, SeatType.LOCAL, HOST_ID, playerAvatar),
            Seat(PlayerColor.GREEN),
            Seat(PlayerColor.YELLOW),
            Seat(PlayerColor.BLUE),
        )
        screen = Screen.LOBBY
        hostInfo = ""
        acceptJob = viewModelScope.launch {
            val transport = try {
                withContext(Dispatchers.IO) {
                    when (kind) {
                        TransportKind.WIFI -> Lan.Host(getApplication(), playerName)
                        TransportKind.BLUETOOTH -> Bt.Host(getApplication())
                    }
                }
            } catch (e: Exception) {
                status = Status(R.string.host_failed, e.message ?: "")
                screen = Screen.HOME
                return@launch
            }
            hostTransport = transport
            hostInfo = transport.info
            while (isActive) {
                val link = try { transport.accept() } catch (e: Exception) { break }
                links += link
                connectedCount = links.size
                link.startReading(viewModelScope, { onHostMessage(link, it) }, { onLinkClosed(link) })
            }
        }
    }

    private suspend fun onHostMessage(link: Link, msg: Msg) {
        when (msg) {
            is Msg.Hello -> {
                if (msg.version != PROTOCOL_VERSION) { reject(link, REJECT_VERSION); return }
                if (game != null && screen == Screen.GAME) { reject(link, REJECT_STARTED); return }
                val idx = seats.indexOfFirst { it.type == SeatType.EMPTY }
                if (idx < 0) { reject(link, REJECT_FULL); return }
                link.clientId = "c${++clientCounter}"
                seats = seats.toMutableList().also {
                    it[idx] = Seat(
                        color = it[idx].color,
                        name = msg.name.take(16).ifBlank { "?" },
                        type = SeatType.REMOTE,
                        owner = link.clientId,
                        avatar = msg.avatar.ifBlank { "🎲" },
                    )
                }
                link.send(Msg.Welcome(link.clientId))
                status = Status(R.string.player_joined, msg.name)
                broadcastLobby()
            }
            is Msg.Roll -> {
                val g = game ?: return
                if (g.phase == Phase.ROLL && gameSeats[g.current].ownedBy(link.clientId)) applyRoll()
            }
            is Msg.Move -> {
                val g = game ?: return
                if (g.phase == Phase.MOVE && gameSeats[g.current].ownedBy(link.clientId)) applyMove(msg.choice)
            }
            is Msg.Chat -> {
                val ownedSeat = gameSeats.firstOrNull { it.ownedBy(link.clientId) } ?: seats.firstOrNull { it.ownedBy(link.clientId) }
                if (ownedSeat != null) {
                    val verified = msg.copy(senderColor = ownedSeat.color, senderName = ownedSeat.name)
                    showChatBubble(verified)
                    broadcast(verified)
                }
            }
            is Msg.Bye -> link.close()
            else -> {}
        }
    }

    private suspend fun reject(link: Link, reason: String) {
        link.send(Msg.Reject(reason))
        link.close()
    }

    private fun onLinkClosed(link: Link) {
        links.remove(link)
        connectedCount = links.size
        if (mode != Mode.HOST || link.clientId.isEmpty()) return
        val id = link.clientId
        val left = seats.firstOrNull { it.ownedBy(id) } ?: gameSeats.firstOrNull { it.ownedBy(id) }
        left?.let { status = Status(R.string.player_left, it.name) }
        seats = seats.map { if (it.ownedBy(id)) Seat(it.color) else it }
        if (game != null && screen == Screen.GAME) {
            gameSeats = gameSeats.map {
                if (it.ownedBy(id)) it.copy(type = SeatType.AI, owner = HOST_ID, name = "${it.name} (${str(R.string.computer)})", avatar = "🤖") else it
            }
            game?.let { setState(it) }
        } else {
            broadcastLobby()
        }
    }

    private fun Seat.ownedBy(clientId: String) = type == SeatType.REMOTE && owner == clientId

    private fun broadcastLobby() = broadcast(Msg.Lobby(seats, rules))

    private fun broadcast(msg: Msg) {
        val targets = links.filter { it.clientId.isNotEmpty() }
        viewModelScope.launch { targets.forEach { it.send(msg) } }
    }

    // =================================================================== joining

    fun startLanDiscovery() {
        if (lanDiscovery == null) {
            lanDiscovery = Lan.Discovery(getApplication()) { found ->
                viewModelScope.launch(Dispatchers.Main) {
                    if (foundLan.none { it.host == found.host }) foundLan += found
                }
            }
        }
        lanDiscovery?.start()
    }

    fun startBtScan() {
        if (btScanner == null) {
            btScanner = Bt.Scanner(getApplication()) { d ->
                if (foundBt.none { it.address == d.address }) foundBt += d
            }
        }
        foundBt.removeAll { !it.paired }
        Bt.pairedDevices(getApplication()).forEach { d -> if (foundBt.none { it.address == d.address }) foundBt += d }
        btScanner?.start()
    }

    fun hotspotGateway(): String? = Lan.gatewayAddress(getApplication())

    fun joinLan(host: String, port: Int = Lan.PORT) = join { Lan.connect(host.trim(), port) }

    fun joinBt(address: String) = join { Bt.connect(getApplication(), address) }

    private fun join(connect: suspend () -> Link) {
        if (connecting) return
        connecting = true
        stopDiscovery()
        viewModelScope.launch {
            val link = try {
                connect()
            } catch (e: Exception) {
                connecting = false
                status = Status(R.string.connect_failed, e.message ?: "")
                return@launch
            }
            connecting = false
            mode = Mode.CLIENT
            clientLink = link
            myClientId = ""
            seats = defaultSeats()
            screen = Screen.LOBBY
            link.startReading(viewModelScope, { onClientMessage(it) }, { onClientClosed(link) })
            link.send(Msg.Hello(name = playerName, avatar = playerAvatar))
        }
    }

    private fun onClientMessage(msg: Msg) {
        when (msg) {
            is Msg.Welcome -> myClientId = msg.clientId
            is Msg.Lobby -> { seats = msg.seats; rules = msg.rules; if (screen == Screen.GAME) screen = Screen.LOBBY }
            is Msg.Start -> {
                rules = msg.rules
                engine = GameEngine(msg.rules)
                gameSeats = msg.seats
                game = msg.state
                matchStatsRecorded = false
                chatBubbles.clear()
                if (screen != Screen.RULES) screen = Screen.GAME else screenBeforeRules = Screen.GAME
                startTurnTimer()
            }
            is Msg.State -> {
                val prevRollId = game?.rollId ?: 0
                val prevVer = game?.version ?: -1
                gameSeats = msg.seats
                game = msg.state
                if (msg.state.version != prevVer) {
                    playEventFeedback(msg.state, rolledNow = msg.state.rollId != prevRollId)
                }
                if (msg.state.phase == Phase.OVER && !matchStatsRecorded) {
                    matchStatsRecorded = true
                    recordMatchStats(msg.state)
                }
                startTurnTimer()
            }
            is Msg.Chat -> showChatBubble(msg)
            is Msg.Reject -> status = Status(
                when (msg.reason) {
                    REJECT_FULL -> R.string.reject_full
                    REJECT_STARTED -> R.string.reject_started
                    else -> R.string.reject_version
                },
            )
            is Msg.Bye -> status = Status(R.string.host_left)
            else -> {}
        }
    }

    private fun onClientClosed(link: Link) {
        if (clientLink !== link) return
        clientLink = null
        if (status == null) status = Status(R.string.disconnected)
        leave()
    }

    private fun sendToHost(msg: Msg) {
        val l = clientLink ?: return
        viewModelScope.launch { l.send(msg) }
    }

    fun stopDiscovery() {
        lanDiscovery?.stop()
        btScanner?.stop()
    }

    // =================================================================== teardown

    /** Leaves any game / lobby / connection and returns to the home screen. */
    fun leave() {
        autoJob?.cancel()
        timerJob?.cancel()
        acceptJob?.cancel()
        chatExpiryJobs.values.forEach { it.cancel() }
        chatExpiryJobs.clear()
        chatBubbles.clear()
        undoStack.clear()
        canUndo = false
        stopDiscovery()
        swapSelection = null
        val toClose = links.toList() + listOfNotNull(clientLink)
        links.clear()
        clientLink = null
        hostTransport?.close()
        hostTransport = null
        if (toClose.isNotEmpty()) {
            viewModelScope.launch {
                toClose.forEach { it.send(Msg.Bye); it.close() }
            }
        }
        connectedCount = 0
        connecting = false
        game = null
        gameSeats = emptyList()
        if (mode == Mode.CLIENT) rules = prefs.rules
        mode = Mode.LOCAL
        myClientId = HOST_ID
        screen = Screen.HOME
    }

    override fun onCleared() {
        leave()
        super.onCleared()
    }

    companion object {
        const val HOST_ID = "host"
        private const val REJECT_FULL = "full"
        private const val REJECT_STARTED = "started"
        private const val REJECT_VERSION = "version"
        private const val ROLL_DELAY = 750L
        private const val MOVE_DELAY = 820L
    }
}

private inline fun <T> List<T>.anyIndexed(predicate: (Int, T) -> Boolean): Boolean {
    forEachIndexed { i, t -> if (predicate(i, t)) return true }
    return false
}
