package com.ludu.game.net

import com.ludu.game.data.PersistedClientReconnect
import com.ludu.game.data.PersistedHostSession
import com.ludu.game.data.SecureSessionStore
import com.ludu.game.data.SoftwareAesGcmVaultCipher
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
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.Closeable
import java.io.File
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.file.Files
import java.security.GeneralSecurityException
import java.util.Collections
import java.util.concurrent.atomic.AtomicLong

class Phase4SecurityTest {

    @Test
    fun hkdfPbkdf2AndEcdhSessionKeysAreDistinctFromPinAndMaskLogs() {
        val clientA = WifiHandshake.newParticipant(WifiHandshake.CLIENT_PARTICIPANT_ID, "4826".toCharArray())
        val hostA = WifiHandshake.newParticipant(WifiHandshake.HOST_PARTICIPANT_ID, "4826".toCharArray())

        val c1A = clientA.createRound1PayloadToSend()
        val h1A = hostA.createRound1PayloadToSend()
        clientA.validateRound1PayloadReceived(h1A)
        hostA.validateRound1PayloadReceived(c1A)

        val c2A = clientA.createRound2PayloadToSend()
        val h2A = hostA.createRound2PayloadToSend()
        clientA.validateRound2PayloadReceived(h2A)
        hostA.validateRound2PayloadReceived(c2A)

        val secretClientA = clientA.calculateKeyingMaterial()
        val secretHostA = hostA.calculateKeyingMaterial()
        assertEquals("J-PAKE shared 3072-bit keying material must match", secretClientA, secretHostA)

        val cNonce = WifiCrypto.randomBytes(16)
        val hNonce = WifiCrypto.randomBytes(16)
        val matA = WifiCrypto.deriveDirectionalKeysFromJpake(secretClientA, cNonce, hNonce, "transcript-A".toByteArray())

        // Directional keys & IV salts must never collide
        assertFalse(matA.c2hKey.contentEquals(matA.h2cKey))
        assertFalse(matA.c2hIvSalt.contentEquals(matA.h2cIvSalt))

        // Same 4-digit PIN on a fresh J-PAKE exchange MUST produce completely different session keys (Forward Secrecy)
        val clientB = WifiHandshake.newParticipant(WifiHandshake.CLIENT_PARTICIPANT_ID, "4826".toCharArray())
        val hostB = WifiHandshake.newParticipant(WifiHandshake.HOST_PARTICIPANT_ID, "4826".toCharArray())
        val c1B = clientB.createRound1PayloadToSend()
        val h1B = hostB.createRound1PayloadToSend()
        clientB.validateRound1PayloadReceived(h1B)
        hostB.validateRound1PayloadReceived(c1B)
        val c2B = clientB.createRound2PayloadToSend()
        val h2B = hostB.createRound2PayloadToSend()
        clientB.validateRound2PayloadReceived(h2B)
        hostB.validateRound2PayloadReceived(c2B)
        val secretB = clientB.calculateKeyingMaterial()
        val matB = WifiCrypto.deriveDirectionalKeysFromJpake(secretB, cNonce, hNonce, "transcript-A".toByteArray())

        assertNotEquals("J-PAKE keying material must be ephemeral per session", secretClientA, secretB)
        assertFalse("Session key must depend on ephemeral J-PAKE exponents, never PIN alone", matA.c2hKey.contentEquals(matB.c2hKey))

        // Sensitive strings must be masked
        val (cCipher, _) = AesGcmSessionCipher.createPairForTest("7392")
        assertFalse(cCipher.toString().contains("7392"))
        assertFalse(matA.toString().contains("4826"))
    }

    @Test
    fun invalidPlaintextAndMalformedEncryptedMessagesAreRejectedImmediately() = runBlocking {
        val (_, hostCipher) = AesGcmSessionCipher.createPairForTest("1945")

        // Plaintext JSON injected into an encrypted session must throw GeneralSecurityException
        try {
            hostCipher.decryptFrame(Msg.Roll.encode())
            fail("Plaintext frame must be rejected by AesGcmSessionCipher")
        } catch (_: GeneralSecurityException) {
            // Expected
        }

        // Verify encrypted Link closes immediately on first unencrypted/invalid frame with REASON_SECURITY
        val attackerOut = PipedOutputStream()
        val hostIn = PipedInputStream(attackerOut, 8192)
        val hostOut = PipedOutputStream()
        val attackerIn = PipedInputStream(hostOut, 8192)

        val received = Collections.synchronizedList(mutableListOf<Msg>())
        val closedReason = CompletableDeferred<String>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val (_, linkHostCipher) = AesGcmSessionCipher.createPairForTest("1945")
        val hostLink = Link(
            input = hostIn,
            output = hostOut,
            closeable = Closeable {
                runCatching { hostIn.close() }
                runCatching { hostOut.close() }
            },
            label = "fake:enc-invalid",
            sessionCipher = linkHostCipher,
        )

        try {
            val job = hostLink.startReading(
                scope = scope,
                onMessage = { received.add(it) },
                onClosed = { closedReason.complete(hostLink.closeReason) },
                ioDispatcher = Dispatchers.IO,
                callbackDispatcher = Dispatchers.Unconfined,
            )
            attackerOut.write((Msg.Roll.encode() + "\n").toByteArray(Charsets.UTF_8))
            attackerOut.flush()

            val reason = withTimeout(3_000) { closedReason.await() }
            job.join()
            assertTrue(received.isEmpty())
            assertEquals(Link.REASON_SECURITY, reason)
        } finally {
            runCatching { attackerIn.close() }
            runCatching { attackerOut.close() }
            scope.cancel()
        }
    }

