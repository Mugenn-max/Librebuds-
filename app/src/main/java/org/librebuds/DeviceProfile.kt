package org.librebuds

import java.io.InputStream
import java.io.OutputStream
import java.util.UUID

internal data class DeviceProfile(
    val displayName: String,
    val aliases: Set<String>,
    val endpoint: Endpoint,
    val protocol: (InputStream, OutputStream) -> DeviceProtocol,
    val noiseSettings: List<NoiseSetting>,
    val eqPresets: List<EqPreset> = emptyList(),
    val spatialModes: List<SpatialMode> = emptyList(),
    val supportsDeviceDetails: Boolean = false,
    val gestureChoices: Map<GestureSlot, List<GestureAction>> = emptyMap(),
) {
    fun matches(name: String?): Boolean =
        aliases.any { it.equals(name?.trim(), ignoreCase = true) }
}

internal sealed interface Endpoint {
    data class Rfcomm(val service: UUID) : Endpoint
}

internal val ep10Pro = DeviceProfile(
    displayName = "Baseus Bass EP10 Pro",
    aliases = setOf("Baseus Bass EP10 Pro", "Bass EP10 Pro", "EP10 Pro"),
    endpoint = Endpoint.Rfcomm(UUID.fromString("00001101-0000-1000-8000-00805f9b34fb")),
    protocol = ::Ep10Protocol,
    noiseSettings = NoiseSetting.entries,
    eqPresets = ep10EqPresets,
    spatialModes = SpatialMode.entries,
    supportsDeviceDetails = true,
    gestureChoices = ep10GestureChoices,
)

internal val supportedProfiles = listOf(ep10Pro)
