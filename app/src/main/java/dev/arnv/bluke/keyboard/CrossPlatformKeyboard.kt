package dev.arnv.bluke.keyboard

import dev.arnv.bluke.ui.KeyboardLayouts

const val TARGET_HOST_OS_PREFERENCE = "target_host_os"
const val CROSS_PLATFORM_SHORTCUT_TRANSLATION_PREFERENCE = "cross_platform_shortcut_translation"
const val KEYBOARD_SCHEME_PREFERENCE = "keyboard_scheme"

/** Operating systems offered as the target host for modifier labels and shortcut translation. */
enum class TargetHostOs(val id: String, val displayName: String) {
    WINDOWS("windows", "Windows"),
    MACOS("macos", "macOS"),
    LINUX("linux", "Linux"),
    IPADOS("ipados", "iPadOS (iOS)"),
    ANDROID("android", "Android");

    val isApple: Boolean get() = this == MACOS || this == IPADOS

    companion object {
        fun fromId(id: String?): TargetHostOs? = entries.firstOrNull { it.id == id }
    }
}

/**
 * The keyboard system scheme: what the modifier key legends follow.
 * FOLLOW_HOST means "follow the target host" (or the neutral set when no target host is chosen).
 */
enum class KeyboardScheme(val id: String, val displayName: String) {
    FOLLOW_HOST("follow_host", "跟随主机"),
    WINDOWS("windows", "Windows"),
    MACOS("macos", "macOS"),
    LINUX("linux", "Linux"),
    ANDROID("android", "Android");

    companion object {
        fun fromId(id: String?): KeyboardScheme? = entries.firstOrNull { it.id == id }
    }
}

fun keyboardSchemeFromId(id: String?): KeyboardScheme? = KeyboardScheme.fromId(id)

/**
 * Host OS used for modifier labels: the keyboard scheme, or the target host when the scheme
 * follows the host (or when nothing is selected, null gives neutral legend labels).
 */
fun keyboardLabelHostOs(keyboardScheme: KeyboardScheme?, targetHostOs: TargetHostOs?): TargetHostOs? = when (keyboardScheme) {
    null, KeyboardScheme.FOLLOW_HOST -> targetHostOs
    else -> TargetHostOs.fromId(keyboardScheme.id)
}

/**
 * Label for a modifier key on the host the labels should follow (the keyboard system scheme,
 * resolved against the target host). Returns null for non-modifier keys so their
 * legends stay fixed. A null [hostOs] gives neutral labels and warns the user to choose a host.
 */
fun modifierLegendForKey(keyCode: Int, hostOs: TargetHostOs?): String? = when (keyCode) {
    KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.MOD_RCTRL -> when {
        hostOs == null -> "Ctrl"
        hostOs.isApple -> "Control"
        else -> "Ctrl"
    }
    KeyboardLayouts.MOD_LWIN, KeyboardLayouts.MOD_RWIN -> when {
        hostOs == null -> "Meta"
        hostOs.isApple -> "Command"
        else -> "Win"
    }
    KeyboardLayouts.MOD_LALT, KeyboardLayouts.MOD_RALT -> when {
        hostOs == null -> "Alt"
        hostOs.isApple -> "Option"
        else -> "Alt"
    }
    KeyboardLayouts.MOD_LSHIFT, KeyboardLayouts.MOD_RSHIFT -> "Shift"
    else -> null
}

/**
 * Translation layer placed in front of the existing HID keyboard reporter. It never builds HID
 * reports itself: it only maps physical key press/release pairs to the codes sent to the reporter.
 *
 * Priority when the target host is Apple:
 * 1. Explicit shortcut table (Ctrl+C/V/X/Z/A/S/F/W, Ctrl+Y, Ctrl+Tab, Alt+Tab, PrintScreen,
 *    Home, End, PgUp, PgDn, Delete, Insert).
 * 2. Base modifier mapping (Ctrl <-> Command, Alt = Option, Shift unchanged).
 * 3. Raw key code.
 *
 * Windows, Linux and Android keep the raw key codes. A missing target host always sends raw codes.
 * When auto-translation is off, Apple hosts still get the base modifier mapping but no explicit
 * shortcut translations. Sound playback is outside this layer and is unaffected.
 *
 * Note on Apple Fn combinations: standard USB HID boot keyboard reports have no Fn usage, and the
 * HID descriptor is fixed. Apple keyboards themselves report Page Up/Down for Fn+Up/Down and the
 * Delete usage for Fn+Delete, so those usages are passed through unchanged, which produces the same
 * host behavior without changing the descriptor.
 */
