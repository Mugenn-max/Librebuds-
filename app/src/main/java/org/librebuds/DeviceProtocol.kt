package org.librebuds

internal interface DeviceProtocol {
    fun readSettings(publish: (EarbudSettings) -> Unit): EarbudSettings
    fun setNoise(setting: NoiseSetting): NoiseChange
    fun readEqualizer(): Int
    fun setEqualizer(preset: EqPreset): EqChange
    fun readSpatial(): SpatialMode
    fun readLdac(): Boolean
    fun requestLdac(enabled: Boolean): Boolean
    val startupFirmware: FirmwareVersions? get() = null
    fun readFirmware(): FirmwareVersions
    fun readLowLatency(): Boolean?
    fun setLowLatency(enabled: Boolean): LowLatencyChange
    fun setSpatial(mode: SpatialMode): SpatialChange
    fun readGestures(earbud: Earbud): Map<Gesture, Int>
    fun setGesture(selection: GestureSelection): GestureChange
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

internal data class EqFilter(val frequency: Int, val gain: Int, val q: Int, val type: Int)
internal data class EqPreset(val index: Int, val label: String, val filters: List<EqFilter>)
internal data class EqChange(val reportedIndex: Int, val accepted: Boolean)

internal enum class SpatialMode(val label: String) {
    NORMAL("Normal"), MUSIC("Music"), CINEMA("Cinema"),
}

internal enum class SpatialOutcome { ACKNOWLEDGED, REJECTED, BLOCKED_BY_LDAC }

internal data class SpatialChange(
    val reported: SpatialMode,
    val ldacEnabled: Boolean,
    val outcome: SpatialOutcome,
)

internal data class FirmwareVersions(val left: String, val right: String)
internal data class LowLatencyChange(val reported: Boolean?, val outcome: LowLatencyOutcome)
internal enum class LowLatencyOutcome { ACKNOWLEDGED, REJECTED, BLOCKED_BY_LDAC }

internal sealed interface EqApplication {
    data class ConfirmationRequired(val spatial: SpatialMode) : EqApplication
    data class SpatialChangeFailed(val spatial: SpatialMode) : EqApplication
    data class Applied(val change: EqChange, val spatial: SpatialMode) : EqApplication
}

internal fun DeviceProtocol.applyEqualizer(preset: EqPreset, allowDisableSpatial: Boolean): EqApplication {
    val spatial = readSpatial()
    if (spatial != SpatialMode.NORMAL) {
        if (!allowDisableSpatial) return EqApplication.ConfirmationRequired(spatial)
        val result = setSpatial(SpatialMode.NORMAL)
        if (result.outcome != SpatialOutcome.ACKNOWLEDGED || result.reported != SpatialMode.NORMAL) {
            return EqApplication.SpatialChangeFailed(result.reported)
        }
    }
    return EqApplication.Applied(setEqualizer(preset), readSpatial())
}
