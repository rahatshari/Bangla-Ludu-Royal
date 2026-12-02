package com.ludu.game.net

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.atomic.AtomicBoolean

/**
 * A bidirectional, line-based message link over any byte stream
 * (TCP socket for WiFi/hotspot, RFCOMM socket for Bluetooth).
 */
class Link(
    input: InputStream,
    output: OutputStream,
    private val closeable: Closeable,
    val label: String,
) {
    private val reader = input.bufferedReader(Charsets.UTF_8)
    private val writer = output.bufferedWriter(Charsets.UTF_8)
    private val writeLock = Mutex()
    private val closed = AtomicBoolean(false)

    /** Id assigned by the host after [Msg.Hello] (host side only). */
    @Volatile var clientId: String = ""

    val isClosed: Boolean get() = closed.get()

    fun startReading(scope: CoroutineScope, onMessage: suspend (Msg) -> Unit, onClosed: suspend () -> Unit): Job =
        scope.launch(Dispatchers.IO) {
            try {
                while (true) {
                    val line = reader.readLine() ?: break
                    if (line.isBlank()) continue
                    val msg = try {
                        decodeMsg(line)
                    } catch (e: Exception) {
                        Log.w(TAG, "Bad message from $label: $line", e)
                        continue
                    }
                    withContext(Dispatchers.Main) { onMessage(msg) }
                }
            } catch (e: Exception) {
                Log.i(TAG, "Link $label read ended: ${e.message}")
            } finally {
                close()
                withContext(Dispatchers.Main) { onClosed() }
            }
        }

    suspend fun send(msg: Msg) {
        if (isClosed) return
        withContext(Dispatchers.IO) {
            try {
                writeLock.withLock {
                    writer.write(msg.encode())
                    writer.write("\n")
                    writer.flush()
                }
            } catch (e: Exception) {
                Log.i(TAG, "Link $label write failed: ${e.message}")
                close()
            }
        }
    }

    fun close() {
        if (closed.compareAndSet(false, true)) {
            try { closeable.close() } catch (_: Exception) {}
        }
    }

    companion object { private const val TAG = "LuduLink" }
}

/** Server side of a transport: produces a [Link] for every phone that connects. */
interface HostTransport {
    /** Human readable info shown in the lobby (e.g. IP address or Bluetooth name). */
    val info: String
    /** Blocks until a client connects. Throws when closed. */
    suspend fun accept(): Link
    fun close()
}
