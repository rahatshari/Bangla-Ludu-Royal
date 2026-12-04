package com.ludu.game.net

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothServerSocket
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * Bluetooth Classic (RFCOMM) transport.
 *
 * Phase 3 Hardening (BUG-11):
 *  - Separates Android 12+ (`BLUETOOTH_CONNECT` / `BLUETOOTH_SCAN` / `BLUETOOTH_ADVERTISE`)
 *    from Android 6–11 (`ACCESS_FINE_LOCATION`).
 *  - Explicitly detects when system Location Services (GPS) are turned off on Android 6–11
 *    (which causes `startDiscovery()` to silently return 0 nearby unpaired devices) and
 *    reports structured [ScanStatus] diagnostics to the UI.
 */
@SuppressLint("MissingPermission")
object Bt {
    val SERVICE_UUID: UUID = UUID.fromString("6c1d0f3e-5b8a-4f7e-9d2c-1a4b7e9f3c21")
    private const val SERVICE_NAME = "LuduGame"

    enum class ScanStatus {
        STARTED,
        UNAVAILABLE,
        BLUETOOTH_OFF,
        PERMISSION_MISSING,
        LOCATION_SERVICES_OFF,
        START_FAILED,
    }

    fun adapter(context: Context): BluetoothAdapter? =
        (context.applicationContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter

    fun isBluetoothEnabled(context: Context): Boolean =
        try { adapter(context)?.isEnabled == true } catch (_: Exception) { false }

    /** On Android 6–11 (API 24–30), Bluetooth Classic discovery requires Location Services to be ON. */
    fun requiresLocationToggleForScan(): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.S

    fun isLocationServicesEnabled(context: Context): Boolean {
        if (!requiresLocationToggleForScan()) return true
        val lm = context.applicationContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return false
        return try {
            LocationManagerCompat.isLocationEnabled(lm)
        } catch (_: Exception) {
            false
        }
    }

    fun requiredPermissions(forHosting: Boolean = true): Array<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (forHosting) {
                arrayOf(
                    Manifest.permission.BLUETOOTH_CONNECT,
                    Manifest.permission.BLUETOOTH_SCAN,
                    Manifest.permission.BLUETOOTH_ADVERTISE,
                )
            } else {
                arrayOf(
                    Manifest.permission.BLUETOOTH_CONNECT,
                    Manifest.permission.BLUETOOTH_SCAN,
                )
            }
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }

    fun hasPermissions(context: Context, forHosting: Boolean): Boolean =
        requiredPermissions(forHosting).all {
            ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
        }

    data class Device(val name: String, val address: String, val paired: Boolean)

    fun pairedDevices(context: Context): List<Device> = try {
        adapter(context)?.bondedDevices.orEmpty().map { Device(it.name ?: it.address, it.address, true) }
    } catch (_: SecurityException) {
        emptyList()
    }

    suspend fun connect(context: Context, address: String): Link = withContext(Dispatchers.IO) {
        val adapter = adapter(context) ?: error("Bluetooth not available")
        if (!adapter.isEnabled) error("Bluetooth is turned off")
        try { adapter.cancelDiscovery() } catch (_: Exception) {}
        val device: BluetoothDevice = adapter.getRemoteDevice(address.trim())
        val socket = device.createInsecureRfcommSocketToServiceRecord(SERVICE_UUID)
        try {
            socket.connect()
            Link(socket.inputStream, socket.outputStream, socket, "bt:${device.name ?: address}")
        } catch (e: Exception) {
            try { socket.close() } catch (_: Exception) {}
            throw e
        }
    }

    class Host(context: Context) : HostTransport {
        private val adapter = adapter(context) ?: error("Bluetooth not available")
        private val server: BluetoothServerSocket =
            adapter.listenUsingInsecureRfcommWithServiceRecord(SERVICE_NAME, SERVICE_UUID)

        override val info: String = try { adapter.name ?: "Bluetooth" } catch (_: SecurityException) { "Bluetooth" }

        override suspend fun accept(): Link = withContext(Dispatchers.IO) {
            val s = server.accept()
            Link(s.inputStream, s.outputStream, s, "bt:${s.remoteDevice?.name ?: "?"}")
        }

        override fun close() {
            try { server.close() } catch (_: Exception) {}
        }
    }

    /** Scans for nearby (unpaired) Bluetooth devices with structured failure reporting. */
    class Scanner(
        private val context: Context,
        private val onFound: (Device) -> Unit,
        private val onScanFinished: () -> Unit = {},
    ) {
        private val appContext = context.applicationContext
        private val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                when (intent.action) {
                    BluetoothDevice.ACTION_FOUND -> {
                        val device: BluetoothDevice? = if (Build.VERSION.SDK_INT >= 33) {
                            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                        } else {
                            @Suppress("DEPRECATION")
                            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                        }
                        device ?: return
                        val name = try { device.name } catch (_: SecurityException) { null }
                        val displayName = name?.takeIf { it.isNotBlank() } ?: return
                        onFound(Device(displayName, device.address, device.bondState == BluetoothDevice.BOND_BONDED))
                    }
                    BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> {
                        onScanFinished()
                    }
                }
            }
        }
        private var registered = false

        @Synchronized
        fun start(): ScanStatus {
            val btAdapter = adapter(appContext) ?: return ScanStatus.UNAVAILABLE
            if (!btAdapter.isEnabled) return ScanStatus.BLUETOOTH_OFF
            if (!hasPermissions(appContext, forHosting = false)) return ScanStatus.PERMISSION_MISSING
            if (!isLocationServicesEnabled(appContext)) return ScanStatus.LOCATION_SERVICES_OFF

            if (!registered) {
                val filter = IntentFilter().apply {
                    addAction(BluetoothDevice.ACTION_FOUND)
                    addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
                }
                ContextCompat.registerReceiver(appContext, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
                registered = true
            }
            return try {
                if (btAdapter.isDiscovering) btAdapter.cancelDiscovery()
                val ok = btAdapter.startDiscovery()
                if (ok) ScanStatus.STARTED else ScanStatus.START_FAILED
            } catch (_: SecurityException) {
                ScanStatus.PERMISSION_MISSING
            } catch (_: Exception) {
                ScanStatus.START_FAILED
            }
        }

        @Synchronized
        fun stop() {
            try { adapter(appContext)?.cancelDiscovery() } catch (_: SecurityException) {} catch (_: Exception) {}
            if (registered) {
                try { appContext.unregisterReceiver(receiver) } catch (_: Exception) {}
                registered = false
            }
        }
    }
}
