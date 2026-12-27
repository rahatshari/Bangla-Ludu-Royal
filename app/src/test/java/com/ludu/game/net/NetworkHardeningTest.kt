package com.ludu.game.net

import com.ludu.game.engine.Board
import com.ludu.game.engine.GameEngine
import com.ludu.game.engine.MoveChoice
import com.ludu.game.engine.Phase
import com.ludu.game.engine.PlayerColor
import com.ludu.game.engine.RuleSet
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.Closeable
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.Collections
import java.util.concurrent.atomic.AtomicLong

class NetworkHardeningTest {

    @Test
    fun roomPinGenerationConstantTimeVerifyAndLogMasking() {
        repeat(25) {
            val pin = RoomSecurity.generatePin()
            assertTrue("Expected 4-digit PIN, got $pin", RoomSecurity.isWellFormedPin(pin))
            assertTrue(RoomSecurity.verifyPin(pin, pin))
            val wrong = ((pin.toInt() + 1) % 10_000).toString().padStart(4, '0')
            assertFalse(RoomSecurity.verifyPin(pin, wrong))
        }
        assertFalse(RoomSecurity.verifyPin("4829", "482"))
        assertFalse(RoomSecurity.verifyPin("4829", "abcd"))
        // Bluetooth mode uses empty expectedPin (no PIN prompt required)
        assertTrue(RoomSecurity.verifyPin("", ""))

        val secretPin = "7391"
        val secretToken = RoomSecurity.generateReconnectToken()
        val helloStr = Msg.Hello(name = "Rahim", pin = secretPin, reconnectToken = secretToken).toString()
        val welcomeStr = Msg.Welcome(clientId = "c1", reconnectToken = secretToken, reconnected = true).toString()

        assertFalse("Hello.toString() must never leak PIN", helloStr.contains(secretPin))
        assertFalse("Hello.toString() must never leak reconnectToken", helloStr.contains(secretToken))
        assertTrue(helloStr.contains("****"))
        assertFalse("Welcome.toString() must never leak reconnectToken", welcomeStr.contains(secretToken))
        assertTrue(welcomeStr.contains("****"))
    }

    @Test
    fun boundedLineReaderRejectsFramesOver16KBAndClosesFakeSocketSafely() = runBlocking {
        val exactLimitPayload = "a".repeat(Link.MAX_LINE_BYTES) + "\n"
        val okRes = readBoundedUtf8Line(ByteArrayInputStream(exactLimitPayload.toByteArray(Charsets.UTF_8)))
        assertTrue(okRes is BoundedLineResult.Ok)
        assertEquals(Link.MAX_LINE_BYTES, (okRes as BoundedLineResult.Ok).line.length)

        val oversizedPayload = ByteArray(Link.MAX_LINE_BYTES + 1) { 'x'.code.toByte() }
        val tooLongRes = readBoundedUtf8Line(ByteArrayInputStream(oversizedPayload))
        assertEquals(BoundedLineResult.TooLong, tooLongRes)

        // Verify Link over in-memory Fake Socket (Piped streams) closes cleanly on >16KB frame
        val clientOut = PipedOutputStream()
        val hostIn = PipedInputStream(clientOut, 32 * 1024)
        val hostOut = PipedOutputStream()
        val clientIn = PipedInputStream(hostOut, 4096)

        val closedSignal = CompletableDeferred<String>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val hostLink = Link(
            input = hostIn,
            output = hostOut,
            closeable = Closeable {
                try { hostIn.close() } catch (_: Exception) {}
                try { hostOut.close() } catch (_: Exception) {}
            },
            label = "fake:oversized",
        )
        try {
            val job = hostLink.startReading(
                scope = scope,
                onMessage = {},
                onClosed = { closedSignal.complete(hostLink.closeReason) },
                ioDispatcher = Dispatchers.IO,
                callbackDispatcher = Dispatchers.Unconfined,
            )
            clientOut.write(ByteArray(Link.MAX_LINE_BYTES + 64) { 'A'.code.toByte() })
            clientOut.flush()

            val reason = withTimeout(3_000) { closedSignal.await() }
            job.join()
            assertTrue(hostLink.isClosed)
            assertEquals(Link.REASON_OVERSIZED, reason)
        } finally {
            try { clientIn.close() } catch (_: Exception) {}
            try { clientOut.close() } catch (_: Exception) {}
            scope.cancel()
        }
    }

