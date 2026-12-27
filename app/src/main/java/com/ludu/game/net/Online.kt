package com.ludu.game.net

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.BufferedReader
import java.io.Closeable
import java.io.IOException
import java.io.InputStreamReader
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import java.util.zip.GZIPInputStream

@Serializable
data class OnlineFriend(
    val uid: String = "",
    val name: String = "",
    val avatar: String = "👑",
    /** "ONLINE", "IN_LOBBY", "IN_GAME", or "OFFLINE" */
    val status: String = "ONLINE",
    val roomCode: String = "",
    val lastSeen: Long = 0L,
)

@Serializable
data class OnlineInvite(
    val id: String = "",
    val fromUid: String = "",
    val fromName: String = "",
    val fromAvatar: String = "👑",
    val roomCode: String = "",
    val modeLabel: String = "",
    val sentAt: Long = 0L,
)

/**
 * Internet multiplayer transport powered by Firebase Realtime Database REST + Server-Sent Events (SSE).
 *
 * Low-network optimizations (v3.1.5):
 *  - Persistent Keep-Alive HTTP/2 & GZIP connection pooling (reuses warm TLS sockets without per-turn handshakes).
 *  - Single-slot `_latest` overwrite for [Msg.Delta] / [Msg.State] frames (eliminates client `DELETE` round-trips).
 *  - Batched `PATCH` node cleanup for non-ephemeral control messages.
 *  - 3-step exponential backoff auto-retry (`0ms -> 260ms -> 620ms`) for transient 2G/3G packet drops.
 *  - Fast adaptive SSE stream recovery (`450ms -> 900ms -> 1500ms`).
 */
object Online {
    private const val TAG = "LuduOnline"
    private const val PROJECT_ID = "ludu-bangla-af3cf"
    private const val HTTP_TIMEOUT_MS = 7_500
    private const val SSE_READ_TIMEOUT_MS = 120_000
    private const val MAX_SEEN_IDS = 512
    private const val JOIN_MARKER_KEY = "_joined"
    internal const val LATEST_STATE_KEY = "_latest"
    const val PRESENCE_STALE_MS = 65_000L
    const val INVITE_TTL_MS = 10_000L

    private val retryBackoffMs = longArrayOf(260L, 620L)

    private val candidateBaseUrls = listOf(
        "https://$PROJECT_ID-default-rtdb.asia-southeast1.firebasedatabase.app",
        "https://$PROJECT_ID-default-rtdb.firebaseio.com",
        "https://$PROJECT_ID-default-rtdb.europe-west1.firebasedatabase.app",
    )

    private val json = Json { ignoreUnknownKeys = true }
    private val secureRandom = SecureRandom()

    @Volatile
    private var resolvedBaseUrl: String? = null

    /** Live smoothed 1-RTT server latency (ms) measured directly against Firebase RTDB over warm Keep-Alive TLS. */
    @Volatile
    var lastServerRttMs: Long = 0L
        private set

    @Volatile
    private var lastServerRttAtNano: Long = 0L

    fun resetPingMetrics() {
        lastServerRttMs = 0L
        lastServerRttAtNano = 0L
    }

    private fun recordServerRttSample(sampleMs: Long) {
        val clamped = sampleMs.coerceIn(1L, 9_999L)
        val prev = lastServerRttMs
        // Ignore single-packet cold socket re-handshake spike when already warm unless sustained
        val effective = if (prev in 1L..160L && clamped > prev * 4L && clamped > 380L) {
            (prev * 3L + clamped) / 4L
        } else {
            clamped
        }
        lastServerRttMs = when {
            prev <= 0L -> effective
            effective < prev -> (prev * 2L + effective * 3L) / 5L
            else -> (prev * 3L + effective * 2L) / 5L
        }
        lastServerRttAtNano = System.nanoTime()
    }

