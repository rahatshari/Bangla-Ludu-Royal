package com.ludu.game.net

import android.util.Log
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.InputStream
import java.io.OutputStream
import java.net.SocketTimeoutException
import java.security.GeneralSecurityException
import java.util.concurrent.atomic.AtomicBoolean

sealed interface BoundedLineResult {
    data class Ok(val line: String) : BoundedLineResult
    data object Eof : BoundedLineResult
    data object TooLong : BoundedLineResult
}

/**
 * Reads a single UTF-8 `\n`-terminated line up to [maxBytes] bytes without allocating
 * unbounded heap memory (prevents remote OOM DoS on open LAN sockets).
 */
internal fun readBoundedUtf8Line(
    input: InputStream,
    maxBytes: Int = Link.MAX_LINE_BYTES,
): BoundedLineResult {
    val buffer = ByteArrayOutputStream(256)
    while (true) {
        val b = input.read()
        if (b == -1) {
            return if (buffer.size() == 0) {
                BoundedLineResult.Eof
            } else {
                BoundedLineResult.Ok(buffer.toString(Charsets.UTF_8.name()).trimEnd('\r'))
            }
        }
        if (b == '\n'.code) {
            return BoundedLineResult.Ok(buffer.toString(Charsets.UTF_8.name()).trimEnd('\r'))
        }
        if (buffer.size() >= maxBytes) {
            return BoundedLineResult.TooLong
        }
        buffer.write(b)
    }
}

/**
 * A bidirectional, bounded line-based message link over any byte stream
 * (TCP socket for WiFi/hotspot, RFCOMM socket for Bluetooth).
 *
 * When [sessionCipher] is supplied (all Wi-Fi/Hotspot connections in Phase 4), every outgoing
 * [Msg] is encrypted and authenticated with AES-256-GCM + monotonic sequence numbers, and any
 * unencrypted, modified, replayed, or out-of-order incoming frame terminates the connection
 * immediately with [REASON_SECURITY].
 */