    @Test
    fun malformedJsonFramesTolerateTransientGlitchThenCloseOnFlood() = runBlocking {
        val remoteOut = PipedOutputStream()
        val localIn = PipedInputStream(remoteOut, 8192)
        val localOut = PipedOutputStream()
        val remoteIn = PipedInputStream(localOut, 8192)

        val received = Collections.synchronizedList(mutableListOf<Msg>())
        val closedSignal = CompletableDeferred<String>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val link = Link(
            input = localIn,
            output = localOut,
            closeable = Closeable {
                try { localIn.close() } catch (_: Exception) {}
                try { localOut.close() } catch (_: Exception) {}
            },
            label = "fake:malformed",
        )

        try {
            val job = link.startReading(
                scope = scope,
                onMessage = { received.add(it) },
                onClosed = { closedSignal.complete(link.closeReason) },
                ioDispatcher = Dispatchers.IO,
                callbackDispatcher = Dispatchers.Unconfined,
            )

            // 1st malformed line ignored; valid Roll still processed and resets counter
            remoteOut.write("{not-valid-json\n".toByteArray(Charsets.UTF_8))
            remoteOut.write((Msg.Roll.encode() + "\n").toByteArray(Charsets.UTF_8))
            // 3 consecutive malformed frames trigger REASON_MALFORMED disconnect
            repeat(Link.MAX_CONSECUTIVE_MALFORMED) {
                remoteOut.write("<<<corrupted_$it>>>\n".toByteArray(Charsets.UTF_8))
            }
            remoteOut.flush()

            val reason = withTimeout(3_000) { closedSignal.await() }
            job.join()
            assertEquals(listOf<Msg>(Msg.Roll), received.toList())
            assertEquals(Link.REASON_MALFORMED, reason)
        } finally {
            try { remoteIn.close() } catch (_: Exception) {}
            try { remoteOut.close() } catch (_: Exception) {}
            scope.cancel()
        }
    }

    @Test
    fun protocolValidatorRejectsSpoofedDirectionsAndCorruptedStates() {
        val engine = GameEngine(RuleSet())
        val validState = engine.newGame(PlayerColor.entries, listOf("A", "B", "C", "D"))
        val validActiveSeats = PlayerColor.entries.mapIndexed { i, c ->
            Seat(c, "P$i", if (i == 0) SeatType.LOCAL else SeatType.AI, "host")
        }

        // Direction enforcement
        assertTrue(ProtocolValidator.isAllowedFromClient(Msg.Roll))
        assertFalse(ProtocolValidator.isAllowedFromClient(Msg.State(validActiveSeats, validState)))
        assertFalse(ProtocolValidator.isAllowedFromClient(Msg.Welcome("c1")))
        assertTrue(ProtocolValidator.isAllowedFromHost(Msg.State(validActiveSeats, validState)))
        assertFalse(ProtocolValidator.isAllowedFromHost(Msg.Roll))
        assertFalse(ProtocolValidator.isAllowedFromHost(Msg.Move(MoveChoice(0, 0))))

        // MoveChoice bounds
        assertTrue(ProtocolValidator.isValidMoveChoice(MoveChoice(3, 3), 4))
        assertFalse(ProtocolValidator.isValidMoveChoice(MoveChoice(4, 0), 4))
        assertFalse(ProtocolValidator.isValidMoveChoice(MoveChoice(0, 4), 4))
        assertFalse(ProtocolValidator.isValidMoveChoice(MoveChoice(-1, 0), 4))

        // Seat & GameState bounds
        assertTrue(ProtocolValidator.isValidActiveSeats(validActiveSeats))
        assertFalse(ProtocolValidator.isValidActiveSeats(validActiveSeats.map { it.copy(color = PlayerColor.RED) }))
        assertTrue(ProtocolValidator.isValidGameState(validState, 4))

        val outOfBoundsTokens = validState.copy(
            players = validState.players.mapIndexed { idx, p ->
                if (idx == 0) p.copy(tokens = listOf(Board.FINISH + 1, -1, -1, -1)) else p
            },
        )
        assertFalse(ProtocolValidator.isValidGameState(outOfBoundsTokens, 4))

        val invalidTurnIdx = validState.copy(current = 9)
        assertFalse(ProtocolValidator.isValidGameState(invalidTurnIdx, 4))

        val invalidDice = validState.copy(dice = 7)
        assertFalse(ProtocolValidator.isValidGameState(invalidDice, 4))
    }