    @Test
    fun modifiedCiphertextAndTamperedSequenceNumberFailGcmAuthentication() = runBlocking {
        val (clientCipher, hostCipher) = AesGcmSessionCipher.createPairForTest("8264")
        val validWire = clientCipher.encryptFrame(Msg.Move(MoveChoice(0, 1)).encode())

        // 1. Flip a character inside the Base64 ciphertext/tag payload
        val decodedEnvelope = ProtocolJson.decodeFromString(EncryptedFrame.serializer(), validWire)
        val rawBytes = Base64Codec.decode(decodedEnvelope.c)
        rawBytes[0] = (rawBytes[0].toInt() xor 0x01).toByte()
        val tamperedWire = ProtocolJson.encodeToString(
            EncryptedFrame.serializer(),
            decodedEnvelope.copy(c = Base64Codec.encode(rawBytes)),
        )

        try {
            hostCipher.decryptFrame(tamperedWire)
            fail("Modified ciphertext must fail AES-GCM tag verification")
        } catch (_: GeneralSecurityException) {
            // Expected
        }

        // 2. Verify untouched original frame STILL decrypts cleanly if sequence counter did not advance on failure,
        // and that tampering with AAD-bound sequence header fails authentication
        val recoveredPlain = hostCipher.decryptFrame(validWire)
        assertEquals(Msg.Move(MoveChoice(0, 1)), decodeMsg(recoveredPlain))

        val secondWire = clientCipher.encryptFrame(Msg.Roll.encode())
        val secondEnv = ProtocolJson.decodeFromString(EncryptedFrame.serializer(), secondWire)
        val forgedSeqWire = ProtocolJson.encodeToString(
            EncryptedFrame.serializer(),
            secondEnv.copy(s = 99L),
        )
        try {
            hostCipher.decryptFrame(forgedSeqWire)
            fail("Tampered sequence number must be rejected")
        } catch (_: GeneralSecurityException) {
            // Expected
        }
    }

    @Test
    fun replayOutOfOrderAndReflectionAttacksAreRejected() {
        val (clientCipher, hostCipher) = AesGcmSessionCipher.createPairForTest("5510")

        val frame0 = clientCipher.encryptFrame(Msg.Roll.encode())
        val frame1 = clientCipher.encryptFrame(Msg.Move(MoveChoice(0, 0)).encode())

        // Cross-direction reflection: feeding client's C2H frame back into client's H2C decryptor must fail
        try {
            clientCipher.decryptFrame(frame0)
            fail("Cross-direction reflection must fail directional key & AAD authentication")
        } catch (_: GeneralSecurityException) {
            // Expected
        }

        // First delivery of frame0 succeeds
        assertEquals(Msg.Roll, decodeMsg(hostCipher.decryptFrame(frame0)))

        // Replaying frame0 a second time must be rejected immediately
        try {
            hostCipher.decryptFrame(frame0)
            fail("Replayed encrypted frame must be rejected")
        } catch (_: GeneralSecurityException) {
            // Expected
        }

        // Next monotonic frame1 succeeds
        assertEquals(Msg.Move(MoveChoice(0, 0)), decodeMsg(hostCipher.decryptFrame(frame1)))

        // Skipping frame2 and delivering frame3 out-of-order must be rejected
        clientCipher.encryptFrame(Msg.Roll.encode()) // frame2 dropped
        val frame3 = clientCipher.encryptFrame(Msg.Roll.encode())
        try {
            hostCipher.decryptFrame(frame3)
            fail("Out-of-order frame skip must be rejected")
        } catch (_: GeneralSecurityException) {
            // Expected
        }
    }

    @Test
    fun oversizedEncryptedFrameAndUnexpectedProtocolMessageAreBlocked() = runBlocking {
        val (clientCipher, hostCipher) = AesGcmSessionCipher.createPairForTest("3030")
        val remoteOut = PipedOutputStream()
        val hostIn = PipedInputStream(remoteOut, 32 * 1024)
        val hostOut = PipedOutputStream()
        val remoteIn = PipedInputStream(hostOut, 8192)

        val closedSignal = CompletableDeferred<String>()
        val received = Collections.synchronizedList(mutableListOf<Msg>())
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val hostLink = Link(
            input = hostIn,
            output = hostOut,
            closeable = Closeable {
                runCatching { hostIn.close() }
                runCatching { hostOut.close() }
            },
            label = "fake:enc-oversized",
            sessionCipher = hostCipher,
        )

        try {
            val job = hostLink.startReading(
                scope = scope,
                onMessage = { msg ->
                    if (!ProtocolValidator.isAllowedFromClient(msg)) {
                        hostLink.close("unexpected_msg")
                    } else {
                        received.add(msg)
                    }
                },
                onClosed = { closedSignal.complete(hostLink.closeReason) },
                ioDispatcher = Dispatchers.IO,
                callbackDispatcher = Dispatchers.Unconfined,
            )

            // Valid encrypted message passes
            val validEnc = clientCipher.encryptFrame(Msg.Roll.encode()) + "\n"
            remoteOut.write(validEnc.toByteArray(Charsets.UTF_8))
            remoteOut.flush()

            // Oversized >16KB wire line terminates encrypted Link with REASON_OVERSIZED
            remoteOut.write(ByteArray(Link.MAX_LINE_BYTES + 128) { 'Z'.code.toByte() })
            remoteOut.flush()

            val reason = withTimeout(3_000) { closedSignal.await() }
            job.join()
            assertEquals(listOf<Msg>(Msg.Roll), received.toList())
            assertEquals(Link.REASON_OVERSIZED, reason)

            // Unexpected direction message check
            val engine = GameEngine(RuleSet())
            val dummyState = engine.newGame(PlayerColor.entries, listOf("A", "B", "C", "D"))
            val dummySeats = PlayerColor.entries.map { Seat(it, "P", SeatType.AI, "host") }
            assertFalse(ProtocolValidator.isAllowedFromClient(Msg.State(dummySeats, dummyState)))
            assertFalse(ProtocolValidator.isAllowedFromHost(Msg.Hello("SpoofHost")))
        } finally {
            runCatching { remoteIn.close() }
            runCatching { remoteOut.close() }
            scope.cancel()
        }
    }

    @Test
    fun loopbackHandshakeRejectsWrongPinVersionMismatchAndFakeHostAuthFailure() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val server = ServerSocket().apply {
            reuseAddress = true
            bind(InetSocketAddress("127.0.0.1", 0))
        }
        val port = server.localPort

