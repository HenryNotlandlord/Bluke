package dev.arnv.bluke.sound

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class KeySoundFallbackTest {
    @Test
    fun numpadDigitsReuseMainNumberRowSounds() {
        val expected = mapOf(
            0x59 to 0x1E,
            0x5A to 0x1F,
            0x5B to 0x20,
            0x5C to 0x21,
            0x5D to 0x22,
            0x5E to 0x23,
            0x5F to 0x24,
            0x60 to 0x25,
            0x61 to 0x26,
            0x62 to 0x27,
        )
        expected.forEach { (numpad, mainKey) ->
            assertEquals(mainKey, fallbackSoundKeyForHid(numpad))
        }
    }

    @Test
    fun numpadOperatorsReuseMainEnterAndSymbolSounds() {
        assertEquals(0x28, fallbackSoundKeyForHid(0x58)) // Enter
        assertEquals(0x2E, fallbackSoundKeyForHid(0x57)) // +
        assertEquals(0x2D, fallbackSoundKeyForHid(0x56)) // -
        assertEquals(0x25, fallbackSoundKeyForHid(0x55)) // *
        assertEquals(0x38, fallbackSoundKeyForHid(0x54)) // /
        assertEquals(0x37, fallbackSoundKeyForHid(0x63)) // .
    }

    @Test
    fun otherKeysHaveNoSpecificFallbackAndUseGenericClick() {
        assertNull(fallbackSoundKeyForHid(0x3A)) // F1
        assertNull(fallbackSoundKeyForHid(0x4A)) // Home
        assertNull(fallbackSoundKeyForHid(0x200)) // local media key
    }

    @Test
    fun mechvibesV2NumpadNamesMapToNumpadSoundKeys() {
        val numpad0 = mechvibesKeyCodeForHid(0x62)
        assertEquals(numpad0, mechvibesKeyCodeForEventCode("Numpad0"))
        assertEquals(mechvibesKeyCodeForHid(0x5F), mechvibesKeyCodeForEventCode("Numpad7"))
        assertEquals(mechvibesKeyCodeForHid(0x58), mechvibesKeyCodeForEventCode("NumpadEnter"))
        assertEquals(mechvibesKeyCodeForHid(0x57), mechvibesKeyCodeForEventCode("NumpadAdd"))
        assertEquals(mechvibesKeyCodeForHid(0x54), mechvibesKeyCodeForEventCode("NumpadDivide"))
    }
}