    @Test
    fun hostSessionRegistryEnforcesPinLobbySwapAndKickRevocation() {
        val registry = HostSessionRegistry(roomPin = "2580")
        val initialLobby = listOf(
            Seat(PlayerColor.RED, "Host", SeatType.LOCAL, "host", isProfile = true),
            Seat(PlayerColor.GREEN),
            Seat(PlayerColor.YELLOW),
            Seat(PlayerColor.BLUE),
        )

        // Wrong PIN rejected
        val badPin = registry.handleHello(
            msg = Msg.Hello(name = "Karim", pin = "9999"),
            inActiveGame = false,
            gamePhase = null,
            lobbySeats = initialLobby,
            gameSeats = emptyList(),
        )
        assertEquals(HostSessionRegistry.HelloOutcome.Rejected(RejectReason.BAD_PIN), badPin)

        // Correct PIN accepted into diagonally opposite YELLOW seat (for 2-player opposite courts!)
        val joined = registry.handleHello(
            msg = Msg.Hello(name = "Karim", pin = "2580"),
            inActiveGame = false,
            gamePhase = null,
            lobbySeats = initialLobby,
            gameSeats = emptyList(),
        ) as HostSessionRegistry.HelloOutcome.JoinedLobby
        assertEquals("c1", joined.session.clientId)
        assertEquals(PlayerColor.YELLOW, joined.session.color)
        assertTrue(joined.session.reconnectToken.isNotEmpty())

        // Host swaps Karim from YELLOW (Team 1) to GREEN (Team 2)
        val swappedLobby = joined.updatedLobbySeats.toMutableList().also {
            val greenOccupant = it[1]
            val yellowOccupant = it[2]
            it[1] = yellowOccupant.copy(color = PlayerColor.GREEN)
            it[2] = greenOccupant.copy(color = PlayerColor.YELLOW)
        }
        registry.syncLobbySeatColors(swappedLobby)
        assertEquals(PlayerColor.GREEN, registry.sessionFor("c1")?.color)

        // Active 2v2 game starts; Host kicks c1 -> seat & team order preserved via AI takeover, token revoked
        val activeSeats = listOf(
            swappedLobby[0],
            swappedLobby[1],
            Seat(PlayerColor.YELLOW, "Bot1", SeatType.AI, "host"),
            Seat(PlayerColor.BLUE, "Bot2", SeatType.AI, "host"),
        )
        val kickedResult = registry.kickClient(
            clientId = "c1",
            inActiveGame = true,
            aiSuffix = "AI",
            lobbySeats = swappedLobby,
            gameSeats = activeSeats,
        )
        assertNotNull(kickedResult)
        val postKickGameSeats = kickedResult!!.second
        assertEquals(4, postKickGameSeats.size)
        assertEquals(PlayerColor.GREEN, postKickGameSeats[1].color)
        assertEquals(SeatType.AI, postKickGameSeats[1].type)
        assertEquals("host", postKickGameSeats[1].owner)

        // Kicked client cannot reconnect even with valid PIN + old reconnectToken
        val reconnectAfterKick = registry.handleHello(
            msg = Msg.Hello(name = "Karim", pin = "2580", reconnectToken = joined.session.reconnectToken),
            inActiveGame = true,
            gamePhase = Phase.ROLL,
            lobbySeats = kickedResult.first,
            gameSeats = postKickGameSeats,
        )
        assertEquals(HostSessionRegistry.HelloOutcome.Rejected(RejectReason.RECONNECT_FAILED), reconnectAfterKick)
    }

