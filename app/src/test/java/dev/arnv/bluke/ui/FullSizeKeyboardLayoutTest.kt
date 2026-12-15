package dev.arnv.bluke.ui

import dev.arnv.bluke.bluetooth.ConsumerControl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FullSizeKeyboardLayoutTest {
    @Test
    fun fullSizeLayoutHas108UniqueKeysAndEveryRequiredBlock() {
        val keys = KeyboardLayouts.getLayout(KeyboardGeometry.FULL_108).flatten()

        assertEquals(108, keys.size)
        assertEquals(108, keys.map { it.styleId }.toSet().size)
        assertTrue(keys.all { it.styleId.isNotBlank() })

        val codes = keys.map { it.keyCode }.toSet()
        (KeyboardLayouts.KEY_F1..KeyboardLayouts.KEY_F12).forEach { code ->
            assertTrue("Missing F-key $code", code in codes)
        }
        listOf(
            KeyboardLayouts.KEY_INSERT,
            KeyboardLayouts.KEY_DELETE,
            KeyboardLayouts.KEY_HOME,
            KeyboardLayouts.KEY_END,
            KeyboardLayouts.KEY_PAGEUP,
            KeyboardLayouts.KEY_PAGEDOWN,
            KeyboardLayouts.KEY_LEFT,
            KeyboardLayouts.KEY_RIGHT,
            KeyboardLayouts.KEY_UP,
            KeyboardLayouts.KEY_DOWN,
            KeyboardLayouts.KEY_NUMLOCK,
            FullSizeKeyboardLayout.KEY_NUMPAD_0,
            FullSizeKeyboardLayout.KEY_NUMPAD_9,
            FullSizeKeyboardLayout.KEY_NUMPAD_DIVIDE,
            FullSizeKeyboardLayout.KEY_NUMPAD_MULTIPLY,
            FullSizeKeyboardLayout.KEY_NUMPAD_SUBTRACT,
            FullSizeKeyboardLayout.KEY_NUMPAD_ADD,
            FullSizeKeyboardLayout.KEY_NUMPAD_ENTER,
            FullSizeKeyboardLayout.KEY_NUMPAD_DECIMAL,
            KeyboardLayouts.MOD_LSHIFT,
            KeyboardLayouts.MOD_RSHIFT,
            KeyboardLayouts.MOD_LCTRL,
            KeyboardLayouts.MOD_RCTRL,
            KeyboardLayouts.MOD_LALT,
            KeyboardLayouts.MOD_RALT,
            KeyboardLayouts.MOD_LWIN,
            KeyboardLayouts.MOD_RWIN,
            FullSizeKeyboardLayout.KEY_MEDIA_MUTE,
            FullSizeKeyboardLayout.KEY_MEDIA_VOLUME_DOWN,
            FullSizeKeyboardLayout.KEY_MEDIA_VOLUME_UP,
            FullSizeKeyboardLayout.KEY_MEDIA_PLAY_PAUSE,
        ).forEach { code ->
            assertTrue("Missing key $code", code in codes)
        }

        assertEquals(
            FullSizeKeyboardLayout.WIDTH_UNITS,
            keys.maxOf { it.x + it.widthRatio },
            0.001f,
        )
        assertEquals(
            FullSizeKeyboardLayout.HEIGHT_UNITS,
            keys.maxOf { it.y + it.heightRatio },
            0.001f,
        )
    }

    @Test
    fun fullSizeLayoutKeepsPhysicalCodesWhenCharacterLayoutChanges() {
        val keys = KeyboardLayouts.getLayout(
            KeyboardGeometry.FULL_108,
            KeyboardCharacterLayout.GERMAN_QWERTZ,
        ).flatten()

        assertEquals(108, keys.size)
        val physicalY = keys.single { it.physicalKeyCode == KeyboardLayouts.KEY_Y }
        assertEquals("Z", physicalY.legend)
        assertEquals(KeyboardLayouts.KEY_Z, physicalY.keyCode)
        assertEquals(
            keys.size,
            keys.map { it.styleId }.toSet().size,
        )
    }

    @Test
    fun extraMediaKeysUseExistingConsumerControls() {
        assertEquals(
            ConsumerControl.MUTE,
            fullSizeMediaConsumerControl(FullSizeKeyboardLayout.KEY_MEDIA_MUTE),
        )
        assertEquals(
            ConsumerControl.VOLUME_DOWN,
            fullSizeMediaConsumerControl(FullSizeKeyboardLayout.KEY_MEDIA_VOLUME_DOWN),
        )
        assertEquals(
            ConsumerControl.VOLUME_UP,
            fullSizeMediaConsumerControl(FullSizeKeyboardLayout.KEY_MEDIA_VOLUME_UP),
        )
        assertEquals(
            ConsumerControl.PLAY_PAUSE,
            fullSizeMediaConsumerControl(FullSizeKeyboardLayout.KEY_MEDIA_PLAY_PAUSE),
        )
        assertEquals(null, fullSizeMediaConsumerControl(KeyboardLayouts.KEY_A))
    }
}
