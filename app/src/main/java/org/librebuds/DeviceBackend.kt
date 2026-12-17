package org.librebuds

import java.io.Closeable

internal data class DeviceTarget(val id: String, val profile: DeviceProfile)

internal data class DeviceAvailability(
    val needsPermission: Boolean,
    val enabled: Boolean,
    val targets: List<DeviceTarget>,
)

internal interface DeviceLink : Closeable {
    fun connect()
    fun protocol(profile: DeviceProfile): DeviceProtocol
}

internal interface DeviceBackend {
    val supportsSystemSettings: Boolean
    fun observeConnections(onConnected: (String) -> Unit): Closeable = Closeable {}
    fun findConnected(result: (Set<String>) -> Unit) = result(emptySet())
    fun availability(): DeviceAvailability
    fun requestPermission()
    fun openSystemSettings()
    fun open(target: DeviceTarget): DeviceLink
}
