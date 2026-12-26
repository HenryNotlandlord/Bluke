package dev.arnv.bluke.keyboard

import dev.arnv.bluke.ui.KeyboardLayouts
import dev.arnv.bluke.utils.DeveloperLogManager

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

/** Key style of a keyboard: PC (Ctrl/Alt/Win) or Apple (Command/Option/Control). */
enum class KeyboardStyle { PC, APPLE }

/** Logical modifier roles used by shortcut translation and shortcut hints. */
enum class ModRole { PRIMARY, ALT, SHIFT, CONTROL, SYSTEM }

internal data class ExplicitCombo(
    val outRoles: Set<ModRole>,
    val outKeys: List<Int>,
)

/** Maps a physical modifier key code to its logical role for a keyboard style. */
fun modifierRoleOf(modifierKeyCode: Int, style: KeyboardStyle): ModRole? = when (modifierKeyCode) {
    KeyboardLayouts.MOD_LSHIFT, KeyboardLayouts.MOD_RSHIFT -> ModRole.SHIFT
    KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.MOD_RCTRL ->
        if (style == KeyboardStyle.APPLE) ModRole.CONTROL else ModRole.PRIMARY
    KeyboardLayouts.MOD_LALT, KeyboardLayouts.MOD_RALT -> ModRole.ALT
    KeyboardLayouts.MOD_LWIN, KeyboardLayouts.MOD_RWIN ->
        if (style == KeyboardStyle.APPLE) ModRole.PRIMARY else ModRole.SYSTEM
    else -> null
}

/** Maps a logical modifier role to the physical key code for a keyboard style. */
fun modifierKeyForRole(role: ModRole, style: KeyboardStyle): Int = when (style) {
    KeyboardStyle.PC -> when (role) {
        ModRole.PRIMARY -> KeyboardLayouts.MOD_LCTRL
        ModRole.ALT -> KeyboardLayouts.MOD_LALT
        ModRole.SHIFT -> KeyboardLayouts.MOD_LSHIFT
        ModRole.CONTROL -> KeyboardLayouts.MOD_LCTRL
        ModRole.SYSTEM -> KeyboardLayouts.MOD_LWIN
    }
    KeyboardStyle.APPLE -> when (role) {
        ModRole.PRIMARY -> KeyboardLayouts.MOD_LWIN
        ModRole.ALT -> KeyboardLayouts.MOD_LALT
        ModRole.SHIFT -> KeyboardLayouts.MOD_LSHIFT
        ModRole.CONTROL -> KeyboardLayouts.MOD_LCTRL
        ModRole.SYSTEM -> KeyboardLayouts.MOD_LWIN
    }
}

/** Result of applying the translator rules to one shortcut combo. */
data class ShortcutTranslation(
    val outputRoles: Set<ModRole>,
    val outputKeys: List<Int>,
)

/**
 * Applies the same rules as [CrossPlatformKeyboardTranslator] to one combo without side effects.
 * Used by the read-only shortcut overview and by keycap hints.
 */
fun translateShortcut(
    sourceStyle: KeyboardStyle,
    targetHostOs: TargetHostOs?,
    sourceRoles: Set<ModRole>,
    keyCode: Int?,
    autoTranslate: Boolean = true,
): ShortcutTranslation {
    val targetStyle = keyboardTargetStyle(targetHostOs)
    if (targetStyle == null || targetStyle == sourceStyle) {
        return ShortcutTranslation(sourceRoles, listOfNotNull(keyCode))
    }
    if (autoTranslate) {
        if (keyCode != null) {
            val table = if (sourceStyle == KeyboardStyle.PC) {
                CrossPlatformKeyboardTranslator.pcToAppleCombos
            } else {
                CrossPlatformKeyboardTranslator.appleToPcCombos
            }
            table[sourceRoles to keyCode]?.let { combo ->
                return ShortcutTranslation(combo.outRoles, combo.outKeys)
            }
        } else if (sourceStyle == KeyboardStyle.PC && targetStyle == KeyboardStyle.APPLE &&
            sourceRoles == setOf(ModRole.PRIMARY, ModRole.SHIFT)
        ) {
            // Modifier-only PC Ctrl+Shift input-method switch stays Control+Shift on Apple hosts.
            return ShortcutTranslation(setOf(ModRole.CONTROL, ModRole.SHIFT), emptyList())
        }
    }
    return ShortcutTranslation(sourceRoles, listOfNotNull(keyCode))
}

