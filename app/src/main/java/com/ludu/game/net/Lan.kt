package com.ludu.game.net

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import kotlin.coroutines.resume

/**
 * WiFi / WiFi-hotspot transport using bounded TCP sockets and mDNS/NSD discovery.
 *
 * Phase 3 Hardening:
 *  - BUG-05: Acquires non-reference-counted [WifiManager.MulticastLock] during NSD discovery
 *            and guarantees release on stop / failure / screen disposal.
 *  - BUG-06: Serializes NSD resolutions through a single coroutine [Channel] queue with
 *            per-host timeouts and `FAILURE_ALREADY_ACTIVE` retry backoff.
 *  - Enforces TCP socket read timeouts ([Link.SOCKET_READ_TIMEOUT_MS]) for clean dead-peer detection.
 */
object Lan {
    const val PORT = 47474
    const val SERVICE_TYPE = "_ludu._tcp."
    private const val TAG = "LuduLan"
    private const val CONNECT_TIMEOUT_MS = 6_000
    private const val NSD_RESOLVE_TIMEOUT_MS = 4_000L

    /** All IPv4 addresses of this phone (excluding loopback). */
    fun localAddresses(): List<String> = try {
        NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            .filter { it.isUp && !it.isLoopback }
            .flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>()
            .mapNotNull { it.hostAddress }
            .filter { it.isNotEmpty() }
    } catch (_: Exception) {
        emptyList()
    }

    /** IP of the WiFi gateway, which is the hotspot phone when connected to a phone hotspot. */
    @Suppress("DEPRECATION")
    fun gatewayAddress(context: Context): String? {
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return null
        val gw = wifi.dhcpInfo?.gateway ?: return null
        if (gw == 0) return null
        return "${gw and 0xff}.${gw shr 8 and 0xff}.${gw shr 16 and 0xff}.${gw shr 24 and 0xff}"
    }

    suspend fun connect(
        host: String,
        port: Int = PORT,
        pin: String,
    ): Link = withContext(Dispatchers.IO) {
        val cleanHost = host.trim()
        require(cleanHost.isNotEmpty() && port in 1..65535) { "Invalid host or port" }
        val socket = Socket()
        try {
            socket.connect(InetSocketAddress(cleanHost, port), CONNECT_TIMEOUT_MS)
            socket.tcpNoDelay = true
            socket.soTimeout = WifiCrypto.HANDSHAKE_TIMEOUT_MS.toInt()
            val cipher = WifiHandshake.performClientHandshake(
                input = socket.getInputStream(),
                output = socket.getOutputStream(),
                pin = pin,
            )
            socket.soTimeout = Link.SOCKET_READ_TIMEOUT_MS
            Link(
                input = socket.getInputStream(),
                output = socket.getOutputStream(),
                closeable = socket,
                label = "tcp:$cleanHost",
                sessionCipher = cipher,
            )
        } catch (e: Exception) {
            try { socket.close() } catch (_: Exception) {}
            throw e
        }
    }

