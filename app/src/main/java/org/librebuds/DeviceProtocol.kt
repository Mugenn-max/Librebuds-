package org.librebuds

internal interface DeviceProtocol {
    fun readSettings(publish: (EarbudSettings) -> Unit): EarbudSettings
    fun setNoise(setting: NoiseSetting): NoiseChange
}

internal data class NoiseChange(val reported: NoiseState, val accepted: Boolean)

internal data class NoiseState(val mode: NoiseMode, val ancParameter: Int? = null) {
    val label: String
        get() = when (mode) {
            NoiseMode.ANC -> NoiseSetting.entries.firstOrNull { it.state == this }?.label
                ?: "ANC (profile unavailable)"
            else -> mode.label
        }
}

internal enum class NoiseSetting(val label: String, val state: NoiseState) {
    NORMAL("Normal", NoiseState(NoiseMode.NORMAL)),
    TRANSPARENCY("Transparency", NoiseState(NoiseMode.TRANSPARENCY)),
    ADAPTIVE("Adaptive", NoiseState(NoiseMode.ANC, 0x68)),
    INDOOR("Indoor", NoiseState(NoiseMode.ANC, 0x66)),
    OUTDOOR("Outdoor", NoiseState(NoiseMode.ANC, 0x67)),
    COMMUTING("Commuting", NoiseState(NoiseMode.ANC, 0x65)),
    CUSTOM_1("Custom 1", NoiseState(NoiseMode.ANC, 1)),
    CUSTOM_2("Custom 2", NoiseState(NoiseMode.ANC, 2)),
    CUSTOM_3("Custom 3", NoiseState(NoiseMode.ANC, 3)),
    CUSTOM_4("Custom 4", NoiseState(NoiseMode.ANC, 4)),
    CUSTOM_5("Custom 5", NoiseState(NoiseMode.ANC, 5)),
}
