package com.ludu.game.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.ludu.game.engine.GameState
import com.ludu.game.engine.Phase
import com.ludu.game.engine.RuleSet
import com.ludu.game.net.HostSessionRegistry
import com.ludu.game.net.ProtocolValidator
import com.ludu.game.net.RoomSecurity
import com.ludu.game.net.Seat
import com.ludu.game.net.SeatType
import com.ludu.game.net.WifiCrypto
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Authenticated local encryption abstraction (`AES-256-GCM` with 128-bit tag & domain-separated AAD)
 * backed in production by Android Hardware/System Keystore ([AndroidKeystoreVaultCipher]) and in
 * JVM unit tests by [SoftwareAesGcmVaultCipher].
 */
interface VaultCipher {
    fun encrypt(plaintext: ByteArray, aad: ByteArray): ByteArray
    fun decrypt(envelope: ByteArray, aad: ByteArray): ByteArray
}

/**
 * Hardware-backed Android Keystore AES-256-GCM cipher (`AndroidKeyStore`, API 24+).
 *
 * Uses keystore-generated randomized IVs (`setRandomizedEncryptionRequired(true)`) so caller IV
 * reuse is impossible. Automatically rotates/recreates the master key if the keystore entry becomes
 * permanently invalidated (e.g., OS lockscreen reset), failing closed without crashing the app.
 */
class AndroidKeystoreVaultCipher(
    private val keyAlias: String = DEFAULT_KEY_ALIAS,
) : VaultCipher {

    @Synchronized
    private fun getOrCreateSecretKey(forceRecreate: Boolean = false): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        if (forceRecreate && ks.containsAlias(keyAlias)) {
            runCatching { ks.deleteEntry(keyAlias) }
        }
        val existing = runCatching {
            (ks.getEntry(keyAlias, null) as? KeyStore.SecretKeyEntry)?.secretKey
        }.getOrNull()
        if (existing != null) return existing

        val kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        kg.init(spec)
        return kg.generateKey()
    }

    override fun encrypt(plaintext: ByteArray, aad: ByteArray): ByteArray {
        val cipher = try {
            Cipher.getInstance(TRANSFORMATION).apply {
                init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey(forceRecreate = false))
            }
        } catch (_: Exception) {
            Cipher.getInstance(TRANSFORMATION).apply {
                init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey(forceRecreate = true))
            }
        }
        cipher.updateAAD(aad)
        val iv = cipher.iv ?: throw GeneralSecurityException("Missing Keystore GCM IV")
        if (iv.size !in 12..16) throw GeneralSecurityException("Unexpected GCM IV length")
        val ct = cipher.doFinal(plaintext)
        return packEnvelope(iv, ct)
    }

    override fun decrypt(envelope: ByteArray, aad: ByteArray): ByteArray {
        val (iv, ct) = unpackEnvelope(envelope)
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val key = (ks.getEntry(keyAlias, null) as? KeyStore.SecretKeyEntry)?.secretKey
            ?: throw GeneralSecurityException("Keystore key missing")
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        cipher.updateAAD(aad)
        return cipher.doFinal(ct)
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val DEFAULT_KEY_ALIAS = "ludu_royal_session_vault_v1"
        internal const val TRANSFORMATION = "AES/GCM/NoPadding"
        internal const val GCM_TAG_BITS = 128
        internal const val ENVELOPE_VERSION: Byte = 1

        internal fun packEnvelope(iv: ByteArray, ciphertextWithTag: ByteArray): ByteArray {
            val out = ByteArray(2 + iv.size + ciphertextWithTag.size)
            out[0] = ENVELOPE_VERSION
            out[1] = iv.size.toByte()
            System.arraycopy(iv, 0, out, 2, iv.size)
            System.arraycopy(ciphertextWithTag, 0, out, 2 + iv.size, ciphertextWithTag.size)
            return out
        }

        internal fun unpackEnvelope(envelope: ByteArray): Pair<ByteArray, ByteArray> {
            if (envelope.size < 2 + 12 + 16) {
                throw GeneralSecurityException("Truncated vault envelope")
            }
            if (envelope[0] != ENVELOPE_VERSION) {
                throw GeneralSecurityException("Unsupported vault envelope version: ${envelope[0]}")
            }
            val ivLen = envelope[1].toInt() and 0xFF
            if (ivLen !in 12..16 || envelope.size < 2 + ivLen + 16) {
                throw GeneralSecurityException("Invalid vault IV header")
            }
            val iv = envelope.copyOfRange(2, 2 + ivLen)
            val ct = envelope.copyOfRange(2 + ivLen, envelope.size)
            return iv to ct
        }
    }
}

