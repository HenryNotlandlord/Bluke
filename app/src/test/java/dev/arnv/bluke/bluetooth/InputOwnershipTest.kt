package dev.arnv.bluke.bluetooth

import dev.arnv.bluke.ui.KeyboardLayouts
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InputOwnershipTest {
    @Test
    fun keyboardReportIsAlwaysEightBytesWithModifiersAndSixKeySlots() {
        val registry = InputOwnershipRegistry()
        assertArrayEquals(ByteArray(8), registry.keyboardReport())
        assertTrue(registry.pressKey(KeyboardLayouts.KEY_F7, InputOwner.MEDIA))
        val report = registry.keyboardReport()
        assertEquals(8, report.size)
        assertEquals(0, report[0].toInt())
        assertEquals(KeyboardLayouts.KEY_F7, report[2].toInt())
        assertTrue(registry.releaseKey(KeyboardLayouts.KEY_F7, InputOwner.MEDIA))
        assertArrayEquals(ByteArray(8), registry.keyboardReport())
    }

    @Test
    fun releasingMediaDoesNotReleaseKeyboardHeldKeyOrModifier() {
        val registry = InputOwnershipRegistry()
        assertTrue(registry.pressKey(KeyboardLayouts.KEY_F7, InputOwner.MEDIA))
        assertTrue(registry.pressKey(KeyboardLayouts.KEY_SPACE, InputOwner.KEYBOARD))
        assertTrue(registry.pressKey(KeyboardLayouts.MOD_LSHIFT, InputOwner.KEYBOARD))
        assertTrue(registry.pressKey(KeyboardLayouts.MOD_LCTRL, InputOwner.MEDIA))

        // Media release only removes the media-owned F7 and left Ctrl.
        assertTrue(registry.releaseOwner(InputOwner.MEDIA))
        val report = registry.keyboardReport()
        assertEquals(0x02, report[0].toInt() and 0xFF) // Left Shift only.
        assertEquals(listOf(KeyboardLayouts.KEY_SPACE), registry.heldKeys())
        assertEquals(emptySet<InputOwner>(), registry.ownersOfKey(KeyboardLayouts.KEY_F7))
        assertEquals(setOf(InputOwner.KEYBOARD), registry.modifierOwnersOf(KeyboardLayouts.MOD_LSHIFT))
        assertEquals(emptySet<InputOwner>(), registry.modifierOwnersOf(KeyboardLayouts.MOD_LCTRL))

        // Keyboard release cleans up its own parts.
        assertTrue(registry.releaseKey(KeyboardLayouts.KEY_SPACE, InputOwner.KEYBOARD))
        assertTrue(registry.releaseKey(KeyboardLayouts.MOD_LSHIFT, InputOwner.KEYBOARD))
        assertArrayEquals(ByteArray(8), registry.keyboardReport())
    }

    @Test
    fun sameKeyHeldByTwoOwnersStaysUntilBothRelease() {
        val registry = InputOwnershipRegistry()
        assertTrue(registry.pressKey(KeyboardLayouts.KEY_F7, InputOwner.MEDIA))
        assertTrue(registry.pressKey(KeyboardLayouts.KEY_F7, InputOwner.KEYBOARD))
        // Duplicate press by the same owner is ignored.
        assertFalse(registry.pressKey(KeyboardLayouts.KEY_F7, InputOwner.MEDIA))
        assertTrue(registry.releaseKey(KeyboardLayouts.KEY_F7, InputOwner.MEDIA))
        assertEquals(listOf(KeyboardLayouts.KEY_F7), registry.heldKeys())
        assertEquals(setOf(InputOwner.KEYBOARD), registry.ownersOfKey(KeyboardLayouts.KEY_F7))
        assertTrue(registry.releaseKey(KeyboardLayouts.KEY_F7, InputOwner.KEYBOARD))
        assertTrue(registry.heldKeys().isEmpty())
    }

    @Test
    fun keyboardReportNeverExceedsSixKeys() {
        val registry = InputOwnershipRegistry()
        listOf(0x04, 0x05, 0x06, 0x07, 0x08, 0x09).forEach {
            assertTrue(registry.pressKey(it, InputOwner.KEYBOARD))
        }
        assertFalse(registry.pressKey(0x0A, InputOwner.KEYBOARD))
        assertEquals(6, registry.heldKeys().size)
        assertEquals(8, registry.keyboardReport().size)
    }

    @Test
    fun consumerUsageHasOwnerAndMediaReleaseDoesNotClearKeyboardUsage() {
        val registry = InputOwnershipRegistry()
        registry.setConsumer(0xCD, InputOwner.KEYBOARD)
        assertEquals(InputOwner.KEYBOARD, registry.consumerOwner())
        assertEquals(0xCD, registry.consumerUsage())
        // Media release does not touch keyboard-owned consumer usage.
        assertFalse(registry.releaseConsumer(InputOwner.MEDIA))
        assertEquals(0xCD, registry.consumerUsage())
        assertTrue(registry.releaseConsumer(InputOwner.KEYBOARD))
        assertNull(registry.consumerUsage())
        assertNull(registry.consumerOwner())

        // Media usage is released by media release, not by keyboard release.
        registry.setConsumer(0xE9, InputOwner.MEDIA)
        assertFalse(registry.releaseConsumer(InputOwner.KEYBOARD))
        assertEquals(0xE9, registry.consumerUsage())
        assertTrue(registry.releaseConsumer(InputOwner.MEDIA))
        assertNull(registry.consumerUsage())
    }

    @Test
    fun mouseButtonsHaveOwnershipAndMediaReleaseDoesNotClearMouseButtons() {
        val registry = InputOwnershipRegistry()
        registry.setMouseButtons(0x01, InputOwner.MOUSE)
        registry.setMouseButtons(0x02, InputOwner.MEDIA)
        assertEquals(0x03, registry.mouseButtons())
        registry.releaseOwner(InputOwner.MEDIA)
        assertEquals(0x01, registry.mouseButtons())
        assertEquals(0x01, registry.mouseButtons(InputOwner.MOUSE))
        assertEquals(0, registry.mouseButtons(InputOwner.MEDIA))
        registry.clear()
        assertEquals(0, registry.mouseButtons())
        assertNull(registry.consumerOwner())
        assertTrue(registry.heldKeys().isEmpty())
    }
}