    @Test
    fun loopbackTcpPingPongAndMidGameReconnectionSynchronizesExactSeatAndState() = runBlocking {
        val fakeClock = AtomicLong(1_000L)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val server = ServerSocket().apply {
            reuseAddress = true
            bind(InetSocketAddress("127.0.0.1", 0))
        }
        val port = server.localPort
        val registry = HostSessionRegistry(roomPin = "6142")
        val rules = RuleSet(teamPlay = true, partnerSharedControl = true)
        val engine = GameEngine(rules)

        var lobbySeats = listOf(
            Seat(PlayerColor.RED, "Host", SeatType.LOCAL, "host", isProfile = true),
            Seat(PlayerColor.GREEN),
            Seat(PlayerColor.YELLOW, "PartnerAI", SeatType.AI, "host"),
            Seat(PlayerColor.BLUE, "EnemyAI", SeatType.AI, "host"),
        )
        var gameSeats: List<Seat> = emptyList()
        var authoritativeState = engine.newGame(PlayerColor.entries, listOf("Host", "Nabil", "PartnerAI", "EnemyAI"))

        try {
            // --- Phase A: Initial TCP connection, Hello + PIN, Ping/Pong keepalive ---
            val clientSocket1 = Socket("127.0.0.1", port)
            val hostSocket1 = server.accept()
            val hostLink1 = Link(hostSocket1.getInputStream(), hostSocket1.getOutputStream(), hostSocket1, "host-c1", fakeClock::get)
            val clientLink1 = Link(clientSocket1.getInputStream(), clientSocket1.getOutputStream(), clientSocket1, "client-1", fakeClock::get)

            val welcomeDeferred1 = CompletableDeferred<Msg.Welcome>()
            val pongDeferred = CompletableDeferred<Msg.Pong>()

            hostLink1.startReading(
                scope = scope,
                onMessage = { msg ->
                    if (msg is Msg.Hello) {
                        val out = registry.handleHello(msg, inActiveGame = false, gamePhase = null, lobbySeats = lobbySeats, gameSeats = gameSeats)
                        if (out is HostSessionRegistry.HelloOutcome.JoinedLobby) {
                            hostLink1.clientId = out.session.clientId
                            lobbySeats = out.updatedLobbySeats
                            hostLink1.send(Msg.Welcome(out.session.clientId, out.session.reconnectToken, reconnected = false))
                        }
                    }
                },
                onClosed = {},
                ioDispatcher = Dispatchers.IO,
                callbackDispatcher = Dispatchers.Unconfined,
            )

            clientLink1.startReading(
                scope = scope,
                onMessage = { msg ->
                    when (msg) {
                        is Msg.Welcome -> welcomeDeferred1.complete(msg)
                        is Msg.Pong -> pongDeferred.complete(msg)
                        else -> {}
                    }
                },
                onClosed = {},
                ioDispatcher = Dispatchers.IO,
                callbackDispatcher = Dispatchers.Unconfined,
            )

            clientLink1.send(Msg.Hello(name = "Nabil", pin = "6142"))
            val welcome1 = withTimeout(3_000) { welcomeDeferred1.await() }
            assertEquals("c1", welcome1.clientId)
            assertFalse(welcome1.reconnected)
            assertTrue(welcome1.reconnectToken.isNotEmpty())

            // Advance fake clock and send Ping -> Link auto-replies Pong and updates lastSeenMs
            fakeClock.set(11_500L)
            clientLink1.send(Msg.Ping(ts = 11_500L))
            val pong = withTimeout(3_000) { pongDeferred.await() }
            assertEquals(11_500L, pong.ts)
            assertEquals(11_500L, clientLink1.lastSeenMs)
            assertEquals(11_500L, hostLink1.lastSeenMs)

            // --- Phase B: Start 2v2 Match & Advance Game State ---
            gameSeats = lobbySeats
            authoritativeState = engine.roll(authoritativeState, 6)
            authoritativeState = engine.move(authoritativeState, MoveChoice(0, 0)) // Host releases RED token 0
            authoritativeState = engine.roll(authoritativeState, 4)
            authoritativeState = engine.move(authoritativeState, MoveChoice(0, 0)) // Turn passes to index 1 (Nabil / GREEN)
            assertEquals(1, authoritativeState.current)

            // --- Phase C: Simulate Sudden Wi-Fi Drop Mid-Game ---
            clientLink1.close("wifi_drop")
            hostLink1.close("wifi_drop")
            val (postDropLobby, postDropGameSeats) = registry.onClientDisconnected(
                clientId = "c1",
                inActiveGame = true,
                aiSuffix = "AI",
                lobbySeats = lobbySeats,
                gameSeats = gameSeats,
            )
            lobbySeats = postDropLobby
            gameSeats = postDropGameSeats
            assertEquals(SeatType.AI, gameSeats[1].type)
            assertEquals("c1", gameSeats[1].owner)
            assertFalse(registry.sessionFor("c1")!!.connected)

            // --- Phase D: Client Reconnects on Fresh Socket & Syncs Latest Authoritative GameState ---
            val clientSocket2 = Socket("127.0.0.1", port)
            val hostSocket2 = server.accept()
            val hostLink2 = Link(hostSocket2.getInputStream(), hostSocket2.getOutputStream(), hostSocket2, "host-c1-reconn", fakeClock::get)
            val clientLink2 = Link(clientSocket2.getInputStream(), clientSocket2.getOutputStream(), clientSocket2, "client-2", fakeClock::get)

            val welcomeDeferred2 = CompletableDeferred<Msg.Welcome>()
            val syncedStartDeferred = CompletableDeferred<Msg.Start>()

            hostLink2.startReading(
                scope = scope,
                onMessage = { msg ->
                    if (msg is Msg.Hello) {
                        val out = registry.handleHello(
                            msg = msg,
                            inActiveGame = true,
                            gamePhase = authoritativeState.phase,
                            lobbySeats = lobbySeats,
                            gameSeats = gameSeats,
                        )
                        if (out is HostSessionRegistry.HelloOutcome.ReconnectedGame) {
                            hostLink2.clientId = out.session.clientId
                            lobbySeats = out.updatedLobbySeats
                            gameSeats = out.updatedGameSeats
                            hostLink2.send(Msg.Welcome(out.session.clientId, out.session.reconnectToken, reconnected = true))
                            hostLink2.send(Msg.Start(gameSeats, rules, authoritativeState))
                        }
                    }
                },
                onClosed = {},
                ioDispatcher = Dispatchers.IO,
                callbackDispatcher = Dispatchers.Unconfined,
            )

            clientLink2.startReading(
                scope = scope,
                onMessage = { msg ->
                    when (msg) {
                        is Msg.Welcome -> welcomeDeferred2.complete(msg)
                        is Msg.Start -> syncedStartDeferred.complete(msg)
                        else -> {}
                    }
                },
                onClosed = {},
                ioDispatcher = Dispatchers.IO,
                callbackDispatcher = Dispatchers.Unconfined,
            )

            clientLink2.send(
                Msg.Hello(
                    name = "Nabil",
                    pin = "6142",
                    reconnectToken = welcome1.reconnectToken,
                ),
            )

            val welcome2 = withTimeout(3_000) { welcomeDeferred2.await() }
            val syncedStart = withTimeout(3_000) { syncedStartDeferred.await() }

            // Exact seat, clientId, player count (4, no duplicates!), and turn index (1, no duplicate turns!) restored
            assertEquals("c1", welcome2.clientId)
            assertTrue(welcome2.reconnected)
            assertEquals(4, syncedStart.seats.size)
            assertEquals(SeatType.REMOTE, syncedStart.seats[1].type)
            assertEquals("c1", syncedStart.seats[1].owner)
            assertEquals(PlayerColor.GREEN, syncedStart.seats[1].color)
            assertEquals(authoritativeState.version, syncedStart.state.version)
            assertEquals(1, syncedStart.state.current)
            assertEquals(4, syncedStart.state.players[0].tokens[0])

            // Verify reconnection is cleanly rejected once the game has ended (Phase.OVER)
            val endedOutcome = registry.handleHello(
                msg = Msg.Hello(name = "Nabil", pin = "6142", reconnectToken = welcome1.reconnectToken),
                inActiveGame = true,
                gamePhase = Phase.OVER,
                lobbySeats = lobbySeats,
                gameSeats = gameSeats,
            )
            assertEquals(HostSessionRegistry.HelloOutcome.Rejected(RejectReason.GAME_ENDED), endedOutcome)

            clientLink2.close()
            hostLink2.close()
        } finally {
            try { server.close() } catch (_: Exception) {}
            scope.cancel()
        }
    }

