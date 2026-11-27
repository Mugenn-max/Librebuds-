package org.librebuds

import java.util.UUID

internal data class DeviceProfile(
    val displayName: String,
    val aliases: Set<String>,
    val endpoint: Endpoint,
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
)

internal val supportedProfiles = listOf(ep10Pro)
