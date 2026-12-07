package com.ludu.game.net

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import org.bouncycastle.crypto.CryptoException
import org.bouncycastle.crypto.agreement.jpake.JPAKEParticipant
import org.bouncycastle.crypto.agreement.jpake.JPAKEPrimeOrderGroups
import org.bouncycastle.crypto.agreement.jpake.JPAKERound1Payload
import org.bouncycastle.crypto.agreement.jpake.JPAKERound2Payload
import org.bouncycastle.crypto.agreement.jpake.JPAKERound3Payload
import org.bouncycastle.crypto.digests.SHA256Digest
import java.io.InputStream
import java.io.OutputStream
import java.math.BigInteger
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicLong
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Thrown when the Wi-Fi cryptographic PAKE handshake fails before an encrypted [Link] is established.
 * [reason] maps to [RejectReason] constants so the UI can display localized guidance without
 * leaking sensitive cryptographic material.
 */
class HandshakeFailureException(
    val reason: String,
    message: String = "Handshake failed: $reason",
) : GeneralSecurityException(message)

/**
 * Pure Kotlin RFC 4648 Base64 codec (no line-wraps) compatible with both Android API 24+
 * (where `java.util.Base64` requires API 26 without desugaring) and pure JVM unit tests
 * (where `android.util.Base64` is unmocked).
 */
internal object Base64Codec {
    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
    private val DECODE_TABLE = IntArray(128) { -1 }.apply {
        for (i in ALPHABET.indices) {
            this[ALPHABET[i].code] = i
        }
    }

    fun encode(data: ByteArray): String {
        if (data.isEmpty()) return ""
        val sb = StringBuilder(((data.size + 2) / 3) * 4)
        var i = 0
        while (i < data.size) {
            val b0 = data[i].toInt() and 0xFF
            val b1 = if (i + 1 < data.size) data[i + 1].toInt() and 0xFF else 0
            val b2 = if (i + 2 < data.size) data[i + 2].toInt() and 0xFF else 0
            val triple = (b0 shl 16) or (b1 shl 8) or b2

            sb.append(ALPHABET[(triple ushr 18) and 0x3F])
            sb.append(ALPHABET[(triple ushr 12) and 0x3F])
            sb.append(if (i + 1 < data.size) ALPHABET[(triple ushr 6) and 0x3F] else '=')
            sb.append(if (i + 2 < data.size) ALPHABET[triple and 0x3F] else '=')
            i += 3
        }
        return sb.toString()
    }

    fun decode(encoded: String): ByteArray {
        val clean = encoded.trim()
        if (clean.isEmpty()) return ByteArray(0)
        if (clean.length % 4 != 0) throw IllegalArgumentException("Invalid Base64 length")
        val pad = when {
            clean.endsWith("==") -> 2
            clean.endsWith("=") -> 1
            else -> 0
        }
        val outLen = (clean.length / 4) * 3 - pad
        val out = ByteArray(outLen)
        var outIdx = 0
        var i = 0
        while (i < clean.length) {
            val c0 = decodeChar(clean[i])
            val c1 = decodeChar(clean[i + 1])
            val c2 = if (clean[i + 2] == '=') 0 else decodeChar(clean[i + 2])
            val c3 = if (clean[i + 3] == '=') 0 else decodeChar(clean[i + 3])
            val triple = (c0 shl 18) or (c1 shl 12) or (c2 shl 6) or c3
            if (outIdx < outLen) out[outIdx++] = ((triple ushr 16) and 0xFF).toByte()
            if (outIdx < outLen) out[outIdx++] = ((triple ushr 8) and 0xFF).toByte()
            if (outIdx < outLen) out[outIdx++] = (triple and 0xFF).toByte()
            i += 4
        }
        return out
    }

    private fun decodeChar(ch: Char): Int {
        val code = ch.code
        if (code >= 128 || DECODE_TABLE[code] < 0) {
            throw IllegalArgumentException("Invalid Base64 character")
        }
        return DECODE_TABLE[code]
    }
}

/**
 * Standard cryptographic primitives built strictly on peer-reviewed BouncyCastle RFC 8236 J-PAKE
 * (`JPAKEParticipant` over `NIST_3072`) and JCA (`javax.crypto` / `java.security`):
 *  - Password-Authenticated Key Exchange: IETF RFC 8236 J-PAKE (`NIST_3072` safe prime group + `SHA-256` Schnorr ZKPs),
 *    eliminating both passive sniffing AND active Rogue-Host/MITM offline 4-digit PIN dictionary attacks.
 *  - Key Derivation: RFC 5869 HKDF-SHA256 binding full J-PAKE transcript + nonces into directional keys.
 *  - Transport AEAD: AES-256-GCM (`AES/GCM/NoPadding`, 128-bit tag) with monotonic sequence numbers & AAD.
 */
