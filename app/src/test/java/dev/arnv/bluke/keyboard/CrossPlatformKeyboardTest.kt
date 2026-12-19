package dev.arnv.bluke.keyboard

import dev.arnv.bluke.ui.KeyboardLayouts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CrossPlatformKeyboardTest {

    private val events = mutableListOf<Pair<Int, Boolean>>()
    private val translator = CrossPlatformKeyboardTranslator { code, press -> events += code to press }

    /** The keys and modifiers still held while every physical key in [physical] is down. */
    private fun pressedDuring(vararg physical: Int): Set<Int> {
        events.clear()
        physical.forEach { translator.onKey(it, true) }
        val held = mutableSetOf<Int>()
        events.forEach { (code, press) -> if (press) held += code else held -= code }
        physical.reversed().forEach { translator.onKey(it, false) }
        return held
    }

    private fun assertNoStuckKeys() {
        events.clear()
        translator.reset()
        assertEquals(emptySet<Int>(), events.filter { it.second }.map { it.first }.toSet())
    }

    // --- Display vs send separation ---

    @Test
    fun labelsFollowKeyboardSchemeAndNeverTargetHost() {
        // Windows scheme shows Ctrl / Win / Alt even when the host is iPadOS.
        val winLegend = keyboardLabelHostOs(KeyboardScheme.WINDOWS, TargetHostOs.IPADOS)
        assertEquals("Ctrl", modifierLegendForKey(KeyboardLayouts.MOD_LCTRL, winLegend))
        assertEquals("Win", modifierLegendForKey(KeyboardLayouts.MOD_LWIN, winLegend))
        assertEquals("Alt", modifierLegendForKey(KeyboardLayouts.MOD_LALT, winLegend))

        // macOS scheme shows Apple labels even when the host is Windows.
        val macLegend = keyboardLabelHostOs(KeyboardScheme.MACOS, TargetHostOs.WINDOWS)
        assertEquals("Control", modifierLegendForKey(KeyboardLayouts.MOD_LCTRL, macLegend))
        assertEquals("Command", modifierLegendForKey(KeyboardLayouts.MOD_LWIN, macLegend))
        assertEquals("Option", modifierLegendForKey(KeyboardLayouts.MOD_LALT, macLegend))

        // FOLLOW_HOST follows the target host; iPadOS host gives Apple labels.
        val ipadLegend = keyboardLabelHostOs(KeyboardScheme.FOLLOW_HOST, TargetHostOs.IPADOS)
        assertEquals("Command", modifierLegendForKey(KeyboardLayouts.MOD_LWIN, ipadLegend))

        // No scheme and no host: neutral labels.
        assertNull(keyboardLabelHostOs(null, null))
        assertEquals("Ctrl", modifierLegendForKey(KeyboardLayouts.MOD_LCTRL, null))
        assertEquals("Meta", modifierLegendForKey(KeyboardLayouts.MOD_LWIN, null))
        assertEquals("Alt", modifierLegendForKey(KeyboardLayouts.MOD_LALT, null))
    }

    @Test
    fun sourceStyleFollowsSchemeAndTargetHostWithoutChangingEachOther() {
        assertEquals(KeyboardStyle.PC, keyboardSourceStyle(KeyboardScheme.WINDOWS, TargetHostOs.IPADOS))
        assertEquals(KeyboardStyle.APPLE, keyboardSourceStyle(KeyboardScheme.MACOS, TargetHostOs.WINDOWS))
        assertEquals(KeyboardStyle.APPLE, keyboardSourceStyle(KeyboardScheme.FOLLOW_HOST, TargetHostOs.IPADOS))
        assertEquals(KeyboardStyle.PC, keyboardSourceStyle(KeyboardScheme.FOLLOW_HOST, TargetHostOs.WINDOWS))
        assertEquals(KeyboardStyle.PC, keyboardSourceStyle(KeyboardScheme.FOLLOW_HOST, TargetHostOs.LINUX))
        assertEquals(KeyboardStyle.PC, keyboardSourceStyle(KeyboardScheme.WINDOWS, TargetHostOs.WINDOWS))
        assertEquals(KeyboardStyle.APPLE, keyboardSourceStyle(KeyboardScheme.MACOS, TargetHostOs.MACOS))
        assertEquals(KeyboardStyle.APPLE, keyboardSourceStyle(KeyboardScheme.FOLLOW_HOST, TargetHostOs.MACOS))
        // Unset scheme with a target defaults to the target style.
        assertEquals(KeyboardStyle.APPLE, keyboardSourceStyle(null, TargetHostOs.IPADOS))
        assertNull(keyboardSourceStyle(null, null))
    }

    // --- PC keyboard -> Apple host ---

    @Test
    fun pcToAppleBaseAndExplicitShortcuts() {
        translator.configure(KeyboardStyle.PC, TargetHostOs.IPADOS, autoTranslate = true)

        assertEquals(
            setOf(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_C),
            pressedDuring(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.KEY_C),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_V),
            pressedDuring(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.KEY_V),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_R),
            pressedDuring(KeyboardLayouts.KEY_F5),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_R),
            pressedDuring(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.KEY_R),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.MOD_LSHIFT, KeyboardLayouts.KEY_R),
            pressedDuring(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.KEY_F5),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_TAB),
            pressedDuring(KeyboardLayouts.MOD_LALT, KeyboardLayouts.KEY_TAB),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.KEY_TAB),
            pressedDuring(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.KEY_TAB),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.MOD_LSHIFT, KeyboardLayouts.KEY_3),
            pressedDuring(KeyboardLayouts.KEY_PRINTSCREEN),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.MOD_LSHIFT, KeyboardLayouts.KEY_4),
            pressedDuring(KeyboardLayouts.MOD_LALT, KeyboardLayouts.KEY_PRINTSCREEN),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.MOD_LSHIFT, KeyboardLayouts.KEY_Z),
            pressedDuring(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.KEY_Y),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.MOD_LALT, KeyboardLayouts.MOD_LSHIFT, KeyboardLayouts.KEY_V),
            pressedDuring(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.MOD_LSHIFT, KeyboardLayouts.KEY_V),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_Q),
            pressedDuring(KeyboardLayouts.MOD_LALT, KeyboardLayouts.KEY_F4),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_Q),
            pressedDuring(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_L),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_F3),
            pressedDuring(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_D),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_COMMA),
            pressedDuring(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_I),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_N),
            pressedDuring(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_E),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LALT, KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_ESC),
            pressedDuring(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.MOD_LSHIFT, KeyboardLayouts.KEY_ESC),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_LEFT),
            pressedDuring(KeyboardLayouts.KEY_HOME),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_RIGHT),
            pressedDuring(KeyboardLayouts.KEY_END),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_DELETE),
            pressedDuring(KeyboardLayouts.KEY_DELETE),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.MOD_LALT, KeyboardLayouts.KEY_DELETE),
            pressedDuring(KeyboardLayouts.MOD_LSHIFT, KeyboardLayouts.KEY_DELETE),
        )
        assertNoStuckKeys()
    }

    // --- Apple keyboard -> PC host ---

    @Test
    fun appleToPcBaseAndExplicitShortcuts() {
        translator.configure(KeyboardStyle.APPLE, TargetHostOs.WINDOWS, autoTranslate = true)

        // Command must become Ctrl, never Win.
        assertEquals(
            setOf(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.KEY_C),
            pressedDuring(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_C),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.KEY_R),
            pressedDuring(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_R),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.KEY_F5),
            pressedDuring(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.MOD_LSHIFT, KeyboardLayouts.KEY_R),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LALT, KeyboardLayouts.KEY_TAB),
            pressedDuring(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_TAB),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LALT, KeyboardLayouts.KEY_F4),
            pressedDuring(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_Q),
        )
        assertEquals(
            setOf(KeyboardLayouts.KEY_PRINTSCREEN),
            pressedDuring(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.MOD_LSHIFT, KeyboardLayouts.KEY_3),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.MOD_LSHIFT, KeyboardLayouts.KEY_S),
            pressedDuring(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.MOD_LSHIFT, KeyboardLayouts.KEY_4),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.MOD_LSHIFT, KeyboardLayouts.KEY_S),
            pressedDuring(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.MOD_LSHIFT, KeyboardLayouts.KEY_5),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.MOD_LSHIFT, KeyboardLayouts.KEY_ESC),
            pressedDuring(KeyboardLayouts.MOD_LALT, KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_ESC),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_L),
            pressedDuring(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.KEY_Q),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_D),
            pressedDuring(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_F3),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_TAB),
            pressedDuring(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.KEY_UP),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_I),
            pressedDuring(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_COMMA),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.KEY_N),
            pressedDuring(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_N),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_PERIOD),
            pressedDuring(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_SPACE),
        )
        // Cmd+Space taps the Win/Super key alone.
        assertEquals(
            setOf(KeyboardLayouts.MOD_LWIN),
            pressedDuring(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_SPACE),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.KEY_Y),
            pressedDuring(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.MOD_LSHIFT, KeyboardLayouts.KEY_Z),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.MOD_LSHIFT, KeyboardLayouts.KEY_V),
            pressedDuring(
                KeyboardLayouts.MOD_LALT,
                KeyboardLayouts.MOD_LSHIFT,
                KeyboardLayouts.MOD_LWIN,
                KeyboardLayouts.KEY_V,
            ),
        )
        assertEquals(
            setOf(KeyboardLayouts.KEY_DELETE),
            pressedDuring(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_DELETE),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LSHIFT, KeyboardLayouts.KEY_DELETE),
            pressedDuring(KeyboardLayouts.MOD_LALT, KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_DELETE),
        )
        assertEquals(
            setOf(KeyboardLayouts.KEY_HOME),
            pressedDuring(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_LEFT),
        )
        assertEquals(
            setOf(KeyboardLayouts.KEY_END),
            pressedDuring(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_RIGHT),
        )
        assertNoStuckKeys()
    }

    private fun modifiersWhileHolding(vararg physical: Int): Set<Int> {
        events.clear()
        physical.forEach { translator.onKey(it, true) }
        val held = mutableSetOf<Int>()
        events.forEach { (code, press) -> if (press) held += code else held -= code }
        physical.reversed().forEach { translator.onKey(it, false) }
        return held
    }

    @Test
    fun windowsLinuxAndroidKeepNativeInputMethodShortcuts() {
        for (host in listOf(TargetHostOs.WINDOWS, TargetHostOs.LINUX, TargetHostOs.ANDROID)) {
            translator.configure(KeyboardStyle.PC, host, autoTranslate = true)
            assertEquals(
                setOf(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_SPACE),
                pressedDuring(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_SPACE),
            )
            assertEquals(
                setOf(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.MOD_LSHIFT),
                modifiersWhileHolding(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.MOD_LSHIFT),
            )
            assertEquals(
                setOf(KeyboardLayouts.MOD_LALT, KeyboardLayouts.MOD_LSHIFT),
                modifiersWhileHolding(KeyboardLayouts.MOD_LALT, KeyboardLayouts.MOD_LSHIFT),
            )
            assertNoStuckKeys()
        }
    }

    @Test
    fun appleHostMapsWinSpaceToControlSpaceAndKeepsSpotlightOnCommandSpace() {
        translator.configure(KeyboardStyle.PC, TargetHostOs.MACOS, autoTranslate = true)
        // Win+Space is input source switch: Control+Space, never Command+Space.
        assertEquals(
            setOf(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.KEY_SPACE),
            pressedDuring(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_SPACE),
        )
        // Ctrl+Shift acts as the backup input method switch on the Apple host.
        assertEquals(
            setOf(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.MOD_LSHIFT),
            modifiersWhileHolding(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.MOD_LSHIFT),
        )
        assertNoStuckKeys()

        translator.configure(KeyboardStyle.APPLE, TargetHostOs.MACOS, autoTranslate = true)
        // Native Apple semantics stay: Control+Space switches input, Command+Space is Spotlight.
        assertEquals(
            setOf(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.KEY_SPACE),
            pressedDuring(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.KEY_SPACE),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_SPACE),
            pressedDuring(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_SPACE),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.MOD_LSHIFT),
            modifiersWhileHolding(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.MOD_LSHIFT),
        )
        assertNoStuckKeys()
    }

    @Test
    fun appleKeyboardMapsControlSpaceAndControlShiftBackToPcInputMethodShortcuts() {
        translator.configure(KeyboardStyle.APPLE, TargetHostOs.WINDOWS, autoTranslate = true)
        assertEquals(
            setOf(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_SPACE),
            pressedDuring(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.KEY_SPACE),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.MOD_LSHIFT),
            modifiersWhileHolding(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.MOD_LSHIFT),
        )
        assertNoStuckKeys()
    }

    @Test
    fun wordMovementAndBrowserShortcutsMapBothWays() {
        translator.configure(KeyboardStyle.PC, TargetHostOs.IPADOS, autoTranslate = true)
        // Word movement is Option+Left/Right on Apple, separate from Home/End.
        assertEquals(
            setOf(KeyboardLayouts.MOD_LALT, KeyboardLayouts.KEY_LEFT),
            pressedDuring(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.KEY_LEFT),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LALT, KeyboardLayouts.KEY_RIGHT),
            pressedDuring(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.KEY_RIGHT),
        )
        // Browser back/forward is Command+[ / ].
        assertEquals(
            setOf(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_LBRACKET),
            pressedDuring(KeyboardLayouts.MOD_LALT, KeyboardLayouts.KEY_LEFT),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_RBRACKET),
            pressedDuring(KeyboardLayouts.MOD_LALT, KeyboardLayouts.KEY_RIGHT),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_L),
            pressedDuring(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.KEY_L),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_D),
            pressedDuring(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.KEY_D),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_F),
            pressedDuring(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.KEY_F),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.MOD_LSHIFT, KeyboardLayouts.KEY_T),
            pressedDuring(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.MOD_LSHIFT, KeyboardLayouts.KEY_T),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.MOD_LSHIFT, KeyboardLayouts.KEY_N),
            pressedDuring(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.MOD_LSHIFT, KeyboardLayouts.KEY_N),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.MOD_LSHIFT, KeyboardLayouts.KEY_W),
            pressedDuring(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.MOD_LSHIFT, KeyboardLayouts.KEY_W),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.MOD_LSHIFT, KeyboardLayouts.KEY_TAB),
            pressedDuring(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.MOD_LSHIFT, KeyboardLayouts.KEY_TAB),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_P),
            pressedDuring(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.KEY_P),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.MOD_LALT, KeyboardLayouts.KEY_U),
            pressedDuring(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.KEY_U),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_EQUAL),
            pressedDuring(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.KEY_EQUAL),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_MINUS),
            pressedDuring(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.KEY_MINUS),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_0),
            pressedDuring(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.KEY_0),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.KEY_F),
            pressedDuring(KeyboardLayouts.KEY_F11),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.MOD_LALT, KeyboardLayouts.KEY_I),
            pressedDuring(KeyboardLayouts.KEY_F12),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_UP),
            pressedDuring(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.KEY_HOME),
        )
        assertNoStuckKeys()

        translator.configure(KeyboardStyle.APPLE, TargetHostOs.WINDOWS, autoTranslate = true)
        assertEquals(
            setOf(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.KEY_LEFT),
            pressedDuring(KeyboardLayouts.MOD_LALT, KeyboardLayouts.KEY_LEFT),
        )
        assertEquals(
            setOf(KeyboardLayouts.KEY_HOME),
            pressedDuring(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_LEFT),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LALT, KeyboardLayouts.KEY_LEFT),
            pressedDuring(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_LBRACKET),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LALT, KeyboardLayouts.KEY_RIGHT),
            pressedDuring(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_RBRACKET),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.KEY_L),
            pressedDuring(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_L),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.KEY_D),
            pressedDuring(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_D),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.KEY_F),
            pressedDuring(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_F),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.KEY_R),
            pressedDuring(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_R),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.KEY_F5),
            pressedDuring(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.MOD_LSHIFT, KeyboardLayouts.KEY_R),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.MOD_LSHIFT, KeyboardLayouts.KEY_T),
            pressedDuring(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.MOD_LSHIFT, KeyboardLayouts.KEY_T),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.MOD_LSHIFT, KeyboardLayouts.KEY_N),
            pressedDuring(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.MOD_LSHIFT, KeyboardLayouts.KEY_N),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.MOD_LSHIFT, KeyboardLayouts.KEY_W),
            pressedDuring(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.MOD_LSHIFT, KeyboardLayouts.KEY_W),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.KEY_TAB),
            pressedDuring(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.KEY_TAB),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.MOD_LSHIFT, KeyboardLayouts.KEY_TAB),
            pressedDuring(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.MOD_LSHIFT, KeyboardLayouts.KEY_TAB),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.KEY_P),
            pressedDuring(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_P),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.KEY_U),
            pressedDuring(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.MOD_LALT, KeyboardLayouts.KEY_U),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.KEY_EQUAL),
            pressedDuring(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_EQUAL),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.KEY_MINUS),
            pressedDuring(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_MINUS),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.KEY_0),
            pressedDuring(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_0),
        )
        assertEquals(
            setOf(KeyboardLayouts.KEY_F11),
            pressedDuring(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.KEY_F),
        )
        assertEquals(
            setOf(KeyboardLayouts.KEY_F12),
            pressedDuring(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.MOD_LALT, KeyboardLayouts.KEY_I),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.KEY_HOME),
            pressedDuring(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_UP),
        )
        assertNoStuckKeys()
    }

    @Test
    fun autoTranslateOffKeepsCtrlShiftAsBaseModifierMapping() {
        translator.configure(KeyboardStyle.PC, TargetHostOs.MACOS, autoTranslate = false)
        assertEquals(
            setOf(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.MOD_LSHIFT),
            modifiersWhileHolding(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.MOD_LSHIFT),
        )
        // Extended combos stay off: Ctrl+Left is not remapped to Option+Left.
        assertEquals(
            setOf(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_LEFT),
            pressedDuring(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.KEY_LEFT),
        )
        assertNoStuckKeys()
    }

    // --- Same style, auto-translate off, and no target host ---

    @Test
    fun sameStyleStaysNative() {
        translator.configure(KeyboardStyle.PC, TargetHostOs.WINDOWS, autoTranslate = true)
        assertEquals(
            setOf(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.KEY_C),
            pressedDuring(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.KEY_C),
        )
        assertEquals(
            setOf(KeyboardLayouts.KEY_F5),
            pressedDuring(KeyboardLayouts.KEY_F5),
        )

        translator.configure(KeyboardStyle.APPLE, TargetHostOs.IPADOS, autoTranslate = true)
        assertEquals(
            setOf(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_C),
            pressedDuring(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_C),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.MOD_LSHIFT, KeyboardLayouts.KEY_3),
            pressedDuring(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.MOD_LSHIFT, KeyboardLayouts.KEY_3),
        )
    }

    @Test
    fun autoTranslateOffKeepsBaseMappingOnly() {
        translator.configure(KeyboardStyle.PC, TargetHostOs.IPADOS, autoTranslate = false)
        // Base modifier mapping still works.
        assertEquals(
            setOf(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_C),
            pressedDuring(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.KEY_C),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LALT, KeyboardLayouts.KEY_A),
            pressedDuring(KeyboardLayouts.MOD_LALT, KeyboardLayouts.KEY_A),
        )
        // Explicit combos are off: F5 stays F5 and Alt+Tab stays Option+Tab.
        assertEquals(
            setOf(KeyboardLayouts.KEY_F5),
            pressedDuring(KeyboardLayouts.KEY_F5),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LALT, KeyboardLayouts.KEY_TAB),
            pressedDuring(KeyboardLayouts.MOD_LALT, KeyboardLayouts.KEY_TAB),
        )

        translator.configure(KeyboardStyle.APPLE, TargetHostOs.WINDOWS, autoTranslate = false)
        assertEquals(
            setOf(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.KEY_C),
            pressedDuring(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_C),
        )
        // Cmd+Q stays Ctrl+Q instead of becoming Alt+F4.
        assertEquals(
            setOf(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.KEY_Q),
            pressedDuring(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_Q),
        )
    }

    @Test
    fun noTargetHostSendsRawCodes() {
        translator.configure(KeyboardStyle.PC, null, autoTranslate = true)
        assertEquals(
            setOf(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.KEY_C),
            pressedDuring(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.KEY_C),
        )
        assertEquals(
            setOf(KeyboardLayouts.KEY_F5),
            pressedDuring(KeyboardLayouts.KEY_F5),
        )
        assertEquals(
            setOf(KeyboardLayouts.MOD_LALT, KeyboardLayouts.KEY_TAB),
            pressedDuring(KeyboardLayouts.MOD_LALT, KeyboardLayouts.KEY_TAB),
        )
    }

    @Test
    fun unknownSourceWithSelectedTargetDefaultsToTargetStyle() {
        translator.configure(null, TargetHostOs.IPADOS, autoTranslate = true)
        // Defaults to Apple source style, so Apple -> Apple stays native.
        assertEquals(
            setOf(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_C),
            pressedDuring(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_C),
        )
    }

    @Test
    fun releasingComboKeyWhileModifierHeldDoesNotFireAStrayModifier() {
        translator.configure(KeyboardStyle.PC, TargetHostOs.IPADOS, autoTranslate = true)
        events.clear()
        translator.onKey(KeyboardLayouts.MOD_LCTRL, true)
        translator.onKey(KeyboardLayouts.KEY_TAB, true)
        events.clear()
        translator.onKey(KeyboardLayouts.KEY_TAB, false)
        assertEquals(emptyList<Int>(), events.filter { it.second }.map { it.first })
        translator.onKey(KeyboardLayouts.MOD_LCTRL, false)
        assertEquals(emptySet<Int>(), events.filter { it.second }.map { it.first }.toSet())
        assertEquals(
            setOf(KeyboardLayouts.KEY_TAB, KeyboardLayouts.MOD_LCTRL),
            events.filter { !it.second }.map { it.first }.toSet(),
        )
    }

    @Test
    fun resetReleasesEveryHeldKeyAndModifier() {
        translator.configure(KeyboardStyle.PC, TargetHostOs.IPADOS, autoTranslate = true)
        events.clear()
        translator.onKey(KeyboardLayouts.MOD_LCTRL, true)
        translator.onKey(KeyboardLayouts.KEY_C, true)
        assertStuckKeySet(setOf(KeyboardLayouts.MOD_LWIN, KeyboardLayouts.KEY_C))
    }

    private fun assertStuckKeySet(expectedPressed: Set<Int>) {
        val pressed = events.filter { it.second }.map { it.first }.toSet()
        assertEquals(expectedPressed, pressed)
        events.clear()
        translator.reset()
        val afterResetPressed = events.filter { it.second }.map { it.first }.toSet()
        val releasedAfterReset = events.filter { !it.second }.map { it.first }.toSet()
        assertEquals(emptySet<Int>(), afterResetPressed)
        assertEquals(expectedPressed, releasedAfterReset)
    }
}

