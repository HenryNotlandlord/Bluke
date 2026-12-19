package dev.arnv.bluke.ui

import android.view.KeyEvent

/**
 * The one-shot/locked modifier keys on the Phone Keyboard key bar.
 *
 * A phone IME has no Ctrl or Alt, so these latch instead of being held: tapping cycles a modifier
 * OFF -> ONCE (applies to the next keystroke, then clears) -> LOCKED (applies until tapped again)
 * -> OFF. A plain tap cycle rather than double-tap timing keeps the behaviour predictable and
 * testable.
 */
class ModifierLatch {
    enum class State { OFF, ONCE, LOCKED }

    private val states = linkedMapOf<Int, State>()

    fun stateOf(modifier: Int): State = states[modifier] ?: State.OFF

    /** An immutable copy for the UI, which redraws from snapshots rather than this live map. */
    fun snapshot(): Map<Int, State> = states.toMap()

    fun tap(modifier: Int) {
        states[modifier] = when (stateOf(modifier)) {
            State.OFF -> State.ONCE
            State.ONCE -> State.LOCKED
            State.LOCKED -> State.OFF
        }
    }

    /** Modifiers that apply to the keystroke about to be sent, in the order they were latched. */
    fun active(): List<Int> = states.filterValues { it != State.OFF }.keys.toList()

    /** Called after each keystroke: one-shot modifiers have now been used up. */
    fun consumeOnce() {
        states.entries.filter { it.value == State.ONCE }.forEach { states[it.key] = State.OFF }
    }

    fun clear() = states.clear()
}

/**
 * Turns what the phone IME does into pure HID keystrokes, with no local copy of the host text and
 * no webpage, text bridge, projection or clipboard dependency.
 *
 * Pinyin is streamed live: the letters of the IME composing string are sent through HID, and only
 * the difference from what was already sent is typed or deleted. When the phone IME commits a
 * chosen Chinese candidate, no Han character is sent: the host already has the pinyin, so a Space
 * (or Enter for multi-line) confirms the host IME's own candidate. ASCII commits are typed directly.
 *
 * Android-free apart from key code constants so it can be unit-tested directly; [HidInputView]
 * feeds it from a real InputConnection.
 */