/** Style of the host the keys are sent to, or null when no target host is selected. */
fun keyboardTargetStyle(targetHostOs: TargetHostOs?): KeyboardStyle? = when {
    targetHostOs == null -> null
    targetHostOs.isApple -> KeyboardStyle.APPLE
    else -> KeyboardStyle.PC
}

/**
 * Style of the physical keyboard layout. A PC scheme is PC style, macOS is Apple style.
 * FOLLOW_HOST (and an unset scheme) follows the target host; an unset scheme with no target
 * host stays unknown, and an unset scheme with a target host defaults to the target host style.
 */
fun keyboardSourceStyle(keyboardScheme: KeyboardScheme?, targetHostOs: TargetHostOs?): KeyboardStyle? =
    when (keyboardScheme) {
        KeyboardScheme.WINDOWS, KeyboardScheme.LINUX, KeyboardScheme.ANDROID -> KeyboardStyle.PC
        KeyboardScheme.MACOS -> KeyboardStyle.APPLE
        KeyboardScheme.FOLLOW_HOST, null -> keyboardTargetStyle(targetHostOs)
    }

/**
 * Host OS used for modifier labels: the keyboard scheme, or the target host when the scheme
 * follows the host (or when nothing is selected, null gives neutral legend labels).
 * Switching the scheme never changes the target host, and switching the target host never
 * changes the scheme.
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
 * The target host decides the output semantics; the source keyboard style is PC or Apple.
 * The two directions are symmetrical:
 * - PC keyboard -> Apple host: Ctrl -> Command, Alt -> Option, Win follows the explicit table.
 * - Apple keyboard -> PC host: Command -> Ctrl, Option -> Alt, Control falls back to Ctrl.
 * - PC -> PC and Apple -> Apple stay on their native semantics.
 * - No target host: raw key codes go out unchanged and no mapping is applied.
 * - Auto-translation off: only the base role mapping remains (primary command <-> primary
 *   command, Alt <-> Option, Shift unchanged); explicit combos such as F5/Ctrl+R, PrintScreen
 *   or Cmd+Q are not translated.
 *
 * Sound playback is outside this layer and is unaffected.
 *
 * Apple Fn combinations: standard USB HID boot keyboard reports have no Fn usage and the HID
 * descriptor is fixed. Apple keyboards report Page Up/Down for Fn+Up/Down and Delete for
 * Fn+Delete, so those usages pass through unchanged and produce the same host behavior.
 */