object WifiCrypto {
    private const val HMAC_ALG = "HmacSHA256"
    const val AES_KEY_BYTES = 32
    const val GCM_TAG_BITS = 128
    const val GCM_NONCE_BYTES = 12
    const val HANDSHAKE_NONCE_BYTES = 16
    const val HANDSHAKE_TIMEOUT_MS = 10_000L
    internal const val HANDSHAKE_MAX_LINE_BYTES = 8_192
    internal const val MAX_JPAKE_BIGINT_BYTES = 512

    internal val secureRandom = SecureRandom()

    fun randomBytes(size: Int): ByteArray = ByteArray(size).also { secureRandom.nextBytes(it) }

    fun hmacSha256(key: ByteArray, vararg chunks: ByteArray): ByteArray {
        val mac = Mac.getInstance(HMAC_ALG)
        mac.init(SecretKeySpec(key, HMAC_ALG))
        for (chunk in chunks) {
            mac.update(chunk)
        }
        return mac.doFinal()
    }

    fun sha256(vararg chunks: ByteArray): ByteArray {
        val md = MessageDigest.getInstance("SHA-256")
        for (chunk in chunks) {
            md.update(chunk)
        }
        return md.digest()
    }

    /**
     * RFC 5869 HKDF-SHA256 (`Extract` + `Expand`).
     */
    fun hkdfSha256(ikm: ByteArray, salt: ByteArray, info: ByteArray, lengthBytes: Int): ByteArray {
        require(lengthBytes in 1..(255 * 32)) { "Invalid HKDF output length" }
        val actualSalt = if (salt.isEmpty()) ByteArray(32) else salt
        val prk = hmacSha256(actualSalt, ikm)
        return try {
            val result = ByteArray(lengthBytes)
            var t = ByteArray(0)
            var offset = 0
            var counter = 1
            while (offset < lengthBytes) {
                val mac = Mac.getInstance(HMAC_ALG)
                mac.init(SecretKeySpec(prk, HMAC_ALG))
                mac.update(t)
                mac.update(info)
                mac.update(counter.toByte())
                t = mac.doFinal()
                val copyLen = minOf(t.size, lengthBytes - offset)
                System.arraycopy(t, 0, result, offset, copyLen)
                offset += copyLen
                counter++
            }
            t.fill(0)
            result
        } finally {
            prk.fill(0)
        }
    }

    internal class DerivedDirectionalKeys(
        val c2hKey: ByteArray,
        val h2cKey: ByteArray,
        val c2hIvSalt: ByteArray,
        val h2cIvSalt: ByteArray,
    ) {
        fun zeroize() {
            c2hKey.fill(0)
            h2cKey.fill(0)
            c2hIvSalt.fill(0)
            h2cIvSalt.fill(0)
        }

        override fun toString(): String = "DerivedDirectionalKeys(****)"
    }

    /**
     * Derives distinct Client->Host and Host->Client AES-256-GCM keys and 4-byte IV salts from the
     * 3072-bit J-PAKE shared keying material and full handshake transcript hash.
     */
    internal fun deriveDirectionalKeysFromJpake(
        jpakeKeyingMaterial: BigInteger,
        clientNonce: ByteArray,
        hostNonce: ByteArray,
        transcriptBytes: ByteArray,
    ): DerivedDirectionalKeys {
        val rawIkm = jpakeKeyingMaterial.toByteArray()
        val transcriptHash = sha256(
            "LUDU-JPAKE-V6-TRANSCRIPT".toByteArray(Charsets.UTF_8),
            lenPrefixed(clientNonce),
            lenPrefixed(hostNonce),
            lenPrefixed(transcriptBytes),
        )
        return try {
            val c2hKey = hkdfSha256(rawIkm, transcriptHash, "ludu-v6-c2h-key".toByteArray(Charsets.UTF_8), AES_KEY_BYTES)
            val h2cKey = hkdfSha256(rawIkm, transcriptHash, "ludu-v6-h2c-key".toByteArray(Charsets.UTF_8), AES_KEY_BYTES)
            val ivMaterial = hkdfSha256(rawIkm, transcriptHash, "ludu-v6-iv-salt".toByteArray(Charsets.UTF_8), 8)
            DerivedDirectionalKeys(
                c2hKey = c2hKey,
                h2cKey = h2cKey,
                c2hIvSalt = ivMaterial.copyOfRange(0, 4),
                h2cIvSalt = ivMaterial.copyOfRange(4, 8),
            )
        } finally {
            rawIkm.fill(0)
        }
    }

    internal fun lenPrefixed(bytes: ByteArray): ByteArray =
        ByteBuffer.allocate(4 + bytes.size).putInt(bytes.size).put(bytes).array()
}

