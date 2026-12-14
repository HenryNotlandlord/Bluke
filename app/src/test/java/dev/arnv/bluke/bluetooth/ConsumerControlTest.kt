package dev.arnv.bluke.bluetooth

import dev.arnv.bluke.ui.KeyboardLayouts
import dev.arnv.bluke.ui.consumerControlForFnKey
import dev.arnv.bluke.ui.fnLegendForKey
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ConsumerControlTest {
    @Test
    fun fnFunctionKeysMapToStandardConsumerUsages() {
        assertEquals(ConsumerControl.MUTE, consumerControlForFnKey(KeyboardLayouts.KEY_F1))
        assertEquals(ConsumerControl.VOLUME_DOWN, consumerControlForFnKey(KeyboardLayouts.KEY_F2))
        assertEquals(ConsumerControl.VOLUME_UP, consumerControlForFnKey(KeyboardLayouts.KEY_F3))
        assertEquals(ConsumerControl.PLAY_PAUSE, consumerControlForFnKey(KeyboardLayouts.KEY_F5))
        assertNull(consumerControlForFnKey(KeyboardLayouts.KEY_F12))
        assertNull(consumerControlForFnKey(KeyboardLayouts.KEY_A))
    }

    @Test
    fun fnLegendsReplaceOnlyMappedFunctionKeys() {
        assertEquals("Mute", fnLegendForKey(KeyboardLayouts.KEY_F1))
        assertEquals("Play", fnLegendForKey(KeyboardLayouts.KEY_F5))
        assertNull(fnLegendForKey(KeyboardLayouts.KEY_F12))
        assertNull(fnLegendForKey(KeyboardLayouts.KEY_F9))
    }

    @Test
    fun consumerReportUsesLittleEndianUsageAndZeroForRelease() {
        assertArrayEquals(
            byteArrayOf(0xE9.toByte(), 0x00),
            buildConsumerControlReport(ConsumerControl.VOLUME_UP),
        )
        assertArrayEquals(byteArrayOf(0x00, 0x00), buildConsumerControlReport(null))
    }

    @Test
    fun multimediaControlsUseStandardConsumerUsages() {
        assertEquals(0xE2, ConsumerControl.MUTE.usageId)
        assertEquals(0xEA, ConsumerControl.VOLUME_DOWN.usageId)
        assertEquals(0xE9, ConsumerControl.VOLUME_UP.usageId)
        assertEquals(0xB6, ConsumerControl.PREVIOUS_TRACK.usageId)
        assertEquals(0xCD, ConsumerControl.PLAY_PAUSE.usageId)
        assertEquals(0xB5, ConsumerControl.NEXT_TRACK.usageId)
    }

    @Test
    fun fnKeysUseLocalCodeOutsideTheKeyboardUsageByteRange() {
        assertEquals(
            KeyboardLayouts.KEY_FN,
            KeyboardLayouts.getLayout(
                dev.arnv.bluke.ui.KeyboardLayoutType.OBLIVION_75,
                dev.arnv.bluke.ui.KeyboardCharacterLayout.US_QWERTY,
            ).flatten().first { it.legend == "Fn" }.keyCode,
        )
    }
}
