package dev.arnv.bluke.ui

import dev.arnv.bluke.bluetooth.ConsumerControl

/**
 * Full-size 108-key ANSI layout: function row, main block, navigation cluster,
 * arrow cluster, 17-key numpad and four media keys above the numpad.
 */
object FullSizeKeyboardLayout {
    const val WIDTH_UNITS = 23f
    const val HEIGHT_UNITS = 6.25f

    const val KEY_NUMPAD_DIVIDE = 0x54
    const val KEY_NUMPAD_MULTIPLY = 0x55
    const val KEY_NUMPAD_SUBTRACT = 0x56
    const val KEY_NUMPAD_ADD = 0x57
    const val KEY_NUMPAD_ENTER = 0x58
    const val KEY_NUMPAD_1 = 0x59
    const val KEY_NUMPAD_2 = 0x5A
    const val KEY_NUMPAD_3 = 0x5B
    const val KEY_NUMPAD_4 = 0x5C
    const val KEY_NUMPAD_5 = 0x5D
    const val KEY_NUMPAD_6 = 0x5E
    const val KEY_NUMPAD_7 = 0x5F
    const val KEY_NUMPAD_8 = 0x60
    const val KEY_NUMPAD_9 = 0x61
    const val KEY_NUMPAD_0 = 0x62
    const val KEY_NUMPAD_DECIMAL = 0x63
    const val KEY_MENU = 0x65

    // Local-only key codes for the four extra keys. They are sent through Consumer Control.
    const val KEY_MEDIA_MUTE = 0x200
    const val KEY_MEDIA_VOLUME_DOWN = 0x201
    const val KEY_MEDIA_VOLUME_UP = 0x202
    const val KEY_MEDIA_PLAY_PAUSE = 0x203

    fun keys(characterLayout: KeyboardCharacterLayout = KeyboardCharacterLayout.US_QWERTY): List<List<KeyLayoutInfo>> =
        buildRows().withCharacterLayout(characterLayout)

