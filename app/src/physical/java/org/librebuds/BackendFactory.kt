package org.librebuds

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.util.Base64
import java.io.IOException
import java.security.MessageDigest

internal fun createBackend(activity: Activity): DeviceBackend = PhysicalBackend(activity)

@SuppressLint("MissingPermission")
private class PhysicalBackend(private val activity: Activity) : DeviceBackend {
    override val supportsSystemSettings = true

    override fun observeConnections(onConnected: (String) -> Unit): java.io.Closeable {
        val receiver = object : android.content.BroadcastReceiver() {
            @Suppress("DEPRECATION")
            override fun onReceive(context: android.content.Context, intent: Intent) {
                if (intent.action != android.bluetooth.BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED ||
                    intent.getIntExtra(android.bluetooth.BluetoothProfile.EXTRA_STATE, -1) !=
                    android.bluetooth.BluetoothProfile.STATE_CONNECTED || !hasPermission()) return
                val device = intent.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE) ?: return
                onConnected(deviceKey(device))
            }
        }
        val filter = android.content.IntentFilter(android.bluetooth.BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED)
        if (Build.VERSION.SDK_INT >= 33) {
            activity.registerReceiver(receiver, filter, android.content.Context.RECEIVER_EXPORTED)
        } else {
            activity.registerReceiver(receiver, filter)
        }
        return java.io.Closeable { activity.unregisterReceiver(receiver) }
    }

    override fun findConnected(result: (Set<String>) -> Unit) {
        val adapter = activity.getSystemService(BluetoothManager::class.java)?.adapter
        if (adapter == null || !hasPermission() || !adapter.isEnabled) return result(emptySet())
        val listener = object : BluetoothProfile.ServiceListener {
            override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                val connected = try {
                    proxy.connectedDevices.mapTo(mutableSetOf(), ::deviceKey)
                } catch (_: SecurityException) {
                    emptySet<String>()
                } finally {
                    adapter.closeProfileProxy(profile, proxy)
                }
                result(connected)
            }
            override fun onServiceDisconnected(profile: Int) = Unit
        }
        try {
            if (!adapter.getProfileProxy(activity, listener, BluetoothProfile.A2DP)) result(emptySet())
        } catch (_: SecurityException) {
            result(emptySet())
        }
    }

    override fun availability(): DeviceAvailability {
        if (!hasPermission()) return DeviceAvailability(true, false, emptyList())
        val adapter = activity.getSystemService(BluetoothManager::class.java)?.adapter
        if (adapter?.isEnabled != true) return DeviceAvailability(false, false, emptyList())
        return DeviceAvailability(false, true, adapter.bondedDevices.mapNotNull { device ->
            supportedProfiles.firstOrNull { it.matches(device.name) }?.let { DeviceTarget(deviceKey(device), it) }
        })
    }

    override fun requestPermission() {
        if (Build.VERSION.SDK_INT >= 31) {
            activity.requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT), 1)
        }
    }

    override fun openSystemSettings() {
        activity.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
    }

    override fun open(target: DeviceTarget): DeviceLink {
        if (!hasPermission()) throw SecurityException("Bluetooth permission missing")
        val adapter = activity.getSystemService(BluetoothManager::class.java)?.adapter
        val paired = adapter?.bondedDevices?.firstOrNull {
            deviceKey(it) == target.id && target.profile.matches(it.name)
        } ?: throw IOException("Earbuds are no longer paired")
        return when (val endpoint = target.profile.endpoint) {
            is Endpoint.Rfcomm -> RfcommConnection(paired, endpoint)
        }
    }

    private fun hasPermission(): Boolean = Build.VERSION.SDK_INT < 31 ||
        activity.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    private fun deviceKey(device: BluetoothDevice): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(device.address.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(bytes, Base64.NO_WRAP)
    }
}