/**
 * Per-peer online PIN brute-force rate limiter (Phase 4.1 Hardening).
 *
 * Since RFC 8236 J-PAKE mathematically restricts an attacker to at most ONE PIN guess per live
 * interactive TCP handshake (0 offline guesses), throttling repeated online failures per peer IP
 * makes exhausting the 10,000-PIN space infeasible within the lifetime of any room.
 */
class PinAttemptRateLimiter(
    private val maxFailuresBeforeLockout: Int = DEFAULT_MAX_FAILURES,
    private val lockoutDurationMs: Long = DEFAULT_LOCKOUT_MS,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
) {
    private data class PeerRecord(var consecutiveFailures: Int = 0, var lockedUntilMs: Long = 0L)

    private val lock = Any()
    private val records = LinkedHashMap<String, PeerRecord>()

    fun isLockedOut(peerAddress: String): Boolean = synchronized(lock) {
        val key = normalizePeer(peerAddress)
        val rec = records[key] ?: return false
        val now = clockMs()
        if (rec.lockedUntilMs > now) {
            true
        } else {
            if (rec.lockedUntilMs > 0L) {
                rec.lockedUntilMs = 0L
                rec.consecutiveFailures = 0
            }
            false
        }
    }

    fun recordFailure(peerAddress: String) {
        synchronized(lock) {
            val key = normalizePeer(peerAddress)
            if (records.size >= MAX_TRACKED_PEERS && key !in records) {
                val eldest = records.keys.firstOrNull()
                if (eldest != null) records.remove(eldest)
            }
            val rec = records.getOrPut(key) { PeerRecord() }
            rec.consecutiveFailures++
            if (rec.consecutiveFailures >= maxFailuresBeforeLockout) {
                rec.lockedUntilMs = clockMs() + lockoutDurationMs
            }
        }
    }

    fun recordSuccess(peerAddress: String) {
        synchronized(lock) {
            records.remove(normalizePeer(peerAddress))
        }
    }

    private fun normalizePeer(raw: String): String = raw.trim().ifEmpty { "unknown" }

    companion object {
        const val DEFAULT_MAX_FAILURES = 5
        const val DEFAULT_LOCKOUT_MS = 15_000L
        private const val MAX_TRACKED_PEERS = 128
    }
}

/**
 * Wire envelope for an encrypted transport frame (`Link.kt`).
 * [s] is the strict 0-based monotonic sequence counter; [c] is Base64(AES-256-GCM ciphertext || 128-bit tag).
 */
@Serializable
internal data class EncryptedFrame(
    val e: Int = 1,
    val s: Long,
    val c: String,
) {
    override fun toString(): String = "EncryptedFrame(e=$e, s=$s, c=****)"
}

/**
 * Directional AES-256-GCM authenticated session cipher with strict replay, reorder, tamper,
 * and reflection protection.
 *
 * - Send & receive directions use distinct 256-bit keys and distinct 4-byte IV salts.
 * - Each 96-bit GCM nonce is `ivSalt (4B) || sequenceNumber (8B big-endian)`, guaranteeing
 *   zero nonce reuse across `2^64` frames.
 * - Associated Authenticated Data (AAD) binds protocol version, direction (`C2H`/`H2C`),
 *   and exact sequence number `s` into the 128-bit GCM authentication tag.
 * - Incoming frames must match `expectedRecvSeq` exactly (monotonic ordered TCP delivery);
 *   any replayed (`s < expected`), skipped (`s > expected`), or modified ciphertext/tag
 *   throws [GeneralSecurityException].
 */