    private fun buildRows(): List<List<KeyLayoutInfo>> {
        val occurrences = mutableMapOf<Int, Int>()
        fun key(
            legend: String,
            code: Int,
            x: Float,
            y: Float,
            width: Float = 1f,
            height: Float = 1f,
            shiftedLegend: String = "",
            category: KeyColorCategory = KeyColorCategory.ALPHA,
        ): KeyLayoutInfo {
            val occurrence = occurrences.getOrDefault(code, 0)
            occurrences[code] = occurrence + 1
            return KeyLayoutInfo(
                legend = legend,
                styleId = "$code:$occurrence",
                shiftedLegend = shiftedLegend,
                widthRatio = width,
                heightRatio = height,
                x = x,
                y = y,
                keyCode = code,
                physicalKeyCode = code,
                category = category,
            )
        }

        val K = KeyboardLayouts
        val mod = KeyColorCategory.MOD
        val alpha = KeyColorCategory.ALPHA
        val accent = KeyColorCategory.ACCENT

        val functionRow = listOf(
            key("Esc", K.KEY_ESC, 0f, 0f, category = accent),
            key("F1", K.KEY_F1, 1.5f, 0f, category = mod),
            key("F2", K.KEY_F2, 2.5f, 0f, category = mod),
            key("F3", K.KEY_F3, 3.5f, 0f, category = mod),
            key("F4", K.KEY_F4, 4.5f, 0f, category = mod),
            key("F5", K.KEY_F5, 6.0f, 0f, category = mod),
            key("F6", K.KEY_F6, 7.0f, 0f, category = mod),
            key("F7", K.KEY_F7, 8.0f, 0f, category = mod),
            key("F8", K.KEY_F8, 9.0f, 0f, category = mod),
            key("F9", K.KEY_F9, 10.5f, 0f, category = mod),
            key("F10", K.KEY_F10, 11.5f, 0f, category = mod),
            key("F11", K.KEY_F11, 12.5f, 0f, category = mod),
            key("F12", K.KEY_F12, 13.5f, 0f, category = mod),
            key("PrtSc", K.KEY_PRINTSCREEN, 15.5f, 0f, category = mod),
            key("Scroll Lock", K.KEY_SCROLLLOCK, 16.5f, 0f, category = mod),
            key("Pause Break", K.KEY_PAUSE, 17.5f, 0f, category = mod),
            key("Mute", KEY_MEDIA_MUTE, 19f, 0f, category = mod),
            key("Vol −", KEY_MEDIA_VOLUME_DOWN, 20f, 0f, category = mod),
            key("Vol +", KEY_MEDIA_VOLUME_UP, 21f, 0f, category = mod),
            key("Play", KEY_MEDIA_PLAY_PAUSE, 22f, 0f, category = mod),
        )

        val numberRow = listOf(
            key("`", K.KEY_GRAVE, 0f, 1.25f, shiftedLegend = "~"),
            key("1", K.KEY_1, 1f, 1.25f, shiftedLegend = "!"),
            key("2", K.KEY_2, 2f, 1.25f, shiftedLegend = "@"),
            key("3", K.KEY_3, 3f, 1.25f, shiftedLegend = "#"),
            key("4", K.KEY_4, 4f, 1.25f, shiftedLegend = "$"),
            key("5", K.KEY_5, 5f, 1.25f, shiftedLegend = "%"),
            key("6", K.KEY_6, 6f, 1.25f, shiftedLegend = "^"),
            key("7", K.KEY_7, 7f, 1.25f, shiftedLegend = "&"),
            key("8", K.KEY_8, 8f, 1.25f, shiftedLegend = "*"),
            key("9", K.KEY_9, 9f, 1.25f, shiftedLegend = "("),
            key("0", K.KEY_0, 10f, 1.25f, shiftedLegend = ")"),
            key("-", K.KEY_MINUS, 11f, 1.25f, shiftedLegend = "_"),
            key("=", K.KEY_EQUAL, 12f, 1.25f, shiftedLegend = "+"),
            key("Backspace", K.KEY_BACKSPACE, 13f, 1.25f, width = 2f, category = mod),
            key("Insert", K.KEY_INSERT, 15.5f, 1.25f, category = mod),
            key("Home", K.KEY_HOME, 16.5f, 1.25f, category = mod),
            key("Page Up", K.KEY_PAGEUP, 17.5f, 1.25f, category = mod),
            key("Num Lock", K.KEY_NUMLOCK, 19f, 1.25f, category = mod),
            key("/", KEY_NUMPAD_DIVIDE, 20f, 1.25f, category = mod),
            key("*", KEY_NUMPAD_MULTIPLY, 21f, 1.25f, category = mod),
            key("-", KEY_NUMPAD_SUBTRACT, 22f, 1.25f, category = mod),
        )

        val topLetterRow = listOf(
            key("Tab", K.KEY_TAB, 0f, 2.25f, width = 1.5f, category = mod),
            key("Q", K.KEY_Q, 1.5f, 2.25f, category = alpha),
            key("W", K.KEY_W, 2.5f, 2.25f, category = alpha),
            key("E", K.KEY_E, 3.5f, 2.25f, category = alpha),
            key("R", K.KEY_R, 4.5f, 2.25f, category = alpha),
            key("T", K.KEY_T, 5.5f, 2.25f, category = alpha),
            key("Y", K.KEY_Y, 6.5f, 2.25f, category = alpha),
            key("U", K.KEY_U, 7.5f, 2.25f, category = alpha),
            key("I", K.KEY_I, 8.5f, 2.25f, category = alpha),
            key("O", K.KEY_O, 9.5f, 2.25f, category = alpha),
            key("P", K.KEY_P, 10.5f, 2.25f, category = alpha),
            key("[", K.KEY_LBRACKET, 11.5f, 2.25f, shiftedLegend = "{"),
            key("]", K.KEY_RBRACKET, 12.5f, 2.25f, shiftedLegend = "}"),
            key("\\", K.KEY_BACKSLASH, 13.5f, 2.25f, width = 1.5f, shiftedLegend = "|"),
            key("Delete", K.KEY_DELETE, 15.5f, 2.25f, category = mod),
            key("End", K.KEY_END, 16.5f, 2.25f, category = mod),
            key("Page Down", K.KEY_PAGEDOWN, 17.5f, 2.25f, category = mod),
            key("7", KEY_NUMPAD_7, 19f, 2.25f, category = alpha),
            key("8", KEY_NUMPAD_8, 20f, 2.25f, category = alpha),
            key("9", KEY_NUMPAD_9, 21f, 2.25f, category = alpha),
            key("+", KEY_NUMPAD_ADD, 22f, 2.25f, height = 2f, category = mod),
        )

        val homeRow = listOf(
            key("Caps Lock", K.KEY_CAPSLOCK, 0f, 3.25f, width = 1.75f, category = mod),
            key("A", K.KEY_A, 1.75f, 3.25f, category = alpha),
            key("S", K.KEY_S, 2.75f, 3.25f, category = alpha),
            key("D", K.KEY_D, 3.75f, 3.25f, category = alpha),
            key("F", K.KEY_F, 4.75f, 3.25f, category = alpha),
            key("G", K.KEY_G, 5.75f, 3.25f, category = alpha),
            key("H", K.KEY_H, 6.75f, 3.25f, category = alpha),
            key("J", K.KEY_J, 7.75f, 3.25f, category = alpha),
            key("K", K.KEY_K, 8.75f, 3.25f, category = alpha),
            key("L", K.KEY_L, 9.75f, 3.25f, category = alpha),
            key(";", K.KEY_SEMICOLON, 10.75f, 3.25f, shiftedLegend = ":"),
            key("'", K.KEY_APOSTROPHE, 11.75f, 3.25f, shiftedLegend = "\""),
            key("Enter", K.KEY_ENTER, 12.75f, 3.25f, width = 2.25f, category = accent),
            key("4", KEY_NUMPAD_4, 19f, 3.25f, category = alpha),
            key("5", KEY_NUMPAD_5, 20f, 3.25f, category = alpha),
            key("6", KEY_NUMPAD_6, 21f, 3.25f, category = alpha),
        )

        val bottomLetterRow = listOf(
            key("Shift", K.MOD_LSHIFT, 0f, 4.25f, width = 2.25f, category = mod),
            key("Z", K.KEY_Z, 2.25f, 4.25f, category = alpha),
            key("X", K.KEY_X, 3.25f, 4.25f, category = alpha),
            key("C", K.KEY_C, 4.25f, 4.25f, category = alpha),
            key("V", K.KEY_V, 5.25f, 4.25f, category = alpha),
            key("B", K.KEY_B, 6.25f, 4.25f, category = alpha),
            key("N", K.KEY_N, 7.25f, 4.25f, category = alpha),
            key("M", K.KEY_M, 8.25f, 4.25f, category = alpha),
            key(",", K.KEY_COMMA, 9.25f, 4.25f, shiftedLegend = "<"),
            key(".", K.KEY_PERIOD, 10.25f, 4.25f, shiftedLegend = ">"),
            key("/", K.KEY_SLASH, 11.25f, 4.25f, shiftedLegend = "?"),
            key("Shift", K.MOD_RSHIFT, 12.25f, 4.25f, width = 2.75f, category = mod),
            key("↑", K.KEY_UP, 16.5f, 4.25f, category = accent),
            key("1", KEY_NUMPAD_1, 19f, 4.25f, category = alpha),
            key("2", KEY_NUMPAD_2, 20f, 4.25f, category = alpha),
            key("3", KEY_NUMPAD_3, 21f, 4.25f, category = alpha),
            key("Enter", KEY_NUMPAD_ENTER, 22f, 4.25f, height = 2f, category = accent),
        )

        val bottomRow = listOf(
            key("Ctrl", K.MOD_LCTRL, 0f, 5.25f, width = 1.25f, category = mod),
            key("Meta", K.MOD_LWIN, 1.25f, 5.25f, width = 1.25f, category = mod),
            key("Alt", K.MOD_LALT, 2.5f, 5.25f, width = 1.25f, category = mod),
            key("", K.KEY_SPACE, 3.75f, 5.25f, width = 6.25f, category = accent),
            key("Alt", K.MOD_RALT, 10f, 5.25f, width = 1.25f, category = mod),
            key("Meta", K.MOD_RWIN, 11.25f, 5.25f, width = 1.25f, category = mod),
            key("Menu", KEY_MENU, 12.5f, 5.25f, width = 1.25f, category = mod),
            key("Ctrl", K.MOD_RCTRL, 13.75f, 5.25f, width = 1.25f, category = mod),
            key("←", K.KEY_LEFT, 15.5f, 5.25f, category = accent),
            key("↓", K.KEY_DOWN, 16.5f, 5.25f, category = accent),
            key("→", K.KEY_RIGHT, 17.5f, 5.25f, category = accent),
            key("0", KEY_NUMPAD_0, 19f, 5.25f, width = 2f, category = alpha),
            key(".", KEY_NUMPAD_DECIMAL, 21f, 5.25f, category = alpha),
        )

        return listOf(functionRow, numberRow, topLetterRow, homeRow, bottomLetterRow, bottomRow)
    }
}

/** Consumer Control action for the four extra full-size media keys, or null for normal HID keys. */
fun fullSizeMediaConsumerControl(keyCode: Int): ConsumerControl? = when (keyCode) {
    FullSizeKeyboardLayout.KEY_MEDIA_MUTE -> ConsumerControl.MUTE
    FullSizeKeyboardLayout.KEY_MEDIA_VOLUME_DOWN -> ConsumerControl.VOLUME_DOWN
    FullSizeKeyboardLayout.KEY_MEDIA_VOLUME_UP -> ConsumerControl.VOLUME_UP
    FullSizeKeyboardLayout.KEY_MEDIA_PLAY_PAUSE -> ConsumerControl.PLAY_PAUSE
    else -> null
}
