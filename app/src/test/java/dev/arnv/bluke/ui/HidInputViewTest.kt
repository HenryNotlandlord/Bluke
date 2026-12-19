package dev.arnv.bluke.ui

import android.content.Context
import android.text.InputType
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Drives the real InputConnection the way soft keyboards do.
 *
 * Pinyin composing is streamed live over HID with diffs, deletes go out as Backspace, and a
 * Chinese commit confirms the host input method with Space instead of sending Han characters.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HidInputViewTest {

    private val sent = mutableListOf<Pair<Int, Boolean>>()
    private val composing = mutableListOf<String>()
    private var keystrokes = 0
    private var pastes = 0
    private var hints = 0

    private val connection: InputConnection
    private val editorInfo = EditorInfo()

    init {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val bridge = PhoneKeyboardBridge(
            hostLayout = { HostLayouts.DEFAULT },
            unicodeMode = { UnicodeEntry.UnicodeEntryMode.OFF },
            modifiers = ModifierLatch(),
            emit = { sent += it },
            nonAsciiToPinyin = { text -> if (text == "大家好") "da'jia'hao" else "" },
            onFallbackHint = { hints++ },
        )
        val view = HidInputView(
            context,
            bridge,
            onComposingChanged = { composing += it },
            onKeystroke = { keystrokes++ },
            onPaste = { pastes++ },
        )
        connection = view.onCreateInputConnection(editorInfo)
    }

    private fun taps(): List<Int> = sent.filter { it.second && it.first !in 0xE0..0xE7 }.map { it.first }

    private fun keys(text: String): List<Int> = text.map { KeyboardLayouts.KEY_A + (it - 'a') }

    @Test
    fun asksTheImeForSystemTextInput() {
        // TYPE_CLASS_TEXT lets the phone's system IME show candidates, symbols and its own layout.
        assertEquals(InputType.TYPE_CLASS_TEXT, editorInfo.inputType)
    }

    @Test
    fun keyboardPasteGoesToTheClipboardSendAfterAnyComposingWord() {
        connection.setComposingText("hi", 1)
        assertEquals(true, connection.performContextMenuAction(android.R.id.paste))
        assertEquals(1, pastes)
        assertEquals(keys("hi"), taps())

        // Nothing local to cut, copy or select.
        assertEquals(false, connection.performContextMenuAction(android.R.id.copy))
        assertEquals(1, pastes)
    }

    @Test
    fun commitIsSentImmediately() {
        connection.commitText("a", 1)
        connection.commitText("b", 1)
        assertEquals(keys("ab"), taps())
    }

    @Test
    fun composingPinyinStreamsLiveAndSelectedChineseCandidateSendsSpace() {
        connection.setComposingText("da'jia'hao", 1)
        assertEquals(keys("dajiahao"), taps())
        assertEquals("da'jia'hao", composing.last())

        // A shorter composing string deletes the removed suffix on the host.
        connection.setComposingText("da'jia'ha", 1)
        assertEquals(keys("dajiahao") + KeyboardLayouts.KEY_BACKSPACE, taps())

        connection.setComposingText("da'jia'hao", 1)
        connection.commitText("大家好", 1)
        assertEquals(
            keys("dajiahao") + KeyboardLayouts.KEY_BACKSPACE + KeyboardLayouts.KEY_O +
                KeyboardLayouts.KEY_SPACE,
            taps(),
        )
        assertEquals("", composing.last())
    }

    @Test
    fun finishingAComposingWordDoesNotDuplicateLetters() {
        connection.setComposingText("hi", 1)
        connection.finishComposingText()
        connection.finishComposingText()
        assertEquals(keys("hi"), taps())
        assertEquals("", composing.last())
    }

    @Test
    fun deletingInsideComposingPinyinSendsBackspaceToHost() {
        connection.setComposingText("hel", 1)
        connection.deleteSurroundingText(1, 0)
        assertEquals(keys("hel") + KeyboardLayouts.KEY_BACKSPACE, taps())
        assertEquals("he", composing.last())
    }

    @Test
    fun deletingWithNothingLocalBackspacesTheHost() {
        connection.commitText("ab", 1)
        sent.clear()
        connection.deleteSurroundingText(2, 0)
        assertEquals(List(2) { KeyboardLayouts.KEY_BACKSPACE }, taps())
    }

    @Test
    fun keyEventDeleteRemovesComposingPinyin() {
        connection.setComposingText("hi", 1)
        connection.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL))
        connection.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DEL))
        assertEquals(keys("hi") + KeyboardLayouts.KEY_BACKSPACE, taps())
        assertEquals("h", composing.last())
    }

    @Test
    fun keyEventsFireOnPressOnly() {
        connection.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL))
        connection.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DEL))
        assertEquals(listOf(KeyboardLayouts.KEY_BACKSPACE), taps())
        assertEquals(1, keystrokes)
    }

    @Test
    fun keyEventEndsComposingWithoutRepeatingLetters() {
        connection.setComposingText("ab", 1)
        connection.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
        assertEquals(keys("ab") + KeyboardLayouts.KEY_ENTER, taps())
    }

    @Test
    fun editorActionSendsEnter() {
        connection.performEditorAction(EditorInfo.IME_ACTION_DONE)
        assertEquals(listOf(KeyboardLayouts.KEY_ENTER), taps())
    }

    @Test
    fun directChineseCommitUsesLocalPinyinThenSpace() {
        connection.commitText("大家好", 1)
        assertEquals(keys("dajiahao") + KeyboardLayouts.KEY_SPACE, taps())
    }

    @Test
    fun unsupportedDirectNonAsciiCommitShowsOneHint() {
        connection.commitText("😀", 1)
        connection.commitText("😀", 1)
        assertEquals(1, hints)
        assertEquals(emptyList<Int>(), taps())
        connection.commitText("a", 1)
        assertEquals(listOf(KeyboardLayouts.KEY_A), taps())
    }
}
