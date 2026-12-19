package dev.arnv.bluke.ui

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The bridge streams pinyin over pure HID and never asks for a webpage or text bridge. These
 * check the diffing, confirmation keys and direct-commit fallback.
 */
class PhoneKeyboardBridgeTest {

    private val sent = mutableListOf<Pair<Int, Boolean>>()
    private val dropped = mutableListOf<String>()
    private var hints = 0
    private val latch = ModifierLatch()
    private val bridge = PhoneKeyboardBridge(
        hostLayout = { HostLayouts.DEFAULT },
        unicodeMode = { UnicodeEntry.UnicodeEntryMode.OFF },
        modifiers = latch,
        emit = { sent += it },
        onDropped = { dropped += it },
        nonAsciiToPinyin = { text -> if (text == "大家好") "da'jia'hao" else "" },
        onFallbackHint = { hints++ },
    )

    private fun taps(): List<Int> = sent.filter { it.second && it.first !in 0xE0..0xE7 }.map { it.first }

    private fun keys(text: String): List<Int> = text.map { KeyboardLayouts.KEY_A + (it - 'a') }

    /** Modifiers that are down at the moment [key] is pressed. */
    private fun heldAround(key: Int): List<Int> {
        val held = linkedSetOf<Int>()
        for ((code, press) in sent.subList(0, sent.indexOf(key to true))) {
            if (code !in 0xE0..0xE7) continue
            if (press) held += code else held -= code
        }
        return held.toList()
    }

    @Test
    fun committedTextIsTypedOnce() {
        bridge.typeText("hi")
        assertEquals(listOf(KeyboardLayouts.KEY_H, KeyboardLayouts.KEY_I), taps())
    }

    @Test
    fun deletesAreSentEvenWhenThePhoneNeverSawTheText() {
        bridge.typeText("gi")
        sent.clear()
        bridge.deleteBefore(3)
        assertEquals(List(3) { KeyboardLayouts.KEY_BACKSPACE }, taps())
    }

    @Test
    fun forwardDeleteUsesTheDeleteKey() {
        bridge.deleteAfter(1)
        assertEquals(listOf(KeyboardLayouts.KEY_DELETE), taps())
    }

    @Test
    fun everyPressIsReleased() {
        bridge.typeText("Hello, World!")
        bridge.tapKey(KeyboardLayouts.KEY_ENTER, listOf(KeyboardLayouts.MOD_LCTRL))
        val presses = sent.filter { it.second }.groupingBy { it.first }.eachCount()
        val releases = sent.filter { !it.second }.groupingBy { it.first }.eachCount()
        assertEquals(presses, releases)
    }

    @Test
    fun oneShotCtrlAppliesToTheNextCharacterOnly() {
        latch.tap(KeyboardLayouts.MOD_LCTRL)
        bridge.typeText("cd")
        assertEquals(listOf(KeyboardLayouts.MOD_LCTRL), heldAround(KeyboardLayouts.KEY_C))
        assertEquals(emptyList<Int>(), heldAround(KeyboardLayouts.KEY_D))
        assertEquals(ModifierLatch.State.OFF, latch.stateOf(KeyboardLayouts.MOD_LCTRL))
    }

    @Test
    fun lockedCtrlAppliesUntilUnlocked() {
        latch.tap(KeyboardLayouts.MOD_LCTRL)
        latch.tap(KeyboardLayouts.MOD_LCTRL)
        bridge.typeText("cd")
        assertEquals(listOf(KeyboardLayouts.MOD_LCTRL), heldAround(KeyboardLayouts.KEY_D))
        assertEquals(ModifierLatch.State.LOCKED, latch.stateOf(KeyboardLayouts.MOD_LCTRL))
        latch.tap(KeyboardLayouts.MOD_LCTRL)
        assertEquals(ModifierLatch.State.OFF, latch.stateOf(KeyboardLayouts.MOD_LCTRL))
    }

    @Test
    fun latchedModifierAppliesToKeyBarKeysToo() {
        latch.tap(KeyboardLayouts.MOD_LALT)
        bridge.tapKey(KeyboardLayouts.KEY_TAB)
        assertEquals(listOf(KeyboardLayouts.MOD_LALT), heldAround(KeyboardLayouts.KEY_TAB))
    }

    @Test
    fun latchedShiftIsNotCutShortByAnUppercaseLettersOwnShift() {
        latch.tap(KeyboardLayouts.MOD_LSHIFT)
        bridge.typeText("A")
        // Exactly one press and one release of Shift, wrapping the key.
        val shift = sent.filter { it.first == KeyboardLayouts.MOD_LSHIFT }
        assertEquals(listOf(KeyboardLayouts.MOD_LSHIFT to true, KeyboardLayouts.MOD_LSHIFT to false), shift)
        assertEquals(KeyboardLayouts.MOD_LSHIFT to false, sent.last())
    }