    class Host(
        context: Context,
        playerName: String,
        private val roomPin: String,
    ) : HostTransport {
        private val server = ServerSocket().apply {
            reuseAddress = true
            bind(InetSocketAddress(PORT))
        }
        private val nsd = context.applicationContext.getSystemService(Context.NSD_SERVICE) as? NsdManager
        private var registration: NsdManager.RegistrationListener? = null
        private val handshakeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val readyLinks = Channel<Link>(capacity = 16)
        private val pinRateLimiter = PinAttemptRateLimiter()

        override val info: String = localAddresses().joinToString(", ").ifEmpty { "?" }

        init {
            try {
                val safeName = ProtocolValidator.sanitizeName(playerName, "Host")
                val serviceInfo = NsdServiceInfo().apply {
                    serviceName = "Ludu-$safeName"
                    serviceType = SERVICE_TYPE
                    port = PORT
                }
                val listener = object : NsdManager.RegistrationListener {
                    override fun onServiceRegistered(info: NsdServiceInfo) {}
                    override fun onRegistrationFailed(info: NsdServiceInfo, errorCode: Int) {
                        Log.w(TAG, "NSD register failed $errorCode")
                    }
                    override fun onServiceUnregistered(info: NsdServiceInfo) {}
                    override fun onUnregistrationFailed(info: NsdServiceInfo, errorCode: Int) {}
                }
                nsd?.registerService(serviceInfo, NsdManager.PROTOCOL_DNS_SD, listener)
                registration = listener
            } catch (e: Exception) {
                Log.w(TAG, "NSD unavailable", e)
            }

            // Accept raw TCP sockets and complete J-PAKE cryptographic handshakes concurrently so a stalled
            // or unauthenticated peer cannot block legitimate players from connecting.
            handshakeScope.launch {
                try {
                    while (!server.isClosed) {
                        val s = try {
                            server.accept()
                        } catch (_: Exception) {
                            break
                        }
                        launch {
                            try {
                                val peerHost = s.inetAddress?.hostAddress ?: "?"
                                s.tcpNoDelay = true
                                s.soTimeout = WifiCrypto.HANDSHAKE_TIMEOUT_MS.toInt()
                                val cipher = WifiHandshake.performHostHandshake(
                                    input = s.getInputStream(),
                                    output = s.getOutputStream(),
                                    expectedRoomPin = roomPin,
                                    peerAddress = peerHost,
                                    rateLimiter = pinRateLimiter,
                                )
                                s.soTimeout = Link.SOCKET_READ_TIMEOUT_MS
                                val link = Link(
                                    input = s.getInputStream(),
                                    output = s.getOutputStream(),
                                    closeable = s,
                                    label = "tcp:$peerHost",
                                    sessionCipher = cipher,
                                )
                                val sendRes = readyLinks.trySend(link)
                                if (!sendRes.isSuccess) {
                                    link.close("accept_queue_closed")
                                }
                            } catch (e: Exception) {
                                // Never log PINs or keys; only log generic failure category
                                Log.w(TAG, "Rejected unauthenticated LAN connection: ${e.javaClass.simpleName}")
                                try { s.close() } catch (_: Exception) {}
                            }
                        }
                    }
                } finally {
                    readyLinks.close()
                }
            }
        }

        override suspend fun accept(): Link = readyLinks.receive()

        override fun close() {
            try { registration?.let { nsd?.unregisterService(it) } } catch (_: Exception) {}
            registration = null
            try { server.close() } catch (_: Exception) {}
            handshakeScope.cancel()
            readyLinks.close()
            while (true) {
                val pending = readyLinks.tryReceive().getOrNull() ?: break
                pending.close("host_closed")
            }
        }
    }

    data class FoundHost(val serviceName: String, val name: String, val host: String, val port: Int)

    /**
     * Discovers hosts advertised via NSD on the current network.
     *
     * Holds a non-reference-counted [WifiManager.MulticastLock] ONLY while active (`BUG-05`)
     * and resolves services sequentially via a coroutine queue (`BUG-06`).
     */
    class Discovery(
        context: Context,
        private val onFound: (FoundHost) -> Unit,
        private val onLost: (String) -> Unit = {},
    ) {
        private val appContext = context.applicationContext
        private val nsd = appContext.getSystemService(Context.NSD_SERVICE) as? NsdManager
        private val wifi = appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager

        @Volatile
        private var listener: NsdManager.DiscoveryListener? = null
        private var multicastLock: WifiManager.MulticastLock? = null
        private var resolveScope: CoroutineScope? = null
        private var resolveChannel: Channel<NsdServiceInfo>? = null

        @Synchronized
        fun start() {
            if (listener != null || nsd == null) return

            acquireMulticastLockSafely()

            val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            val channel = Channel<NsdServiceInfo>(Channel.UNLIMITED)
            resolveScope = scope
            resolveChannel = channel

            // Sequential NSD resolution worker (prevents FAILURE_ALREADY_ACTIVE = 3)
            scope.launch {
                for (service in channel) {
                    val resolved = resolveSequentially(service)
                    if (resolved != null) {
                        onFound(resolved)
                    }
                }
            }

            val l = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(serviceType: String) {}
                override fun onDiscoveryStopped(serviceType: String) {}
                override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                    Log.w(TAG, "NSD start discovery failed: $errorCode")
                    stop()
                }
                override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
                override fun onServiceLost(service: NsdServiceInfo) {
                    onLost(service.serviceName)
                }
                override fun onServiceFound(service: NsdServiceInfo) {
                    if (service.serviceName.startsWith("Ludu-")) {
                        channel.trySend(service)
                    }
                }
            }

