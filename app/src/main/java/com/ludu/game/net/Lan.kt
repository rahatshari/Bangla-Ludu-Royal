package com.ludu.game.net

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket

/**
 * WiFi / WiFi-hotspot transport using plain TCP sockets.
 *
 * Works when all phones are on the same WiFi network, or when one phone turns on its
 * hotspot and the others connect to it (no internet needed).
 * The host is advertised with Android NSD (mDNS) so it can be found automatically,
 * with manual IP entry / "hotspot owner" as a fallback.
 */
object Lan {
    const val PORT = 47474
    const val SERVICE_TYPE = "_ludu._tcp."
    private const val TAG = "LuduLan"

    /** All IPv4 addresses of this phone (excluding loopback). */
    fun localAddresses(): List<String> = try {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback }
            .flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>()
            .map { it.hostAddress ?: "" }
            .filter { it.isNotEmpty() }
    } catch (e: Exception) {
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

    suspend fun connect(host: String, port: Int = PORT): Link = withContext(Dispatchers.IO) {
        val socket = Socket()
        socket.connect(InetSocketAddress(host, port), 6000)
        socket.tcpNoDelay = true
        Link(socket.getInputStream(), socket.getOutputStream(), socket, "tcp:$host")
    }

    class Host(context: Context, playerName: String) : HostTransport {
        private val server = ServerSocket().apply {
            reuseAddress = true
            bind(InetSocketAddress(PORT))
        }
        private val nsd = context.applicationContext.getSystemService(Context.NSD_SERVICE) as NsdManager
        private var registration: NsdManager.RegistrationListener? = null

        override val info: String = localAddresses().joinToString(", ").ifEmpty { "?" }

        init {
            try {
                val serviceInfo = NsdServiceInfo().apply {
                    serviceName = "Ludu-$playerName"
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
                nsd.registerService(serviceInfo, NsdManager.PROTOCOL_DNS_SD, listener)
                registration = listener
            } catch (e: Exception) {
                Log.w(TAG, "NSD unavailable", e)
            }
        }

        override suspend fun accept(): Link = withContext(Dispatchers.IO) {
            val s = server.accept()
            s.tcpNoDelay = true
            Link(s.getInputStream(), s.getOutputStream(), s, "tcp:${s.inetAddress.hostAddress}")
        }

        override fun close() {
            try { registration?.let { nsd.unregisterService(it) } } catch (_: Exception) {}
            registration = null
            try { server.close() } catch (_: Exception) {}
        }
    }

    data class FoundHost(val name: String, val host: String, val port: Int)

    /** Discovers hosts advertised via NSD on the current network. */
    class Discovery(context: Context, private val onFound: (FoundHost) -> Unit) {
        private val nsd = context.applicationContext.getSystemService(Context.NSD_SERVICE) as NsdManager
        private var listener: NsdManager.DiscoveryListener? = null

        fun start() {
            if (listener != null) return
            val l = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(serviceType: String) {}
                override fun onDiscoveryStopped(serviceType: String) {}
                override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                    Log.w(TAG, "discovery failed $errorCode")
                }
                override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
                override fun onServiceLost(service: NsdServiceInfo) {}
                override fun onServiceFound(service: NsdServiceInfo) {
                    @Suppress("DEPRECATION")
                    nsd.resolveService(service, object : NsdManager.ResolveListener {
                        override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {}
                        override fun onServiceResolved(info: NsdServiceInfo) {
                            @Suppress("DEPRECATION")
                            val addr = info.host?.hostAddress ?: return
                            onFound(FoundHost(info.serviceName.removePrefix("Ludu-"), addr, info.port))
                        }
                    })
                }
            }
            try {
                nsd.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, l)
                listener = l
            } catch (e: Exception) {
                Log.w(TAG, "discovery unavailable", e)
            }
        }

        fun stop() {
            try { listener?.let { nsd.stopServiceDiscovery(it) } } catch (_: Exception) {}
            listener = null
        }
    }
}