class PhoneKeyboardBridge(
    private val hostLayout: () -> HostLayouts.HostLayout,
    private val unicodeMode: () -> UnicodeEntry.UnicodeEntryMode,
    val modifiers: ModifierLatch,
    /** Receives ordered (usage code, isPress) strokes for the HID queue. */
    private val emit: (List<Pair<Int, Boolean>>) -> Unit,
    /** Characters the host layout (and Unicode fallback) could not produce. */
    private val onDropped: (String) -> Unit = {},
    /** Told what each keystroke means, for the on-screen record of what was sent. */
    private val echo: KeystrokeEcho? = null,
    /** Converts a non-ASCII commit to pinyin letters (a-z). Empty when unavailable. */
    private val nonAsciiToPinyin: (String) -> String = { "" },
    /** One-time, non-blocking hint when a direct non-ASCII commit cannot be handled. */
    private val onFallbackHint: () -> Unit = {},
) {
    /** The pinyin/ASCII letters already sent to the host for the live composing string. */
    var lastSentComposing: String = ""
        private set

    private var fallbackHintShown = false

    fun hasComposing(): Boolean = lastSentComposing.isNotEmpty()

    /**
     * Streams the pinyin/ASCII letters of the phone IME's composing text over HID.
     * Separators such as ' are dropped; letters already sent are not repeated and a shorter
     * composing string sends Backspace for the removed suffix.
     */
    fun updateComposing(text: CharSequence?): Boolean {
        val raw = text?.toString().orEmpty()
        val letters = extractLetters(raw)
        // Some IMEs show the chosen Han characters as the composing text. Keep the pinyin
        // already sent to the host for that preview instead of deleting it.
        if (letters.isEmpty() && raw.any { it.code > 0x7F }) return false
        return syncComposing(letters)
    }

    /** Keeps the host pinyin in sync after the IME deletes part of its composing text. */
    fun updateComposingAfterDelete(text: CharSequence?, deletedCount: Int): Boolean {
        val raw = text?.toString().orEmpty()
        val letters = extractLetters(raw)
        if (letters.isEmpty() && raw.any { it.code > 0x7F }) {
            val remove = deletedCount.coerceAtLeast(0).coerceAtMost(lastSentComposing.length)
            if (remove == 0) return false
            repeat(remove) { sendPlainTap(KeyboardLayouts.KEY_BACKSPACE) }
            lastSentComposing = lastSentComposing.dropLast(remove)
            return true
        }
        return syncComposing(letters)
    }

    /** Sends one Backspace for the last streamed composing letter, if any. */
    fun deleteComposingLast(): Boolean {
        if (lastSentComposing.isEmpty()) return false
        sendPlainTap(KeyboardLayouts.KEY_BACKSPACE)
        lastSentComposing = lastSentComposing.dropLast(1)
        return true
    }

    /** Ends composing tracking without sending anything extra, so letters are never duplicated. */
    fun finishComposing() {
        lastSentComposing = ""
    }

    /**
     * Types [text] on the host. ASCII text is sent as HID keystrokes through the unified
     * translator. Non-ASCII text is never sent as Han characters and never needs a text bridge:
     * it is converted locally to pinyin letters and confirmed with Space/Enter.
     */
    fun typeText(text: CharSequence) {
        if (text.isEmpty()) return
        val s = text.toString()
        val dropped = StringBuilder()
        val ascii = StringBuilder()
        val nonAscii = StringBuilder()

        fun flushAscii() {
            if (ascii.isEmpty()) return
            val segment = ascii.toString()
            ascii.clear()
            emitAsciiText(segment, applyLatchedModifiers = true, droppedOut = dropped)
        }

        fun flushNonAscii() {
            if (nonAscii.isEmpty()) return
            val segment = nonAscii.toString()
            nonAscii.clear()
            flushAscii()
            sendDirectNonAscii(segment)
        }

        var i = 0
        while (i < s.length) {
            val end = s.offsetByCodePoints(i, 1)
            val unit = s.substring(i, end)
            i = end
            val isAscii = unit.all { it.code in 0x20..0x7E || it == '\n' || it == '\r' || it == '\t' }
            if (isAscii) {
                flushNonAscii()
                ascii.append(unit)
            } else {
                flushAscii()
                nonAscii.append(unit)
            }
        }
        flushNonAscii()
        flushAscii()
        if (dropped.isNotEmpty()) onDropped(dropped.toString())
    }

    /**
     * Handles one IME commit. ASCII text is diffed against the streamed composing letters and
     * typed over HID; a non-ASCII candidate confirms the host IME with Space/Enter. Returns true
     * when at least one key was sent.
     */
    fun commitText(text: CharSequence?): Boolean {
        val s = text?.toString().orEmpty()
        if (s.isEmpty()) {
            finishComposing()
            return false
        }
        val hasNonAscii = s.any { it.code > 0x7E }
        return if (hasNonAscii) commitNonAscii(s) else commitAscii(s)
    }

    /**
     * Types a voice recognition result over pure HID. ASCII goes out directly; Chinese is
     * converted locally to pinyin letters and followed by Space/Enter so the host IME selects
     * its candidate. Never uses a webpage or text bridge.
     */
    fun typeVoiceText(text: CharSequence): Boolean {
        val s = text?.toString().orEmpty()
        if (s.isEmpty()) return false
        val isAscii = s.all { it.code in 0x20..0x7E || it == '\n' || it == '\r' || it == '\t' }
        if (isAscii) {
            lastSentComposing = ""
            typeText(s)
        } else {
            val pinyin = normalizePinyin(nonAsciiToPinyin(s))
            if (pinyin.isEmpty()) {
                showFallbackHint()
                return false
            }
            lastSentComposing = ""
            emitAsciiText(pinyin, applyLatchedModifiers = true)
        }
        sendPlainTap(confirmKeyFor(s))
        return true
    }

    /** Taps a non-text key (Enter, arrows, F-keys...) with latched and [extraModifiers] held. */
    fun tapKey(keyCode: Int, extraModifiers: List<Int> = emptyList()) {
        val mods = (modifiers.active() + extraModifiers).distinct()
        emit(withModifiers(mods, listOf(keyCode to true, keyCode to false)))
        echo?.pressed(keyCode, mods)
        modifiers.consumeOnce()
    }

    fun deleteBefore(count: Int) = repeat(count.coerceAtLeast(0)) { tapKey(KeyboardLayouts.KEY_BACKSPACE) }

    fun deleteAfter(count: Int) = repeat(count.coerceAtLeast(0)) { tapKey(KeyboardLayouts.KEY_DELETE) }

    /**
     * Handles a raw key event from the IME (raw-input IMEs send Backspace, Enter and arrows this
     * way, and some send every letter like this too).
     *
     * [char] is the event's printable character with Ctrl/Alt/Meta stripped, or null.
     * Returns false when the event means nothing to the host.
     */
    fun onAndroidKey(
        androidKeyCode: Int,
        char: Char?,
        ctrl: Boolean = false,
        alt: Boolean = false,
        meta: Boolean = false,
    ): Boolean {
        val extra = buildList {
            if (ctrl) add(KeyboardLayouts.MOD_LCTRL)
            if (alt) add(KeyboardLayouts.MOD_LALT)
            if (meta) add(KeyboardLayouts.MOD_LWIN)
        }
        androidKeyToHid(androidKeyCode)?.let {
            tapKey(it, extra)
            return true
        }
        if (char == null) return false
        if (extra.isEmpty()) {
            typeText(char.toString())
        } else {
            // Ctrl+C from a hardware-style key event: translate the character for the layout, then
            // hold the modifiers around it.
            val translation = HidCharMap.translate(char.toString(), hostLayout(), unicodeMode())
            if (translation.events.isEmpty()) return false
            val mods = (modifiers.active() + extra).distinct()
            emit(withModifiers(mods, translation.events.map { it.keyCode to it.isPress }))
            echo?.typed(char.toString(), mods)
            modifiers.consumeOnce()
        }
        return true
    }

    private fun extractLetters(text: String): String = buildString {
        for (c in text) {
            if (c in 'a'..'z' || c in 'A'..'Z') append(c)
        }
    }

    private fun normalizePinyin(raw: String): String =
        raw.filter { it in 'a'..'z' || it in 'A'..'Z' }.lowercase()

    private fun syncComposing(target: String): Boolean {
        val previous = lastSentComposing
        if (previous == target) return false
        var common = 0
        val maxCommon = minOf(previous.length, target.length)
        while (common < maxCommon && previous[common] == target[common]) common++
        val remove = previous.length - common
        val add = target.substring(common)
        if (remove > 0) repeat(remove) { sendPlainTap(KeyboardLayouts.KEY_BACKSPACE) }
        if (add.isNotEmpty()) emitAsciiText(add, applyLatchedModifiers = false)
        lastSentComposing = target
        return remove > 0 || add.isNotEmpty()
    }

    private fun commitAscii(target: String): Boolean {
        val previous = lastSentComposing
        var common = 0
        val maxCommon = minOf(previous.length, target.length)
        while (common < maxCommon && previous[common] == target[common]) common++
        val remove = previous.length - common
        val add = target.substring(common)
        var emitted = false
        if (remove > 0) {
            repeat(remove) { sendPlainTap(KeyboardLayouts.KEY_BACKSPACE) }
            emitted = true
        }
        if (add.isNotEmpty()) {
            val dropped = StringBuilder()
            emitAsciiText(add, applyLatchedModifiers = true, droppedOut = dropped)
            if (dropped.isNotEmpty()) onDropped(dropped.toString())
            emitted = true
        }
        lastSentComposing = ""
        return emitted
    }

    private fun commitNonAscii(s: String): Boolean {
        if (lastSentComposing.isNotEmpty()) {
            lastSentComposing = ""
            sendPlainTap(confirmKeyFor(s))
            return true
        }
        // The IME skipped composing and committed Chinese directly. Convert locally to pinyin,
        // type it over HID, and let the host IME pick its candidate.
        val pinyin = normalizePinyin(nonAsciiToPinyin(s))
        if (pinyin.isEmpty()) {
            showFallbackHint()
            return false
        }
        emitAsciiText(pinyin, applyLatchedModifiers = false)
        sendPlainTap(confirmKeyFor(s))
        return true
    }

    private fun sendDirectNonAscii(text: String) {
        val pinyin = normalizePinyin(nonAsciiToPinyin(text))
        if (pinyin.isEmpty()) {
            showFallbackHint()
            return
        }
        emitAsciiText(pinyin, applyLatchedModifiers = false)
        sendPlainTap(confirmKeyFor(text))
    }

    private fun emitAsciiText(
        text: String,
        applyLatchedModifiers: Boolean,
        droppedOut: StringBuilder? = null,
    ) {
        val out = mutableListOf<Pair<Int, Boolean>>()
        var i = 0
        while (i < text.length) {
            val end = text.offsetByCodePoints(i, 1)
            val unit = text.substring(i, end)
            i = end
            val mods = if (applyLatchedModifiers) modifiers.active() else emptyList()
            // A shortcut needs a real key. Unicode entry is a key sequence of its own, and held
            // modifiers would turn it into a string of unrelated shortcuts.
            val mode = if (mods.isEmpty()) unicodeMode() else UnicodeEntry.UnicodeEntryMode.OFF
            val translation = HidCharMap.translate(unit, hostLayout(), mode)
            droppedOut?.append(translation.droppedChars)
            if (translation.events.isEmpty()) continue
            out += withModifiers(mods, translation.events.map { it.keyCode to it.isPress })
            echo?.typed(unit, mods)
            if (applyLatchedModifiers) modifiers.consumeOnce()
        }
        if (out.isNotEmpty()) emit(out.toList())
    }

    private fun sendPlainTap(keyCode: Int) {
        emit(listOf(keyCode to true, keyCode to false))
        echo?.pressed(keyCode, emptyList())
    }

    private fun confirmKeyFor(text: String): Int {
        val multiSentence = text.contains('\n') || text.contains('\r') ||
            text.count { it in ".!?。！？" } >= 2
        return if (multiSentence) KeyboardLayouts.KEY_ENTER else KeyboardLayouts.KEY_SPACE
    }

    private fun showFallbackHint() {
        if (fallbackHintShown) return
        fallbackHintShown = true
        onFallbackHint()
    }

    companion object {
        /**
         * Holds [mods] around [strokes], then releases them in reverse.
         *
         * Strokes that press or release one of [mods] themselves are dropped: the character map
         * wraps uppercase letters in Shift, and letting that inner Shift release go through would
         * cut a latched Shift short in the middle of the keystroke.
         */
        fun withModifiers(mods: List<Int>, strokes: List<Pair<Int, Boolean>>): List<Pair<Int, Boolean>> {
            if (mods.isEmpty()) return strokes
            return mods.map { it to true } +
                strokes.filter { it.first !in mods } +
                mods.reversed().map { it to false }
        }

        /** Non-printing Android keys that have a direct HID equivalent. */
        fun androidKeyToHid(keyCode: Int): Int? = when (keyCode) {
            KeyEvent.KEYCODE_DEL -> KeyboardLayouts.KEY_BACKSPACE
            KeyEvent.KEYCODE_FORWARD_DEL -> KeyboardLayouts.KEY_DELETE
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> KeyboardLayouts.KEY_ENTER
            KeyEvent.KEYCODE_TAB -> KeyboardLayouts.KEY_TAB
            KeyEvent.KEYCODE_ESCAPE -> KeyboardLayouts.KEY_ESC
            KeyEvent.KEYCODE_DPAD_LEFT -> KeyboardLayouts.KEY_LEFT
            KeyEvent.KEYCODE_DPAD_RIGHT -> KeyboardLayouts.KEY_RIGHT
            KeyEvent.KEYCODE_DPAD_UP -> KeyboardLayouts.KEY_UP
            KeyEvent.KEYCODE_DPAD_DOWN -> KeyboardLayouts.KEY_DOWN
            KeyEvent.KEYCODE_MOVE_HOME -> KeyboardLayouts.KEY_HOME
            KeyEvent.KEYCODE_MOVE_END -> KeyboardLayouts.KEY_END
            KeyEvent.KEYCODE_PAGE_UP -> KeyboardLayouts.KEY_PAGEUP
            KeyEvent.KEYCODE_PAGE_DOWN -> KeyboardLayouts.KEY_PAGEDOWN
            KeyEvent.KEYCODE_INSERT -> KeyboardLayouts.KEY_INSERT
            in KeyEvent.KEYCODE_F1..KeyEvent.KEYCODE_F12 ->
                KeyboardLayouts.KEY_F1 + (keyCode - KeyEvent.KEYCODE_F1)
            else -> null
        }
    }
}