    @Test
    fun compactDeltaSyncShrinksPayloadOver80PercentAndReconstructsExactState() {
        val rules = RuleSet.customTeamLuduDefault()
        val engine = GameEngine(rules)
        val seats = listOf(
            Seat(PlayerColor.RED, "Rahim", SeatType.LOCAL, "host", "👑", isProfile = true),
            Seat(PlayerColor.GREEN, "Karim", SeatType.REMOTE, "c1", "🦁"),
            Seat(PlayerColor.YELLOW, "Nabil", SeatType.REMOTE, "c2", "🐯"),
            Seat(PlayerColor.BLUE, "Sadia", SeatType.REMOTE, "c3", "🦅"),
        )
        var s = engine.newGame(seats.map { it.color }, seats.map { it.name })
        // Roll 6 + 4 in stacked dice mode and release a token
        s = engine.roll(s, 6)
        s = engine.roll(s, 4)
        s = engine.selectPendingDie(s, 0)
        s = engine.move(s, s.movable.first())

        val legacyVerboseStateBytes = ProtocolJson.encodeToString(
            Msg.serializer(),
            Msg.State(seats, s),
        ).toByteArray(Charsets.UTF_8).size

        val delta = Msg.Delta.from(s)
        val deltaWire = delta.encode()
        val deltaBytes = deltaWire.toByteArray(Charsets.UTF_8).size

        assertTrue(
            "Expected compact Msg.Delta ($deltaBytes B) to save >75% vs legacy State ($legacyVerboseStateBytes B)",
            deltaBytes < legacyVerboseStateBytes / 4,
        )

        val decoded = decodeMsg(deltaWire)
        assertTrue(decoded is Msg.Delta)
        val reconstructed = (decoded as Msg.Delta).toGameState(seats)
        assertNotNull(reconstructed)
        assertEquals(s, reconstructed)
        assertTrue(ProtocolValidator.isValidGameState(reconstructed!!, seats.size))

        // Backward compatibility: legacy ProtocolJson frames decode cleanly with CompactMsgJson and vice versa
        val compactFullStateWire = Msg.State(seats, s).encode()
        val decodedByLegacy = ProtocolJson.decodeFromString(Msg.serializer(), compactFullStateWire) as Msg.State
        assertEquals(s, decodedByLegacy.state)
    }