/**
 * Pure JCA 256-bit `AES/GCM/NoPadding` vault cipher sharing the exact same binary envelope and
 * 128-bit authentication tag verification as [AndroidKeystoreVaultCipher] for deterministic JVM tests.
 */
class SoftwareAesGcmVaultCipher(
    keyBytes: ByteArray = WifiCrypto.randomBytes(WifiCrypto.AES_KEY_BYTES),
) : VaultCipher {
    init {
        require(keyBytes.size == WifiCrypto.AES_KEY_BYTES) { "Expected 256-bit AES key" }
    }

    private val key = SecretKeySpec(keyBytes.copyOf(), "AES")

    override fun encrypt(plaintext: ByteArray, aad: ByteArray): ByteArray {
        val iv = WifiCrypto.randomBytes(WifiCrypto.GCM_NONCE_BYTES)
        val cipher = Cipher.getInstance(AndroidKeystoreVaultCipher.TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(AndroidKeystoreVaultCipher.GCM_TAG_BITS, iv))
        cipher.updateAAD(aad)
        val ct = cipher.doFinal(plaintext)
        return AndroidKeystoreVaultCipher.packEnvelope(iv, ct)
    }

    override fun decrypt(envelope: ByteArray, aad: ByteArray): ByteArray {
        val (iv, ct) = AndroidKeystoreVaultCipher.unpackEnvelope(envelope)
        val cipher = Cipher.getInstance(AndroidKeystoreVaultCipher.TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(AndroidKeystoreVaultCipher.GCM_TAG_BITS, iv))
        cipher.updateAAD(aad)
        return cipher.doFinal(ct)
    }
}

@Serializable
data class PersistedClientReconnect(
    val roomId: String,
    val host: String,
    val port: Int,
    val pin: String,
    val clientId: String,
    val reconnectToken: String,
    val expiresAtEpochMs: Long,
    val savedAtEpochMs: Long,
    val onlineRoomCode: String = "",
) {
    override fun toString(): String =
        "PersistedClientReconnect(roomId=$roomId, host=$host, port=$port, onlineRoomCode=$onlineRoomCode, clientId=$clientId, expiresAtEpochMs=$expiresAtEpochMs, pin=****, reconnectToken=****)"
}

@Serializable
data class PersistedHostSession(
    val registry: HostSessionRegistry.RegistrySnapshot,
    val rules: RuleSet,
    val lobbySeats: List<Seat>,
    val gameSeats: List<Seat>,
    val gameState: GameState,
    val savedAtEpochMs: Long,
    val expiresAtEpochMs: Long,
    val onlineRoomCode: String = "",
) {
    override fun toString(): String =
        "PersistedHostSession(roomId=${registry.roomId}, onlineRoomCode=$onlineRoomCode, version=${gameState.version}, phase=${gameState.phase}, expiresAtEpochMs=$expiresAtEpochMs)"
}

/**
 * Encrypted, no-backup local storage for Client Reconnection state and Host Process Recovery snapshots.
 *
 * Security & Privacy guarantees:
 *  - Stored exclusively inside `context.noBackupFilesDir/ludu_secure_vault` so tokens and PINs
 *    are NEVER uploaded to Android Auto Backup or exported via `adb backup` / device transfer.
 *  - Client state (`client_reconnect_v1.bin`) and Host state (`host_recovery_v1.bin`) are stored
 *    separately with distinct AEAD domain AADs so cross-file substitution fails authentication.
 *  - Atomic write-fsync-rename prevents half-written corrupted files on sudden OS process kill.
 *  - Strict semantic validation rejects expired, incomplete, or inconsistent game snapshots.
 */
