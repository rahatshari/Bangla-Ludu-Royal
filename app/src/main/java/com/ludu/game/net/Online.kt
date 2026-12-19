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
import java.io.InputStreamReader
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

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
 * Bridges directly into the existing [HostTransport] and [Link] abstractions via [PipedInputStream] /
 * [PipedOutputStream], so the entire host-authoritative protocol (Lobby, Start, State, Intents,
 * Chat, Ping/Pong, Reconnect) works identically over the Internet without any extra Firebase SDK bloat
 * or package-name coupling.
 */
object Online {
    private const val TAG = "LuduOnline"
    private const val PROJECT_ID = "ludu-bangla-af3cf"
    private const val HTTP_TIMEOUT_MS = 8_000
    private const val SSE_READ_TIMEOUT_MS = 120_000
    private const val MAX_SEEN_IDS = 512
    private const val JOIN_MARKER_KEY = "_joined"
    const val PRESENCE_STALE_MS = 65_000L
    const val INVITE_TTL_MS = 10_000L

    private val candidateBaseUrls = listOf(
        "https://$PROJECT_ID-default-rtdb.asia-southeast1.firebasedatabase.app",
        "https://$PROJECT_ID-default-rtdb.firebaseio.com",
        "https://$PROJECT_ID-default-rtdb.europe-west1.firebasedatabase.app",
    )

    private val json = Json { ignoreUnknownKeys = true }
    private val secureRandom = SecureRandom()

    @Volatile
    private var resolvedBaseUrl: String? = null