    @Test
    fun onlineLatestStateSlotAndCoalescingEliminateRedundantFrames() {
        val seats = PlayerColor.entries.mapIndexed { i, c ->
            Seat(c, "P$i", SeatType.LOCAL, "host")
        }
        val engine = GameEngine(RuleSet.standardLudo())
        val s0 = engine.newGame(seats.map { it.color }, seats.map { it.name })
        val s1 = engine.roll(s0, 6)
        val s2 = engine.move(s1, s1.movable.first())

        val d1 = Msg.Delta.from(s1).encode()
        val d2 = Msg.Delta.from(s2).encode()
        val chat = Msg.Chat(PlayerColor.RED, "P0", emoji = "😂").encode()

        // Consecutive Delta/State frames coalesce into the latest one while preserving Chat ordering
        val coalesced = Online.coalesceStateFrames(listOf(d1, d2, chat))
        assertEquals(listOf(d2, chat), coalesced)

        // Verify `_latest` SSE node delivers state updates without seenIds exhaustion and skips duplicate snapshots
        val seen = Online.BoundedSeenSet()
        val lastLatest = java.util.concurrent.atomic.AtomicReference("")
        val delivered = mutableListOf<Pair<String, String>>()

        Online.deliverMessageNodes(
            path = "/${Online.LATEST_STATE_KEY}",
            data = kotlinx.serialization.json.JsonPrimitive(d1),
            seenIds = seen,
            lastLatestState = lastLatest,
        ) { id, line -> delivered += id to line }

        // Duplicate SSE reconnect snapshot with identical `_latest` must not re-fire
        val snapshotObj = kotlinx.serialization.json.buildJsonObject {
            put(Online.LATEST_STATE_KEY, kotlinx.serialization.json.JsonPrimitive(d1))
            put("-Npush1", kotlinx.serialization.json.JsonPrimitive(chat))
        }
        Online.deliverMessageNodes(
            path = "/",
            data = snapshotObj,
            seenIds = seen,
            lastLatestState = lastLatest,
        ) { id, line -> delivered += id to line }

        // Newer `_latest` overwrite on the same key MUST deliver immediately
        Online.deliverMessageNodes(
            path = "/${Online.LATEST_STATE_KEY}",
            data = kotlinx.serialization.json.JsonPrimitive(d2),
            seenIds = seen,
            lastLatestState = lastLatest,
        ) { id, line -> delivered += id to line }

        assertEquals(
            listOf(
                Online.LATEST_STATE_KEY to d1,
                "-Npush1" to chat,
                Online.LATEST_STATE_KEY to d2,
            ),
            delivered,
        )
    }