class SecureSessionStore(
    private val vaultDir: File,
    private val cipher: VaultCipher = AndroidKeystoreVaultCipher(),
    private val clockMs: () -> Long = { System.currentTimeMillis() },
) {
    constructor(context: Context) : this(
        vaultDir = File(context.applicationContext.noBackupFilesDir, VAULT_DIR_NAME),
        cipher = AndroidKeystoreVaultCipher(),
    )

    private val ioLock = Any()
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val clientFile: File get() = File(vaultDir, CLIENT_FILE_NAME)
    private val hostFile: File get() = File(vaultDir, HOST_FILE_NAME)

    // ------------------------------------------------------------------- Client Reconnection State

    fun saveClientReconnect(record: PersistedClientReconnect) {
        if (!isValidClientRecord(record)) return
        val bytes = json.encodeToString(PersistedClientReconnect.serializer(), record).toByteArray(Charsets.UTF_8)
        writeEncryptedAtomic(clientFile, bytes, CLIENT_AAD)
    }

    fun loadClientReconnect(): PersistedClientReconnect? {
        val plainBytes = readEncryptedOrDelete(clientFile, CLIENT_AAD) ?: return null
        val decoded = try {
            json.decodeFromString(PersistedClientReconnect.serializer(), String(plainBytes, Charsets.UTF_8))
        } catch (_: Exception) {
            clearClientReconnect()
            return null
        } finally {
            plainBytes.fill(0)
        }
        val now = clockMs()
        if (!isValidClientRecord(decoded) || now > decoded.expiresAtEpochMs) {
            clearClientReconnect()
            return null
        }
        return decoded
    }

    fun clearClientReconnect() {
        synchronized(ioLock) {
            deleteQuietly(clientFile)
            deleteQuietly(File(vaultDir, "$CLIENT_FILE_NAME.tmp"))
        }
    }

    // ------------------------------------------------------------------- Host Process Recovery Snapshot

    fun saveHostSession(snapshot: PersistedHostSession): Boolean {
        if (!isValidHostSnapshot(snapshot)) return false
        val bytes = json.encodeToString(PersistedHostSession.serializer(), snapshot).toByteArray(Charsets.UTF_8)
        return writeEncryptedAtomic(hostFile, bytes, HOST_AAD)
    }

    fun loadHostSession(): PersistedHostSession? {
        val plainBytes = readEncryptedOrDelete(hostFile, HOST_AAD) ?: return null
        val decoded = try {
            json.decodeFromString(PersistedHostSession.serializer(), String(plainBytes, Charsets.UTF_8))
        } catch (_: Exception) {
            clearHostSession()
            return null
        } finally {
            plainBytes.fill(0)
        }
        val now = clockMs()
        if (!isValidHostSnapshot(decoded) || now > decoded.expiresAtEpochMs) {
            clearHostSession()
            return null
        }
        return decoded
    }

    fun clearHostSession() {
        synchronized(ioLock) {
            deleteQuietly(hostFile)
            deleteQuietly(File(vaultDir, "$HOST_FILE_NAME.tmp"))
        }
    }

    fun clearAll() {
        synchronized(ioLock) {
            clearClientReconnect()
            clearHostSession()
            vaultDir.listFiles()?.forEach { deleteQuietly(it) }
        }
    }

    // ------------------------------------------------------------------- Validation & Atomic Disk IO

    private fun isValidOnlineRoomCode(code: String): Boolean =
        code.length in 4..6 && code.all { it in '0'..'9' }

    private fun isValidClientRecord(r: PersistedClientReconnect): Boolean {
        val isOnline = r.onlineRoomCode.isNotEmpty()
        if (isOnline) {
            if (!isValidOnlineRoomCode(r.onlineRoomCode)) return false
        } else {
            if (r.host.isBlank() || r.port !in 1..65535) return false
            if (!RoomSecurity.isWellFormedPin(r.pin)) return false
        }
        if (r.clientId.isBlank() || r.reconnectToken.length < 16) return false
        if (r.expiresAtEpochMs <= 0L || r.savedAtEpochMs <= 0L) return false
        return true
    }

    fun isValidHostSnapshot(s: PersistedHostSession): Boolean {
        if (s.registry.roomId.isBlank()) return false
        val isOnline = s.onlineRoomCode.isNotEmpty()
        if (isOnline) {
            if (!isValidOnlineRoomCode(s.onlineRoomCode) || s.registry.roomPin.isNotEmpty()) return false
        } else {
            if (!RoomSecurity.isWellFormedPin(s.registry.roomPin)) return false
        }
        if (s.expiresAtEpochMs <= 0L || s.savedAtEpochMs <= 0L) return false
        if (!ProtocolValidator.isValidRuleSet(s.rules)) return false
        if (!ProtocolValidator.isValidLobbySeats(s.lobbySeats)) return false
        if (!ProtocolValidator.isValidActiveSeats(s.gameSeats)) return false
        if (s.rules.teamPlay && s.gameSeats.size != 4) return false
        if (s.gameState.phase == Phase.OVER) return false
        if (!ProtocolValidator.isValidGameState(s.gameState, s.gameSeats.size)) return false

        // Seat colors must strictly match GameState player colors in identical turn order
        val seatColors = s.gameSeats.map { it.color }
        val stateColors = s.gameState.players.map { it.color }
        if (seatColors != stateColors) return false

        // Every remote client owner referenced by an active seat must exist & not be kicked
        val validSessionIds = s.registry.sessions.filter { !it.kicked && it.clientId.isNotBlank() && it.reconnectToken.isNotBlank() }
            .map { it.clientId }
            .toSet()
        for (seat in s.gameSeats) {
            if (seat.type == SeatType.REMOTE && seat.owner !in validSessionIds) {
                return false
            }
            if (seat.owner.startsWith("c") && seat.owner != "host" && seat.owner !in validSessionIds) {
                return false
            }
        }
        return true
    }

    private fun writeEncryptedAtomic(target: File, plaintext: ByteArray, aad: ByteArray): Boolean {
        synchronized(ioLock) {
            val tmpFile = File(vaultDir, "${target.name}.tmp")
            return try {
                if (!vaultDir.exists() && !vaultDir.mkdirs()) return false
                val encrypted = cipher.encrypt(plaintext, aad)
                FileOutputStream(tmpFile).use { fos ->
                    fos.write(encrypted)
                    fos.flush()
                    runCatching { fos.fd.sync() }
                }
                if (target.exists() && !tmpFile.renameTo(target)) {
                    deleteQuietly(target)
                    if (!tmpFile.renameTo(target)) {
                        target.writeBytes(encrypted)
                        deleteQuietly(tmpFile)
                    }
                } else if (!target.exists() && !tmpFile.renameTo(target)) {
                    target.writeBytes(encrypted)
                    deleteQuietly(tmpFile)
                }
                true
            } catch (_: Exception) {
                deleteQuietly(tmpFile)
                false
            } finally {
                plaintext.fill(0)
            }
        }
    }

    private fun readEncryptedOrDelete(target: File, aad: ByteArray): ByteArray? {
        synchronized(ioLock) {
            if (!target.exists() || !target.isFile) return null
            val len = target.length()
            if (len <= 0L || len > MAX_VAULT_FILE_BYTES) {
                deleteQuietly(target)
                return null
            }
            return try {
                val envelope = target.readBytes()
                cipher.decrypt(envelope, aad)
            } catch (_: Exception) {
                deleteQuietly(target)
                null
            }
        }
    }

    private fun deleteQuietly(file: File) {
        try {
            if (file.exists()) file.delete()
        } catch (_: Exception) {}
    }

    companion object {
        const val VAULT_DIR_NAME = "ludu_secure_vault"
        private const val CLIENT_FILE_NAME = "client_reconnect_v1.bin"
        private const val HOST_FILE_NAME = "host_recovery_v1.bin"
        private const val MAX_VAULT_FILE_BYTES = 128 * 1024L
        const val HOST_SNAPSHOT_TTL_MS = 30L * 60L * 1_000L // 30 minutes
        private val CLIENT_AAD = "LUDU-ROYAL-VAULT-CLIENT-V1".toByteArray(Charsets.UTF_8)
        private val HOST_AAD = "LUDU-ROYAL-VAULT-HOST-V1".toByteArray(Charsets.UTF_8)
    }
}