    /**
     * Measures real-time 1-RTT server ping (ms) to the active Firebase game server:
     *  - Reuses any fresh RTT already recorded by live gameplay requests within the past 2.2s (0 extra traffic!).
     *  - Otherwise performs a 4-byte (`true`) warm Keep-Alive read against `/rooms/{code}/meta/active.json`.
     *  - If the very first probe hits a cold TLS handshake (`> 190ms`), immediately takes a second warm-socket
     *    reading so cold DNS/TLS setup never inflates the displayed network ping.
     *  - Returns `-1L` when the network is unreachable or times out.
     */
    suspend fun probeServerPingMs(roomCode: String = ""): Long = withContext(Dispatchers.IO) {
        val ageMs = (System.nanoTime() - lastServerRttAtNano) / 1_000_000L
        if (lastServerRttMs > 0L && ageMs in 0L..2_200L) {
            return@withContext lastServerRttMs
        }
        try {
            val base = resolveDatabaseUrl()
            val cleanCode = roomCode.filter { it.isDigit() }
            val url = if (cleanCode.length in 4..6) {
                "$base/rooms/$cleanCode/meta/active.json"
            } else {
                "$base/.json?shallow=true"
            }
            val wasCold = lastServerRttMs <= 0L
            val t0 = System.nanoTime()
            val (code1, _) = httpJson("GET", url, recordPing = false)
            if (code1 !in 200..399) return@withContext -1L
            var sampleMs = ((System.nanoTime() - t0) / 1_000_000L).coerceAtLeast(1L)

            if (wasCold && sampleMs > 190L) {
                val t1 = System.nanoTime()
                val (code2, _) = httpJson("GET", url, recordPing = false)
                if (code2 in 200..399) {
                    val warmMs = ((System.nanoTime() - t1) / 1_000_000L).coerceAtLeast(1L)
                    sampleMs = minOf(sampleMs, warmMs)
                }
            }
            recordServerRttSample(sampleMs)
            lastServerRttMs
        } catch (_: Exception) {
            -1L
        }
    }

    /** Bounded, thread-safe deduplication set so long matches never leak memory. */
    internal class BoundedSeenSet(private val maxSize: Int = MAX_SEEN_IDS) {
        private val set = LinkedHashSet<String>(maxSize)

        @Synchronized
        fun add(id: String): Boolean {
            if (!set.add(id)) return false
            if (set.size > maxSize) {
                val it = set.iterator()
                if (it.hasNext()) {
                    it.next()
                    it.remove()
                }
            }
            return true
        }
    }

    fun generateRoomCode(): String = (10_000 + secureRandom.nextInt(90_000)).toString()

    // ------------------------------------------------------------------ Presence & Live Invites (PUBG-style)

    /** Publishes/refreshes this player's live online status in `/presence/{uid}`. */
    suspend fun updatePresence(friend: OnlineFriend) = withContext(Dispatchers.IO) {
        try {
            val base = resolveDatabaseUrl()
            val payload = json.encodeToString(friend.copy(lastSeen = System.currentTimeMillis()))
            httpJson("PUT", "$base/presence/${friend.uid}.json", payload)
        } catch (_: Exception) {}
    }

    /** Marks this player offline cleanly on app exit / background. */
    fun setOfflineAsync(uid: String) {
        val base = resolvedBaseUrl ?: return
        Thread {
            try { httpJson("DELETE", "$base/presence/$uid.json") } catch (_: Exception) {}
        }.start()
    }

    /** Fetches all currently online friends (excluding [myUid] and stale entries older than [PRESENCE_STALE_MS]). */
    suspend fun fetchOnlineFriends(myUid: String): List<OnlineFriend> = withContext(Dispatchers.IO) {
        try {
            val base = resolveDatabaseUrl()
            val (code, body) = httpJson("GET", "$base/presence.json")
            if (code !in 200..299 || body.isBlank() || body.trim() == "null") return@withContext emptyList()
            val obj = json.parseToJsonElement(body) as? JsonObject ?: return@withContext emptyList()
            val now = System.currentTimeMillis()
            obj.values.mapNotNull { elem ->
                try {
                    json.decodeFromJsonElement<OnlineFriend>(elem)
                } catch (_: Exception) {
                    null
                }
            }.filter { f ->
                f.uid.isNotBlank() &&
                    f.uid != myUid &&
                    f.status != "OFFLINE" &&
                    (now - f.lastSeen) in -15_000L..PRESENCE_STALE_MS
            }.sortedWith(compareBy<OnlineFriend> { it.status != "ONLINE" }.thenBy { it.name.lowercase() })
        } catch (_: Exception) {
            emptyList()
        }
    }