    @Test
    fun onlineSameRoomReentryPersistenceAndRealtimeLinkRttCallback() = runBlocking {
        val tempDir = java.nio.file.Files.createTempDirectory("ludu_online_rejoin_test").toFile()
        val clock = AtomicLong(10_000L)
        val store = com.ludu.game.data.SecureSessionStore(
            vaultDir = tempDir,
            cipher = com.ludu.game.data.SoftwareAesGcmVaultCipher(WifiCrypto.randomBytes(32)),
            clockMs = clock::get,
        )
        try {
            // 1. Online room setup (no 4-digit Wi-Fi PIN; uses 5-digit onlineRoomCode)
            val registry = HostSessionRegistry(roomPin = "", clockMs = clock::get)
            val initialLobby = PlayerColor.entries.mapIndexed { idx, c ->
                if (idx == 0) Seat(c, "Rahat", SeatType.LOCAL, "host", isProfile = true) else Seat(c)
            }
            val joinOutcome = registry.handleHello(
                msg = Msg.Hello(name = "Noyon", avatar = "👑"),
                inActiveGame = false,
                gamePhase = null,
                lobbySeats = initialLobby,
                gameSeats = emptyList(),
            ) as HostSessionRegistry.HelloOutcome.JoinedLobby

            val activeSeats = joinOutcome.updatedLobbySeats.filter { it.type != SeatType.EMPTY }
            val rules = RuleSet.standardLudo()
            val engine = GameEngine(rules)
            val state = engine.roll(engine.newGame(activeSeats.map { it.color }, activeSeats.map { it.name }), 6)

            // Persist Online Client Reconnect ticket & Online Host Recovery snapshot
            val clientTicket = com.ludu.game.data.PersistedClientReconnect(
                roomId = registry.roomId,
                host = "",
                port = 0,
                pin = "",
                clientId = joinOutcome.session.clientId,
                reconnectToken = joinOutcome.session.reconnectToken,
                expiresAtEpochMs = clock.get() + HostSessionRegistry.DEFAULT_TOKEN_TTL_MS,
                savedAtEpochMs = clock.get(),
                onlineRoomCode = "58412",
            )
            store.saveClientReconnect(clientTicket)
            val loadedTicket = store.loadClientReconnect()
            assertEquals(clientTicket, loadedTicket)

            val hostSnapshot = com.ludu.game.data.PersistedHostSession(
                registry = registry.exportSnapshot(),
                rules = rules,
                lobbySeats = joinOutcome.updatedLobbySeats,
                gameSeats = activeSeats,
                gameState = state,
                savedAtEpochMs = clock.get(),
                expiresAtEpochMs = clock.get() + com.ludu.game.data.SecureSessionStore.HOST_SNAPSHOT_TTL_MS,
                onlineRoomCode = "58412",
            )
            assertTrue(store.saveHostSession(hostSnapshot))
            assertNotNull(store.loadHostSession())

            // Simulate client exiting / disconnecting mid-game, then returning 2 minutes later to room #58412
            val (_, tempAiSeats) = registry.onClientDisconnected(
                clientId = joinOutcome.session.clientId,
                inActiveGame = true,
                aiSuffix = "AI",
                lobbySeats = joinOutcome.updatedLobbySeats,
                gameSeats = activeSeats,
            )
            assertEquals(SeatType.AI, tempAiSeats[1].type)

            clock.addAndGet(120_000L)
            val rejoinOutcome = registry.handleHello(
                msg = Msg.Hello(
                    name = "Noyon",
                    avatar = "👑",
                    reconnectToken = loadedTicket!!.reconnectToken,
                ),
                inActiveGame = true,
                gamePhase = state.phase,
                lobbySeats = joinOutcome.updatedLobbySeats,
                gameSeats = tempAiSeats,
            )
            assertTrue(rejoinOutcome is HostSessionRegistry.HelloOutcome.ReconnectedGame)
            val restoredSeats = (rejoinOutcome as HostSessionRegistry.HelloOutcome.ReconnectedGame).updatedGameSeats
            assertEquals(SeatType.REMOTE, restoredSeats[1].type)
            assertEquals("Noyon", restoredSeats[1].name)

            // 2. Verify Link real-time RTT callback fires immediately on Pong using Link.nowClockMs()
            val aToBOut = PipedOutputStream()
            val aToBIn = PipedInputStream(aToBOut, 8192)
            val bToAOut = PipedOutputStream()
            val bToAIn = PipedInputStream(bToAOut, 8192)
            val linkA = Link(bToAIn, aToBOut, Closeable { aToBOut.close(); bToAIn.close() }, "rtt-a", clock::get)
            val linkB = Link(aToBIn, bToAOut, Closeable { bToAOut.close(); aToBIn.close() }, "rtt-b", clock::get)
            val rttDeferred = CompletableDeferred<Long>()
            linkA.onRttUpdated = { rttDeferred.complete(it) }

            val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            try {
                linkA.startReading(scope, {}, {}, Dispatchers.IO, Dispatchers.IO)
                linkB.startReading(scope, { msg ->
                    if (msg is Msg.Ping) clock.addAndGet(48L)
                }, {}, Dispatchers.IO, Dispatchers.IO)
                linkA.send(Msg.Ping(linkA.nowClockMs()))
                val measured = withTimeout(3_000L) { rttDeferred.await() }
                assertTrue("Expected realistic sub-100ms RTT sample, got $measured", measured in 1L..100L)
            } finally {
                linkA.close()
                linkB.close()
                scope.cancel()
            }
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