    @Test
    fun composingPinyinStreamsOnlyNewLettersAndDiffBackspaces() {
        assertTrue(bridge.updateComposing("da'jia'hao"))
        assertEquals(keys("dajiahao"), taps())
        assertEquals("dajiahao", bridge.lastSentComposing)

        sent.clear()
        assertFalse(bridge.updateComposing("da'jia'hao"))
        assertTrue(sent.isEmpty())

        assertTrue(bridge.updateComposing("da'jia'ha"))
        assertEquals(listOf(KeyboardLayouts.KEY_BACKSPACE), taps())
        assertEquals("dajiaha", bridge.lastSentComposing)

        sent.clear()
        assertTrue(bridge.updateComposing("da'jia'hao"))
        assertEquals(listOf(KeyboardLayouts.KEY_O), taps())

        sent.clear()
        assertTrue(bridge.updateComposing("he"))
        assertEquals(
            List(8) { KeyboardLayouts.KEY_BACKSPACE } +
                listOf(KeyboardLayouts.KEY_H, KeyboardLayouts.KEY_E),
            taps(),
        )
        assertEquals("he", bridge.lastSentComposing)
    }

    @Test
    fun chineseCommitConfirmsHostWithSpaceAndDoesNotSendHanzi() {
        bridge.updateComposing("da'jia'hao")
        sent.clear()
        assertTrue(bridge.commitText("大家好"))
        assertEquals(listOf(KeyboardLayouts.KEY_SPACE), taps())
        assertEquals("", bridge.lastSentComposing)
    }

    @Test
    fun asciiCommitSendsOnlyTheRemainingDifference() {
        bridge.updateComposing("hel")
        sent.clear()
        assertTrue(bridge.commitText("help"))
        assertEquals(listOf(KeyboardLayouts.KEY_P), taps())
        assertEquals("", bridge.lastSentComposing)
    }

    @Test
    fun directChineseCommitConvertsLocallyToPinyinThenConfirms() {
        assertTrue(bridge.commitText("大家好"))
        assertEquals(keys("dajiahao") + KeyboardLayouts.KEY_SPACE, taps())
        assertEquals("", bridge.lastSentComposing)
    }

    @Test
    fun deleteComposingLastSendsBackspaceAndUpdatesTracking() {
        bridge.updateComposing("hi")
        sent.clear()
        assertTrue(bridge.deleteComposingLast())
        assertEquals(listOf(KeyboardLayouts.KEY_BACKSPACE), taps())
        assertEquals("h", bridge.lastSentComposing)
    }

    @Test
    fun emojiDirectInputShowsOneNonBlockingHint() {
        bridge.typeText("a😀")
        assertEquals(listOf(KeyboardLayouts.KEY_A), taps())
        assertTrue(dropped.isEmpty())
        assertEquals(1, hints)
        bridge.typeText("😀")
        assertEquals(1, hints)
        sent.clear()
        bridge.typeText("z")
        assertEquals(listOf(KeyboardLayouts.KEY_Z), taps())
    }

    @Test
    fun voiceAsciiGoesOutDirectlyThenConfirmsWithSpace() {
        assertTrue(bridge.typeVoiceText("hi"))
        assertEquals(listOf(KeyboardLayouts.KEY_H, KeyboardLayouts.KEY_I, KeyboardLayouts.KEY_SPACE), taps())
    }

    @Test
    fun voiceChineseConvertsToPinyinThenConfirmsWithSpace() {
        assertTrue(bridge.typeVoiceText("大家好"))
        assertEquals(keys("dajiahao") + KeyboardLayouts.KEY_SPACE, taps())
    }

    @Test
    fun voiceMultiSentenceUsesEnterToConfirm() {
        assertTrue(bridge.typeVoiceText("hi. there."))
        assertEquals(KeyboardLayouts.KEY_ENTER, taps().last())
    }

    @Test
    fun rawKeyEventsMapToHostKeys() {
        assertTrue(bridge.onAndroidKey(KeyEvent.KEYCODE_DEL, null))
        assertTrue(bridge.onAndroidKey(KeyEvent.KEYCODE_ENTER, null))
        assertTrue(bridge.onAndroidKey(KeyEvent.KEYCODE_DPAD_LEFT, null))
        assertTrue(bridge.onAndroidKey(KeyEvent.KEYCODE_F5, null))
        assertEquals(
            listOf(
                KeyboardLayouts.KEY_BACKSPACE,
                KeyboardLayouts.KEY_ENTER,
                KeyboardLayouts.KEY_LEFT,
                KeyboardLayouts.KEY_F5,
            ),
            taps(),
        )
    }

    @Test
    fun printableKeyEventsGoThroughTheHostLayout() {
        assertTrue(bridge.onAndroidKey(KeyEvent.KEYCODE_A, 'a'))
        assertEquals(listOf(KeyboardLayouts.KEY_A), taps())
    }

    @Test
    fun ctrlOnAKeyEventIsHeldAroundTheCharacter() {
        assertTrue(bridge.onAndroidKey(KeyEvent.KEYCODE_C, 'c', ctrl = true))
        assertEquals(listOf(KeyboardLayouts.MOD_LCTRL), heldAround(KeyboardLayouts.KEY_C))
    }

    @Test
    fun keyEventsWithNoHostMeaningAreIgnored() {
        assertFalse(bridge.onAndroidKey(KeyEvent.KEYCODE_VOLUME_UP, null))
        assertTrue(sent.isEmpty())
    }
}
