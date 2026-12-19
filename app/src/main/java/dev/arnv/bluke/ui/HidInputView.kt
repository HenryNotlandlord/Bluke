package dev.arnv.bluke.ui

import android.annotation.SuppressLint
import android.content.Context
import android.text.InputType
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager

/**
 * A focused input view that owns the phone's system soft keyboard and forwards everything it
 * types to [bridge] over pure HID. The local editable only holds the IME's composing text for
 * display; pinyin letters are streamed to the host and diffed there, and the host owns the text.
 */
@SuppressLint("ViewConstructor")
class HidInputView(
    context: Context,
    private val bridge: PhoneKeyboardBridge,
    /** Text the IME is still composing, for display only. */
    private val onComposingChanged: (String) -> Unit,
    /** Called once per user-visible keystroke, for sound and vibration feedback. */
    private val onKeystroke: () -> Unit,
    /** The keyboard app asked to paste; there is no local text to paste into, so the host gets it. */
    private val onPaste: () -> Unit,
) : View(context) {

    init {
        isFocusable = true
        isFocusableInTouchMode = true
        isClickable = true
        setOnClickListener { showKeyboard() }
    }

    override fun onCheckIsTextEditor(): Boolean = true

    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection {
        // A real text input type lets the phone's system IME show its own keyboard, pinyin
        // candidates and symbols. Composing text is handled in RawConnection.setComposingText.
        outAttrs.inputType = InputType.TYPE_CLASS_TEXT
        outAttrs.imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI or
            EditorInfo.IME_FLAG_NO_FULLSCREEN or
            EditorInfo.IME_ACTION_NONE
        return RawConnection()
    }

    fun showKeyboard() {
        requestFocus()
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.showSoftInput(this, InputMethodManager.SHOW_IMPLICIT)
    }

    fun hideKeyboard() {
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(windowToken, 0)
    }

    // Hardware keyboards attached to the phone land here rather than in the InputConnection.
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean =
        handleKey(event) || super.onKeyDown(keyCode, event)

    private fun handleKey(event: KeyEvent): Boolean {
        if (event.action != KeyEvent.ACTION_DOWN) {
            // Release events carry no new information: every press is sent as a full tap.
            return PhoneKeyboardBridge.androidKeyToHid(event.keyCode) != null || event.unicodeChar != 0
        }
        val stripped = event.metaState and
            (KeyEvent.META_CTRL_MASK or KeyEvent.META_ALT_MASK or KeyEvent.META_META_MASK).inv()
        val code = event.getUnicodeChar(stripped)
        val char = if (code != 0 && (code and KeyCharacterMap.COMBINING_ACCENT) == 0) code.toChar() else null
        val handled = bridge.onAndroidKey(
            androidKeyCode = event.keyCode,
            char = char,
            ctrl = event.isCtrlPressed,
            alt = event.isAltPressed,
            meta = event.isMetaPressed,
        )
        if (handled) onKeystroke()
        return handled
    }

    /**
     * The editable only ever holds text the IME is composing. Nothing is buffered and replayed:
     * pinyin letters go to the host as they appear, and deletes are sent as HID Backspaces.
     */
    private inner class RawConnection : BaseInputConnection(this@HidInputView, true) {

        /** The IME's composing text as last reported, also used for host diffs on deletes. */
        private var currentComposing = ""

        override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean {
            val committed = text?.toString().orEmpty()
            currentComposing = ""
            super.commitText(text ?: "", newCursorPosition)
            editable?.clear()
            onComposingChanged("")
            if (bridge.commitText(committed)) onKeystroke()
            return true
        }

        override fun setComposingText(text: CharSequence?, newCursorPosition: Int): Boolean {
            val raw = text?.toString().orEmpty()
            currentComposing = raw
            super.setComposingText(text ?: "", newCursorPosition)
            onComposingChanged(raw)
            if (bridge.updateComposing(raw)) onKeystroke()
            return true
        }

        override fun finishComposingText(): Boolean {
            currentComposing = ""
            super.finishComposingText()
            editable?.clear()
            onComposingChanged("")
            bridge.finishComposing()
            return true
        }

        override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
            if (currentComposing.isNotEmpty()) {
                // The composing text was already streamed to the host. Apply the same deletion to
                // the local preview and send the difference to the host as Backspace.
                var remaining = currentComposing
                if (beforeLength > 0) {
                    remaining = remaining.dropLast(beforeLength.coerceAtMost(remaining.length))
                }
                if (afterLength > 0) {
                    remaining = remaining.drop(afterLength.coerceAtMost(remaining.length))
                }
                currentComposing = remaining
                try {
                    super.deleteSurroundingText(beforeLength, afterLength)
                } catch (_: Exception) {
                }
                onComposingChanged(remaining)
                if (bridge.updateComposingAfterDelete(remaining, beforeLength)) onKeystroke()
                return true
            }
            bridge.deleteBefore(beforeLength)
            bridge.deleteAfter(afterLength)
            if (beforeLength > 0 || afterLength > 0) onKeystroke()
            return true
        }

        override fun deleteSurroundingTextInCodePoints(beforeLength: Int, afterLength: Int): Boolean =
            deleteSurroundingText(beforeLength, afterLength)

        override fun sendKeyEvent(event: KeyEvent): Boolean {
            if (event.action == KeyEvent.ACTION_DOWN) {
                if (event.keyCode == KeyEvent.KEYCODE_DEL && bridge.hasComposing()) {
                    currentComposing = currentComposing.dropLast(1)
                    try {
                        super.deleteSurroundingText(1, 0)
                    } catch (_: Exception) {
                    }
                    onComposingChanged(currentComposing)
                    if (bridge.deleteComposingLast()) onKeystroke()
                    return true
                }
                val endsComposition = PhoneKeyboardBridge.androidKeyToHid(event.keyCode) != null ||
                    event.unicodeChar != 0
                if (bridge.hasComposing() && endsComposition) {
                    bridge.finishComposing()
                    currentComposing = ""
                    editable?.clear()
                    onComposingChanged("")
                }
            }
            handleKey(event)
            return true
        }

        override fun performEditorAction(actionCode: Int): Boolean {
            if (bridge.hasComposing()) {
                bridge.finishComposing()
                currentComposing = ""
                editable?.clear()
                onComposingChanged("")
            }
            bridge.tapKey(KeyboardLayouts.KEY_ENTER)
            onKeystroke()
            return true
        }

        // Selection and cursor moves are the host's business; nothing local to move.
        override fun setSelection(start: Int, end: Int): Boolean = true

        // Keyboards with a clipboard panel either commit the clip as text, which goes out as typing
        // anyway, or ask the editor to paste, which lands here. Cut, copy and select-all have nothing
        // local to act on.
        override fun performContextMenuAction(id: Int): Boolean {
            if (id != android.R.id.paste && id != android.R.id.pasteAsPlainText) return false
            bridge.finishComposing()
            currentComposing = ""
            editable?.clear()
            onComposingChanged("")
            onPaste()
            return true
        }
    }
}