class CrossPlatformKeyboardTranslator(
    private val emit: (keyCode: Int, isPress: Boolean) -> Unit,
) {
    private data class ActiveKey(
        val emittedKeys: List<Int>,
        val explicitCombo: ExplicitCombo? = null,
        val consumedPhysicalModifiers: Set<Int> = emptySet(),
    )

    var sourceStyle: KeyboardStyle? = null
        private set
    var targetHostOs: TargetHostOs? = null
        private set
    var autoTranslate: Boolean = true
        private set

    private val physicalModifiers = mutableSetOf<Int>()
    private val reportedModifiers = mutableSetOf<Int>()
    private val activeKeys = mutableMapOf<Int, ActiveKey>()
    // After a combo key is released while its modifiers are still held, keep the combo's output
    // roles until those modifiers are released (or another key is pressed) so no stray modifier
    // from the base mapping fires in between.
    private val stickyRoles = mutableSetOf<ModRole>()
    private val stickyPhysicalModifiers = mutableSetOf<Int>()

    private val targetStyle: KeyboardStyle? get() = keyboardTargetStyle(targetHostOs)

    /** The source style actually used for mapping: unknown defaults to the target style. */
    private val effectiveSourceStyle: KeyboardStyle?
        get() = sourceStyle ?: targetStyle

    fun configure(sourceStyle: KeyboardStyle?, targetHostOs: TargetHostOs?, autoTranslate: Boolean = true) {
        if (sourceStyle == this.sourceStyle && targetHostOs == this.targetHostOs && autoTranslate == this.autoTranslate) return
        reset()
        this.sourceStyle = sourceStyle
        this.targetHostOs = targetHostOs
        this.autoTranslate = autoTranslate
    }

    /** Releases every key and modifier reported through this layer and clears all state. */
    fun reset() {
        val heldKeys = activeKeys.values.flatMap { it.emittedKeys }.distinct()
        activeKeys.clear()
        heldKeys.forEach { emit(it, false) }
        reportedModifiers.toList().forEach { emit(it, false) }
        reportedModifiers.clear()
        physicalModifiers.clear()
        stickyRoles.clear()
        stickyPhysicalModifiers.clear()
    }

    fun onKey(keyCode: Int, isPress: Boolean) {
        if (keyCode in KeyboardLayouts.MOD_LCTRL..KeyboardLayouts.MOD_RWIN) {
            if (isPress) {
                physicalModifiers.add(keyCode)
            } else {
                physicalModifiers.remove(keyCode)
            }
            // A modifier change ends any leftover combo override; the active combos (if any)
            // still supply their own roles in desiredModifiers().
            stickyRoles.clear()
            stickyPhysicalModifiers.clear()
            reconcileModifiers()
            return
        }
        if (isPress) {
            if (activeKeys.containsKey(keyCode)) return
            val mapping = mapKey(keyCode)
            activeKeys[keyCode] = mapping
            reconcileModifiers()
            mapping.emittedKeys.forEach { emit(it, true) }
        } else {
            val active = activeKeys.remove(keyCode) ?: return
            active.emittedKeys.reversed().forEach { emit(it, false) }
            reconcileModifiers()
        }
    }

    private fun mapKey(keyCode: Int): ActiveKey {
        val target = targetStyle ?: return ActiveKey(listOf(keyCode))
        val source = effectiveSourceStyle ?: target
        if (source == target) return ActiveKey(listOf(keyCode))

        val sourceRoles = physicalModifiers.mapNotNull { roleOf(it, source) }.toSet()
        if (autoTranslate) {
            val table = if (source == KeyboardStyle.PC) pcToAppleCombos else appleToPcCombos
            val combo = table[sourceRoles to keyCode]
            if (combo != null) {
                stickyRoles.clear()
                stickyRoles += combo.outRoles
                stickyPhysicalModifiers.clear()
                stickyPhysicalModifiers += physicalModifiers
                return ActiveKey(combo.outKeys, combo, physicalModifiers.toSet())
            }
            stickyRoles.clear()
            stickyPhysicalModifiers.clear()
            if (sourceRoles.isNotEmpty()) {
                logPassthrough(source, target, sourceRoles, keyCode)
            }
        } else {
            stickyRoles.clear()
            stickyPhysicalModifiers.clear()
        }
        return ActiveKey(listOf(keyCode))
    }

    private fun roleOf(modifier: Int, style: KeyboardStyle): ModRole? = modifierRoleOf(modifier, style)

    private fun modifierForRole(role: ModRole, target: KeyboardStyle): Int = modifierKeyForRole(role, target)

    private fun desiredModifiers(): Set<Int> {
        val target = targetStyle ?: return physicalModifiers.toSet()
        val source = effectiveSourceStyle ?: target
        if (source == target) return physicalModifiers.toSet()

        // PC Ctrl+Shift is a common input-method switch on Apple hosts too. Only remap it while
        // no other key is held, so Ctrl+Shift+<key> keeps its normal Command+Shift+<key> mapping.
        if (autoTranslate && source == KeyboardStyle.PC && target == KeyboardStyle.APPLE &&
            activeKeys.isEmpty() &&
            physicalModifiers.mapNotNull { roleOf(it, source) }.toSet() ==
            setOf(ModRole.PRIMARY, ModRole.SHIFT)
        ) {
            return setOf(modifierForRole(ModRole.CONTROL, target), modifierForRole(ModRole.SHIFT, target))
        }

        val desired = mutableSetOf<Int>()
        val consumedByCombos = mutableSetOf<Int>()
        for (active in activeKeys.values) {
            val combo = active.explicitCombo ?: continue
            consumedByCombos += active.consumedPhysicalModifiers
            combo.outRoles.forEach { desired += modifierForRole(it, target) }
        }
        if (consumedByCombos.isEmpty() && stickyRoles.isNotEmpty() &&
            physicalModifiers.any { it in stickyPhysicalModifiers }) {
            consumedByCombos += stickyPhysicalModifiers
            stickyRoles.forEach { desired += modifierForRole(it, target) }
        }
        for (modifier in physicalModifiers) {
            if (modifier in consumedByCombos) continue
            val role = roleOf(modifier, source) ?: continue
            desired += modifierForRole(role, target)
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

    private fun logPassthrough(source: KeyboardStyle, target: KeyboardStyle, roles: Set<ModRole>, keyCode: Int) {
        val message = "no explicit shortcut mapping for ${source.name}->${target.name} " +
            "roles=${roles.joinToString(",")} key=0x${keyCode.toString(16)}; passing through"
        if (!DeveloperLogManager.isEnabled) return
        DeveloperLogManager.log("CrossPlatformKeyboard", message)
    }

    internal companion object {
        private fun c(
            mods: Set<ModRole>,
            key: Int,
            outMods: Set<ModRole>,
            vararg outKeys: Int,
        ): Pair<Pair<Set<ModRole>, Int>, ExplicitCombo> =
            (mods to key) to ExplicitCombo(outMods, outKeys.toList())

        private val ZERO = emptySet<ModRole>()
        private val PRIMARY = setOf(ModRole.PRIMARY)
        private val ALT = setOf(ModRole.ALT)
        private val SHIFT = setOf(ModRole.SHIFT)
        private val CONTROL = setOf(ModRole.CONTROL)
        private val SYSTEM = setOf(ModRole.SYSTEM)
        private val PRIMARY_ALT = setOf(ModRole.PRIMARY, ModRole.ALT)
        private val PRIMARY_SHIFT = setOf(ModRole.PRIMARY, ModRole.SHIFT)
        private val PRIMARY_CONTROL = setOf(ModRole.PRIMARY, ModRole.CONTROL)
        private val CONTROL_SHIFT = setOf(ModRole.CONTROL, ModRole.SHIFT)
        private val ALT_PRIMARY_SHIFT = setOf(ModRole.ALT, ModRole.PRIMARY, ModRole.SHIFT)
        private val SYSTEM_SHIFT = setOf(ModRole.SYSTEM, ModRole.SHIFT)

        /** Source PC keyboard -> Apple host. */
        internal val pcToAppleCombos: Map<Pair<Set<ModRole>, Int>, ExplicitCombo> = mapOf(
            // Text editing.
            c(ZERO, KeyboardLayouts.KEY_F2, ZERO, KeyboardLayouts.KEY_ENTER),
            c(ZERO, KeyboardLayouts.KEY_DELETE, PRIMARY, KeyboardLayouts.KEY_DELETE),
            c(SHIFT, KeyboardLayouts.KEY_DELETE, PRIMARY_ALT, KeyboardLayouts.KEY_DELETE),
            c(PRIMARY_SHIFT, KeyboardLayouts.KEY_V, ALT_PRIMARY_SHIFT, KeyboardLayouts.KEY_V),
            c(PRIMARY, KeyboardLayouts.KEY_Y, PRIMARY_SHIFT, KeyboardLayouts.KEY_Z),
            // Refresh / browser / zoom.
            c(ZERO, KeyboardLayouts.KEY_F5, PRIMARY, KeyboardLayouts.KEY_R),
            c(PRIMARY, KeyboardLayouts.KEY_R, PRIMARY, KeyboardLayouts.KEY_R),
            c(PRIMARY, KeyboardLayouts.KEY_F5, PRIMARY_SHIFT, KeyboardLayouts.KEY_R),
            // Window / app / system.
            c(ALT, KeyboardLayouts.KEY_TAB, PRIMARY, KeyboardLayouts.KEY_TAB),
            c(PRIMARY, KeyboardLayouts.KEY_TAB, CONTROL, KeyboardLayouts.KEY_TAB),
            c(ALT, KeyboardLayouts.KEY_F4, PRIMARY, KeyboardLayouts.KEY_Q),
            c(SYSTEM, KeyboardLayouts.KEY_L, PRIMARY_CONTROL, KeyboardLayouts.KEY_Q),
            c(SYSTEM, KeyboardLayouts.KEY_D, PRIMARY, KeyboardLayouts.KEY_F3),
            c(SYSTEM, KeyboardLayouts.KEY_TAB, CONTROL, KeyboardLayouts.KEY_UP),
            c(SYSTEM, KeyboardLayouts.KEY_I, PRIMARY, KeyboardLayouts.KEY_COMMA),
            c(SYSTEM, KeyboardLayouts.KEY_E, PRIMARY, KeyboardLayouts.KEY_N),
            c(SYSTEM, KeyboardLayouts.KEY_PERIOD, PRIMARY_CONTROL, KeyboardLayouts.KEY_SPACE),
            // Force quit / task manager.
            c(PRIMARY_SHIFT, KeyboardLayouts.KEY_ESC, PRIMARY_ALT, KeyboardLayouts.KEY_ESC),
            // Screenshots.
            c(ZERO, KeyboardLayouts.KEY_PRINTSCREEN, PRIMARY_SHIFT, KeyboardLayouts.KEY_3),
            c(ALT, KeyboardLayouts.KEY_PRINTSCREEN, PRIMARY_SHIFT, KeyboardLayouts.KEY_4),
            c(SYSTEM_SHIFT, KeyboardLayouts.KEY_S, PRIMARY_SHIFT, KeyboardLayouts.KEY_4),
            // Input method switch: PC Win+Space -> Apple Control+Space (not Command+Space).
            c(SYSTEM, KeyboardLayouts.KEY_SPACE, CONTROL, KeyboardLayouts.KEY_SPACE),
            // Navigation and word movement.
            c(ZERO, KeyboardLayouts.KEY_HOME, PRIMARY, KeyboardLayouts.KEY_LEFT),
            c(ZERO, KeyboardLayouts.KEY_END, PRIMARY, KeyboardLayouts.KEY_RIGHT),
            c(PRIMARY, KeyboardLayouts.KEY_HOME, PRIMARY, KeyboardLayouts.KEY_UP),
            c(PRIMARY, KeyboardLayouts.KEY_END, PRIMARY, KeyboardLayouts.KEY_DOWN),
            c(PRIMARY, KeyboardLayouts.KEY_LEFT, ALT, KeyboardLayouts.KEY_LEFT),
            c(PRIMARY, KeyboardLayouts.KEY_RIGHT, ALT, KeyboardLayouts.KEY_RIGHT),
            // Browser back/forward.
            c(ALT, KeyboardLayouts.KEY_LEFT, PRIMARY, KeyboardLayouts.KEY_LBRACKET),
            c(ALT, KeyboardLayouts.KEY_RIGHT, PRIMARY, KeyboardLayouts.KEY_RBRACKET),
            // Common browser / editor shortcuts.
            c(PRIMARY, KeyboardLayouts.KEY_L, PRIMARY, KeyboardLayouts.KEY_L),
            c(PRIMARY, KeyboardLayouts.KEY_D, PRIMARY, KeyboardLayouts.KEY_D),
            c(PRIMARY, KeyboardLayouts.KEY_F, PRIMARY, KeyboardLayouts.KEY_F),
            c(PRIMARY, KeyboardLayouts.KEY_T, PRIMARY, KeyboardLayouts.KEY_T),
            c(PRIMARY, KeyboardLayouts.KEY_N, PRIMARY, KeyboardLayouts.KEY_N),
            c(PRIMARY, KeyboardLayouts.KEY_W, PRIMARY, KeyboardLayouts.KEY_W),
            c(PRIMARY_SHIFT, KeyboardLayouts.KEY_T, PRIMARY_SHIFT, KeyboardLayouts.KEY_T),
            c(PRIMARY_SHIFT, KeyboardLayouts.KEY_N, PRIMARY_SHIFT, KeyboardLayouts.KEY_N),
            c(PRIMARY_SHIFT, KeyboardLayouts.KEY_W, PRIMARY_SHIFT, KeyboardLayouts.KEY_W),
            c(PRIMARY_SHIFT, KeyboardLayouts.KEY_TAB, CONTROL_SHIFT, KeyboardLayouts.KEY_TAB),
            c(PRIMARY, KeyboardLayouts.KEY_P, PRIMARY, KeyboardLayouts.KEY_P),
            c(PRIMARY, KeyboardLayouts.KEY_U, PRIMARY_ALT, KeyboardLayouts.KEY_U),
            c(PRIMARY, KeyboardLayouts.KEY_EQUAL, PRIMARY, KeyboardLayouts.KEY_EQUAL),
            c(PRIMARY_SHIFT, KeyboardLayouts.KEY_EQUAL, PRIMARY, KeyboardLayouts.KEY_EQUAL),
            c(PRIMARY, KeyboardLayouts.KEY_MINUS, PRIMARY, KeyboardLayouts.KEY_MINUS),
            c(PRIMARY, KeyboardLayouts.KEY_0, PRIMARY, KeyboardLayouts.KEY_0),
            // Fullscreen and developer tools.
            // Bare F4/F6/F7-F12 must stay native: F9-F12 are used by web scripts and standard
            // function keys on iPad. Only modified combos are translated.
            c(PRIMARY_SHIFT, KeyboardLayouts.KEY_I, PRIMARY_ALT, KeyboardLayouts.KEY_I),
            // Find next.
            c(ZERO, KeyboardLayouts.KEY_F3, PRIMARY, KeyboardLayouts.KEY_G),
        )

        /** Source Apple keyboard -> PC host. */
        internal val appleToPcCombos: Map<Pair<Set<ModRole>, Int>, ExplicitCombo> = mapOf(
            // Text editing.
            c(PRIMARY_SHIFT, KeyboardLayouts.KEY_Z, PRIMARY, KeyboardLayouts.KEY_Y),
            c(ALT_PRIMARY_SHIFT, KeyboardLayouts.KEY_V, PRIMARY_SHIFT, KeyboardLayouts.KEY_V),
            c(PRIMARY, KeyboardLayouts.KEY_DELETE, ZERO, KeyboardLayouts.KEY_DELETE),
            c(PRIMARY_ALT, KeyboardLayouts.KEY_DELETE, SHIFT, KeyboardLayouts.KEY_DELETE),
            // Refresh / browser / zoom.
            c(PRIMARY, KeyboardLayouts.KEY_R, PRIMARY, KeyboardLayouts.KEY_R),
            c(PRIMARY_SHIFT, KeyboardLayouts.KEY_R, PRIMARY, KeyboardLayouts.KEY_F5),
            // Window / app / system.
            c(PRIMARY, KeyboardLayouts.KEY_TAB, ALT, KeyboardLayouts.KEY_TAB),
            c(PRIMARY, KeyboardLayouts.KEY_GRAVE, ALT, KeyboardLayouts.KEY_GRAVE),
            c(PRIMARY, KeyboardLayouts.KEY_Q, ALT, KeyboardLayouts.KEY_F4),
            c(PRIMARY_SHIFT, KeyboardLayouts.KEY_3, ZERO, KeyboardLayouts.KEY_PRINTSCREEN),
            c(PRIMARY_SHIFT, KeyboardLayouts.KEY_4, SYSTEM_SHIFT, KeyboardLayouts.KEY_S),
            c(PRIMARY_SHIFT, KeyboardLayouts.KEY_5, SYSTEM_SHIFT, KeyboardLayouts.KEY_S),
            c(PRIMARY_ALT, KeyboardLayouts.KEY_ESC, PRIMARY_SHIFT, KeyboardLayouts.KEY_ESC),
            c(PRIMARY_CONTROL, KeyboardLayouts.KEY_Q, SYSTEM, KeyboardLayouts.KEY_L),
            c(PRIMARY, KeyboardLayouts.KEY_F3, SYSTEM, KeyboardLayouts.KEY_D),
            c(CONTROL, KeyboardLayouts.KEY_UP, SYSTEM, KeyboardLayouts.KEY_TAB),
            c(PRIMARY, KeyboardLayouts.KEY_COMMA, SYSTEM, KeyboardLayouts.KEY_I),
            c(PRIMARY_CONTROL, KeyboardLayouts.KEY_SPACE, SYSTEM, KeyboardLayouts.KEY_PERIOD),
            c(PRIMARY, KeyboardLayouts.KEY_SPACE, SYSTEM),
            // Input method switch: Apple Control+Space -> PC Win+Space.
            c(CONTROL, KeyboardLayouts.KEY_SPACE, SYSTEM, KeyboardLayouts.KEY_SPACE),
            // Navigation and word movement.
            c(PRIMARY, KeyboardLayouts.KEY_LEFT, ZERO, KeyboardLayouts.KEY_HOME),
            c(PRIMARY, KeyboardLayouts.KEY_RIGHT, ZERO, KeyboardLayouts.KEY_END),
            c(PRIMARY, KeyboardLayouts.KEY_UP, PRIMARY, KeyboardLayouts.KEY_HOME),
            c(PRIMARY, KeyboardLayouts.KEY_DOWN, PRIMARY, KeyboardLayouts.KEY_END),
            c(ALT, KeyboardLayouts.KEY_LEFT, PRIMARY, KeyboardLayouts.KEY_LEFT),
            c(ALT, KeyboardLayouts.KEY_RIGHT, PRIMARY, KeyboardLayouts.KEY_RIGHT),
            // Browser back/forward.
            c(PRIMARY, KeyboardLayouts.KEY_LBRACKET, ALT, KeyboardLayouts.KEY_LEFT),
            c(PRIMARY, KeyboardLayouts.KEY_RBRACKET, ALT, KeyboardLayouts.KEY_RIGHT),
            // Common browser / editor shortcuts.
            c(PRIMARY, KeyboardLayouts.KEY_L, PRIMARY, KeyboardLayouts.KEY_L),
            c(PRIMARY, KeyboardLayouts.KEY_D, PRIMARY, KeyboardLayouts.KEY_D),
            c(PRIMARY, KeyboardLayouts.KEY_F, PRIMARY, KeyboardLayouts.KEY_F),
            c(PRIMARY, KeyboardLayouts.KEY_T, PRIMARY, KeyboardLayouts.KEY_T),
            c(PRIMARY, KeyboardLayouts.KEY_N, PRIMARY, KeyboardLayouts.KEY_N),
            c(PRIMARY, KeyboardLayouts.KEY_W, PRIMARY, KeyboardLayouts.KEY_W),
            c(PRIMARY_SHIFT, KeyboardLayouts.KEY_T, PRIMARY_SHIFT, KeyboardLayouts.KEY_T),
            c(PRIMARY_SHIFT, KeyboardLayouts.KEY_N, PRIMARY_SHIFT, KeyboardLayouts.KEY_N),
            c(PRIMARY_SHIFT, KeyboardLayouts.KEY_W, PRIMARY_SHIFT, KeyboardLayouts.KEY_W),
            c(CONTROL, KeyboardLayouts.KEY_TAB, PRIMARY, KeyboardLayouts.KEY_TAB),
            c(CONTROL_SHIFT, KeyboardLayouts.KEY_TAB, PRIMARY_SHIFT, KeyboardLayouts.KEY_TAB),
            c(PRIMARY, KeyboardLayouts.KEY_P, PRIMARY, KeyboardLayouts.KEY_P),
            c(PRIMARY_ALT, KeyboardLayouts.KEY_U, PRIMARY, KeyboardLayouts.KEY_U),
            c(PRIMARY, KeyboardLayouts.KEY_EQUAL, PRIMARY, KeyboardLayouts.KEY_EQUAL),
            c(PRIMARY, KeyboardLayouts.KEY_MINUS, PRIMARY, KeyboardLayouts.KEY_MINUS),
            c(PRIMARY, KeyboardLayouts.KEY_0, PRIMARY, KeyboardLayouts.KEY_0),
            // Fullscreen and developer tools.
            c(PRIMARY_CONTROL, KeyboardLayouts.KEY_F, ZERO, KeyboardLayouts.KEY_F11),
            c(PRIMARY_ALT, KeyboardLayouts.KEY_I, ZERO, KeyboardLayouts.KEY_F12),
            // Find next.
            c(PRIMARY, KeyboardLayouts.KEY_G, ZERO, KeyboardLayouts.KEY_F3),
        )
    }
}
