package org.librebuds

import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.LinkedBlockingQueue

internal enum class SimulationScenario {
    STANDARD, PRECONNECTED, LEFT_DOCKED, RIGHT_DOCKED, RIGHT_ONLY, STALLED_FIRMWARE, INTERRUPTED_SYNC, MISSING_CASE, CONNECTION_FAILURE, FIRST_CONNECT_FAILURE, STALLED_READ,
}

internal data class SimulationState(
    var noiseMode: Int = 0,
    var ancParameter: Int = 255,
    var eqIndex: Int = 0,
    var spatial: Int = 0,
    var ldac: Int = 0,
    var latency: Int = 0,
    val gestures: Array<IntArray> = arrayOf(intArrayOf(1, 2, 6, 0), intArrayOf(1, 3, 6, 0)),
)

/** Replays observed frame layouts. Values here are test fixtures, not hardware evidence. */
internal class Ep10Simulator(
    private val state: SimulationState,
    private val scenario: SimulationScenario = SimulationScenario.STANDARD,
    private val persist: (SimulationState) -> Unit = {},
) {
    @Synchronized
    fun reply(request: ByteArray): List<ByteArray> {
        val packet = request.map { it.toInt() and 255 }
        if (packet.size < 2 || packet[0] != 0xba) throw IOException("Invalid simulated request")
        val payload = packet.drop(2)
        if (scenario == SimulationScenario.STALLED_FIRMWARE && packet[1] == 0x19) return emptyList()
        if (scenario == SimulationScenario.INTERRUPTED_SYNC && packet[1] == 0x74) {
            throw IOException("Simulated settings interruption before gestures")
        }
        if (scenario == SimulationScenario.STALLED_READ && packet[1] == 0x02) return emptyList()

        fun query(vararg response: ByteArray): List<ByteArray> {
            if (payload.isNotEmpty()) throw IOException("Unexpected query payload")
            return response.toList()
        }

        fun update(vararg response: ByteArray, change: () -> Unit): List<ByteArray> {
            change()
            persist(state)
            return response.toList()
        }

        return when (packet[1]) {
            0x01 -> query(*startup().toTypedArray())
            0x02 -> query(battery())
            0x19 -> query(firmware())
            0x30 -> query(frame(0x30, state.eqIndex))
            0x33 -> query(frame(0x33, state.noiseMode, state.ancParameter))
            0x42 -> query(frame(0x42, state.spatial))
            0x74 -> query(frame(0x74, state.ldac))
            0x24 -> {
                val value = flag(payload)
                if (value == 1 && state.ldac == 1) throw IOException("Low latency write bypassed the app guard")
                update(frame(0x24, 1), frame(0x23, value)) { state.latency = value }
            }
            0x31 -> {
                val preset = ep10EqPresets.firstOrNull { it.index == payload.firstOrNull() }
                    ?: throw IOException("Custom and unknown preset data are outside this fixture")
                val expected = preset.filters.flatMap { filter ->
                    listOf(filter.frequency, filter.gain, filter.q, filter.type).flatMap { word ->
                        listOf(word and 255, word ushr 8)
                    }
                }
                if (payload.drop(1) != expected) throw IOException("Preset payload differs from the capture")
                update(frame(0x31, 1)) { state.eqIndex = preset.index }
            }
            0x34 -> {
                val noise = ep10Pro.noiseSettings.firstOrNull {
                    val mode = when (it.state.mode) {
                        NoiseMode.NORMAL -> 0
                        NoiseMode.ANC -> 1
                        NoiseMode.TRANSPARENCY -> 2
                    }
                    payload == listOf(mode, it.state.ancParameter ?: 255)
                } ?: throw IOException("Unknown simulated noise setting")
                update(frame(0x34, 1)) {
                    state.noiseMode = payload[0]
                    state.ancParameter = noise.state.ancParameter ?: 255
                }
            }
            0x43 -> {
                val mode = payload.singleOrNull()?.takeIf { it in 0..2 }
                    ?: throw IOException("Unknown simulated spatial mode")
                when {
                    mode == 1 && state.ldac == 1 -> listOf(frame(0x43, 0x0b))
                    mode == 2 && state.ldac == 1 -> throw IOException("Cinema write bypassed the app guard")
                    else -> update(frame(0x43, 1)) { state.spatial = mode }
                }
            }
            0x75 -> {
                val value = flag(payload)
                update(frame(0x75, 1)) {
                    state.ldac = value
                    // Exercise the manufacturer's documented interactions in the UI.
                    if (value == 1) {
                        state.spatial = 0
                        state.latency = 0
                    }
                }
            }
            0x8c -> {
                if (payload.size != 2 || payload[0] !in 0..1 || payload[1] != 255) {
                    throw IOException("Unknown simulated gesture query")
                }
                val ear = payload[0]
                if ((scenario == SimulationScenario.RIGHT_ONLY || scenario == SimulationScenario.LEFT_DOCKED) && ear == 0 ||
                    scenario == SimulationScenario.RIGHT_DOCKED && ear == 1) return emptyList()
                val pairs = state.gestures[ear].flatMapIndexed { layout, function -> listOf(layout, function) }
                listOf(frame(0x8c, ear, *pairs.toIntArray()))
            }
            0x8d -> {
                if (payload.size != 3) throw IOException("Invalid simulated gesture write")
                val (ear, layout, function) = payload
                val allowed = ep10GestureChoices[GestureSlot(
                    Earbud.entries.getOrNull(ear) ?: throw IOException("Unknown simulated earbud"),
                    Gesture.entries.getOrNull(layout) ?: throw IOException("Unknown simulated gesture"),
                )].orEmpty()
                if (allowed.none { it.id == function }) throw IOException("Unknown simulated action")
                update(frame(0x8d, 1, 1)) { state.gestures[ear][layout] = function }
            }
            else -> throw IOException("Opcode has no simulation fixture")
        }
    }

    private fun flag(payload: List<Int>): Int = payload.singleOrNull()?.takeIf { it in 0..1 }
        ?: throw IOException("Invalid simulated flag")

    private fun startup() = buildList {
        add(frame(0x8b, 1))
        add(battery())
        add(frame(0x23, state.latency))
        if (scenario != SimulationScenario.MISSING_CASE) add(frame(0x27, 100, 0))
        add(frame(0x42, state.spatial))
        add(frame(0x74, state.ldac))
        add(frame(0x30, state.eqIndex))
        add(firmware())
        // The app treats this observed frame as a burst terminator; payload is unused.
        add(frame(0x80, 0, 0, 0, 0, 0, 0, 0))
    }

    private fun battery() = when (scenario) {
        SimulationScenario.RIGHT_ONLY -> frame(0x02, 255, 0, 90, 1)
        SimulationScenario.LEFT_DOCKED -> frame(0x02, 0, 0, 90, 1)
        SimulationScenario.RIGHT_DOCKED -> frame(0x02, 80, 0, 0, 1)
        else -> frame(0x02, 80, 0, 90, 1)
    }
    private fun firmware() = frame(0x19, 1, 0x12, 0x17, 0x12, 0x17)
    private fun frame(opcode: Int, vararg payload: Int): ByteArray =
        (intArrayOf(0xaa, opcode) + payload).map { it.toByte() }.toByteArray()
}

internal class SimulationLink(
    private val simulator: Ep10Simulator,
    private val shouldFail: Boolean,
    private val onRequest: () -> Unit = {},
) : DeviceLink {
    private val received = LinkedBlockingQueue<Int>()
    @Volatile private var closed = false

    override fun connect() {
        if (closed || shouldFail) throw IOException("Simulated connection failure")
    }

    override fun protocol(profile: DeviceProfile): DeviceProtocol {
        val input = object : InputStream() {
            override fun read(): Int = if (closed) -1 else received.take()
        }
        val output = object : OutputStream() {
            override fun write(value: Int) = throw IOException("Expected a complete request")
            override fun write(data: ByteArray, offset: Int, length: Int) {
                if (closed) throw IOException("Simulated link closed")
                onRequest()
                simulator.reply(data.copyOfRange(offset, offset + length)).forEach { frame ->
                    frame.forEach { received.add(it.toInt() and 255) }
                }
            }
        }
        return profile.protocol(input, output)
    }

    override fun close() {
        closed = true
        received.clear()
        received.offer(-1)
    }
}