class AesGcmSessionCipher internal constructor(
    sendKeyBytes: ByteArray,
    recvKeyBytes: ByteArray,
    sendIvSalt4: ByteArray,
    recvIvSalt4: ByteArray,
    private val sendDirLabel: String,
    private val recvDirLabel: String,
) {
    init {
        require(sendKeyBytes.size == WifiCrypto.AES_KEY_BYTES && recvKeyBytes.size == WifiCrypto.AES_KEY_BYTES)
        require(sendIvSalt4.size == 4 && recvIvSalt4.size == 4)
        require(sendDirLabel != recvDirLabel)
    }

    private val sendKey = SecretKeySpec(sendKeyBytes.copyOf(), "AES")
    private val recvKey = SecretKeySpec(recvKeyBytes.copyOf(), "AES")
    private val sendSalt = sendIvSalt4.copyOf()
    private val recvSalt = recvIvSalt4.copyOf()

    private val sendSeq = AtomicLong(0L)
    private val recvLock = Any()
    private var expectedRecvSeq: Long = 0L

    fun encryptFrame(plaintextUtf8: String): String {
        val seq = sendSeq.getAndIncrement()
        if (seq < 0L) throw GeneralSecurityException("Sequence counter exhausted")
        val nonce = buildNonce(sendSalt, seq)
        val aad = buildAad(sendDirLabel, seq)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, sendKey, GCMParameterSpec(WifiCrypto.GCM_TAG_BITS, nonce))
        cipher.updateAAD(aad)
        val ciphertextWithTag = cipher.doFinal(plaintextUtf8.toByteArray(Charsets.UTF_8))
        val frame = EncryptedFrame(e = 1, s = seq, c = Base64Codec.encode(ciphertextWithTag))
        return ProtocolJson.encodeToString(EncryptedFrame.serializer(), frame)
    }

    fun decryptFrame(wireLine: String): String {
        val frame = try {
            ProtocolJson.decodeFromString(EncryptedFrame.serializer(), wireLine)
        } catch (e: Exception) {
            throw GeneralSecurityException("Unencrypted or malformed encrypted frame envelope", e)
        }
        if (frame.e != 1 || frame.s < 0L || frame.c.isEmpty()) {
            throw GeneralSecurityException("Invalid encrypted frame header")
        }
        val cipherBytes = try {
            Base64Codec.decode(frame.c)
        } catch (e: Exception) {
            throw GeneralSecurityException("Invalid Base64 ciphertext", e)
        }
        if (cipherBytes.size < WifiCrypto.GCM_TAG_BITS / 8) {
            throw GeneralSecurityException("Ciphertext shorter than GCM tag")
        }

        synchronized(recvLock) {
            if (frame.s != expectedRecvSeq) {
                throw GeneralSecurityException("Replay or out-of-order frame detected (got=${frame.s}, expected=$expectedRecvSeq)")
            }
            val nonce = buildNonce(recvSalt, frame.s)
            val aad = buildAad(recvDirLabel, frame.s)
            val plaintextBytes = try {
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, recvKey, GCMParameterSpec(WifiCrypto.GCM_TAG_BITS, nonce))
                cipher.updateAAD(aad)
                cipher.doFinal(cipherBytes)
            } catch (e: AEADBadTagException) {
                throw GeneralSecurityException("Authenticated decryption failed (tampered message or wrong key)", e)
            }
            expectedRecvSeq++
            return String(plaintextBytes, Charsets.UTF_8)
        }
    }

    private fun buildNonce(salt4: ByteArray, seq: Long): ByteArray {
        val buf = ByteBuffer.allocate(WifiCrypto.GCM_NONCE_BYTES)
        buf.put(salt4)
        buf.putLong(seq)
        return buf.array()
    }

    private fun buildAad(dirLabel: String, seq: Long): ByteArray =
        "LUDU-V6:$dirLabel:$seq".toByteArray(Charsets.UTF_8)

    override fun toString(): String = "AesGcmSessionCipher(sendDir=$sendDirLabel, recvDir=$recvDirLabel, keys=****)"

    companion object {
        internal fun createPairForTest(seedLabel: String = "test-seed"): Pair<AesGcmSessionCipher, AesGcmSessionCipher> {
            val ikm = WifiCrypto.randomBytes(64)
            val cNonce = WifiCrypto.randomBytes(16)
            val hNonce = WifiCrypto.randomBytes(16)
            val keys = WifiCrypto.deriveDirectionalKeysFromJpake(
                jpakeKeyingMaterial = BigInteger(1, ikm),
                clientNonce = cNonce,
                hostNonce = hNonce,
                transcriptBytes = seedLabel.toByteArray(Charsets.UTF_8),
            )
            ikm.fill(0)
            val clientCipher = AesGcmSessionCipher(
                sendKeyBytes = keys.c2hKey,
                recvKeyBytes = keys.h2cKey,
                sendIvSalt4 = keys.c2hIvSalt,
                recvIvSalt4 = keys.h2cIvSalt,
                sendDirLabel = "C2H",
                recvDirLabel = "H2C",
            )
            val hostCipher = AesGcmSessionCipher(
                sendKeyBytes = keys.h2cKey,
                recvKeyBytes = keys.c2hKey,
                sendIvSalt4 = keys.h2cIvSalt,
                recvIvSalt4 = keys.c2hIvSalt,
                sendDirLabel = "H2C",
                recvDirLabel = "C2H",
            )
            keys.zeroize()
            return clientCipher to hostCipher
        }
    }
}

@Serializable
internal data class JpakeRound1Dto(
    val pid: String,
    val gx1: String,
    val gx2: String,
    val kp1: List<String>,
    val kp2: List<String>,
) {
    override fun toString(): String = "JpakeRound1Dto(pid=$pid, ****)"
}

@Serializable
internal data class JpakeRound2Dto(
    val pid: String,
    val a: String,
    val kp: List<String>,
) {
    override fun toString(): String = "JpakeRound2Dto(pid=$pid, ****)"
}

@Serializable
internal data class JpakeRound3Dto(
    val pid: String,
    val tag: String,
) {
    override fun toString(): String = "JpakeRound3Dto(pid=$pid, ****)"
}