    /** Bounded, thread-safe deduplication set so long matches never leak memory. */
    private class BoundedSeenSet(private val maxSize: Int = MAX_SEEN_IDS) {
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
            val (code, _) = httpJson("PUT", "$base/invites/$targetUid.json", payload)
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
            try {
                val conn = (URL("$base/.json?shallow=true").openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 4_500
                    readTimeout = 4_500
                    useCaches = false
                }
                val code = conn.responseCode
                conn.disconnect()
                if (code in 200..299) {
                    resolvedBaseUrl = base
                    return@withContext base
                }
            } catch (_: Exception) {
                // Try next region
            }
        }
        throw IllegalStateException(
            "Firebase Realtime Database চালু করা নেই। Firebase Console-এ গিয়ে Realtime Database (Test Mode) চালু করুন।",
        )
    }

    private fun httpJson(method: String, fullUrl: String, body: String? = null): Pair<Int, String> {
        val conn = (URL(fullUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = HTTP_TIMEOUT_MS
            readTimeout = HTTP_TIMEOUT_MS
            useCaches = false
            setRequestProperty("Accept", "application/json")
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
        }
        return try {
            if (body != null) {
                conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val code = conn.responseCode
            val stream = if (code in 200..399) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            code to text
        } finally {
            conn.disconnect()
        }
    }

    /** Connects a client to an existing online room by its 5-digit [roomCode]. */
    suspend fun connect(roomCode: String): Link = withContext(Dispatchers.IO) {
        val cleanCode = roomCode.filter { it.isDigit() }
        require(cleanCode.length in 4..6) { "সঠিক রুম কোড লিখুন" }

        val base = resolveDatabaseUrl()
        val (metaCode, metaBody) = httpJson("GET", "$base/rooms/$cleanCode/meta.json")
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
        val deleteQueue = Channel<String>(capacity = 128)

        // Register presence under c2h so host discovers this peer immediately
        httpJson("PUT", "$base/rooms/$cleanCode/c2h/$peerId/$JOIN_MARKER_KEY.json", System.currentTimeMillis().toString())

        // Background cleanup of consumed h2c nodes so reconnect snapshots stay tiny
        scope.launch {
            for (msgId in deleteQueue) {
                if (closed.get()) break
                try {
                    httpJson("DELETE", "$base/rooms/$cleanCode/h2c/$peerId/$msgId.json")
                } catch (_: Exception) {}
            }
        }

        // Outgoing pump: Link.send -> POST /rooms/{code}/c2h/{peerId}.json
        scope.launch {
            try {
                BufferedReader(InputStreamReader(outPipeReader, Charsets.UTF_8)).use { reader ->
                    while (isActive && !closed.get()) {
                        val line = reader.readLine() ?: break
                        if (line.isBlank()) continue
                        val payload = json.encodeToString(line)
                        val (code, _) = httpJson("POST", "$base/rooms/$cleanCode/c2h/$peerId.json", payload)
                        if (code !in 200..299) {
                            Log.w(TAG, "Client POST failed HTTP $code")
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
                    deliverMessageNodes(path, data, seenIds) { msgId, line ->
                        synchronized(inPipeWriter) {
                            inPipeWriter.write((line + "\n").toByteArray(Charsets.UTF_8))
                            inPipeWriter.flush()
                        }
                        deleteQueue.trySend(msgId)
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
            val close: () -> Unit,
        )

        private val peers = ConcurrentHashMap<String, PeerBridge>()

        override val info: String = roomCode

        init {
            // Async cleanup of consumed c2h nodes so Host SSE snapshots never grow unbounded
            scope.launch {
                for ((peerId, msgId) in deleteQueue) {
                    if (closed.get()) break
                    try {
                        httpJson("DELETE", "$baseUrl/rooms/$roomCode/c2h/$peerId/$msgId.json")
                    } catch (_: Exception) {}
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
                        deliverMessageNodes("/", peerNode, bridge.seenIds) { msgId, line ->
                            writeToPeer(bridge, line)
                            deleteQueue.trySend(peerId to msgId)
                        }
                    }
                }
                // Update under "/{peerId}"
                segs.size == 1 -> {
                    val peerId = segs[0]
                    val bridge = getOrCreatePeer(peerId)
                    deliverMessageNodes("/", data, bridge.seenIds) { msgId, line ->
                        writeToPeer(bridge, line)
                        deleteQueue.trySend(peerId to msgId)
                    }
                }
                // Single message or marker under "/{peerId}/{msgId}"
                segs.size >= 2 -> {
                    val peerId = segs[0]
                    val msgId = segs[1]
                    val bridge = getOrCreatePeer(peerId)
                    if (msgId != JOIN_MARKER_KEY) {
                        deliverMessageNodes("/$msgId", data, bridge.seenIds) { id, line ->
                            writeToPeer(bridge, line)
                            deleteQueue.trySend(peerId to id)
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

            // Outgoing pump: Host Link.send -> POST /rooms/{code}/h2c/{peerId}.json
            // Coalesces consecutive queued State frames so slow networks never stall the host!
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
                                val payload = json.encodeToString(line)
                                val (code, _) = httpJson("POST", "$baseUrl/rooms/$roomCode/h2c/$peerId.json", payload)
                                if (code !in 200..299) {
                                    Log.w(TAG, "Host POST to $peerId failed HTTP $code")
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

        override suspend fun accept(): Link = readyLinks.receive()

        override fun close() {
            if (!closed.compareAndSet(false, true)) return
            readyLinks.close()
            deleteQueue.close()
            peers.values.toList().forEach { it.close() }
            peers.clear()
            scope.cancel()
            // Best-effort cleanup of room node in Firebase RTDB
            Thread {
                try { httpJson("DELETE", "$baseUrl/rooms/$roomCode.json") } catch (_: Exception) {}
            }.start()
        }

        companion object {
            suspend fun create(hostName: String): Host = withContext(Dispatchers.IO) {
                val base = resolveDatabaseUrl()
                val code = generateRoomCode()
                val safeHost = ProtocolValidator.sanitizeName(hostName, "Host")
                val metaJson = """{"hostName":${json.encodeToString(safeHost)},"createdAt":${System.currentTimeMillis()},"active":true}"""
                val (httpCode, errBody) = httpJson("PUT", "$base/rooms/$code/meta.json", metaJson)
                if (httpCode !in 200..299) {
                    throw IllegalStateException("অনলাইন রুম তৈরি করা যায়নি (HTTP $httpCode): $errBody")
                }
                Host(baseUrl = base, roomCode = code)
            }
        }
    }

    /** If multiple `State` frames are buffered back-to-back, keeps only the latest one. */
    private fun coalesceStateFrames(lines: List<String>): List<String> {
        if (lines.size <= 1) return lines
        val out = ArrayList<String>(lines.size)
        for (line in lines) {
            val isState = line.contains("\"type\":\"state\"") || line.contains("\"type\":\"com.ludu.game.net.Msg.State\"")
            if (isState && out.isNotEmpty() && (out.last().contains("\"type\":\"state\"") || out.last().contains("\"type\":\"com.ludu.game.net.Msg.State\""))) {
                out[out.lastIndex] = line
            } else {
                out.add(line)
            }
        }
        return out
    }

    /** Extracts single or batched message string nodes from a Firebase SSE `put`/`patch` payload. */
    private fun deliverMessageNodes(
        path: String,
        data: JsonElement?,
        seenIds: BoundedSeenSet,
        onLine: (msgId: String, line: String) -> Unit,
    ) {
        if (data == null || data.toString() == "null") return
        val cleanPath = path.trim('/')
        when {
            cleanPath.isEmpty() && data is JsonObject -> {
                for ((msgId, elem) in data) {
                    if (msgId == JOIN_MARKER_KEY) continue
                    val line = (elem as? JsonPrimitive)?.contentOrNull ?: continue
                    if (seenIds.add(msgId)) onLine(msgId, line)
                }
            }
            cleanPath.isNotEmpty() && cleanPath != JOIN_MARKER_KEY && data is JsonPrimitive -> {
                val line = data.contentOrNull ?: return
                if (seenIds.add(cleanPath)) onLine(cleanPath, line)
            }
        }
    }

    /** Opens a resilient Firebase RTDB Server-Sent Events stream with auto-reconnect. */
    private suspend fun streamSse(
        url: String,
        isAlive: () -> Boolean,
        onEvent: (path: String, data: JsonElement?) -> Unit,
    ) {
        while (isAlive()) {
            var conn: HttpURLConnection? = null
            try {
                conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = HTTP_TIMEOUT_MS
                    readTimeout = SSE_READ_TIMEOUT_MS
                    useCaches = false
                    setRequestProperty("Accept", "text/event-stream")
                    setRequestProperty("Cache-Control", "no-cache")
                }
                val code = conn.responseCode
                if (code !in 200..299) {
                    delay(1_500L)
                    continue
                }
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
                delay(1_200L)
            } finally {
                try { conn?.disconnect() } catch (_: Exception) {}
            }
        }
    }
}
