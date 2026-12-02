package com.ludu.game.net

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothServerSocket
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * Bluetooth Classic (RFCOMM) transport. The host listens on a fixed service UUID and
 * accepts up to 3 phones; clients pick the host from paired or nearby devices.
 *
 * All calls require the Bluetooth runtime permissions, which the UI requests first.
 */
@SuppressLint("MissingPermission")
object Bt {
    val SERVICE_UUID: UUID = UUID.fromString("6c1d0f3e-5b8a-4f7e-9d2c-1a4b7e9f3c21")
    private const val SERVICE_NAME = "LuduGame"

    fun adapter(context: Context): BluetoothAdapter? =
        (context.applicationContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter

    fun requiredPermissions(): Array<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(
                android.Manifest.permission.BLUETOOTH_CONNECT,
                android.Manifest.permission.BLUETOOTH_SCAN,
                android.Manifest.permission.BLUETOOTH_ADVERTISE,
            )
        } else {
            arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION)
        }

    data class Device(val name: String, val address: String, val paired: Boolean)

    fun pairedDevices(context: Context): List<Device> = try {
        adapter(context)?.bondedDevices.orEmpty().map { Device(it.name ?: it.address, it.address, true) }
    } catch (e: SecurityException) {
        emptyList()
    }

    suspend fun connect(context: Context, address: String): Link = withContext(Dispatchers.IO) {
        val adapter = adapter(context) ?: error("Bluetooth not available")
        try { adapter.cancelDiscovery() } catch (_: Exception) {}
        val device: BluetoothDevice = adapter.getRemoteDevice(address)
        val socket = device.createInsecureRfcommSocketToServiceRecord(SERVICE_UUID)
        socket.connect()
        Link(socket.inputStream, socket.outputStream, socket, "bt:${device.name ?: address}")
    }

    class Host(context: Context) : HostTransport {
        private val adapter = adapter(context) ?: error("Bluetooth not available")
        private val server: BluetoothServerSocket =
            adapter.listenUsingInsecureRfcommWithServiceRecord(SERVICE_NAME, SERVICE_UUID)

        override val info: String = try { adapter.name ?: "Bluetooth" } catch (e: SecurityException) { "Bluetooth" }

        override suspend fun accept(): Link = withContext(Dispatchers.IO) {
            val s = server.accept()
            Link(s.inputStream, s.outputStream, s, "bt:${s.remoteDevice?.name ?: "?"}")
        }

        override fun close() {
            try { server.close() } catch (_: Exception) {}
        }
    }

    /** Scans for nearby (unpaired) Bluetooth devices. */
    class Scanner(private val context: Context, private val onFound: (Device) -> Unit) {
        private val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                if (intent.action != BluetoothDevice.ACTION_FOUND) return
                val device: BluetoothDevice? = if (Build.VERSION.SDK_INT >= 33) {
                    intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                }
                device ?: return
                val name = try { device.name } catch (e: SecurityException) { null } ?: return
                onFound(Device(name, device.address, device.bondState == BluetoothDevice.BOND_BONDED))
            }
        }
        private var registered = false

        fun start() {
            if (!registered) {
                ContextCompat.registerReceiver(
                    context, receiver, IntentFilter(BluetoothDevice.ACTION_FOUND), ContextCompat.RECEIVER_EXPORTED,
                )
                registered = true
            }
            try { adapter(context)?.startDiscovery() } catch (_: SecurityException) {}
        }

        fun stop() {
            try { adapter(context)?.cancelDiscovery() } catch (_: SecurityException) {}
            if (registered) {
                try { context.unregisterReceiver(receiver) } catch (_: Exception) {}
                registered = false
            }
        }
    }
}