@Serializable
internal sealed interface HandshakePacket {
    @Serializable @SerialName("pake_c1")
    data class ClientRound1(
        val v: Int = PROTOCOL_VERSION,
        val nonce: String,
        val r1: JpakeRound1Dto,
    ) : HandshakePacket {
        override fun toString(): String = "HandshakePacket.ClientRound1(v=$v, ****)"
    }

    @Serializable @SerialName("pake_h12")
    data class HostRound1And2(
        val v: Int = PROTOCOL_VERSION,
        val nonce: String,
        val r1: JpakeRound1Dto,
        val r2: JpakeRound2Dto,
    ) : HandshakePacket {
        override fun toString(): String = "HandshakePacket.HostRound1And2(v=$v, ****)"
    }

    @Serializable @SerialName("pake_c23")
    data class ClientRound2And3(
        val r2: JpakeRound2Dto,
        val r3: JpakeRound3Dto,
    ) : HandshakePacket {
        override fun toString(): String = "HandshakePacket.ClientRound2And3(****)"
    }

    @Serializable @SerialName("pake_h3")
    data class HostRound3(
        val r3: JpakeRound3Dto,
    ) : HandshakePacket {
        override fun toString(): String = "HandshakePacket.HostRound3(****)"
    }

    // Legacy Phase 4 (v5) init discriminator recognized strictly to return clean RejectReason.VERSION!
    @Serializable @SerialName("hs_init")
    data class LegacyV5Init(
        val v: Int = 5,
    ) : HandshakePacket

    @Serializable @SerialName("hs_fail")
    data class Fail(
        val reason: String,
    ) : HandshakePacket
}

/**
 * RFC 8236 J-PAKE (Password-Authenticated Key Exchange by Juggling) Handshake for Wi-Fi Multiplayer
 * powered by BouncyCastle's peer-reviewed [JPAKEParticipant] over [JPAKEPrimeOrderGroups.NIST_3072]:
 *
 *  1. Client -> Host : `pake_c1(v=6, clientNonce16, Round1[gx1, gx2, ZKP(x1), ZKP(x2)])`
 *  2. Host   -> Client: Validates Schnorr ZKPs; replies `pake_h12(v=6, hostNonce16, Round1, Round2[A, ZKP(x2*s)])`
 *                       (or `hs_fail(version | rate_limited)`).
 *  3. Client -> Host : Validates Host Round1 & Round2 ZKPs, derives 3072-bit PAKE secret `K`, and sends
 *                       `pake_c23(Round2[A, ZKP(x2*s)], Round3[HMAC_KeyConfirmation])`.
 *  4. Host   -> Client: Validates Client Round2 ZKP & Round3 confirmation tag.
 *                       - Wrong PIN -> records rate-limit failure, sends `hs_fail(bad_pin)`, closes socket.
 *                       - Valid PIN -> sends `pake_h3(Round3[HMAC_KeyConfirmation])` for mutual authentication.
 *
 * Why Offline PIN Dictionary Attacks Are Mathematically Eliminated:
 *  - Every message transmitted before explicit confirmation consists solely of ephemeral group elements
 *    blinded by 256-bit random exponents (`x1, x2, x3, x4`) and non-interactive Schnorr ZKPs.
 *  - Neither a passive packet sniffer NOR an active Rogue-Host/MITM impersonator who injects wrong-PIN
 *    Round 1/2 payloads can test offline PIN candidates against `pake_c23`, because the client's 4-digit
 *    PIN scalar `s` is multiplicatively masked by the client's secret random `x2` (`x2 * s mod q`).
 */
object WifiHandshake {
    internal const val CLIENT_PARTICIPANT_ID = "ludu_client_v6"
    internal const val HOST_PARTICIPANT_ID = "ludu_host_v6"

    internal fun newParticipant(participantId: String, pinChars: CharArray): JPAKEParticipant =
        JPAKEParticipant(
            participantId,
            pinChars,
            JPAKEPrimeOrderGroups.NIST_3072,
            SHA256Digest(),
            WifiCrypto.secureRandom,
        )

