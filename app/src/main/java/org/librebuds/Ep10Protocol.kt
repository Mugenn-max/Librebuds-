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
    val complete: Boolean
        get() = left != null && right != null && case != null && noise != null
}

internal enum class NoiseMode(val label: String) {
    NORMAL("Normal"), ANC("Noise cancellation"), TRANSPARENCY("Transparency"),
}

/** Reader for the bare AA replies observed on EP10 Pro V1.2.23. */
internal class Ep10Protocol(
    private val input: InputStream,
    private val output: OutputStream,
) : DeviceProtocol {
    override fun readSettings(publish: (EarbudSettings) -> Unit): EarbudSettings {
        var settings = EarbudSettings()
        request(0x02)
        var requestedNoise = false
        var receivedNoise = false
        while (!settings.complete || !receivedNoise) {
            val opcode = readHeader()
            val payload = readPayload(opcode)
            val updated = applyReply(settings, opcode, payload)
            if (settings != updated) {
                settings = updated
                publish(settings)
            }
            if (opcode == 0x02 && settings.left != null && !requestedNoise) {
                requestedNoise = true
                request(0x33)
            }
            if (opcode == 0x33 && requestedNoise && !receivedNoise && payload[0] in 0..2) {
                receivedNoise = true
                if (settings.case == null) request(0x01) // Request the startup state dump.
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
        0x02 -> IntArray(4) { readByte() }
        0x19 -> IntArray(5) { readByte() }
        0x21 -> IntArray(3) { readByte() }
        0x27, 0x33 -> IntArray(2) { readByte() }
        0x23, 0x30, 0x31, 0x34, 0x36, 0x42, 0x74, 0x8b -> intArrayOf(readByte())
        0x80 -> IntArray(7) { readByte() }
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
        0x02 -> if (payload[1] == 0 && payload[3] == 1 &&
            payload[0] in 0..100 && payload[2] in 0..100
        ) settings.copy(left = payload[0], right = payload[2]) else settings

        0x27 -> if (payload[0] in 0..100 && payload[1] in 0..1) {
            settings.copy(case = payload[0])
        } else settings

        0x33 -> decodeNoise(payload)?.let { settings.copy(noise = it) } ?: settings

        else -> settings
    }

    private fun decodeNoise(payload: IntArray): NoiseState? = when (payload[0]) {
        0 -> NoiseState(NoiseMode.NORMAL)
        1 -> NoiseState(NoiseMode.ANC, payload[1])
        2 -> NoiseState(NoiseMode.TRANSPARENCY)
        else -> null
    }
}