    /** Sends a live game invite to [targetUid] with a 10-second expiry window. */
    suspend fun sendInvite(targetUid: String, invite: OnlineInvite): Boolean = withContext(Dispatchers.IO) {
        try {
            val base = resolveDatabaseUrl()
            val payload = json.encodeToString(invite.copy(sentAt = System.currentTimeMillis()))
            val (code, _) = httpJsonWithRetry("PUT", "$base/invites/$targetUid.json", payload, maxAttempts = 2)
            code in 200..299
        } catch (_: Exception) {
            false
        }
    }

    /** Clears an accepted, declined, or expired invite from `/invites/{myUid}`. */
    suspend fun clearInvite(myUid: String) = withContext(Dispatchers.IO) {
        try {
            val base = resolveDatabaseUrl()
            httpJson("DELETE", "$base/invites/$myUid.json")
        } catch (_: Exception) {}
    }

    /** Streams live incoming invites for [myUid] over Firebase SSE. */
    suspend fun observeInvites(
        myUid: String,
        isAlive: () -> Boolean,
        onInvite: (OnlineInvite) -> Unit,
    ) = withContext(Dispatchers.IO) {
        val base = try { resolveDatabaseUrl() } catch (_: Exception) { return@withContext }
        streamSse(
            url = "$base/invites/$myUid.json",
            isAlive = isAlive,
            onEvent = { path, data ->
                if (data == null || data.toString() == "null") return@streamSse
                if (path.trim('/').isNotEmpty()) return@streamSse
                try {
                    val inv = json.decodeFromJsonElement<OnlineInvite>(data)
                    if (inv.id.isNotBlank() && inv.roomCode.isNotBlank()) {
                        onInvite(inv)
                    }
                } catch (_: Exception) {}
            },
        )
    }

    /** Resolves which Firebase Realtime Database regional URL is active for [PROJECT_ID]. */
    suspend fun resolveDatabaseUrl(): String = withContext(Dispatchers.IO) {
        resolvedBaseUrl?.let { return@withContext it }
        for (base in candidateBaseUrls) {
            var conn: HttpURLConnection? = null
            try {
                conn = (URL("$base/.json?shallow=true").openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 4_500
                    readTimeout = 4_500
                    useCaches = false
                    setRequestProperty("Connection", "keep-alive")
                    setRequestProperty("Accept-Encoding", "gzip")
                }
                val code = conn.responseCode
                val raw = if (code in 200..399) conn.inputStream else conn.errorStream
                raw?.use { it.readBytes() }
                if (code in 200..299) {
                    resolvedBaseUrl = base
                    return@withContext base
                }
            } catch (_: Exception) {
                try { conn?.disconnect() } catch (_: Exception) {}
            }
        }
        throw IllegalStateException(
            "Firebase Realtime Database চালু করা নেই। Firebase Console-এ গিয়ে Realtime Database (Test Mode) চালু করুন।",
        )
    }