        try {
            // Case 1: Wrong PIN rejected with BAD_PIN
            val hostDeferred1 = scope.async {
                server.accept().use { s ->
                    WifiHandshake.performHostHandshake(s.getInputStream(), s.getOutputStream(), expectedRoomPin = "6429")
                }
            }
            val clientResult1 = runCatching {
                Socket("127.0.0.1", port).use { c ->
                    WifiHandshake.performClientHandshake(c.getInputStream(), c.getOutputStream(), pin = "0000")
                }
            }
            val hostResult1 = runCatching { hostDeferred1.await() }

            assertTrue(clientResult1.exceptionOrNull() is HandshakeFailureException)
            assertEquals(RejectReason.BAD_PIN, (clientResult1.exceptionOrNull() as HandshakeFailureException).reason)
            assertTrue(hostResult1.exceptionOrNull() is HandshakeFailureException)
            assertEquals(RejectReason.BAD_PIN, (hostResult1.exceptionOrNull() as HandshakeFailureException).reason)

            // Case 2: Legacy/garbage client frame rejected with VERSION
            val hostDeferred2 = scope.async {
                server.accept().use { s ->
                    WifiHandshake.performHostHandshake(s.getInputStream(), s.getOutputStream(), expectedRoomPin = "6429")
                }
            }
            Socket("127.0.0.1", port).use { legacyClient ->
                legacyClient.getOutputStream().write("{\"t\":\"hello\",\"name\":\"OldApp\",\"version\":4}\n".toByteArray(Charsets.UTF_8))
                legacyClient.getOutputStream().flush()
                val reply = readBoundedUtf8Line(legacyClient.getInputStream(), 1024)
                assertTrue(reply is BoundedLineResult.Ok && reply.line.contains(RejectReason.VERSION))
            }
            val hostResult2 = runCatching { hostDeferred2.await() }
            assertEquals(RejectReason.VERSION, (hostResult2.exceptionOrNull() as HandshakeFailureException).reason)

            // Case 3: Rogue host without PIN completing J-PAKE Round 1/2 and forging `pake_h3` fails client mutual authentication (AUTH_FAILED)
            val rogueHostJob = scope.async {
                server.accept().use { s ->
                    val input = s.getInputStream()
                    val output = s.getOutputStream()
                    val c1Line = (readBoundedUtf8Line(input, 8192) as BoundedLineResult.Ok).line
                    val c1 = ProtocolJson.decodeFromString(HandshakePacket.serializer(), c1Line) as HandshakePacket.ClientRound1

                    val rogueParticipant = WifiHandshake.newParticipant(WifiHandshake.HOST_PARTICIPANT_ID, "1111".toCharArray())
                    val rogueR1 = rogueParticipant.createRound1PayloadToSend()
                    rogueParticipant.validateRound1PayloadReceived(WifiHandshake.decodeRound1(c1.r1, WifiHandshake.CLIENT_PARTICIPANT_ID))
                    val rogueR2 = rogueParticipant.createRound2PayloadToSend()
                    val h12 = HandshakePacket.HostRound1And2(
                        v = PROTOCOL_VERSION,
                        nonce = Base64Codec.encode(WifiCrypto.randomBytes(16)),
                        r1 = WifiHandshake.encodeRound1(rogueR1),
                        r2 = WifiHandshake.encodeRound2(rogueR2),
                    )
                    output.write((ProtocolJson.encodeToString(HandshakePacket.serializer(), h12) + "\n").toByteArray(Charsets.UTF_8))
                    output.flush()

                    val c23Line = (readBoundedUtf8Line(input, 8192) as BoundedLineResult.Ok).line
                    val c23 = ProtocolJson.decodeFromString(HandshakePacket.serializer(), c23Line) as HandshakePacket.ClientRound2And3
                    rogueParticipant.validateRound2PayloadReceived(WifiHandshake.decodeRound2(c23.r2, WifiHandshake.CLIENT_PARTICIPANT_ID))
                    val wrongKey = rogueParticipant.calculateKeyingMaterial()
                    val forgedR3 = rogueParticipant.createRound3PayloadToSend(wrongKey)
                    val h3 = HandshakePacket.HostRound3(WifiHandshake.encodeRound3(forgedR3))
                    output.write((ProtocolJson.encodeToString(HandshakePacket.serializer(), h3) + "\n").toByteArray(Charsets.UTF_8))
                    output.flush()
                }
            }
            val clientAgainstRogue = runCatching {
                Socket("127.0.0.1", port).use { c ->
                    WifiHandshake.performClientHandshake(c.getInputStream(), c.getOutputStream(), pin = "6429")
                }
            }
            rogueHostJob.await()
            assertTrue(clientAgainstRogue.exceptionOrNull() is HandshakeFailureException)
            assertEquals(RejectReason.AUTH_FAILED, (clientAgainstRogue.exceptionOrNull() as HandshakeFailureException).reason)
        } finally {
            runCatching { server.close() }
            scope.cancel()
        }
    }

    @Test
    fun tokenRotationExpirationInvalidAndRevokedTokensAreStrictlyEnforced() {
        val clock = AtomicLong(10_000L)
        val ttl = 60_000L // 60 seconds for test
        val registry = HostSessionRegistry(
            roomPin = "9182",
            roomId = "room-test-1",
            clockMs = clock::get,
            tokenTtlMs = ttl,
        )
        val initialLobby = listOf(
            Seat(PlayerColor.RED, "Host", SeatType.LOCAL, "host", isProfile = true),
            Seat(PlayerColor.GREEN),
            Seat(PlayerColor.YELLOW, "BotY", SeatType.AI, "host"),
            Seat(PlayerColor.BLUE, "BotB", SeatType.AI, "host"),
        )

        // 1. Client joins lobby -> receives initial token T1
        val joinOut = registry.handleHello(
            msg = Msg.Hello(name = "Rafi", pin = "9182"),
            inActiveGame = false,
            gamePhase = null,
            lobbySeats = initialLobby,
            gameSeats = emptyList(),
        ) as HostSessionRegistry.HelloOutcome.JoinedLobby
        val token1 = joinOut.session.reconnectToken
        assertEquals(70_000L, joinOut.session.tokenExpiresAtMs)

        // Start match and simulate disconnect
        val lobbySeats = joinOut.updatedLobbySeats
        val (_, droppedGameSeats) = registry.onClientDisconnected(
            clientId = "c1",
            inActiveGame = true,
            aiSuffix = "AI",
            lobbySeats = lobbySeats,
            gameSeats = lobbySeats,
        )

        // 2. Invalid random token and empty token (name-only hijack attempt) MUST be rejected
        val invalidTokenAttempt = registry.handleHello(
            msg = Msg.Hello(name = "Rafi", pin = "9182", reconnectToken = "forged-random-token-1234567890"),
            inActiveGame = true,
            gamePhase = Phase.ROLL,
            lobbySeats = lobbySeats,
            gameSeats = droppedGameSeats,
        )
        assertEquals(HostSessionRegistry.HelloOutcome.Rejected(RejectReason.RECONNECT_FAILED), invalidTokenAttempt)

        val hijackAttempt = registry.handleHello(
            msg = Msg.Hello(name = "Rafi", pin = "9182", reconnectToken = ""),
            inActiveGame = true,
            gamePhase = Phase.ROLL,
            lobbySeats = lobbySeats,
            gameSeats = droppedGameSeats,
        )
        assertEquals(HostSessionRegistry.HelloOutcome.Rejected(RejectReason.RECONNECT_FAILED), hijackAttempt)

        // 3. Valid reconnect with T1 rotates token to T2 and permanently revokes T1
        clock.set(25_000L)
        val reconn1 = registry.handleHello(
            msg = Msg.Hello(name = "Rafi", pin = "9182", reconnectToken = token1),
            inActiveGame = true,
            gamePhase = Phase.ROLL,
            lobbySeats = lobbySeats,
            gameSeats = droppedGameSeats,
        ) as HostSessionRegistry.HelloOutcome.ReconnectedGame
        val token2 = reconn1.session.reconnectToken
        assertNotEquals("Reconnect must rotate token", token1, token2)
        assertTrue(registry.isTokenRevoked(token1))

        // Replaying rotated-out T1 MUST fail with TOKEN_REVOKED
        val replayOldToken = registry.handleHello(
            msg = Msg.Hello(name = "Rafi", pin = "9182", reconnectToken = token1),
            inActiveGame = true,
            gamePhase = Phase.ROLL,
            lobbySeats = reconn1.updatedLobbySeats,
            gameSeats = reconn1.updatedGameSeats,
        )
        assertEquals(HostSessionRegistry.HelloOutcome.Rejected(RejectReason.TOKEN_REVOKED), replayOldToken)

        // 4. Advance clock past TTL -> T2 expires and is rejected with TOKEN_EXPIRED
        val (_, droppedAgainSeats) = registry.onClientDisconnected(
            clientId = "c1",
            inActiveGame = true,
            aiSuffix = "AI",
            lobbySeats = reconn1.updatedLobbySeats,
            gameSeats = reconn1.updatedGameSeats,
        )
        clock.addAndGet(ttl + 5_000L)
        val expiredAttempt = registry.handleHello(
            msg = Msg.Hello(name = "Rafi", pin = "9182", reconnectToken = token2),
            inActiveGame = true,
            gamePhase = Phase.ROLL,
            lobbySeats = reconn1.updatedLobbySeats,
            gameSeats = droppedAgainSeats,
        )
        assertEquals(HostSessionRegistry.HelloOutcome.Rejected(RejectReason.TOKEN_EXPIRED), expiredAttempt)
    }

    @Test
    fun secureSessionStoreEncryptsOnDiskDetectsTamperingCrossFileSwapAndCorruptedSnapshots() {
        val tempDir = Files.createTempDirectory("ludu_vault_test").toFile()
        val clock = AtomicLong(100_000L)
        val keyBytes = WifiCrypto.randomBytes(32)
        val store = SecureSessionStore(
            vaultDir = tempDir,
            cipher = SoftwareAesGcmVaultCipher(keyBytes),
            clockMs = clock::get,
        )

        try {
            val secretPin = "7531"
            val secretToken = RoomSecurity.generateReconnectToken()
            val clientRec = PersistedClientReconnect(
                roomId = "room-abc",
                host = "192.168.0.10",
                port = 47474,
                pin = secretPin,
                clientId = "c1",
                reconnectToken = secretToken,
                expiresAtEpochMs = 200_000L,
                savedAtEpochMs = 100_000L,
            )
            store.saveClientReconnect(clientRec)

            // Verify raw bytes on disk NEVER contain plaintext PIN, host IP, or reconnectToken
            val clientBin = File(tempDir, "client_reconnect_v1.bin")
            assertTrue(clientBin.exists())
            val rawDiskText = String(clientBin.readBytes(), Charsets.ISO_8859_1)
            assertFalse("Disk file must not contain plaintext PIN", rawDiskText.contains(secretPin))
            assertFalse("Disk file must not contain plaintext token", rawDiskText.contains(secretToken))
            assertFalse("Disk file must not contain plaintext host", rawDiskText.contains("192.168.0.10"))

            // Simulate process kill & reload with same vault key
            val storeAfterRestart = SecureSessionStore(
                vaultDir = tempDir,
                cipher = SoftwareAesGcmVaultCipher(keyBytes),
                clockMs = clock::get,
            )
            val loaded = storeAfterRestart.loadClientReconnect()
            assertEquals(clientRec, loaded)

            // Cross-file substitution attack: copying client_reconnect_v1.bin to host_recovery_v1.bin must fail AAD check!
            val hostBin = File(tempDir, "host_recovery_v1.bin")
            clientBin.copyTo(hostBin, overwrite = true)
            assertNull("Cross-file AAD mismatch must reject and delete swapped file", storeAfterRestart.loadHostSession())
            assertFalse(hostBin.exists())

            // Bit-flip corruption on disk must fail GCM tag check and delete corrupted file
            val corrupted = clientBin.readBytes()
            corrupted[corrupted.size - 3] = (corrupted[corrupted.size - 3].toInt() xor 0xFF).toByte()
            clientBin.writeBytes(corrupted)
            assertNull("Tampered disk file must return null", storeAfterRestart.loadClientReconnect())
            assertFalse(clientBin.exists())

            // Semantic validation of corrupted/inconsistent Host Game Snapshots
            val rules = RuleSet(teamPlay = true, partnerSharedControl = true)
            val engine = GameEngine(rules)
            val validSeats = listOf(
                Seat(PlayerColor.RED, "Host", SeatType.LOCAL, "host", isProfile = true),
                Seat(PlayerColor.GREEN, "Client", SeatType.REMOTE, "c1"),
                Seat(PlayerColor.YELLOW, "BotY", SeatType.AI, "host"),
                Seat(PlayerColor.BLUE, "BotB", SeatType.AI, "host"),
            )
            val validState = engine.newGame(PlayerColor.entries, validSeats.map { it.name })
            val validReg = HostSessionRegistry.RegistrySnapshot(
                roomId = "room-xyz",
                roomPin = "3141",
                clientCounter = 1,
                sessions = listOf(
                    HostSessionRegistry.PersistedClientSession("c1", secretToken, PlayerColor.GREEN, "Client", "🎲", false, 200_000L),
                ),
            )
            val goodSnapshot = PersistedHostSession(validReg, rules, validSeats, validSeats, validState, 100_000L, 200_000L)
            assertTrue(store.saveHostSession(goodSnapshot))
            assertNotNull(store.loadHostSession())

            // Corrupted snapshot 1: remote seat owned by unknown/missing client session
            val orphanOwnerSnap = goodSnapshot.copy(
                gameSeats = validSeats.mapIndexed { idx, s -> if (idx == 1) s.copy(owner = "c99") else s },
            )
            assertFalse(store.saveHostSession(orphanOwnerSnap))

            // Corrupted snapshot 2: invalid token board position in GameState
            val badTokenState = validState.copy(
                players = validState.players.mapIndexed { idx, p ->
                    if (idx == 0) p.copy(tokens = listOf(Board.FINISH + 5, -1, -1, -1)) else p
                },
            )
            assertFalse(store.saveHostSession(goodSnapshot.copy(gameState = badTokenState)))

            // Corrupted snapshot 3: 2v2 teamPlay with only 2 seats
            assertFalse(store.saveHostSession(goodSnapshot.copy(gameSeats = validSeats.take(2))))

            // Expiration check: advancing clock past snapshot TTL wipes snapshot automatically
            clock.set(250_000L)
            assertNull(store.loadHostSession())
            assertFalse(hostBin.exists())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun fullEncryptedLoopbackHostProcessRecoveryAndPersistentClientReconnectPreservesBangla2v2() = runBlocking {
        val hostVaultDir = Files.createTempDirectory("ludu_host_vault").toFile()
        val clientVaultDir = Files.createTempDirectory("ludu_client_vault").toFile()
        val clock = AtomicLong(50_000L)
        val hostVaultKey = WifiCrypto.randomBytes(32)
        val clientVaultKey = WifiCrypto.randomBytes(32)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        val server1 = ServerSocket().apply {
            reuseAddress = true
            bind(InetSocketAddress("127.0.0.1", 0))
        }
        val server2 = ServerSocket().apply {
            reuseAddress = true
            bind(InetSocketAddress("127.0.0.1", 0))
        }

        try {
            val hostStore1 = SecureSessionStore(hostVaultDir, SoftwareAesGcmVaultCipher(hostVaultKey), clock::get)
            val clientStore1 = SecureSessionStore(clientVaultDir, SoftwareAesGcmVaultCipher(clientVaultKey), clock::get)

            val roomPin = "8426"
            val rules = RuleSet(teamPlay = true, partnerSharedControl = true) // Bangla Regional 2v2!
            val engine = GameEngine(rules)
            val registry1 = HostSessionRegistry(roomPin = roomPin, clockMs = clock::get)

            var lobbySeats = listOf(
                Seat(PlayerColor.RED, "HostRed", SeatType.LOCAL, "host", isProfile = true),
                Seat(PlayerColor.GREEN, "BotGreen", SeatType.AI, "host"),
                Seat(PlayerColor.YELLOW), // Partner seat for client!
                Seat(PlayerColor.BLUE, "BotBlue", SeatType.AI, "host"),
            )

            // --- Phase 1: Client connects over ECDH + AES-256-GCM encrypted TCP & joins YELLOW (Team 1 partner of RED) ---
            val port1 = server1.localPort
            val hostCipherDef1 = scope.async {
                val hs = server1.accept()
                val cipher = WifiHandshake.performHostHandshake(hs.getInputStream(), hs.getOutputStream(), roomPin)
                Link(hs.getInputStream(), hs.getOutputStream(), hs, "host-enc-1", clock::get, cipher)
            }
            val clientSocket1 = Socket("127.0.0.1", port1)
            val clientCipher1 = WifiHandshake.performClientHandshake(clientSocket1.getInputStream(), clientSocket1.getOutputStream(), roomPin)
            val clientLink1 = Link(clientSocket1.getInputStream(), clientSocket1.getOutputStream(), clientSocket1, "client-enc-1", clock::get, clientCipher1)
            val hostLink1 = hostCipherDef1.await()
            assertTrue(clientLink1.isEncrypted && hostLink1.isEncrypted)

            val welcome1Def = CompletableDeferred<Msg.Welcome>()
            hostLink1.startReading(
                scope = scope,
                onMessage = { msg ->
                    if (msg is Msg.Hello) {
                        val out = registry1.handleHello(msg, inActiveGame = false, gamePhase = null, lobbySeats = lobbySeats, gameSeats = emptyList())
                        if (out is HostSessionRegistry.HelloOutcome.JoinedLobby) {
                            hostLink1.clientId = out.session.clientId
                            lobbySeats = out.updatedLobbySeats
                            hostLink1.send(
                                Msg.Welcome(
                                    clientId = out.session.clientId,
                                    reconnectToken = out.session.reconnectToken,
                                    reconnected = false,
                                    roomId = registry1.roomId,
                                    tokenExpiresAtMs = out.session.tokenExpiresAtMs,
                                ),
                            )
                        }
                    }
                },
                onClosed = {},
                ioDispatcher = Dispatchers.IO,
                callbackDispatcher = Dispatchers.Unconfined,
            )
            clientLink1.startReading(
                scope = scope,
                onMessage = { if (it is Msg.Welcome) welcome1Def.complete(it) },
                onClosed = {},
                ioDispatcher = Dispatchers.IO,
                callbackDispatcher = Dispatchers.Unconfined,
            )

            clientLink1.send(Msg.Hello(name = "PartnerYellow", pin = roomPin))
            val welcome1 = withTimeout(3_000) { welcome1Def.await() }
            assertEquals("c1", welcome1.clientId)
            assertEquals(PlayerColor.YELLOW, registry1.sessionFor("c1")?.color)

            // Client persists reconnection state to encrypted vault before process kill
            clientStore1.saveClientReconnect(
                PersistedClientReconnect(
                    roomId = welcome1.roomId,
                    host = "127.0.0.1",
                    port = server2.localPort,
                    pin = roomPin,
                    clientId = welcome1.clientId,
                    reconnectToken = welcome1.reconnectToken,
                    expiresAtEpochMs = welcome1.tokenExpiresAtMs,
                    savedAtEpochMs = clock.get(),
                ),
            )

            // --- Phase 2: Bangla 2v2 Match advances (Host RED uses turn 1 to release PARTNER YELLOW's token!) ---
            var gameState = engine.newGame(PlayerColor.entries, lobbySeats.map { it.name })
            gameState = engine.roll(gameState, 6)
            // Verify Bangla 2v2 partnerSharedControl: RED (player 0) can release YELLOW (player 2) token 0!
            assertTrue(MoveChoice(2, 0) in gameState.movable)
            gameState = engine.move(gameState, MoveChoice(2, 0))
            assertEquals(0, gameState.players[2].tokens[0]) // Partner YELLOW's token is now on start square!

            // Host persists atomic encrypted recovery snapshot
            val savedOk = hostStore1.saveHostSession(
                PersistedHostSession(
                    registry = registry1.exportSnapshot(),
                    rules = rules,
                    lobbySeats = lobbySeats,
                    gameSeats = lobbySeats,
                    gameState = gameState,
                    savedAtEpochMs = clock.get(),
                    expiresAtEpochMs = clock.get() + SecureSessionStore.HOST_SNAPSHOT_TTL_MS,
                ),
            )
            assertTrue(savedOk)

            // --- Phase 3: Simulate BOTH Host Process Kill AND Client Process Kill! ---
            clientLink1.close("process_kill")
            hostLink1.close("process_kill")
            server1.close()

            // Fresh stores & fresh HostSessionRegistry reconstructed purely from encrypted disk files
            clock.addAndGet(15_000L)
            val hostStore2 = SecureSessionStore(hostVaultDir, SoftwareAesGcmVaultCipher(hostVaultKey), clock::get)
            val clientStore2 = SecureSessionStore(clientVaultDir, SoftwareAesGcmVaultCipher(clientVaultKey), clock::get)

            val restoredHostSnap = hostStore2.loadHostSession()
            assertNotNull("Host snapshot must survive process kill", restoredHostSnap)
            val restoredClientRec = clientStore2.loadClientReconnect()
            assertNotNull("Client reconnect token must survive process kill", restoredClientRec)

            val registry2 = HostSessionRegistry.fromSnapshot(restoredHostSnap!!.registry, clock::get)
            assertEquals(roomPin, registry2.roomPin)
            assertEquals(welcome1.roomId, registry2.roomId)
            assertFalse("Restored remote sessions must start disconnected", registry2.sessionFor("c1")!!.connected)

            var recoveredLobby = restoredHostSnap.lobbySeats
            var recoveredGameSeats = restoredHostSnap.gameSeats.map {
                if (it.owner == "c1") it.copy(type = SeatType.AI, name = "${it.name} (AI)") else it
            }
            val recoveredState = restoredHostSnap.gameState

            // --- Phase 4: Client reconnects over fresh Encrypted TCP socket, rotates token & handles duplicate reconnect ---
            val hostAccept2 = scope.async {
                val hs = server2.accept()
                val cipher = WifiHandshake.performHostHandshake(hs.getInputStream(), hs.getOutputStream(), registry2.roomPin)
                Link(hs.getInputStream(), hs.getOutputStream(), hs, "host-enc-recovered", clock::get, cipher)
            }
            val clientSocket2 = Socket("127.0.0.1", restoredClientRec!!.port)
            val clientCipher2 = WifiHandshake.performClientHandshake(
                clientSocket2.getInputStream(),
                clientSocket2.getOutputStream(),
                restoredClientRec.pin,
            )
            val clientLink2 = Link(clientSocket2.getInputStream(), clientSocket2.getOutputStream(), clientSocket2, "client-enc-recovered", clock::get, clientCipher2)
            val hostLink2 = hostAccept2.await()

            val welcome2Def = CompletableDeferred<Msg.Welcome>()
            val start2Def = CompletableDeferred<Msg.Start>()

            hostLink2.startReading(
                scope = scope,
                onMessage = { msg ->
                    if (msg is Msg.Hello) {
                        val out = registry2.handleHello(
                            msg = msg,
                            inActiveGame = true,
                            gamePhase = recoveredState.phase,
                            lobbySeats = recoveredLobby,
                            gameSeats = recoveredGameSeats,
                        )
                        if (out is HostSessionRegistry.HelloOutcome.ReconnectedGame) {
                            hostLink2.clientId = out.session.clientId
                            recoveredLobby = out.updatedLobbySeats
                            recoveredGameSeats = out.updatedGameSeats
                            hostLink2.send(
                                Msg.Welcome(
                                    clientId = out.session.clientId,
                                    reconnectToken = out.session.reconnectToken,
                                    reconnected = true,
                                    roomId = registry2.roomId,
                                    tokenExpiresAtMs = out.session.tokenExpiresAtMs,
                                ),
                            )
                            hostLink2.send(Msg.Start(recoveredGameSeats, restoredHostSnap.rules, recoveredState))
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
                        is Msg.Welcome -> welcome2Def.complete(msg)
                        is Msg.Start -> start2Def.complete(msg)
                        else -> {}
                    }
                },
                onClosed = {},
                ioDispatcher = Dispatchers.IO,
                callbackDispatcher = Dispatchers.Unconfined,
            )

            clientLink2.send(
                Msg.Hello(
                    name = "PartnerYellow",
                    pin = restoredClientRec.pin,
                    reconnectToken = restoredClientRec.reconnectToken,
                ),
            )

            val welcome2 = withTimeout(3_000) { welcome2Def.await() }
            val syncedStart = withTimeout(3_000) { start2Def.await() }

            // Exact seat (index 2, YELLOW), 2v2 partner token position (0), and rotated token verified!
            assertTrue(welcome2.reconnected)
            assertEquals("c1", welcome2.clientId)
            assertNotEquals(restoredClientRec.reconnectToken, welcome2.reconnectToken)
            assertEquals(4, syncedStart.seats.size)
            assertEquals(SeatType.REMOTE, syncedStart.seats[2].type)
            assertEquals(PlayerColor.YELLOW, syncedStart.seats[2].color)
            assertEquals(0, syncedStart.state.players[2].tokens[0])

            // Duplicate reconnection check: reconnecting again with new rotated token replaces seat in-place (still 4 seats, 1 active session!)
            val dupOut = registry2.handleHello(
                msg = Msg.Hello(name = "PartnerYellow", pin = roomPin, reconnectToken = welcome2.reconnectToken),
                inActiveGame = true,
                gamePhase = recoveredState.phase,
                lobbySeats = recoveredLobby,
                gameSeats = recoveredGameSeats,
            ) as HostSessionRegistry.HelloOutcome.ReconnectedGame
            assertEquals(4, dupOut.updatedGameSeats.size)
            assertEquals(1, registry2.activeRemoteSessions().size)

            clientLink2.close()
            hostLink2.close()
        } finally {
            runCatching { server1.close() }
            runCatching { server2.close() }
            scope.cancel()
            hostVaultDir.deleteRecursively()
            clientVaultDir.deleteRecursively()
        }
    }

    // =================================================================== Phase 4.1 PAKE Security Audit Tests

    @Test
    fun phase41_activeRogueHostMitmCannotPerformOfflinePinDictionaryAttackOnJpake() {
        // Deterministic RNG so the Rogue Host can even replay its EXACT own private exponents (x3, x4) offline!
        class FixedSeedRandom(private val seedByte: Int) : java.security.SecureRandom() {
            private var counter = 1L
            override fun nextBytes(bytes: ByteArray) {
                var offset = 0
                while (offset < bytes.size) {
                    val block = WifiCrypto.sha256(byteArrayOf(seedByte.toByte()), counter.toString().toByteArray())
                    val n = minOf(block.size, bytes.size - offset)
                    System.arraycopy(block, 0, bytes, offset, n)
                    offset += n
                    counter++
                }
            }
        }

        // Victim client knows secret 4-digit Room PIN "7391"; Active Rogue Host guesses "0000" during live Round 1 & 2.
        val victimClient = WifiHandshake.newParticipant(WifiHandshake.CLIENT_PARTICIPANT_ID, "7391".toCharArray())
        val rogueHost = org.bouncycastle.crypto.agreement.jpake.JPAKEParticipant(
            WifiHandshake.HOST_PARTICIPANT_ID,
            "0000".toCharArray(),
            org.bouncycastle.crypto.agreement.jpake.JPAKEPrimeOrderGroups.NIST_3072,
            org.bouncycastle.crypto.digests.SHA256Digest(),
            FixedSeedRandom(42),
        )

        val clientR1 = victimClient.createRound1PayloadToSend()
        val rogueR1 = rogueHost.createRound1PayloadToSend()
        victimClient.validateRound1PayloadReceived(rogueR1)
        rogueHost.validateRound1PayloadReceived(clientR1)

        val clientR2 = victimClient.createRound2PayloadToSend()
        val rogueR2 = rogueHost.createRound2PayloadToSend()
        victimClient.validateRound2PayloadReceived(rogueR2)
        rogueHost.validateRound2PayloadReceived(clientR2)

        // Victim sends clientR3 computed from its blinded secret K_victim = (B_rogue / g^(x2*x4*s_7391))^x2
        val victimKeyMat = victimClient.calculateKeyingMaterial()
        val capturedClientR3 = victimClient.createRound3PayloadToSend(victimKeyMat)

        // 1. Rogue Host's derived keying material (using wrong PIN "0000") does NOT match victimKeyMat and fails Round 3!
        val rogueKeyMat = rogueHost.calculateKeyingMaterial()
        assertNotEquals("Wrong-PIN MITM must never derive victim's J-PAKE key", victimKeyMat, rogueKeyMat)
        assertTrue(runCatching { rogueHost.validateRound3PayloadReceived(capturedClientR3, rogueKeyMat) }.isFailure)

        // 2. Replaying captured clientR2 into a fresh session fails immediately at Schnorr ZKP validation!
        val freshProbe = WifiHandshake.newParticipant(WifiHandshake.HOST_PARTICIPANT_ID, "7391".toCharArray())
        freshProbe.createRound1PayloadToSend()
        freshProbe.validateRound1PayloadReceived(clientR1)
        freshProbe.createRound2PayloadToSend()
        assertTrue(
            "Captured Round 2 Schnorr ZKP is bound to original Round 1 exponents and must reject fresh replay",
            runCatching { freshProbe.validateRound2PayloadReceived(clientR2) }.isFailure,
        )

        // 3. Even if Rogue Host saved its EXACT private exponents (x3, x4 via FixedSeedRandom(42)) and tests the
        //    TRUE PIN "7391" offline against capturedClientR3, victimKeyMat was irreversibly blinded by `rogueR2("0000")`^x2
        //    with unknown client secret x2 — so offline dictionary verification STILL fails!
        val sameExponentsOfflineProbe = org.bouncycastle.crypto.agreement.jpake.JPAKEParticipant(
            WifiHandshake.HOST_PARTICIPANT_ID,
            "7391".toCharArray(),
            org.bouncycastle.crypto.agreement.jpake.JPAKEPrimeOrderGroups.NIST_3072,
            org.bouncycastle.crypto.digests.SHA256Digest(),
            FixedSeedRandom(42),
        )
        sameExponentsOfflineProbe.createRound1PayloadToSend() // reproduces identical (x3, x4) and rogueR1!
        sameExponentsOfflineProbe.validateRound1PayloadReceived(clientR1)
        sameExponentsOfflineProbe.createRound2PayloadToSend()
        sameExponentsOfflineProbe.validateRound2PayloadReceived(clientR2)
        val offlineCandidateKey = sameExponentsOfflineProbe.calculateKeyingMaterial()

        assertNotEquals(
            "Offline dictionary guess with true PIN & saved attacker exponents must STILL not match victimKeyMat",
            victimKeyMat,
            offlineCandidateKey,
        )
        val offlineTagVerify = runCatching {
            sameExponentsOfflineProbe.validateRound3PayloadReceived(capturedClientR3, offlineCandidateKey)
        }
        assertTrue("Offline PIN dictionary check against captured Round 3 tag is mathematically impossible", offlineTagVerify.isFailure)
    }

    @Test
    fun phase41_tamperedJpakeSchnorrZeroKnowledgeProofsAndParticipantIdReflectionAreRejected() {
        val client = WifiHandshake.newParticipant(WifiHandshake.CLIENT_PARTICIPANT_ID, "5284".toCharArray())
        val host = WifiHandshake.newParticipant(WifiHandshake.HOST_PARTICIPANT_ID, "5284".toCharArray())

        val validClientR1Dto = WifiHandshake.encodeRound1(client.createRound1PayloadToSend())
        host.createRound1PayloadToSend()

        // 1. Participant ID reflection attack: reflecting client's own Round 1 DTO back as if from Host must fail
        val reflectedDecode = runCatching {
            WifiHandshake.decodeRound1(validClientR1Dto, expectedPid = WifiHandshake.HOST_PARTICIPANT_ID)
        }
        assertTrue(reflectedDecode.exceptionOrNull() is HandshakeFailureException)
        assertEquals(RejectReason.AUTH_FAILED, (reflectedDecode.exceptionOrNull() as HandshakeFailureException).reason)

        // 2. Tampering with Schnorr ZKP response `r` in Round 1 must fail BouncyCastle ZKP verification
        val kpBytes = Base64Codec.decode(validClientR1Dto.kp1[1])
        kpBytes[kpBytes.lastIndex] = (kpBytes[kpBytes.lastIndex].toInt() xor 0x01).toByte()
        val tamperedZkpDto = validClientR1Dto.copy(
            kp1 = listOf(validClientR1Dto.kp1[0], Base64Codec.encode(kpBytes)),
        )
        val tamperedPayload = WifiHandshake.decodeRound1(tamperedZkpDto, expectedPid = WifiHandshake.CLIENT_PARTICIPANT_ID)
        val zkpVerify = runCatching { host.validateRound1PayloadReceived(tamperedPayload) }
        assertTrue("Tampered Schnorr Zero-Knowledge Proof must be rejected", zkpVerify.isFailure)
    }

    @Test
    fun phase41_legacyV4AndV5ClientsReceiveExplicitVersionMismatchRejection() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val server = ServerSocket().apply {
            reuseAddress = true
            bind(InetSocketAddress("127.0.0.1", 0))
        }
        val port = server.localPort

        try {
            // 1. Legacy Phase 4 (v5 ECDH `hs_init`) client connecting to v6 J-PAKE host -> explicit RejectReason.VERSION
            val hostDefV5 = scope.async {
                server.accept().use { s ->
                    WifiHandshake.performHostHandshake(s.getInputStream(), s.getOutputStream(), expectedRoomPin = "4321")
                }
            }
            Socket("127.0.0.1", port).use { v5Client ->
                v5Client.getOutputStream().write("{\"t\":\"hs_init\",\"v\":5,\"pub\":\"AAAA\",\"nonce\":\"BBBB\"}\n".toByteArray(Charsets.UTF_8))
                v5Client.getOutputStream().flush()
                val reply = readBoundedUtf8Line(v5Client.getInputStream(), 1024)
                assertTrue(reply is BoundedLineResult.Ok && reply.line.contains(RejectReason.VERSION))
            }
            assertEquals(RejectReason.VERSION, (runCatching { hostDefV5.await() }.exceptionOrNull() as HandshakeFailureException).reason)

            // 2. Future/mismatched J-PAKE version (`v = 99`) -> explicit RejectReason.VERSION
            val hostDefV99 = scope.async {
                server.accept().use { s ->
                    WifiHandshake.performHostHandshake(s.getInputStream(), s.getOutputStream(), expectedRoomPin = "4321")
                }
            }
            val dummyR1 = WifiHandshake.encodeRound1(
                WifiHandshake.newParticipant(WifiHandshake.CLIENT_PARTICIPANT_ID, "4321".toCharArray()).createRound1PayloadToSend(),
            )
            Socket("127.0.0.1", port).use { v99Client ->
                val pkt = HandshakePacket.ClientRound1(v = 99, nonce = Base64Codec.encode(ByteArray(16)), r1 = dummyR1)
                val json = ProtocolJson.encodeToString(HandshakePacket.serializer(), pkt) + "\n"
                v99Client.getOutputStream().write(json.toByteArray(Charsets.UTF_8))
                v99Client.getOutputStream().flush()
                val reply = readBoundedUtf8Line(v99Client.getInputStream(), 1024)
                assertTrue(reply is BoundedLineResult.Ok && reply.line.contains(RejectReason.VERSION))
            }
            assertEquals(RejectReason.VERSION, (runCatching { hostDefV99.await() }.exceptionOrNull() as HandshakeFailureException).reason)
        } finally {
            runCatching { server.close() }
            scope.cancel()
        }
    }

    @Test
    fun phase41_onlinePinBruteForceRateLimiterEnforcesCooldownAndRecoversAfterExpiry() = runBlocking {
        val fakeClock = AtomicLong(1_000L)
        val limiter = PinAttemptRateLimiter(
            maxFailuresBeforeLockout = 3,
            lockoutDurationMs = 15_000L,
            clockMs = fakeClock::get,
        )
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val server = ServerSocket().apply {
            reuseAddress = true
            bind(InetSocketAddress("127.0.0.1", 0))
        }
        val port = server.localPort

        try {
            // 3 consecutive wrong-PIN online J-PAKE handshakes trigger temporary IP lockout
            repeat(3) { attempt ->
                val hostDef = scope.async {
                    server.accept().use { s ->
                        WifiHandshake.performHostHandshake(
                            input = s.getInputStream(),
                            output = s.getOutputStream(),
                            expectedRoomPin = "9042",
                            peerAddress = "192.168.1.77",
                            rateLimiter = limiter,
                        )
                    }
                }
                val clientRes = runCatching {
                    Socket("127.0.0.1", port).use { c ->
                        WifiHandshake.performClientHandshake(c.getInputStream(), c.getOutputStream(), pin = "000$attempt")
                    }
                }
                runCatching { hostDef.await() }
                assertEquals(RejectReason.BAD_PIN, (clientRes.exceptionOrNull() as HandshakeFailureException).reason)
            }

            assertTrue(limiter.isLockedOut("192.168.1.77"))

            // 4th attempt during cooldown is immediately rejected with RATE_LIMITED even before running J-PAKE
            val blockedHostDef = scope.async {
                server.accept().use { s ->
                    WifiHandshake.performHostHandshake(
                        input = s.getInputStream(),
                        output = s.getOutputStream(),
                        expectedRoomPin = "9042",
                        peerAddress = "192.168.1.77",
                        rateLimiter = limiter,
                    )
                }
            }
            val blockedClientRes = runCatching {
                Socket("127.0.0.1", port).use { c ->
                    WifiHandshake.performClientHandshake(c.getInputStream(), c.getOutputStream(), pin = "9042")
                }
            }
            runCatching { blockedHostDef.await() }
            assertEquals(RejectReason.RATE_LIMITED, (blockedClientRes.exceptionOrNull() as HandshakeFailureException).reason)

            // Advance clock past 15s cooldown -> legitimate player with valid PIN succeeds & exchanges encrypted AES-GCM frame!
            fakeClock.addAndGet(16_000L)
            assertFalse(limiter.isLockedOut("192.168.1.77"))

            val okHostDef = scope.async {
                server.accept().use { s ->
                    val hc = WifiHandshake.performHostHandshake(
                        input = s.getInputStream(),
                        output = s.getOutputStream(),
                        expectedRoomPin = "9042",
                        peerAddress = "192.168.1.77",
                        rateLimiter = limiter,
                    )
                    val wire = (readBoundedUtf8Line(s.getInputStream(), 4096) as BoundedLineResult.Ok).line
                    decodeMsg(hc.decryptFrame(wire))
                }
            }
            Socket("127.0.0.1", port).use { c ->
                val cc = WifiHandshake.performClientHandshake(c.getInputStream(), c.getOutputStream(), pin = "9042")
                val encRoll = cc.encryptFrame(Msg.Roll.encode()) + "\n"
                c.getOutputStream().write(encRoll.toByteArray(Charsets.UTF_8))
                c.getOutputStream().flush()
            }
            assertEquals(Msg.Roll, okHostDef.await())
        } finally {
            runCatching { server.close() }
            scope.cancel()
        }
    }
}