    suspend fun performClientHandshake(
        input: InputStream,
        output: OutputStream,
        pin: String,
        timeoutMs: Long = WifiCrypto.HANDSHAKE_TIMEOUT_MS,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    ): AesGcmSessionCipher = withContext(ioDispatcher) {
        withTimeout(timeoutMs) {
            val cleanPin = pin.trim()
            if (!RoomSecurity.isWellFormedPin(cleanPin)) {
                throw HandshakeFailureException(RejectReason.BAD_PIN, "Malformed 4-digit PIN")
            }

            val pinChars = cleanPin.toCharArray()
            val participant = try {
                newParticipant(CLIENT_PARTICIPANT_ID, pinChars)
            } finally {
                pinChars.fill('\u0000')
            }

            val clientNonce = WifiCrypto.randomBytes(WifiCrypto.HANDSHAKE_NONCE_BYTES)
            val cR1 = participant.createRound1PayloadToSend()
            val cR1Dto = encodeRound1(cR1)
            val c1Packet = HandshakePacket.ClientRound1(
                v = PROTOCOL_VERSION,
                nonce = Base64Codec.encode(clientNonce),
                r1 = cR1Dto,
            )
            writePacket(output, c1Packet)

            val respPkt = readPacket(input)
            if (respPkt is HandshakePacket.Fail) {
                throw HandshakeFailureException(respPkt.reason)
            }
            val h12 = respPkt as? HandshakePacket.HostRound1And2
                ?: throw HandshakeFailureException(RejectReason.VERSION, "Unexpected handshake response")
            if (h12.v != PROTOCOL_VERSION) {
                throw HandshakeFailureException(RejectReason.VERSION, "Protocol version mismatch")
            }

            val hostNonce = decodeFixedNonce(h12.nonce)
            val hR1 = decodeRound1(h12.r1, expectedPid = HOST_PARTICIPANT_ID)
            val hR2 = decodeRound2(h12.r2, expectedPid = HOST_PARTICIPANT_ID)

            try {
                participant.validateRound1PayloadReceived(hR1)
            } catch (e: CryptoException) {
                throw HandshakeFailureException(RejectReason.AUTH_FAILED, "Host Round 1 ZKP failed: ${e.message}")
            }

            val cR2 = participant.createRound2PayloadToSend()

            try {
                participant.validateRound2PayloadReceived(hR2)
            } catch (e: CryptoException) {
                throw HandshakeFailureException(RejectReason.AUTH_FAILED, "Host Round 2 ZKP failed: ${e.message}")
            }

            val keyingMaterial = participant.calculateKeyingMaterial()
            val cR3 = participant.createRound3PayloadToSend(keyingMaterial)
            val c23Packet = HandshakePacket.ClientRound2And3(
                r2 = encodeRound2(cR2),
                r3 = encodeRound3(cR3),
            )
            writePacket(output, c23Packet)

            val finalPkt = readPacket(input)
            if (finalPkt is HandshakePacket.Fail) {
                throw HandshakeFailureException(finalPkt.reason)
            }
            val h3 = finalPkt as? HandshakePacket.HostRound3
                ?: throw HandshakeFailureException(RejectReason.AUTH_FAILED, "Expected pake_h3")

            val hR3 = decodeRound3(h3.r3, expectedPid = HOST_PARTICIPANT_ID)
            try {
                participant.validateRound3PayloadReceived(hR3, keyingMaterial)
            } catch (e: CryptoException) {
                throw HandshakeFailureException(RejectReason.AUTH_FAILED, "Host mutual key confirmation failed")
            }

            val transcriptBytes = buildTranscriptBytes(c1Packet, h12, c23Packet)
            val keys = WifiCrypto.deriveDirectionalKeysFromJpake(
                jpakeKeyingMaterial = keyingMaterial,
                clientNonce = clientNonce,
                hostNonce = hostNonce,
                transcriptBytes = transcriptBytes,
            )
            try {
                AesGcmSessionCipher(
                    sendKeyBytes = keys.c2hKey,
                    recvKeyBytes = keys.h2cKey,
                    sendIvSalt4 = keys.c2hIvSalt,
                    recvIvSalt4 = keys.h2cIvSalt,
                    sendDirLabel = "C2H",
                    recvDirLabel = "H2C",
                )
            } finally {
                keys.zeroize()
            }
        }
    }