    /**
     * Executes a JSON REST request reusing Android's warm Keep-Alive TLS socket pool
     * (never calls `conn.disconnect()` on healthy completion, avoiding costly per-turn TLS handshakes)
     * and transparently decodes GZIP payloads.
     */
    private fun httpJson(
        method: String,
        fullUrl: String,
        body: String? = null,
        recordPing: Boolean = true,
    ): Pair<Int, String> {
        val actualMethod = if (method == "PATCH") "POST" else method
        val conn = (URL(fullUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = actualMethod
            connectTimeout = HTTP_TIMEOUT_MS
            readTimeout = HTTP_TIMEOUT_MS
            useCaches = false
            setRequestProperty("Connection", "keep-alive")
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Accept-Encoding", "gzip")
            if (method == "PATCH") {
                setRequestProperty("X-HTTP-Method-Override", "PATCH")
            }
            if (body != null) {
                doOutput = true
                val bytes = body.toByteArray(Charsets.UTF_8)
                setFixedLengthStreamingMode(bytes.size)
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
        }
        return try {
            val t0 = System.nanoTime()
            if (body != null) {
                val bytes = body.toByteArray(Charsets.UTF_8)
                conn.outputStream.use { it.write(bytes) }
            }
            val code = conn.responseCode
            val rawStream = if (code in 200..399) conn.inputStream else conn.errorStream
            val decodedStream = if (rawStream != null && "gzip".equals(conn.contentEncoding, ignoreCase = true)) {
                GZIPInputStream(rawStream)
            } else {
                rawStream
            }
            val text = decodedStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (recordPing &&
                lastServerRttMs > 0L &&
                code in 200..399 &&
                (body == null || body.length <= 1024) &&
                text.length <= 2048
            ) {
                val elapsedMs = ((System.nanoTime() - t0) / 1_000_000L).coerceAtLeast(1L)
                recordServerRttSample(elapsedMs)
            }
            code to text
        } catch (e: IOException) {
            try { conn.disconnect() } catch (_: Exception) {}
            throw e
        }
    }

    private fun isRetryableHttpCode(code: Int): Boolean =
        code == 408 || code == 429 || code in 500..599

    private suspend fun httpJsonWithRetry(
        method: String,
        fullUrl: String,
        body: String? = null,
        maxAttempts: Int = 3,
    ): Pair<Int, String> {
        var lastErr: Exception? = null
        var lastRes: Pair<Int, String>? = null
        for (attempt in 0 until maxAttempts) {
            if (attempt > 0) {
                delay(retryBackoffMs[(attempt - 1).coerceAtMost(retryBackoffMs.lastIndex)])
            }
            try {
                val res = httpJson(method, fullUrl, body)
                if (!isRetryableHttpCode(res.first) || attempt == maxAttempts - 1) {
                    return res
                }
                lastRes = res
            } catch (e: IOException) {
                lastErr = e
                if (attempt == maxAttempts - 1) throw e
            }
        }
        lastRes?.let { return it }
        throw (lastErr ?: IOException("Network request failed: $method"))
    }

    private fun batchDeleteJson(ids: List<String>): String =
        ids.joinToString(prefix = "{", postfix = "}", separator = ",") { id ->
            "${json.encodeToString(id)}:null"
        }

    /** Connects a client to an existing online room by its 5-digit [roomCode]. */
    suspend fun connect(roomCode: String): Link = withContext(Dispatchers.IO) {
        val cleanCode = roomCode.filter { it.isDigit() }
        require(cleanCode.length in 4..6) { "সঠিক রুম কোড লিখুন" }

        val base = resolveDatabaseUrl()
        val (metaCode, metaBody) = httpJsonWithRetry("GET", "$base/rooms/$cleanCode/meta.json", maxAttempts = 2)
        if (metaCode !in 200..299 || metaBody.isBlank() || metaBody.trim() == "null") {
            throw IllegalStateException("রুম কোড $cleanCode পাওয়া যায়নি")
        }

        val peerId = "c_${System.currentTimeMillis()}_${1000 + secureRandom.nextInt(9000)}"
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val closed = AtomicBoolean(false)

        // Incoming pipe: SSE -> inPipeWriter -> inPipeReader -> Link.startReading
        val inPipeReader = PipedInputStream(64 * 1024)
        val inPipeWriter = PipedOutputStream(inPipeReader)

        // Outgoing pipe: Link.send -> outPipeWriter -> outPipeReader -> HTTP POST to c2h
        val outPipeReader = PipedInputStream(64 * 1024)
        val outPipeWriter = PipedOutputStream(outPipeReader)

        val seenIds = BoundedSeenSet()
        val lastLatestState = AtomicReference("")
        val deleteQueue = Channel<String>(capacity = 128)

        // Register presence under c2h so host discovers this peer immediately
        httpJsonWithRetry(
            "PUT",
            "$base/rooms/$cleanCode/c2h/$peerId/$JOIN_MARKER_KEY.json",
            System.currentTimeMillis().toString(),
        )

        // Batched background cleanup of consumed non-ephemeral h2c nodes (`_latest` needs zero deletes!)
        scope.launch {
            val batch = ArrayList<String>(8)
            for (firstId in deleteQueue) {
                if (closed.get()) break
                batch.clear()
                batch.add(firstId)
                while (batch.size < 8) {
                    val next = deleteQueue.tryReceive().getOrNull() ?: break
                    batch.add(next)
                }
                try {
                    if (batch.size == 1) {
                        httpJson("DELETE", "$base/rooms/$cleanCode/h2c/$peerId/${batch[0]}.json")
                    } else {
                        httpJson("PATCH", "$base/rooms/$cleanCode/h2c/$peerId.json", batchDeleteJson(batch))
                    }
                } catch (_: Exception) {}
            }
        }

        // Outgoing pump: Link.send -> POST /rooms/{code}/c2h/{peerId}.json with automatic retry
        scope.launch {
            try {
                BufferedReader(InputStreamReader(outPipeReader, Charsets.UTF_8)).use { reader ->
                    while (isActive && !closed.get()) {
                        val line = reader.readLine() ?: break
                        if (line.isBlank()) continue
                        val payload = json.encodeToString(line)
                        try {
                            val (code, _) = httpJsonWithRetry(
                                "POST",
                                "$base/rooms/$cleanCode/c2h/$peerId.json",
                                payload,
                            )
                            if (code !in 200..299) {
                                Log.w(TAG, "Client POST failed HTTP $code")
                            }
                        } catch (e: Exception) {
                            Log.w(TAG, "Client POST network drop: ${e.javaClass.simpleName}")
                        }
                    }
                }
            } catch (_: Exception) {
                // Pipe closed
            }
        }

        // Incoming SSE pump: GET /rooms/{code}/h2c/{peerId}.json -> inPipeWriter
        scope.launch {
            streamSse(
                url = "$base/rooms/$cleanCode/h2c/$peerId.json",
                isAlive = { isActive && !closed.get() },
                onEvent = { path, data ->
                    deliverMessageNodes(path, data, seenIds, lastLatestState) { msgId, line ->
                        synchronized(inPipeWriter) {
                            inPipeWriter.write((line + "\n").toByteArray(Charsets.UTF_8))
                            inPipeWriter.flush()
                        }
                        if (msgId != LATEST_STATE_KEY) {
                            deleteQueue.trySend(msgId)
                        }
                    }
                },
            )
            try { inPipeWriter.close() } catch (_: Exception) {}
        }

        val closeable = Closeable {
            if (closed.compareAndSet(false, true)) {
                deleteQueue.close()
                scope.cancel()
                try { inPipeWriter.close() } catch (_: Exception) {}
                try { outPipeWriter.close() } catch (_: Exception) {}
                try { inPipeReader.close() } catch (_: Exception) {}
                try { outPipeReader.close() } catch (_: Exception) {}
            }
        }

        Link(
            input = inPipeReader,
            output = outPipeWriter,
            closeable = closeable,
            label = "online:$cleanCode:$peerId",
        )
    }

    class Host private constructor(
        private val baseUrl: String,
        val roomCode: String,
    ) : HostTransport {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val closed = AtomicBoolean(false)
        private val readyLinks = Channel<Link>(capacity = 16)
        private val deleteQueue = Channel<Pair<String, String>>(capacity = 128)

        private data class PeerBridge(
            val peerId: String,
            val inPipeWriter: PipedOutputStream,
            val seenIds: BoundedSeenSet,
            val lastLatest: AtomicReference<String>,
            val close: () -> Unit,
        )

        private val peers = ConcurrentHashMap<String, PeerBridge>()

        override val info: String = roomCode

        init {
            // Batched async cleanup of consumed c2h nodes so Host SSE snapshots stay tiny
            scope.launch {
                val byPeer = LinkedHashMap<String, MutableList<String>>()
                for (first in deleteQueue) {
                    if (closed.get()) break
                    byPeer.clear()
                    byPeer.getOrPut(first.first) { ArrayList(4) }.add(first.second)
                    var count = 1
                    while (count < 12) {
                        val next = deleteQueue.tryReceive().getOrNull() ?: break
                        byPeer.getOrPut(next.first) { ArrayList(4) }.add(next.second)
                        count++
                    }
                    for ((peerId, ids) in byPeer) {
                        if (closed.get()) break
                        try {
                            if (ids.size == 1) {
                                httpJson("DELETE", "$baseUrl/rooms/$roomCode/c2h/$peerId/${ids[0]}.json")
                            } else {
                                httpJson("PATCH", "$baseUrl/rooms/$roomCode/c2h/$peerId.json", batchDeleteJson(ids))
                            }
                        } catch (_: Exception) {}
                    }
                }
            }

            // Host subscribes ONLY to /c2h.json — zero echo of outgoing /h2c writes!
            scope.launch {
                streamSse(
                    url = "$baseUrl/rooms/$roomCode/c2h.json",
                    isAlive = { isActive && !closed.get() },
                    onEvent = { path, data -> handleC2hEvent(path, data) },
                )
            }
        }

        private fun handleC2hEvent(path: String, data: JsonElement?) {
            if (data == null || data.toString() == "null") return
            val segs = path.trim('/').split('/').filter { it.isNotEmpty() }
            when {
                // Full snapshot at root "/" -> { peerId: { _joined: ..., msgId: "..." } }
                segs.isEmpty() && data is JsonObject -> {
                    for ((peerId, peerNode) in data) {
                        val bridge = getOrCreatePeer(peerId)
                        deliverMessageNodes("/", peerNode, bridge.seenIds, bridge.lastLatest) { msgId, line ->
                            writeToPeer(bridge, line)
                            if (msgId != LATEST_STATE_KEY) deleteQueue.trySend(peerId to msgId)
                        }
                    }
                }
                // Update under "/{peerId}"
                segs.size == 1 -> {
                    val peerId = segs[0]
                    val bridge = getOrCreatePeer(peerId)
                    deliverMessageNodes("/", data, bridge.seenIds, bridge.lastLatest) { msgId, line ->
                        writeToPeer(bridge, line)
                        if (msgId != LATEST_STATE_KEY) deleteQueue.trySend(peerId to msgId)
                    }
                }
                // Single message or marker under "/{peerId}/{msgId}"
                segs.size >= 2 -> {
                    val peerId = segs[0]
                    val msgId = segs[1]
                    val bridge = getOrCreatePeer(peerId)
                    if (msgId != JOIN_MARKER_KEY) {
                        deliverMessageNodes("/$msgId", data, bridge.seenIds, bridge.lastLatest) { id, line ->
                            writeToPeer(bridge, line)
                            if (id != LATEST_STATE_KEY) deleteQueue.trySend(peerId to id)
                        }
                    }
                }
            }
        }

        private fun writeToPeer(bridge: PeerBridge, line: String) {
            try {
                synchronized(bridge.inPipeWriter) {
                    bridge.inPipeWriter.write((line + "\n").toByteArray(Charsets.UTF_8))
                    bridge.inPipeWriter.flush()
                }
            } catch (_: Exception) {
                // Peer pipe closed
            }
        }

        private fun getOrCreatePeer(peerId: String): PeerBridge {
            peers[peerId]?.let { return it }
            val inPipeReader = PipedInputStream(64 * 1024)
            val inPipeWriter = PipedOutputStream(inPipeReader)
            val outPipeReader = PipedInputStream(64 * 1024)
            val outPipeWriter = PipedOutputStream(outPipeReader)
            val peerClosed = AtomicBoolean(false)

            // Outgoing pump:
            //  - Ephemeral turn updates (`Msg.Delta` / `Msg.State`) overwrite `/h2c/{peerId}/_latest.json` via PUT
            //    so slow clients immediately catch up without any `DELETE` round-trips or queue buildup!
            //  - Control frames (`Welcome`, `Lobby`, `Start`, `Chat`, etc.) use reliable `POST`.
            scope.launch {
                try {
                    BufferedReader(InputStreamReader(outPipeReader, Charsets.UTF_8)).use { reader ->
                        val pending = ArrayList<String>(8)
                        while (isActive && !closed.get() && !peerClosed.get()) {
                            val first = reader.readLine() ?: break
                            pending.clear()
                            if (first.isNotBlank()) pending.add(first)
                            while (reader.ready() && pending.size < 16) {
                                val next = reader.readLine() ?: break
                                if (next.isNotBlank()) pending.add(next)
                            }
                            if (pending.isEmpty()) continue
                            val toSend = coalesceStateFrames(pending)
                            for (line in toSend) {
                                if (closed.get() || peerClosed.get()) break
                                if (isStartOrLobbyResetFrame(line)) {
                                    // Clear any prior match's `_latest` slot before starting a new match/rematch
                                    try {
                                        httpJson("DELETE", "$baseUrl/rooms/$roomCode/h2c/$peerId/$LATEST_STATE_KEY.json")
                                    } catch (_: Exception) {}
                                }
                                val payload = json.encodeToString(line)
                                try {
                                    val (code, _) = if (isEphemeralStateFrame(line)) {
                                        httpJsonWithRetry(
                                            "PUT",
                                            "$baseUrl/rooms/$roomCode/h2c/$peerId/$LATEST_STATE_KEY.json",
                                            payload,
                                        )
                                    } else {
                                        httpJsonWithRetry(
                                            "POST",
                                            "$baseUrl/rooms/$roomCode/h2c/$peerId.json",
                                            payload,
                                        )
                                    }
                                    if (code !in 200..299) {
                                        Log.w(TAG, "Host send to $peerId failed HTTP $code")
                                    }
                                } catch (e: Exception) {
                                    Log.w(TAG, "Host send to $peerId dropped: ${e.javaClass.simpleName}")
                                }
                            }
                        }
                    }
                } catch (_: Exception) {
                    // Pipe closed
                }
            }

            val closePeer = {
                if (peerClosed.compareAndSet(false, true)) {
                    peers.remove(peerId)
                    try { inPipeWriter.close() } catch (_: Exception) {}
                    try { outPipeWriter.close() } catch (_: Exception) {}
                    try { inPipeReader.close() } catch (_: Exception) {}
                    try { outPipeReader.close() } catch (_: Exception) {}
                }
            }

            val bridge = PeerBridge(
                peerId = peerId,
                inPipeWriter = inPipeWriter,
                seenIds = BoundedSeenSet(),
                lastLatest = AtomicReference(""),
                close = closePeer,
            )
            val existing = peers.putIfAbsent(peerId, bridge)
            if (existing != null) {
                closePeer()
                return existing
            }

            val link = Link(
                input = inPipeReader,
                output = outPipeWriter,
                closeable = Closeable { closePeer() },
                label = "online-host:$roomCode:$peerId",
            )
            readyLinks.trySend(link)
            return bridge
        }

        /** When set true (e.g. during sudden OS process teardown), skips deleting `/rooms/{code}` on close so Host recovery can resume it. */
        @Volatile
        var preserveRoomOnClose: Boolean = false

        override suspend fun accept(): Link = readyLinks.receive()

        override fun close() {
            if (!closed.compareAndSet(false, true)) return
            readyLinks.close()
            deleteQueue.close()
            peers.values.toList().forEach { it.close() }
            peers.clear()
            scope.cancel()
            if (!preserveRoomOnClose) {
                // Best-effort cleanup of room node in Firebase RTDB on intentional room closure
                Thread {
                    try { httpJson("DELETE", "$baseUrl/rooms/$roomCode.json", recordPing = false) } catch (_: Exception) {}
                }.start()
            }
        }

        companion object {
            suspend fun create(hostName: String, preferredCode: String = ""): Host = withContext(Dispatchers.IO) {
                val base = resolveDatabaseUrl()
                val cleanPref = preferredCode.filter { it.isDigit() }
                val code = if (cleanPref.length in 4..6) cleanPref else generateRoomCode()
                val safeHost = ProtocolValidator.sanitizeName(hostName, "Host")
                val metaJson = """{"hostName":${json.encodeToString(safeHost)},"createdAt":${System.currentTimeMillis()},"active":true}"""
                val (httpCode, errBody) = httpJsonWithRetry("PUT", "$base/rooms/$code/meta.json", metaJson)
                if (httpCode !in 200..299) {
                    throw IllegalStateException("অনলাইন রুম তৈরি করা যায়নি (HTTP $httpCode): $errBody")
                }
                Host(baseUrl = base, roomCode = code)
            }
        }
    }

    internal fun isEphemeralStateFrame(line: String): Boolean =
        line.contains("\"t\":\"delta\"") ||
            line.contains("\"t\":\"state\"") ||
            line.contains("\"type\":\"state\"") ||
            line.contains("\"type\":\"com.ludu.game.net.Msg.State\"")

    private fun isStartOrLobbyResetFrame(line: String): Boolean =
        line.contains("\"t\":\"start\"") || line.contains("\"t\":\"lobby\"")

    /** If multiple `State` / `Delta` frames are buffered back-to-back, keeps only the latest one. */
    internal fun coalesceStateFrames(lines: List<String>): List<String> {
        if (lines.size <= 1) return lines
        val out = ArrayList<String>(lines.size)
        for (line in lines) {
            val isState = isEphemeralStateFrame(line)
            if (isState && out.isNotEmpty() && isEphemeralStateFrame(out.last())) {
                out[out.lastIndex] = line
            } else {
                out.add(line)
            }
        }
        return out
    }

    /** Extracts single or batched message string nodes from a Firebase SSE `put`/`patch` payload. */
    internal fun deliverMessageNodes(
        path: String,
        data: JsonElement?,
        seenIds: BoundedSeenSet,
        lastLatestState: AtomicReference<String>,
        onLine: (msgId: String, line: String) -> Unit,
    ) {
        val cleanPath = path.trim('/')
        if (data == null || data.toString() == "null") {
            if (cleanPath == LATEST_STATE_KEY || cleanPath.isEmpty()) {
                lastLatestState.set("")
            }
            return
        }
        when {
            cleanPath.isEmpty() && data is JsonObject -> {
                // Deliver non-ephemeral control messages (`Welcome`, `Start`, etc.) BEFORE `_latest`
                for ((msgId, elem) in data) {
                    if (msgId == JOIN_MARKER_KEY || msgId == LATEST_STATE_KEY) continue
                    val line = (elem as? JsonPrimitive)?.contentOrNull ?: continue
                    if (seenIds.add(msgId)) onLine(msgId, line)
                }
                val latestLine = (data[LATEST_STATE_KEY] as? JsonPrimitive)?.contentOrNull
                if (!latestLine.isNullOrBlank() && lastLatestState.getAndSet(latestLine) != latestLine) {
                    onLine(LATEST_STATE_KEY, latestLine)
                }
            }
            cleanPath == LATEST_STATE_KEY && data is JsonPrimitive -> {
                val line = data.contentOrNull ?: return
                if (line.isNotBlank() && lastLatestState.getAndSet(line) != line) {
                    onLine(LATEST_STATE_KEY, line)
                }
            }
            cleanPath.isNotEmpty() && cleanPath != JOIN_MARKER_KEY && data is JsonPrimitive -> {
                val line = data.contentOrNull ?: return
                if (seenIds.add(cleanPath)) onLine(cleanPath, line)
            }
        }
    }

    /** Opens a resilient Firebase RTDB Server-Sent Events stream with fast adaptive auto-reconnect. */
    private suspend fun streamSse(
        url: String,
        isAlive: () -> Boolean,
        onEvent: (path: String, data: JsonElement?) -> Unit,
    ) {
        var consecutiveDrops = 0
        while (isAlive()) {
            var conn: HttpURLConnection? = null
            try {
                conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = HTTP_TIMEOUT_MS
                    readTimeout = SSE_READ_TIMEOUT_MS
                    useCaches = false
                    setRequestProperty("Connection", "keep-alive")
                    setRequestProperty("Accept", "text/event-stream")
                    setRequestProperty("Cache-Control", "no-cache")
                }
                val code = conn.responseCode
                if (code !in 200..299) {
                    consecutiveDrops++
                    delay(if (consecutiveDrops == 1) 550L else 1_400L)
                    continue
                }
                consecutiveDrops = 0
                BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { reader ->
                    var eventType = ""
                    while (isAlive()) {
                        val line = reader.readLine() ?: break
                        when {
                            line.startsWith("event:") -> eventType = line.removePrefix("event:").trim()
                            line.startsWith("data:") -> {
                                val raw = line.removePrefix("data:").trim()
                                if (eventType == "put" || eventType == "patch") {
                                    try {
                                        val obj = json.parseToJsonElement(raw).jsonObject
                                        val p = obj["path"]?.jsonPrimitive?.contentOrNull ?: "/"
                                        val d = obj["data"]
                                        onEvent(p, d)
                                    } catch (_: Exception) {
                                        // Ignore malformed SSE event
                                    }
                                }
                            }
                        }
                    }
                }
            } catch (_: Exception) {
                if (!isAlive()) break
                consecutiveDrops++
                val backoffMs = when (consecutiveDrops) {
                    1 -> 450L
                    2 -> 900L
                    else -> 1_500L
                }
                delay(backoffMs)
            } finally {
                try { conn?.disconnect() } catch (_: Exception) {}
            }
        }
    }
}
