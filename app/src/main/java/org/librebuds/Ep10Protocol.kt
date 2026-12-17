package org.librebuds

import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

internal data class EarbudSettings(
    val left: Int? = null,
    val right: Int? = null,
    val case: Int? = null,
    val noise: NoiseState? = null,
) {
    // BP1-family devices can report zero for a seated bud. Keep the raw values
    // and only infer docking with a case report and a live opposite side.
    fun inCase(side: Earbud): Boolean = case != null && when (side) {
        Earbud.LEFT -> left == 0 && (right ?: 0) > 0
        Earbud.RIGHT -> right == 0 && (left ?: 0) > 0
    }

    val reportingSides: List<Earbud>
        get() = Earbud.entries.filter { side ->
            (if (side == Earbud.LEFT) left else right) != null && !inCase(side)
        }

    val complete: Boolean
        get() = (left != null || right != null) && case != null && noise != null
}

internal enum class NoiseMode(val label: String) {
    NORMAL("Normal"), ANC("Noise cancellation"), TRANSPARENCY("Transparency"),
}

/** Reader for the bare AA replies observed on EP10 Pro V1.2.23. */
internal class Ep10Protocol(
    private val input: InputStream,
    private val output: OutputStream,
) : DeviceProtocol {
    private var startupPending = false
    private var gestureVersion: Int? = null
    private var receivedBattery = false
    private var lowLatency: Boolean? = null

    override fun readSettings(publish: (EarbudSettings) -> Unit): EarbudSettings {
        var settings = EarbudSettings()
        request(0x02)
        var requestedNoise = false
        var receivedNoise = false
        var startupComplete = false
        while ((!settings.complete && !startupComplete) || !receivedNoise) {
            val opcode = readHeader()
            val payload = readPayload(opcode)
            if (opcode == 0x80 && startupPending) {
                startupPending = false
                startupComplete = true
            }
            val updated = applyReply(settings, opcode, payload)
            if (settings != updated) {
                settings = updated
                publish(settings)
            }
            if (opcode == 0x02 && !requestedNoise) {
                requestedNoise = true
                request(0x33)
            }
            if (opcode == 0x33 && requestedNoise && !receivedNoise && payload[0] in 0..2) {
                receivedNoise = true
                if (settings.case == null) {
                    startupPending = true
                    request(0x01) // Request the startup state dump.
                }
            }
        }
        return settings
    }

    override fun setNoise(setting: NoiseSetting): NoiseChange {
        queryNoise() // Confirm this endpoint responds before sending a setting change.
        val target = setting.state
        val mode = when (target.mode) {
            NoiseMode.NORMAL -> 0
            NoiseMode.ANC -> 1
            NoiseMode.TRANSPARENCY -> 2
        }
        request(0x34, mode, target.ancParameter ?: 0xff)
        val acknowledged = awaitReply { opcode, payload -> if (opcode == 0x34) payload[0] else null }
        return NoiseChange(queryNoise(), accepted = acknowledged == 1)
    }

    override fun readEqualizer(): Int {
        finishStartup()
        request(0x30)
        return awaitReply { opcode, payload -> if (opcode == 0x30) payload[0] else null }
    }

    override fun setEqualizer(preset: EqPreset): EqChange {
        require(preset in ep10EqPresets)
        readEqualizer()
        val payload = buildList {
            add(preset.index)
            preset.filters.forEach { filter ->
                listOf(filter.frequency, filter.gain, filter.q, filter.type).forEach { word ->
                    add(word and 0xff)
                    add(word ushr 8)
                }
            }
        }
        request(0x31, *payload.toIntArray())
        val acknowledged = awaitReply { opcode, data -> if (opcode == 0x31) data[0] else null }
        return EqChange(readEqualizer(), accepted = acknowledged == 1)
    }

    override fun readSpatial(): SpatialMode {
        finishStartup()
        request(0x42)
        return awaitReply { opcode, payload ->
            if (opcode == 0x42) {
                when (payload[0]) {
                    0 -> SpatialMode.NORMAL
                    1 -> SpatialMode.MUSIC
                    2 -> SpatialMode.CINEMA
                    else -> throw IOException("Unsupported EP10 Pro spatial mode")
                }
            } else null
        }
    }

    override fun readLdac(): Boolean {
        finishStartup()
        request(0x74)
        return awaitReply { opcode, payload ->
            if (opcode == 0x74 && payload[0] in 0..1) payload[0] == 1 else null
        }
    }

    override fun requestLdac(enabled: Boolean): Boolean {
        readLdac()
        request(0x75, if (enabled) 1 else 0)
        return awaitReply { opcode, payload ->
            if (opcode == 0x75) payload[0] == 1 else null
        }
    }

    // AA80 ends the observed BA01 startup burst. Consume the unsolicited settings
    // before sending queries whose replies use the same opcodes.
    private fun finishStartup() {
        if (!startupPending) return
        awaitReply { opcode, _ -> if (opcode == 0x80) Unit else null }
        startupPending = false
    }

    override var startupFirmware: FirmwareVersions? = null
        private set

    private fun decodeFirmware(payload: IntArray): FirmwareVersions? {
        if (payload[0] != 1) return null
        fun version(revision: Int, patch: Int) =
            "${revision ushr 4}.${revision and 0xf}.$patch"
        return FirmwareVersions(version(payload[1], payload[2]), version(payload[3], payload[4]))
    }

    override fun readFirmware(): FirmwareVersions {
        finishStartup()
        request(0x19)
        return awaitReply { opcode, payload -> if (opcode == 0x19) decodeFirmware(payload) else null }
    }

    override fun readLowLatency(): Boolean? {
        finishStartup()
        if (lowLatency == null) {
            startupPending = true
            request(0x01)
            finishStartup()
        }
        return lowLatency
    }

    override fun setLowLatency(enabled: Boolean): LowLatencyChange {
        val ldac = readLdac()
        if (enabled && ldac) {
            return LowLatencyChange(readLowLatency(), LowLatencyOutcome.BLOCKED_BY_LDAC)
        }
        request(0x24, if (enabled) 1 else 0)
        val accepted = awaitReply { opcode, payload ->
            if (opcode == 0x24) payload[0] == 1 else null
        }
        lowLatency = null
        if (accepted) {
            val reported = awaitReply { opcode, _ -> if (opcode == 0x23) lowLatency else null }
            return LowLatencyChange(reported, LowLatencyOutcome.ACKNOWLEDGED)
        }
        return LowLatencyChange(readLowLatency(), LowLatencyOutcome.REJECTED)
    }

    override fun setSpatial(mode: SpatialMode): SpatialChange {
        val ldac = readLdac()
        if (ldac && mode != SpatialMode.NORMAL) {
            return SpatialChange(readSpatial(), true, SpatialOutcome.BLOCKED_BY_LDAC)
        }

        val value = when (mode) {
            SpatialMode.NORMAL -> 0
            SpatialMode.MUSIC -> 1
            SpatialMode.CINEMA -> 2
        }
        request(0x43, value)
        val status = awaitReply { opcode, payload -> if (opcode == 0x43) payload[0] else null }
        val outcome = if (status == 1) SpatialOutcome.ACKNOWLEDGED else SpatialOutcome.REJECTED
        return SpatialChange(readSpatial(), ldac, outcome)
    }

    override fun readGestures(earbud: Earbud): Map<Gesture, Int> {
        requireGestureV2()
        request(0x8c, earbud.id, 0xff)
        return awaitReply { opcode, payload ->
            if (opcode == 0x8c && payload[0] == earbud.id) {
                val assignments = payload.drop(1).chunked(2).associate { (layout, action) ->
                    val gesture = Gesture.entries.firstOrNull { it.id == layout }
                        ?: throw IOException("Unknown EP10 Pro gesture layout")
                    gesture to action
                }
                if (assignments.size != Gesture.entries.size) {
                    throw IOException("Incomplete EP10 Pro gesture assignments")
                }
                assignments
            } else null
        }
    }

    override fun setGesture(selection: GestureSelection): GestureChange {
        val (slot, action) = selection
        require(action in ep10GestureChoices[slot].orEmpty())
        readGestures(slot.earbud)
        request(0x8d, slot.earbud.id, slot.gesture.id, action.id)
        val accepted = awaitReply { opcode, payload ->
            if (opcode == 0x8d) payload.contentEquals(intArrayOf(1, 1)) else null
        }
        return GestureChange(readGestures(slot.earbud), accepted)
    }

    private fun requireGestureV2() {
        if (!receivedBattery) {
            request(0x02)
            awaitReply { opcode, payload ->
                if (opcode == 0x02 && validBattery(payload)) Unit else null
            }
        }
        if (gestureVersion == null) {
            if (!startupPending) {
                startupPending = true
                request(0x01)
            }
            finishStartup()
        }
        finishStartup()
        if (gestureVersion != 1) throw IOException("EP10 Pro did not report gesture v2")
    }

    private fun queryNoise(): NoiseState {
        request(0x33)
        return awaitReply { opcode, payload -> if (opcode == 0x33) decodeNoise(payload) else null }
    }

    private fun <T : Any> awaitReply(decode: (Int, IntArray) -> T?): T {
        while (true) {
            val opcode = readHeader()
            val payload = readPayload(opcode)
            decode(opcode, payload)?.let { return it }
        }
    }

    private fun request(opcode: Int, vararg payload: Int) {
        val frame = ByteArray(2 + payload.size)
        frame[0] = 0xba.toByte()
        frame[1] = opcode.toByte()
        payload.forEachIndexed { index, value -> frame[index + 2] = value.toByte() }
        output.write(frame)
        output.flush()
    }

    private fun readHeader(): Int {
        if (readByte() != 0xaa) throw IOException("Unexpected EP10 Pro frame header")
        return readByte()
    }

    private fun readPayload(opcode: Int): IntArray = when (opcode) {
        0x02 -> IntArray(4) { readByte() }.also { if (validBattery(it)) receivedBattery = true }
        0x19 -> IntArray(5) { readByte() }.also { startupFirmware = decodeFirmware(it) }
        0x21 -> IntArray(3) { readByte() }
        0x27, 0x33 -> IntArray(2) { readByte() }
        0x24, 0x30, 0x31, 0x34, 0x36, 0x42, 0x43, 0x74, 0x75 -> intArrayOf(readByte())
        0x23 -> intArrayOf(readByte().also {
            lowLatency = when (it) { 0 -> false; 1 -> true; else -> null }
        })
        0x80 -> IntArray(7) { readByte() }
        0x8b -> intArrayOf(readByte().also { gestureVersion = it })
        0x8c -> IntArray(9) { readByte() }
        0x8d -> IntArray(2) { readByte() }
        0x91 -> {
            val flag = readByte()
            if (flag == 1) intArrayOf(flag, readByte()) else intArrayOf(flag)
        }
        else -> throw IOException("Unrecognized EP10 Pro frame")
    }

    private fun readByte(): Int = input.read().also {
        if (it < 0) throw IOException("Bluetooth stream ended")
    }

    private fun applyReply(
        settings: EarbudSettings, opcode: Int, payload: IntArray,
    ): EarbudSettings = when (opcode) {
        0x02 -> settings.copy(
            left = payload[0].takeIf { payload[1] == 0 && it in 0..100 },
            right = payload[2].takeIf { payload[3] == 1 && it in 0..100 },
        )

        0x27 -> if (payload[0] in 0..100 && payload[1] in 0..1) {
            settings.copy(case = payload[0])
        } else settings

        0x33 -> decodeNoise(payload)?.let { settings.copy(noise = it) } ?: settings

        else -> settings
    }

    private fun validBattery(payload: IntArray): Boolean =
        (payload[1] == 0 && payload[0] in 0..100) || (payload[3] == 1 && payload[2] in 0..100)

    private fun decodeNoise(payload: IntArray): NoiseState? = when (payload[0]) {
        0 -> NoiseState(NoiseMode.NORMAL)
        1 -> NoiseState(NoiseMode.ANC, payload[1])
        2 -> NoiseState(NoiseMode.TRANSPARENCY)
        else -> null
    }
}
