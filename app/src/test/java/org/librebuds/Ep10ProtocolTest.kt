package org.librebuds

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class Ep10ProtocolTest {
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

    private fun bytes(vararg values: Int): ByteArray = ByteArray(values.size) { values[it].toByte() }
}
