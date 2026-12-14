package dev.arnv.bluke.bluetooth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class HidDescriptorTest {
    @Test
    fun descriptorContainsOnlyEightByteKeyboardFourByteMouseAndTwoByteConsumerReports() {
        val descriptor = sharedHidDescriptor()
        val reportBits = mutableMapOf<Int, Int>()
        val reportIds = mutableSetOf<Int>()
        var reportId = 0
        var reportSize = 0
        var reportCount = 0
        var offset = 0

        while (offset < descriptor.size) {
            val prefix = descriptor[offset++].toInt() and 0xff
            val dataLength = when (prefix and 0x03) {
                3 -> 4
                else -> prefix and 0x03
            }
            var value = 0
            repeat(dataLength) { index ->
                value = value or ((descriptor[offset++].toInt() and 0xff) shl (index * 8))
            }
            when (prefix and 0xfc) {
                0x84 -> {
                    reportId = value
                    reportIds += value
                }
                0x74 -> reportSize = value
                0x94 -> reportCount = value
                0x80 -> reportBits[reportId] = reportBits.getOrDefault(reportId, 0) + reportSize * reportCount
            }
        }

        assertEquals(setOf(1, 2, 4), reportIds)
        assertEquals(mapOf(1 to 64, 2 to 32, 4 to 16), reportBits)
        val adjacentBytes = descriptor.asList().windowed(2)
        assertFalse(adjacentBytes.contains(listOf(0x01.toByte(), 0xae.toByte())))
        assertFalse(adjacentBytes.contains(listOf(0xae.toByte(), 0x01.toByte())))
    }

    @Test
    fun descriptorCopiesAreIndependent() {
        val descriptor = sharedHidDescriptor()
        descriptor.fill(0)
        assertFalse(sharedHidDescriptor().all { it == 0.toByte() })
    }
}