class Link(
    input: InputStream,
    output: OutputStream,
    private val closeable: Closeable,
    val label: String,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val sessionCipher: AesGcmSessionCipher? = null,
) {
    private val bufferedInput = if (input is BufferedInputStream) input else BufferedInputStream(input, 4096)
    private val writer = output.bufferedWriter(Charsets.UTF_8)
    private val writeLock = Mutex()
    private val closed = AtomicBoolean(false)

    val isEncrypted: Boolean get() = sessionCipher != null

    /** Id assigned by the host after [Msg.Hello] (host side only). */
    @Volatile
    var clientId: String = ""

    /** Protocol capability bitmask advertised by peer in [Msg.Hello.caps] (host side). */
    @Volatile
    var peerCaps: Int = 0

    /** Exponentially smoothed Ping/Pong round-trip latency in milliseconds (`0` = not measured yet). */
    @Volatile
    var lastRttMs: Long = 0L

    /** Optional listener invoked immediately whenever a fresh [Msg.Pong] RTT sample is measured. */
    @Volatile
    var onRttUpdated: ((Long) -> Unit)? = null

    /** Timestamp (ms) of the most recent valid frame received on this link (used by Ping/Pong watchdog). */
    @Volatile
    var lastSeenMs: Long = clockMs()
        private set

    /** Diagnostic reason why the link closed (`""`, `"eof"`, `"oversized"`, `"malformed"`, `"security"`, `"timeout"`, `"io"`). */
    @Volatile
    var closeReason: String = ""
        private set

    val isClosed: Boolean get() = closed.get()

    /** Reads the exact clock source backing [lastSeenMs] and [Msg.Ping]/[Msg.Pong] RTT deltas. */
    fun nowClockMs(): Long = clockMs()

    fun touchSeen() {
        lastSeenMs = clockMs()
    }

    fun startReading(
        scope: CoroutineScope,
        onMessage: suspend (Msg) -> Unit,
        onClosed: suspend () -> Unit,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
        callbackDispatcher: CoroutineDispatcher = Dispatchers.Main,
    ): Job = scope.launch(ioDispatcher) {
        var consecutiveMalformed = 0
        try {
            while (!isClosed) {
                val res = readBoundedUtf8Line(bufferedInput, MAX_LINE_BYTES)
                when (res) {
                    is BoundedLineResult.Eof -> {
                        if (closeReason.isEmpty()) closeReason = REASON_EOF
                        break
                    }
                    is BoundedLineResult.TooLong -> {
                        safeLogWarn("Frame exceeded $MAX_LINE_BYTES bytes on $label; closing connection")
                        closeReason = REASON_OVERSIZED
                        break
                    }
                    is BoundedLineResult.Ok -> {
                        val rawLine = res.line
                        if (rawLine.isBlank()) continue

                        val jsonLine = if (sessionCipher != null) {
                            try {
                                sessionCipher.decryptFrame(rawLine)
                            } catch (e: GeneralSecurityException) {
                                // Never log frame contents, keys, or nonces; terminate immediately on any AEAD/replay failure
                                safeLogWarn("Encrypted frame authentication/replay failure on $label: ${e.javaClass.simpleName}")
                                closeReason = REASON_SECURITY
                                break
                            }
                        } else {
                            rawLine
                        }

                        val msg = try {
                            decodeMsg(jsonLine)
                        } catch (e: Exception) {
                            consecutiveMalformed++
                            // Never log raw `jsonLine` so malformed Hello payloads cannot leak PINs/tokens to Logcat
                            safeLogWarn("Malformed JSON frame ($consecutiveMalformed) on $label: ${e.javaClass.simpleName}")
                            if (consecutiveMalformed >= MAX_CONSECUTIVE_MALFORMED) {
                                closeReason = REASON_MALFORMED
                                break
                            }
                            continue
                        }
                        consecutiveMalformed = 0
                        touchSeen()
                        // Auto-respond to Ping & measure live RTT on Pong at transport level
                        if (msg is Msg.Ping) {
                            send(Msg.Pong(msg.ts))
                        } else if (msg is Msg.Pong && msg.ts > 0L) {
                            val sample = (clockMs() - msg.ts).coerceIn(1L, 30_000L)
                            val prev = lastRttMs
                            val smoothed = when {
                                prev <= 0L -> sample
                                sample < prev -> (prev * 2L + sample * 3L) / 5L
                                else -> (prev * 3L + sample * 2L) / 5L
                            }
                            lastRttMs = smoothed
                            onRttUpdated?.invoke(smoothed)
                        }
                        withContext(callbackDispatcher) { onMessage(msg) }
                    }
                }
            }
        } catch (_: SocketTimeoutException) {
            if (closeReason.isEmpty()) closeReason = REASON_TIMEOUT
            safeLogInfo("Link $label read timed out")
        } catch (e: Exception) {
            if (closeReason.isEmpty()) closeReason = REASON_IO
            safeLogInfo("Link $label read ended: ${e.javaClass.simpleName}")
        } finally {
            close()
            withContext(callbackDispatcher) { onClosed() }
        }
    }

    suspend fun send(msg: Msg, ioDispatcher: CoroutineDispatcher = Dispatchers.IO) {
        if (isClosed) return
        withContext(ioDispatcher) {
            try {
                val encodedPlain = msg.encode()
                val plainLen = encodedPlain.toByteArray(Charsets.UTF_8).size
                if (plainLen > MAX_LINE_BYTES) {
                    safeLogWarn("Refusing to send oversized payload ($plainLen bytes) on $label")
                    return@withContext
                }
                writeLock.withLock {
                    // Encrypt INSIDE writeLock so wire transmission order strictly matches monotonic sequence numbers!
                    val wireFrame = sessionCipher?.encryptFrame(encodedPlain) ?: encodedPlain
                    val wireLen = wireFrame.toByteArray(Charsets.UTF_8).size
                    if (wireLen > MAX_LINE_BYTES) {
                        safeLogWarn("Refusing to send oversized wire frame ($wireLen bytes) on $label")
                        return@withLock
                    }
                    writer.write(wireFrame)
                    writer.write("\n")
                    writer.flush()
                }
            } catch (e: Exception) {
                if (closeReason.isEmpty()) closeReason = REASON_IO
                safeLogInfo("Link $label write failed: ${e.javaClass.simpleName}")
                close()
            }
        }
    }

    fun close(reason: String = "") {
        if (reason.isNotEmpty() && closeReason.isEmpty()) {
            closeReason = reason
        }
        if (closed.compareAndSet(false, true)) {
            try { closeable.close() } catch (_: Exception) {}
        }
    }

    private fun safeLogWarn(message: String) {
        try { Log.w(TAG, message) } catch (_: Throwable) {}
    }

    private fun safeLogInfo(message: String) {
        try { Log.i(TAG, message) } catch (_: Throwable) {}
    }

    companion object {
        private const val TAG = "LuduLink"
        const val MAX_LINE_BYTES = 16 * 1024
        const val MAX_CONSECUTIVE_MALFORMED = 3
        const val SOCKET_READ_TIMEOUT_MS = 28_000
        const val REASON_EOF = "eof"
        const val REASON_OVERSIZED = "oversized"
        const val REASON_MALFORMED = "malformed"
        const val REASON_SECURITY = "security"
        const val REASON_TIMEOUT = "timeout"
        const val REASON_IO = "io"
    }
}

/** Server side of a transport: produces a [Link] for every phone that connects. */
interface HostTransport {
    /** Human readable info shown in the lobby (e.g. IP address or Bluetooth name). */
    val info: String
    /** Blocks until a client connects. Throws when closed. */
    suspend fun accept(): Link
    fun close()
}