    suspend fun performHostHandshake(
        input: InputStream,
        output: OutputStream,
        expectedRoomPin: String,
        timeoutMs: Long = WifiCrypto.HANDSHAKE_TIMEOUT_MS,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
        peerAddress: String = "peer",
        rateLimiter: PinAttemptRateLimiter? = null,
    ): AesGcmSessionCipher = withContext(ioDispatcher) {
        withTimeout(timeoutMs) {
            val cleanExpectedPin = expectedRoomPin.trim()
            if (!RoomSecurity.isWellFormedPin(cleanExpectedPin)) {
                throw HandshakeFailureException(RejectReason.AUTH_FAILED, "Host PIN not configured")
            }

            if (rateLimiter?.isLockedOut(peerAddress) == true) {
                try { writePacket(output, HandshakePacket.Fail(RejectReason.RATE_LIMITED)) } catch (_: Exception) {}
                throw HandshakeFailureException(RejectReason.RATE_LIMITED, "Peer temporarily rate-limited")
            }

            val initPkt = try {
                readPacket(input)
            } catch (e: HandshakeFailureException) {
                if (e.reason == RejectReason.VERSION) {
                    try { writePacket(output, HandshakePacket.Fail(RejectReason.VERSION)) } catch (_: Exception) {}
                }
                throw e
            }

            if (initPkt is HandshakePacket.LegacyV5Init) {
                try { writePacket(output, HandshakePacket.Fail(RejectReason.VERSION)) } catch (_: Exception) {}
                throw HandshakeFailureException(RejectReason.VERSION, "Legacy v5 ECDH client rejected")
            }

            val c1 = initPkt as? HandshakePacket.ClientRound1 ?: run {
                try { writePacket(output, HandshakePacket.Fail(RejectReason.VERSION)) } catch (_: Exception) {}
                throw HandshakeFailureException(RejectReason.VERSION, "Expected pake_c1")
            }
            if (c1.v != PROTOCOL_VERSION) {
                try { writePacket(output, HandshakePacket.Fail(RejectReason.VERSION)) } catch (_: Exception) {}
                throw HandshakeFailureException(RejectReason.VERSION, "Client protocol version ${c1.v} != $PROTOCOL_VERSION")
            }

            val clientNonce = decodeFixedNonce(c1.nonce)
            val cR1 = decodeRound1(c1.r1, expectedPid = CLIENT_PARTICIPANT_ID)

            val pinChars = cleanExpectedPin.toCharArray()
            val participant = try {
                newParticipant(HOST_PARTICIPANT_ID, pinChars)
            } finally {
                pinChars.fill('\u0000')
            }

            val hR1 = participant.createRound1PayloadToSend()
            try {
                participant.validateRound1PayloadReceived(cR1)
            } catch (e: CryptoException) {
                throw HandshakeFailureException(RejectReason.AUTH_FAILED, "Client Round 1 ZKP failed: ${e.message}")
            }

            val hostNonce = WifiCrypto.randomBytes(WifiCrypto.HANDSHAKE_NONCE_BYTES)
            val hR2 = participant.createRound2PayloadToSend()
            val h12Packet = HandshakePacket.HostRound1And2(
                v = PROTOCOL_VERSION,
                nonce = Base64Codec.encode(hostNonce),
                r1 = encodeRound1(hR1),
                r2 = encodeRound2(hR2),
            )
            writePacket(output, h12Packet)

            val secondPkt = readPacket(input)
            val c23 = secondPkt as? HandshakePacket.ClientRound2And3
                ?: throw HandshakeFailureException(RejectReason.AUTH_FAILED, "Expected pake_c23")

            val cR2 = decodeRound2(c23.r2, expectedPid = CLIENT_PARTICIPANT_ID)
            val cR3 = decodeRound3(c23.r3, expectedPid = CLIENT_PARTICIPANT_ID)

            try {
                participant.validateRound2PayloadReceived(cR2)
            } catch (e: CryptoException) {
                throw HandshakeFailureException(RejectReason.AUTH_FAILED, "Client Round 2 ZKP failed: ${e.message}")
            }

            val keyingMaterial = participant.calculateKeyingMaterial()
            // Compute hR3 in memory first to respect BouncyCastle's strict state progression (50 -> 60 -> 70),
            // NEVER transmitting it unless validateRound3PayloadReceived succeeds below!
            val hR3 = participant.createRound3PayloadToSend(keyingMaterial)

            try {
                participant.validateRound3PayloadReceived(cR3, keyingMaterial)
            } catch (_: CryptoException) {
                rateLimiter?.recordFailure(peerAddress)
                try { writePacket(output, HandshakePacket.Fail(RejectReason.BAD_PIN)) } catch (_: Exception) {}
                throw HandshakeFailureException(RejectReason.BAD_PIN, "J-PAKE Round 3 PIN confirmation failed")
            }

            rateLimiter?.recordSuccess(peerAddress)
            writePacket(output, HandshakePacket.HostRound3(r3 = encodeRound3(hR3)))

            val transcriptBytes = buildTranscriptBytes(c1, h12Packet, c23)
            val keys = WifiCrypto.deriveDirectionalKeysFromJpake(
                jpakeKeyingMaterial = keyingMaterial,
                clientNonce = clientNonce,
                hostNonce = hostNonce,
                transcriptBytes = transcriptBytes,
            )
            try {
                AesGcmSessionCipher(
                    sendKeyBytes = keys.h2cKey,
                    recvKeyBytes = keys.c2hKey,
                    sendIvSalt4 = keys.h2cIvSalt,
                    recvIvSalt4 = keys.c2hIvSalt,
                    sendDirLabel = "H2C",
                    recvDirLabel = "C2H",
                )
            } finally {
                keys.zeroize()
            }
        }
    }

    internal fun encodeRound1(p: JPAKERound1Payload): JpakeRound1Dto = JpakeRound1Dto(
        pid = p.participantId,
        gx1 = encodeBigInt(p.gx1),
        gx2 = encodeBigInt(p.gx2),
        kp1 = p.knowledgeProofForX1.map(::encodeBigInt),
        kp2 = p.knowledgeProofForX2.map(::encodeBigInt),
    )

