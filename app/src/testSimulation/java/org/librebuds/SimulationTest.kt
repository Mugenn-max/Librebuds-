package org.librebuds

import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class SimulationTest {
    @Test
    fun appProtocolRunsThroughSimulatedReconnectsWithReadback() {
        val state = SimulationState()
        session(state) { protocol ->
            assertEquals(EarbudSettings(80, 90, 100, NoiseSetting.NORMAL.state), protocol.readSettings {})
            assertEquals(FirmwareVersions("1.2.23", "1.2.23"), protocol.readFirmware())
            assertEquals(NoiseChange(NoiseSetting.CUSTOM_4.state, true), protocol.setNoise(NoiseSetting.CUSTOM_4))
            assertEquals(SpatialMode.CINEMA, protocol.setSpatial(SpatialMode.CINEMA).reported)
            assertEquals(EqApplication.ConfirmationRequired(SpatialMode.CINEMA),
                protocol.applyEqualizer(ep10EqPresets[1], false))
            assertEquals(EqApplication.Applied(EqChange(1, true), SpatialMode.NORMAL),
                protocol.applyEqualizer(ep10EqPresets[1], true))
            assertEquals(true, protocol.setLowLatency(true).reported)
            assertEquals(true, protocol.requestLdac(true))
        }
        session(state) { protocol ->
            assertEquals(NoiseSetting.CUSTOM_4.state, protocol.readSettings {}.noise)
            assertEquals(true, protocol.readLdac())
            assertEquals(false, protocol.readLowLatency())
            assertEquals(SpatialOutcome.BLOCKED_BY_LDAC, protocol.setSpatial(SpatialMode.MUSIC).outcome)
            assertEquals(LowLatencyOutcome.BLOCKED_BY_LDAC, protocol.setLowLatency(true).outcome)
            assertEquals(1, protocol.readEqualizer())
        }
    }

    @Test
    fun missingCaseDoesNotHideTheOtherSettings() {
        session(SimulationState(), SimulationScenario.MISSING_CASE) { protocol ->
            assertEquals(EarbudSettings(80, 90, null, NoiseSetting.NORMAL.state), protocol.readSettings {})
            assertEquals(0, protocol.readGestures(Earbud.LEFT)[Gesture.SINGLE_TAP])
        }
    }

    @Test
    fun twoSidesKeepIndependentAssignmentsAcrossSessions() {
        val state = SimulationState()
        session(state) { protocol ->
            val slot = GestureSlot(Earbud.RIGHT, Gesture.SINGLE_TAP)
            val updated = protocol.setGesture(GestureSelection(slot, GestureAction.PLAY_PAUSE))
            assertEquals(true, updated.acknowledged)
            assertEquals(1, updated.assignments[Gesture.SINGLE_TAP])
        }
        session(state) { protocol ->
            assertEquals(1, protocol.readGestures(Earbud.RIGHT)[Gesture.SINGLE_TAP])
            assertEquals(0, protocol.readGestures(Earbud.LEFT)[Gesture.SINGLE_TAP])
        }
    }

    @Test
    fun simulatorRejectsCommandsWithoutFixturesAndCanFailBeforeConnection() {
        val simulator = Ep10Simulator(SimulationState())
        for (opcode in listOf(0x10, 0x37, 0x92)) {
            assertThrows(IOException::class.java) { simulator.reply(byteArrayOf(0xba.toByte(), opcode.toByte())) }
        }
        SimulationLink(simulator, shouldFail = true).use { link ->
            assertThrows(IOException::class.java) { link.connect() }
        }
    }

    @Test
    fun closingAStalledSessionUnblocksTheRead() {
        val executor = Executors.newSingleThreadExecutor()
        try {
            val requested = CountDownLatch(1)
            val simulator = Ep10Simulator(SimulationState(), SimulationScenario.STALLED_READ)
            SimulationLink(simulator, shouldFail = false, onRequest = { requested.countDown() }).use { link ->
                link.connect()
                val read = executor.submit<IOException> {
                    assertThrows(IOException::class.java) { link.protocol(ep10Pro).readSettings {} }
                }
                check(requested.await(2, TimeUnit.SECONDS))
                link.close()
                assertEquals("Bluetooth stream ended", read.get(2, TimeUnit.SECONDS).message)
            }
        } finally {
            executor.shutdownNow()
        }
    }

    private fun session(
        state: SimulationState, scenario: SimulationScenario = SimulationScenario.STANDARD,
        test: (DeviceProtocol) -> Unit,
    ) {
        SimulationLink(Ep10Simulator(state, scenario), shouldFail = false).use { link ->
            link.connect()
            test(link.protocol(ep10Pro))
        }
    }
}