class CrossPlatformKeyboardTranslator(
    private val emit: (keyCode: Int, isPress: Boolean) -> Unit,
) {
    private enum class ComboKind { CTRL_Y, CTRL_TAB, ALT_TAB, PRINTSCREEN, HOME, END }

    private data class ActiveKey(val emitted: Int, val combo: ComboKind?)

    var hostOs: TargetHostOs? = null
        private set
    var autoTranslate: Boolean = true
        private set

    private val physicalModifiers = mutableSetOf<Int>()
    private val physicalKeysDown = mutableSetOf<Int>()
    private val reportedModifiers = mutableSetOf<Int>()
    private val activeKeys = mutableMapOf<Int, ActiveKey>()

    fun configure(hostOs: TargetHostOs?, autoTranslate: Boolean) {
        if (hostOs == this.hostOs && autoTranslate == this.autoTranslate) return
        reset()
        this.hostOs = hostOs
        this.autoTranslate = autoTranslate
    }

    /** Releases any key or modifier reported through this layer and clears all state. */
    fun reset() {
        activeKeys.values.forEach { emit(it.emitted, false) }
        activeKeys.clear()
        physicalKeysDown.clear()
        reportedModifiers.toList().forEach { emit(it, false) }
        reportedModifiers.clear()
        physicalModifiers.clear()
    }

    fun onKey(keyCode: Int, isPress: Boolean) {
        val host = hostOs
        if (host == null || !host.isApple) {
            if (isPress) physicalKeysDown.add(keyCode) else physicalKeysDown.remove(keyCode)
            emit(keyCode, isPress)
            return
        }

        if (keyCode in KeyboardLayouts.MOD_LCTRL..KeyboardLayouts.MOD_RWIN) {
            if (isPress) physicalModifiers.add(keyCode) else physicalModifiers.remove(keyCode)
            reconcileModifiers()
            return
        }

        if (isPress) {
            if (activeKeys.containsKey(keyCode)) return
            val combo = if (autoTranslate) decideCombo(keyCode) else null
            val emitted = when (combo) {
                ComboKind.CTRL_Y -> KeyboardLayouts.KEY_Z
                ComboKind.PRINTSCREEN -> KeyboardLayouts.KEY_3
                ComboKind.HOME -> KeyboardLayouts.KEY_LEFT
                ComboKind.END -> KeyboardLayouts.KEY_RIGHT
                else -> keyCode
            }
            activeKeys[keyCode] = ActiveKey(emitted, combo)
            physicalKeysDown.add(keyCode)
            reconcileModifiers()
            emit(emitted, true)
        } else {
            val active = activeKeys.remove(keyCode) ?: return
            physicalKeysDown.remove(keyCode)
            emit(active.emitted, false)
            reconcileModifiers()
        }
    }

    private fun decideCombo(keyCode: Int): ComboKind? {
        val ctrlHeld = physicalModifiers.any {
            it == KeyboardLayouts.MOD_LCTRL || it == KeyboardLayouts.MOD_RCTRL
        }
        val altHeld = physicalModifiers.any {
            it == KeyboardLayouts.MOD_LALT || it == KeyboardLayouts.MOD_RALT
        }
        return when {
            // Ctrl+C/V/X/Z/A/S/F/W need no special case: the base mapping already turns Ctrl into Command.
            ctrlHeld && keyCode == KeyboardLayouts.KEY_Y -> ComboKind.CTRL_Y
            ctrlHeld && keyCode == KeyboardLayouts.KEY_TAB -> ComboKind.CTRL_TAB
            altHeld && keyCode == KeyboardLayouts.KEY_TAB -> ComboKind.ALT_TAB
            keyCode == KeyboardLayouts.KEY_PRINTSCREEN -> ComboKind.PRINTSCREEN
            keyCode == KeyboardLayouts.KEY_HOME -> ComboKind.HOME
            keyCode == KeyboardLayouts.KEY_END -> ComboKind.END
            // PgUp, PgDn, Delete and Insert stay on their native usages (see class comment).
            else -> null
        }
    }

    private fun desiredModifiers(): Set<Int> {
        val combos = activeKeys.values.mapNotNull { it.combo }.toSet()
        val ctrlTab = ComboKind.CTRL_TAB in combos
        val altTab = ComboKind.ALT_TAB in combos
        val desired = mutableSetOf<Int>()
        for (modifier in physicalModifiers) {
            when (modifier) {
                KeyboardLayouts.MOD_LCTRL ->
                    desired += if (ctrlTab) KeyboardLayouts.MOD_LCTRL else KeyboardLayouts.MOD_LWIN
                KeyboardLayouts.MOD_RCTRL ->
                    desired += if (ctrlTab) KeyboardLayouts.MOD_RCTRL else KeyboardLayouts.MOD_RWIN
                KeyboardLayouts.MOD_LWIN -> desired += KeyboardLayouts.MOD_LCTRL
                KeyboardLayouts.MOD_RWIN -> desired += KeyboardLayouts.MOD_RCTRL
                KeyboardLayouts.MOD_LALT ->
                    desired += if (altTab) KeyboardLayouts.MOD_LWIN else KeyboardLayouts.MOD_LALT
                KeyboardLayouts.MOD_RALT ->
                    desired += if (altTab) KeyboardLayouts.MOD_RWIN else KeyboardLayouts.MOD_RALT
                KeyboardLayouts.MOD_LSHIFT, KeyboardLayouts.MOD_RSHIFT -> desired += modifier
            }
        }
        if (ComboKind.CTRL_Y in combos) desired += KeyboardLayouts.MOD_LSHIFT
        if (ComboKind.PRINTSCREEN in combos) {
            desired += KeyboardLayouts.MOD_LWIN
            desired += KeyboardLayouts.MOD_LSHIFT
        }
        if (ComboKind.HOME in combos || ComboKind.END in combos) {
            desired += KeyboardLayouts.MOD_LWIN
        }
        return desired
    }

    /** Diffs the modifiers the host should see against the ones already reported. */
    private fun reconcileModifiers() {
        val desired = desiredModifiers()
        (reportedModifiers - desired).toList().forEach {
            reportedModifiers.remove(it)
            emit(it, false)
        }
        (desired - reportedModifiers).forEach {
            reportedModifiers.add(it)
            emit(it, true)
        }
    }
}