    internal fun decodeRound1(dto: JpakeRound1Dto, expectedPid: String): JPAKERound1Payload {
        if (dto.pid != expectedPid || dto.kp1.size != 2 || dto.kp2.size != 2) {
            throw HandshakeFailureException(RejectReason.AUTH_FAILED, "Malformed J-PAKE Round 1 DTO")
        }
        return JPAKERound1Payload(
            dto.pid,
            decodeBigInt(dto.gx1),
            decodeBigInt(dto.gx2),
            Array(2) { decodeBigInt(dto.kp1[it]) },
            Array(2) { decodeBigInt(dto.kp2[it]) },
        )
    }

    internal fun encodeRound2(p: JPAKERound2Payload): JpakeRound2Dto = JpakeRound2Dto(
        pid = p.participantId,
        a = encodeBigInt(p.a),
        kp = p.knowledgeProofForX2s.map(::encodeBigInt),
    )

    internal fun decodeRound2(dto: JpakeRound2Dto, expectedPid: String): JPAKERound2Payload {
        if (dto.pid != expectedPid || dto.kp.size != 2) {
            throw HandshakeFailureException(RejectReason.AUTH_FAILED, "Malformed J-PAKE Round 2 DTO")
        }
        return JPAKERound2Payload(
            dto.pid,
            decodeBigInt(dto.a),
            Array(2) { decodeBigInt(dto.kp[it]) },
        )
    }

    internal fun encodeRound3(p: JPAKERound3Payload): JpakeRound3Dto = JpakeRound3Dto(
        pid = p.participantId,
        tag = encodeBigInt(p.macTag),
    )

    internal fun decodeRound3(dto: JpakeRound3Dto, expectedPid: String): JPAKERound3Payload {
        if (dto.pid != expectedPid) {
            throw HandshakeFailureException(RejectReason.AUTH_FAILED, "Malformed J-PAKE Round 3 DTO")
        }
        return JPAKERound3Payload(dto.pid, decodeBigInt(dto.tag))
    }

    private fun encodeBigInt(v: BigInteger): String = Base64Codec.encode(v.toByteArray())

    private fun decodeBigInt(b64: String): BigInteger {
        val bytes = try {
            Base64Codec.decode(b64)
        } catch (_: Exception) {
            throw HandshakeFailureException(RejectReason.AUTH_FAILED, "Invalid Base64 BigInteger")
        }
        if (bytes.isEmpty() || bytes.size > WifiCrypto.MAX_JPAKE_BIGINT_BYTES) {
            throw HandshakeFailureException(RejectReason.AUTH_FAILED, "J-PAKE integer out of bounds")
        }
        return BigInteger(bytes)
    }

    private fun decodeFixedNonce(b64: String): ByteArray {
        val bytes = try {
            Base64Codec.decode(b64)
        } catch (_: Exception) {
            throw HandshakeFailureException(RejectReason.AUTH_FAILED, "Invalid nonce encoding")
        }
        if (bytes.size != WifiCrypto.HANDSHAKE_NONCE_BYTES) {
            throw HandshakeFailureException(RejectReason.AUTH_FAILED, "Invalid nonce length")
        }
        return bytes
    }

    private fun buildTranscriptBytes(
        c1: HandshakePacket.ClientRound1,
        h12: HandshakePacket.HostRound1And2,
        c23: HandshakePacket.ClientRound2And3,
    ): ByteArray = WifiCrypto.sha256(
        ProtocolJson.encodeToString(HandshakePacket.serializer(), c1).toByteArray(Charsets.UTF_8),
        ProtocolJson.encodeToString(HandshakePacket.serializer(), h12).toByteArray(Charsets.UTF_8),
        ProtocolJson.encodeToString(HandshakePacket.serializer(), c23).toByteArray(Charsets.UTF_8),
    )

    private fun writePacket(output: OutputStream, pkt: HandshakePacket) {
        val json = ProtocolJson.encodeToString(HandshakePacket.serializer(), pkt) + "\n"
        output.write(json.toByteArray(Charsets.UTF_8))
        output.flush()
    }

    private fun readPacket(input: InputStream): HandshakePacket {
        when (val res = readBoundedUtf8Line(input, WifiCrypto.HANDSHAKE_MAX_LINE_BYTES)) {
            is BoundedLineResult.Eof -> throw HandshakeFailureException(RejectReason.AUTH_FAILED, "EOF during handshake")
            is BoundedLineResult.TooLong -> throw HandshakeFailureException(RejectReason.AUTH_FAILED, "Oversized handshake packet")
            is BoundedLineResult.Ok -> {
                return try {
                    ProtocolJson.decodeFromString(HandshakePacket.serializer(), res.line)
                } catch (_: Exception) {
                    throw HandshakeFailureException(RejectReason.VERSION, "Unrecognized handshake packet")
                }
            }
        }
    }
}