            try {
                nsd.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, l)
                listener = l
            } catch (e: Exception) {
                Log.w(TAG, "NSD discovery unavailable", e)
                stop()
            }
        }

        @Synchronized
        fun stop() {
            try { listener?.let { nsd?.stopServiceDiscovery(it) } } catch (_: Exception) {}
            listener = null

            try { resolveChannel?.close() } catch (_: Exception) {}
            resolveChannel = null

            try { resolveScope?.cancel() } catch (_: Exception) {}
            resolveScope = null

            releaseMulticastLockSafely()
        }

        private fun acquireMulticastLockSafely() {
            val hasPerm = ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.CHANGE_WIFI_MULTICAST_STATE,
            ) == PackageManager.PERMISSION_GRANTED
            if (!hasPerm || wifi == null) return
            val wifiOrHotspotActive = try {
                wifi.isWifiEnabled
            } catch (_: Exception) {
                false
            } || localAddresses().isNotEmpty()
            if (!wifiOrHotspotActive) return
            try {
                val lock = multicastLock ?: wifi.createMulticastLock("com.ludu.game.nsd").apply {
                    setReferenceCounted(false)
                }.also { multicastLock = it }
                if (!lock.isHeld) {
                    lock.acquire()
                }
            } catch (e: Exception) {
                Log.w(TAG, "MulticastLock acquire skipped: ${e.javaClass.simpleName}")
            }
        }

        private fun releaseMulticastLockSafely() {
            try {
                val lock = multicastLock
                if (lock != null && lock.isHeld) {
                    lock.release()
                }
            } catch (_: Exception) {}
        }

        private suspend fun resolveSequentially(service: NsdServiceInfo): FoundHost? {
            repeat(2) { attempt ->
                val result = withTimeoutOrNull(NSD_RESOLVE_TIMEOUT_MS) {
                    resolveOnce(service)
                }
                when (result) {
                    is ResolveOutcome.Success -> return result.host
                    is ResolveOutcome.Busy -> if (attempt == 0) delay(180L)
                    else -> return null
                }
            }
            return null
        }

        private sealed interface ResolveOutcome {
            data class Success(val host: FoundHost) : ResolveOutcome
            data object Busy : ResolveOutcome
            data object Failed : ResolveOutcome
        }

        private suspend fun resolveOnce(service: NsdServiceInfo): ResolveOutcome =
            suspendCancellableCoroutine { cont ->
                val mgr = nsd
                if (mgr == null) {
                    if (cont.isActive) cont.resume(ResolveOutcome.Failed)
                    return@suspendCancellableCoroutine
                }
                val resumed = java.util.concurrent.atomic.AtomicBoolean(false)
                try {
                    @Suppress("DEPRECATION")
                    mgr.resolveService(service, object : NsdManager.ResolveListener {
                        override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {
                            if (resumed.compareAndSet(false, true) && cont.isActive) {
                                val outcome = if (errorCode == NsdManager.FAILURE_ALREADY_ACTIVE) {
                                    ResolveOutcome.Busy
                                } else {
                                    ResolveOutcome.Failed
                                }
                                cont.resume(outcome)
                            }
                        }

                        override fun onServiceResolved(info: NsdServiceInfo) {
                            if (resumed.compareAndSet(false, true) && cont.isActive) {
                                val addr = extractIpv4HostAddress(info)
                                if (addr == null || info.port !in 1..65535) {
                                    cont.resume(ResolveOutcome.Failed)
                                } else {
                                    val displayName = info.serviceName.removePrefix("Ludu-").ifBlank { "Host" }
                                    cont.resume(
                                        ResolveOutcome.Success(
                                            FoundHost(
                                                serviceName = info.serviceName,
                                                name = displayName,
                                                host = addr,
                                                port = info.port,
                                            ),
                                        ),
                                    )
                                }
                            }
                        }
                    })
                } catch (_: Exception) {
                    if (resumed.compareAndSet(false, true) && cont.isActive) {
                        cont.resume(ResolveOutcome.Failed)
                    }
                }
            }

        private fun extractIpv4HostAddress(info: NsdServiceInfo): String? {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val addr = info.hostAddresses
                    .firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
                    ?.hostAddress
                if (!addr.isNullOrEmpty()) return addr
            }
            @Suppress("DEPRECATION")
            return info.host?.hostAddress?.takeIf { it.isNotEmpty() }
        }
    }
}
