package org.librebuds

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class Ep10ProtocolTest {
    @Test fun inferDockingOnlyWithCaseAndLivePartner() {
        assertEquals(listOf(Earbud.RIGHT), EarbudSettings(0, 85, 40).reportingSides)
        assertEquals(listOf(Earbud.LEFT), EarbudSettings(90, 0, 40).reportingSides)
        for (reading in listOf(EarbudSettings(0, 85), EarbudSettings(0, 0, 80), EarbudSettings(0, null, 90))) {
            assertEquals(false, reading.inCase(Earbud.LEFT))
            assertEquals(0, reading.left)
        }
    }

    @Test
    fun decodesCapturedStartupReportsAndRequestsOnlyReadback() {
        // State reports from the captures, without the unrelated device records.
        val replies = bytes(
            0xaa, 0x02, 0x64, 0, 0x64, 1,
            0xaa, 0x33, 1, 5,
            0xaa, 0x8b, 1,
            0xaa, 0x91, 1, 3,
            0xaa, 0x27, 0x64, 0,
        )
        val output = ByteArrayOutputStream()
        val snapshots = mutableListOf<EarbudSettings>()

        val settings = Ep10Protocol(replies.inputStream(), output).readSettings { snapshots.add(it) }

        assertEquals(EarbudSettings(100, 100, 100, NoiseSetting.CUSTOM_5.state), settings)
        assertEquals(EarbudSettings(left = 100, right = 100), snapshots.first())
        assertArrayEquals(bytes(0xba, 0x02, 0xba, 0x33, 0xba, 0x01), output.toByteArray())
    }

    @Test
    fun eitherBatteryCanBeMissingWithoutBlockingNoiseOrEq() {
        for ((left, right) in listOf(255 to 90, 80 to 255)) {
            val replies = bytes(0xaa, 2, left, 0, right, 1, 0xaa, 0x27, 50, 0,
                0xaa, 0x33, 2, 255, 0xaa, 0x30, 1)
            val output = ByteArrayOutputStream()
            val protocol = Ep10Protocol(replies.inputStream(), output)
            assertEquals(EarbudSettings(left.takeIf { it <= 100 }, right.takeIf { it <= 100 },
                50, NoiseSetting.TRANSPARENCY.state), protocol.readSettings {})
            assertEquals(1, protocol.readEqualizer())
            assertArrayEquals(bytes(0xba, 2, 0xba, 0x33, 0xba, 0x30), output.toByteArray())
        }
    }

    @Test
    fun handlesUnsolicitedCaseReportAndBothOtherNoiseModes() {
        listOf(0 to NoiseMode.NORMAL, 2 to NoiseMode.TRANSPARENCY).forEach { (mode, expected) ->
            val replies = bytes(
                0xaa, 0x02, 0x64, 0, 0x64, 1,
                0xaa, 0x27, 0x64, 0,
                0xaa, 0x33, mode, 0xff,
            )
            val output = ByteArrayOutputStream()
            val settings = Ep10Protocol(ByteArrayInputStream(replies), output).readSettings {}
            assertEquals(expected, settings.noise?.mode)
            assertEquals(100, settings.case)
            assertArrayEquals(bytes(0xba, 0x02, 0xba, 0x33), output.toByteArray())
        }
    }

    @Test(expected = IOException::class)
    fun rejectsTruncatedFrame() {
        Ep10Protocol(bytes(0xaa, 0x02, 0x64, 0).inputStream(), ByteArrayOutputStream())
            .readSettings {}
    }

    @Test(expected = IOException::class)
    fun rejectsUnknownFrameWithoutSearchingItsPayloadForMagic() {
        Ep10Protocol(bytes(0xaa, 0xfe, 0xaa, 0x02).inputStream(), ByteArrayOutputStream())
            .readSettings {}
    }

    @Test
    fun writesEveryCapturedNoiseSettingAndQueriesItsReadback() {
        val observed = listOf(
            Triple(NoiseSetting.NORMAL, 0, 0xff),
            Triple(NoiseSetting.TRANSPARENCY, 2, 0xff),
            Triple(NoiseSetting.ADAPTIVE, 1, 0x68),
            Triple(NoiseSetting.INDOOR, 1, 0x66),
            Triple(NoiseSetting.OUTDOOR, 1, 0x67),
            Triple(NoiseSetting.COMMUTING, 1, 0x65),
            Triple(NoiseSetting.CUSTOM_1, 1, 1),
            Triple(NoiseSetting.CUSTOM_2, 1, 2),
            Triple(NoiseSetting.CUSTOM_3, 1, 3),
            Triple(NoiseSetting.CUSTOM_4, 1, 4),
            Triple(NoiseSetting.CUSTOM_5, 1, 5),
        )
        assertEquals(NoiseSetting.entries.toSet(), observed.map { it.first }.toSet())
        observed.forEach { (setting, mode, parameter) ->
            val output = ByteArrayOutputStream()
            val replies = bytes(
                0xaa, 0x33, 0, 0xff,
                0xaa, 0x34, 1,
                0xaa, 0x33, mode, parameter,
            )
            val result = Ep10Protocol(replies.inputStream(), output).setNoise(setting)
            assertEquals(NoiseChange(setting.state, accepted = true), result)
            assertArrayEquals(bytes(0xba, 0x33, 0xba, 0x34, mode, parameter, 0xba, 0x33),
                output.toByteArray())
        }
    }

    @Test
    fun adaptiveRejectionStillQueriesAndReturnsTheActualSetting() {
        val output = ByteArrayOutputStream()
        val replies = bytes(0xaa, 0x33, 1, 5, 0xaa, 0x34, 0x0b, 0xaa, 0x33, 1, 5)

        val result = Ep10Protocol(replies.inputStream(), output).setNoise(NoiseSetting.ADAPTIVE)

        assertEquals(NoiseChange(NoiseSetting.CUSTOM_5.state, accepted = false), result)
        assertArrayEquals(bytes(0xba, 0x33, 0xba, 0x34, 1, 0x68, 0xba, 0x33), output.toByteArray())
    }

    @Test
    fun acknowledgedWriteDoesNotSubstituteTheRequestedSettingForReadback() {
        val replies = bytes(0xaa, 0x33, 0, 0xff, 0xaa, 0x34, 1, 0xaa, 0x33, 1, 4)
        val result = Ep10Protocol(replies.inputStream(), ByteArrayOutputStream())
            .setNoise(NoiseSetting.CUSTOM_5)

        assertEquals(NoiseChange(NoiseSetting.CUSTOM_4.state, accepted = true), result)
    }

    @Test
    fun writesNothingBeyondTheQueryIfTheDeviceDoesNotReply() {
        val output = ByteArrayOutputStream()
        val protocol = Ep10Protocol(byteArrayOf().inputStream(), output)

        org.junit.Assert.assertThrows(IOException::class.java) {
            protocol.setNoise(NoiseSetting.NORMAL)
        }
        assertArrayEquals(bytes(0xba, 0x33), output.toByteArray())
    }

    @Test
    fun encodesCapturedPresetsAndVerifiesTheirIndexes() {
        val capturedWrites = listOf(
            "ba 31 00 be 00 3e 00 06 00 01 00 ec 13 1e 00 28 00 01 00 f0 0a 64 00 14 00 01 00 28 23 46 00 3c 00 01 00 82 00 5a 00 05 00 00 00 28 23 aa 00 07 00 02 00 4c 1d 8c 00 28 00 01 00",
            "ba 31 01 ec 13 32 00 28 00 01 00 f0 0a 64 00 14 00 01 00 28 23 46 00 3c 00 01 00 82 00 5a 00 05 00 00 00 28 23 aa 00 07 00 02 00 4c 1d a0 00 28 00 01 00",
            "ba 31 03 64 00 0a 00 06 00 01 00 7c 15 1e 00 0a 00 01 00 f0 0a 64 00 14 00 01 00 34 21 14 00 3c 00 01 00 82 00 5a 00 05 00 00 00 28 23 aa 00 07 00 02 00 4c 1d a0 00 28 00 01 00",
            "ba 31 07 be 00 5a 00 06 00 01 00 ec 13 32 00 28 00 01 00 f0 0a 8c 00 07 00 01 00 28 23 46 00 3c 00 01 00 82 00 5a 00 05 00 00 00 28 23 aa 00 07 00 02 00 4c 1d a0 00 28 00 01 00",
            "ba 31 08 be 00 5a 00 06 00 01 00 ec 13 32 00 28 00 01 00 b8 0b 82 00 07 00 01 00 28 23 46 00 3c 00 01 00 82 00 5a 00 05 00 00 00 28 23 aa 00 07 00 02 00 4c 1d a0 00 28 00 01 00",
            "ba 31 09 be 00 3e 00 06 00 01 00 ec 13 32 00 28 00 01 00 f0 0a 64 00 14 00 01 00 28 23 46 00 3c 00 01 00 82 00 5a 00 05 00 00 00 b8 0b aa 00 07 00 02 00 4c 1d a0 00 28 00 01 00",
            "ba 31 0a be 00 3e 00 06 00 01 00 ec 13 32 00 28 00 01 00 f0 0a 8c 00 0a 00 01 00 28 23 46 00 3c 00 01 00 82 00 3c 00 05 00 00 00 28 23 aa 00 07 00 02 00 4c 1d a0 00 28 00 01 00",
        )
        assertEquals(ep10EqPresets.size, capturedWrites.size)
        capturedWrites.forEach { captured ->
            val expected = captured.split(" ").map { it.toInt(16) }.toIntArray()
            val preset = ep10EqPresets.single { it.index == expected[2] }
            val output = ByteArrayOutputStream()
            val replies = bytes(0xaa, 0x30, 1, 0xaa, 0x31, 1, 0xaa, 0x30, preset.index)

            val result = Ep10Protocol(replies.inputStream(), output).setEqualizer(preset)

            assertEquals(EqChange(preset.index, accepted = true), result)
            assertArrayEquals(bytes(0xba, 0x30, *expected, 0xba, 0x30), output.toByteArray())
        }
    }

    @Test
    fun rejectedPresetStillReadsTheActualIndex() {
        val replies = bytes(0xaa, 0x30, 1, 0xaa, 0x31, 0, 0xaa, 0x30, 1)
        val result = Ep10Protocol(replies.inputStream(), ByteArrayOutputStream())
            .setEqualizer(ep10EqPresets.first())

        assertEquals(EqChange(1, accepted = false), result)
    }

    @Test
    fun spatialWritesUseCapturedValuesAndConfirmTheReportedMode() {
        listOf(0 to SpatialMode.NORMAL, 1 to SpatialMode.MUSIC, 2 to SpatialMode.CINEMA)
            .forEach { (value, mode) ->
                val output = ByteArrayOutputStream()
                val replies = bytes(0xaa, 0x74, 0, 0xaa, 0x43, 1, 0xaa, 0x42, value)

                val result = Ep10Protocol(replies.inputStream(), output).setSpatial(mode)

                assertEquals(SpatialChange(mode, false, SpatialOutcome.ACKNOWLEDGED), result)
                assertArrayEquals(bytes(0xba, 0x74, 0xba, 0x43, value, 0xba, 0x42), output.toByteArray())
            }
    }

    @Test
    fun spatialGuardUsesLiveLdacStateWithoutWriting() {
        listOf(SpatialMode.MUSIC, SpatialMode.CINEMA).forEach { mode ->
            val output = ByteArrayOutputStream()
            val replies = bytes(0xaa, 0x74, 1, 0xaa, 0x42, 0)

            val result = Ep10Protocol(replies.inputStream(), output).setSpatial(mode)

            assertEquals(SpatialChange(SpatialMode.NORMAL, true, SpatialOutcome.BLOCKED_BY_LDAC), result)
            assertArrayEquals(bytes(0xba, 0x74, 0xba, 0x42), output.toByteArray())
        }
    }

    @Test
    fun spatialRejectionReturnsTheActualMode() {
        val output = ByteArrayOutputStream()
        val replies = bytes(0xaa, 0x74, 0, 0xaa, 0x43, 0x0b, 0xaa, 0x42, 0)

        val result = Ep10Protocol(replies.inputStream(), output).setSpatial(SpatialMode.MUSIC)

        assertEquals(SpatialChange(SpatialMode.NORMAL, false, SpatialOutcome.REJECTED), result)
        assertArrayEquals(bytes(0xba, 0x74, 0xba, 0x43, 1, 0xba, 0x42), output.toByteArray())
    }

    @Test
    fun discardsStartupReportsBeforeQueryingTheCurrentSettings() {
        val output = ByteArrayOutputStream()
        val replies = bytes(
            0xaa, 2, 100, 0, 100, 1,
            0xaa, 0x33, 0, 0xff,
            0xaa, 0x27, 100, 0,
            0xaa, 0x42, 0,
            0xaa, 0x74, 0,
            0xaa, 0x30, 1,
            0xaa, 0x80, 0, 0, 0, 0, 0, 0, 0,
            0xaa, 0x30, 10,
            0xaa, 0x42, 2,
            0xaa, 0x74, 1,
        )
        val protocol = Ep10Protocol(replies.inputStream(), output)
        assertEquals(100, protocol.readSettings {}.case)
        assertEquals(10, protocol.readEqualizer())
        assertEquals(SpatialMode.CINEMA, protocol.readSpatial())
        assertEquals(true, protocol.readLdac())
        assertArrayEquals(bytes(0xba, 2, 0xba, 0x33, 0xba, 1, 0xba, 0x30, 0xba, 0x42, 0xba, 0x74),
            output.toByteArray())
    }

    @Test
    fun ldacWriteIsAcknowledgedSeparatelyFromReadbackOnTheNewConnection() {
        listOf(false, true).forEach { desired ->
            val value = if (desired) 1 else 0
            val output = ByteArrayOutputStream()
            val before = Ep10Protocol(bytes(0xaa, 0x74, 1 - value, 0xaa, 0x75, 1).inputStream(), output)
            assertEquals(true, before.requestLdac(desired))
            assertArrayEquals(bytes(0xba, 0x74, 0xba, 0x75, value), output.toByteArray())

            val afterOutput = ByteArrayOutputStream()
            val after = Ep10Protocol(bytes(0xaa, 0x74, value).inputStream(), afterOutput)
            assertEquals(desired, after.readLdac())
            assertArrayEquals(bytes(0xba, 0x74), afterOutput.toByteArray())
        }
    }

    @Test
    fun readsTheFourCapturedAssignmentsForEachEarbud() {
        val output = ByteArrayOutputStream()
        val replies = bytes(
            0xaa, 2, 80, 0, 90, 1,
            0xaa, 0x8b, 1, 0xaa, 0x80, 0, 0, 0, 0, 0, 0, 0,
            0xaa, 0x8c, 0, 0, 2, 1, 1, 2, 6, 3, 0,
            0xaa, 0x8c, 1, 0, 1, 1, 3, 2, 6, 3, 1,
        )
        val protocol = Ep10Protocol(replies.inputStream(), output)
        assertEquals(mapOf(Gesture.DOUBLE_TAP to 2, Gesture.TRIPLE_TAP to 1,
            Gesture.HOLD to 6, Gesture.SINGLE_TAP to 0), protocol.readGestures(Earbud.LEFT))
        assertEquals(3, protocol.readGestures(Earbud.RIGHT)[Gesture.TRIPLE_TAP])
        assertArrayEquals(bytes(0xba, 2, 0xba, 1, 0xba, 0x8c, 0, 0xff, 0xba, 0x8c, 1, 0xff),
            output.toByteArray())
    }

    @Test
    fun verifiesGestureWriteWithTheSameBudAndActualAssignment() {
        val output = ByteArrayOutputStream()
        val replies = bytes(
            0xaa, 2, 80, 0, 90, 1,
            0xaa, 0x8b, 1, 0xaa, 0x80, 0, 0, 0, 0, 0, 0, 0,
            0xaa, 0x8c, 1, 0, 1, 1, 3, 2, 6, 3, 0,
            0xaa, 0x8d, 1, 1,
            0xaa, 0x8c, 0, 0, 1, 1, 2, 2, 6, 3, 0,
            0xaa, 0x8c, 1, 0, 1, 1, 3, 2, 6, 3, 1,
        )
        val selection = GestureSelection(GestureSlot(Earbud.RIGHT, Gesture.SINGLE_TAP),
            GestureAction.PLAY_PAUSE)
        val result = Ep10Protocol(replies.inputStream(), output).setGesture(selection)

        assertEquals(true, result.acknowledged)
        assertEquals(1, result.assignments[Gesture.SINGLE_TAP])
        assertArrayEquals(bytes(0xba, 2, 0xba, 1, 0xba, 0x8c, 1, 0xff, 0xba, 0x8d, 1, 3, 1,
            0xba, 0x8c, 1, 0xff), output.toByteArray())
    }

    @Test
    fun refusesGestureWritesWhenV2IsNotAdvertised() {
        val output = ByteArrayOutputStream()
        val replies = bytes(0xaa, 2, 80, 0, 90, 1, 0xaa, 0x8b, 0, 0xaa, 0x80, 0, 0, 0, 0, 0, 0, 0)
        val protocol = Ep10Protocol(replies.inputStream(), output)
        val selection = GestureSelection(GestureSlot(Earbud.LEFT, Gesture.SINGLE_TAP),
            GestureAction.NONE)
        org.junit.Assert.assertThrows(IOException::class.java) { protocol.setGesture(selection) }
        assertArrayEquals(bytes(0xba, 2, 0xba, 1), output.toByteArray())
    }

    @Test
    fun syncRetainsPartialBatteryReadingsAndReadsGesturesAfterStartupWithoutWrites() {
        val output = ByteArrayOutputStream()
        val replies = bytes(
            0xaa, 2, 80, 0, 90, 1,
            0xaa, 0x33, 0, 0xff,
            0xaa, 0x8b, 1,
            0xaa, 0x80, 0, 0, 0, 0, 0, 0, 0,
            0xaa, 0x30, 1, 0xaa, 0x42, 0, 0xaa, 0x74, 0,
            0xaa, 0x8c, 0, 0, 2, 1, 1, 2, 6, 3, 0,
            0xaa, 0x8c, 1, 0, 1, 1, 3, 2, 6, 3, 1,
        )
        val protocol = Ep10Protocol(replies.inputStream(), output)
        assertEquals(EarbudSettings(80, 90, null, NoiseSetting.NORMAL.state), protocol.readSettings {})
        assertEquals(1, protocol.readEqualizer())
        assertEquals(SpatialMode.NORMAL, protocol.readSpatial())
        assertEquals(false, protocol.readLdac())
        assertEquals(0, protocol.readGestures(Earbud.LEFT)[Gesture.SINGLE_TAP])
        assertEquals(1, protocol.readGestures(Earbud.RIGHT)[Gesture.SINGLE_TAP])
        assertArrayEquals(bytes(0xba, 2, 0xba, 0x33, 0xba, 1, 0xba, 0x30, 0xba, 0x42,
            0xba, 0x74, 0xba, 0x8c, 0, 0xff, 0xba, 0x8c, 1, 0xff), output.toByteArray())
    }

    @Test
    fun firmwareReadDecodesReportedNibblesAndDecimalPatch() {
        val output = ByteArrayOutputStream()
        val protocol = Ep10Protocol(bytes(0xaa, 0x19, 1, 0x12, 0x17, 0x12, 0x17)
            .inputStream(), output)
        assertEquals(FirmwareVersions("1.2.23", "1.2.23"), protocol.readFirmware())
        assertArrayEquals(bytes(0xba, 0x19), output.toByteArray())
    }

    @Test
    fun lowLatencyRequiresAStateReportAfterItsAcknowledgement() {
        for (enabled in listOf(false, true)) {
            val flag = if (enabled) 1 else 0
            val output = ByteArrayOutputStream()
            val replies = bytes(0xaa, 0x74, 0, 0xaa, 0x24, 1, 0xaa, 0x23, flag)
            val result = Ep10Protocol(replies.inputStream(), output).setLowLatency(enabled)
            assertEquals(LowLatencyChange(enabled, LowLatencyOutcome.ACKNOWLEDGED), result)
            assertArrayEquals(bytes(0xba, 0x74, 0xba, 0x24, flag), output.toByteArray())
        }
    }

    @Test
    fun lowLatencyWithLdacEnabledReadsStateWithoutWriting() {
        val output = ByteArrayOutputStream()
        val replies = bytes(0xaa, 0x74, 1, 0xaa, 0x23, 0,
            0xaa, 0x80, 0, 0, 0, 0, 0, 0, 0)
        val result = Ep10Protocol(replies.inputStream(), output).setLowLatency(true)
        assertEquals(LowLatencyChange(false, LowLatencyOutcome.BLOCKED_BY_LDAC), result)
        assertArrayEquals(bytes(0xba, 0x74, 0xba, 1), output.toByteArray())
    }

    @Test
    fun eqWithSpatialAudioNeedsConsentBeforeAnyWrite() {
        val output = ByteArrayOutputStream()
        val protocol = Ep10Protocol(bytes(0xaa, 0x42, 2).inputStream(), output)
        assertEquals(EqApplication.ConfirmationRequired(SpatialMode.CINEMA),
            protocol.applyEqualizer(ep10EqPresets.first(), allowDisableSpatial = false))
        assertArrayEquals(bytes(0xba, 0x42), output.toByteArray())
    }

    @Test
    fun eqDoesNotWriteIfSpatialDisableCannotBeVerified() {
        val output = ByteArrayOutputStream()
        val replies = bytes(0xaa, 0x42, 1, 0xaa, 0x74, 0, 0xaa, 0x43, 1, 0xaa, 0x42, 1)
        val result = Ep10Protocol(replies.inputStream(), output)
            .applyEqualizer(ep10EqPresets.first(), allowDisableSpatial = true)
        assertEquals(EqApplication.SpatialChangeFailed(SpatialMode.MUSIC), result)
        assertArrayEquals(bytes(0xba, 0x42, 0xba, 0x74, 0xba, 0x43, 0, 0xba, 0x42),
            output.toByteArray())
    }

    @Test
    fun eqWritesOnlyAfterSpatialOffIsReadBack() {
        val output = ByteArrayOutputStream()
        val replies = bytes(0xaa, 0x42, 2, 0xaa, 0x74, 0, 0xaa, 0x43, 1, 0xaa, 0x42, 0,
            0xaa, 0x30, 0, 0xaa, 0x31, 1, 0xaa, 0x30, 1, 0xaa, 0x42, 0)
        val preset = ep10EqPresets.single { it.index == 1 }
        val result = Ep10Protocol(replies.inputStream(), output)
            .applyEqualizer(preset, allowDisableSpatial = true)
        assertEquals(EqApplication.Applied(EqChange(1, true), SpatialMode.NORMAL), result)
        val request = output.toByteArray()
        assertArrayEquals(bytes(0xba, 0x42, 0xba, 0x74, 0xba, 0x43, 0, 0xba, 0x42,
            0xba, 0x30, 0xba, 0x31, 1), request.copyOfRange(0, 14))
        assertArrayEquals(bytes(0xba, 0x30, 0xba, 0x42), request.takeLast(4).toByteArray())
    }

    private fun bytes(vararg values: Int): ByteArray = ByteArray(values.size) { values[it].toByte() }
}
