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

        assertEquals(EarbudSettings(100, 100, 100, NoiseMode.ANC), settings)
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
            assertEquals(expected, settings.noiseMode)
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

    private fun bytes(vararg values: Int): ByteArray = ByteArray(values.size) { values[it].toByte() }
}
