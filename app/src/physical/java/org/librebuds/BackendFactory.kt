package org.librebuds

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.bluetooth.BluetoothDevice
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
