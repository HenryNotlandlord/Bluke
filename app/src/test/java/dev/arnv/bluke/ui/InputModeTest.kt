package dev.arnv.bluke.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InputModeTest {
    @Test
    fun oldThreeModeDefaultGainsNewModes() {
        val normalized = normalizeInputModeKeys(setOf("keyboard", "touchpad", "gamepad"))

        assertEquals(defaultInputModeKeys, normalized)
        assertTrue(normalized.contains(InputMode.MEDIA_PRESENTATION.preferenceKey))
        assertFalse(normalized.contains("keyboard_touchpad"))
    }

    @Test
    fun gamepadModeIsRemovedFromSavedCycleAndFallsBackWhenLaunched() {
        assertEquals(
            setOf("keyboard", "touchpad"),
            normalizeInputModeKeys(setOf("keyboard", "touchpad", "gamepad"), upgradeLegacyDefaults = false),
        )
        assertEquals(InputMode.KEYBOARD, InputMode.fromId(2))
    }

    @Test
    fun deliberateSubsetIsPreserved() {
        assertEquals(
            setOf("keyboard", "touchpad"),
            normalizeInputModeKeys(setOf("keyboard", "touchpad")),
        )
    }

    @Test
    fun invalidOrEmptySelectionFallsBackToKeyboard() {
        assertEquals(setOf("keyboard"), normalizeInputModeKeys(setOf("future_mode")))
    }

    @Test
    fun removedMouseModeMigratesToMediaPresentation() {
        assertEquals(
            setOf("keyboard", "media_presentation"),
            normalizeInputModeKeys(setOf("keyboard", "mouse")),
        )
    }

    @Test
    fun removedKeyboardTouchpadModeFallsBackSafely() {
        assertEquals(
            setOf("keyboard"),
            normalizeInputModeKeys(setOf("keyboard_touchpad")),
        )
        assertEquals(
            setOf("touchpad"),
            normalizeInputModeKeys(setOf("touchpad", "keyboard_touchpad")),
        )
        assertEquals(InputMode.KEYBOARD, InputMode.fromId(3))
    }

    @Test
    fun phoneKeyboardIsInTheDefaultCycle() {
        assertTrue(normalizeInputModeKeys(null).contains(InputMode.PHONE_KEYBOARD.preferenceKey))
        assertEquals(InputMode.PHONE_KEYBOARD, InputMode.fromId(InputMode.PHONE_KEYBOARD.id))
    }

    @Test
    fun untouchedPreviousDefaultGainsPhoneKeyboard() {
        assertEquals(
            defaultInputModeKeys,
            normalizeInputModeKeys(setOf("keyboard", "touchpad", "gamepad", "media_presentation")),
        )
    }

    @Test
    fun previousDefaultIsKeptOnceUpgraded() {
        // After the one-time upgrade, this set means the user unticked Phone Keyboard.
        val withoutPhoneKeyboard = setOf("keyboard", "touchpad", "media_presentation")
        assertEquals(
            withoutPhoneKeyboard,
            normalizeInputModeKeys(withoutPhoneKeyboard, upgradeLegacyDefaults = false),
        )
    }

    @Test
    fun keyboardAndTouchpadModeDisplayButtonsToggleDirectlyBetweenThem() {
        assertEquals(
            InputMode.TOUCHPAD.id,
            keyboardTouchpadModeTarget(InputMode.KEYBOARD.id),
        )
        assertEquals(
            InputMode.KEYBOARD.id,
            keyboardTouchpadModeTarget(InputMode.TOUCHPAD.id),
        )
    }

    @Test
    fun phoneKeyboardAndMultifunctionMouseDisplayButtonsSwitchDirectlyToEachOther() {
        assertEquals(InputMode.MULTIFUNCTION_MOUSE.id, modeDisplayTarget(InputMode.PHONE_KEYBOARD.id))
        assertEquals(InputMode.PHONE_KEYBOARD.id, modeDisplayTarget(InputMode.MULTIFUNCTION_MOUSE.id))
    }

    @Test
    fun otherModeDisplayButtonsDoNothing() {
        assertEquals(null, modeDisplayTarget(InputMode.MEDIA_PRESENTATION.id))
        assertEquals(null, modeDisplayTarget(InputMode.SCREEN_CAST.id))
    }

    @Test
    fun modeSelectorCyclesOnlyEnabledModes() {
        val enabled = listOf(InputMode.KEYBOARD, InputMode.MEDIA_PRESENTATION)

        assertEquals(InputMode.MEDIA_PRESENTATION.id, nextEnabledInputModeId(InputMode.KEYBOARD.id, enabled))
        assertEquals(InputMode.KEYBOARD.id, nextEnabledInputModeId(InputMode.MEDIA_PRESENTATION.id, enabled))
    }

    @Test
    fun untouchedPreviousDefaultGainsScreenCastMode() {
        val previousDefault = setOf("keyboard", "touchpad", "media_presentation", "phone_keyboard")

        assertEquals(defaultInputModeKeys, normalizeInputModeKeys(previousDefault))
        assertTrue(defaultInputModeKeys.contains(InputMode.SCREEN_CAST.preferenceKey))
    }

    @Test
    fun screenCastModeNameDoesNotDirectlySwitchToKeyboardOrTouchpad() {
        assertEquals(null, modeDisplayTarget(InputMode.SCREEN_CAST.id))
        assertEquals(InputMode.SCREEN_CAST, InputMode.fromId(InputMode.SCREEN_CAST.id))
    }
}
