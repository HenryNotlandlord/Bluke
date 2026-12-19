package dev.arnv.bluke.keyboard

import dev.arnv.bluke.ui.KeyboardLayouts

const val KEYBOARD_HINT_MODE_PREFERENCE = "keyboard_hint_mode"

enum class ShortcutCategory {
    TEXT_EDITING,
    NAVIGATION,
    WINDOW_SYSTEM,
    BROWSER,
    SCREENSHOT,
    INPUT_METHOD,
}

data class ShortcutItem(
    val category: ShortcutCategory,
    val label: String,
    val keyCode: Int?,
    val roles: Set<ModRole>,
)

data class ShortcutOverviewRow(
    val combo: String,
    val translatedCombo: String?,
    val description: String,
)

data class ShortcutOverviewGroup(
    val category: ShortcutCategory,
    val rows: List<ShortcutOverviewRow>,
)

/**
 * Read-only catalogue of common shortcuts for each keyboard style. The labels describe the
 * function that the current keyboard scheme produces on the target host after translation.
 */
object KeyboardShortcuts {
    val categories: List<ShortcutCategory> = ShortcutCategory.entries

    private fun item(
        category: ShortcutCategory,
        label: String,
        keyCode: Int?,
        vararg roles: ModRole,
    ): ShortcutItem = ShortcutItem(category, label, keyCode, roles.toSet())

    private val pcItems: List<ShortcutItem> = listOf(
        // Text editing.
        item(ShortcutCategory.TEXT_EDITING, "复制", KeyboardLayouts.KEY_C, ModRole.PRIMARY),
        item(ShortcutCategory.TEXT_EDITING, "粘贴", KeyboardLayouts.KEY_V, ModRole.PRIMARY),
        item(ShortcutCategory.TEXT_EDITING, "剪切", KeyboardLayouts.KEY_X, ModRole.PRIMARY),
        item(ShortcutCategory.TEXT_EDITING, "撤销", KeyboardLayouts.KEY_Z, ModRole.PRIMARY),
        item(ShortcutCategory.TEXT_EDITING, "重做", KeyboardLayouts.KEY_Y, ModRole.PRIMARY),
        item(ShortcutCategory.TEXT_EDITING, "重做", KeyboardLayouts.KEY_Z, ModRole.PRIMARY, ModRole.SHIFT),
        item(ShortcutCategory.TEXT_EDITING, "全选", KeyboardLayouts.KEY_A, ModRole.PRIMARY),
        item(ShortcutCategory.TEXT_EDITING, "保存", KeyboardLayouts.KEY_S, ModRole.PRIMARY),
        item(ShortcutCategory.TEXT_EDITING, "查找", KeyboardLayouts.KEY_F, ModRole.PRIMARY),
        item(ShortcutCategory.TEXT_EDITING, "替换/历史", KeyboardLayouts.KEY_H, ModRole.PRIMARY),
        item(ShortcutCategory.TEXT_EDITING, "打印", KeyboardLayouts.KEY_P, ModRole.PRIMARY),
        item(ShortcutCategory.TEXT_EDITING, "新建", KeyboardLayouts.KEY_N, ModRole.PRIMARY),
        item(ShortcutCategory.TEXT_EDITING, "打开", KeyboardLayouts.KEY_O, ModRole.PRIMARY),
        item(ShortcutCategory.TEXT_EDITING, "加粗", KeyboardLayouts.KEY_B, ModRole.PRIMARY),
        item(ShortcutCategory.TEXT_EDITING, "斜体", KeyboardLayouts.KEY_I, ModRole.PRIMARY),
        item(ShortcutCategory.TEXT_EDITING, "下划线", KeyboardLayouts.KEY_U, ModRole.PRIMARY),
        item(ShortcutCategory.TEXT_EDITING, "删除前一词", KeyboardLayouts.KEY_BACKSPACE, ModRole.PRIMARY),
        item(ShortcutCategory.TEXT_EDITING, "删除后一词", KeyboardLayouts.KEY_DELETE, ModRole.PRIMARY),
        item(ShortcutCategory.TEXT_EDITING, "剪切", KeyboardLayouts.KEY_DELETE, ModRole.SHIFT),
        item(ShortcutCategory.TEXT_EDITING, "向后删除", KeyboardLayouts.KEY_DELETE),
        item(ShortcutCategory.TEXT_EDITING, "删除前一字", KeyboardLayouts.KEY_BACKSPACE),
        // Navigation / editing keys.
        item(ShortcutCategory.NAVIGATION, "行首", KeyboardLayouts.KEY_HOME),
        item(ShortcutCategory.NAVIGATION, "行尾", KeyboardLayouts.KEY_END),
        item(ShortcutCategory.NAVIGATION, "文档开头", KeyboardLayouts.KEY_HOME, ModRole.PRIMARY),
        item(ShortcutCategory.NAVIGATION, "文档结尾", KeyboardLayouts.KEY_END, ModRole.PRIMARY),
        item(ShortcutCategory.NAVIGATION, "按词左移", KeyboardLayouts.KEY_LEFT, ModRole.PRIMARY),
        item(ShortcutCategory.NAVIGATION, "按词右移", KeyboardLayouts.KEY_RIGHT, ModRole.PRIMARY),
        item(ShortcutCategory.NAVIGATION, "查找下一个", KeyboardLayouts.KEY_F3),
        item(ShortcutCategory.NAVIGATION, "上翻页", KeyboardLayouts.KEY_PAGEUP),
        item(ShortcutCategory.NAVIGATION, "下翻页", KeyboardLayouts.KEY_PAGEDOWN),
        // Window / system.
        item(ShortcutCategory.WINDOW_SYSTEM, "切换应用", KeyboardLayouts.KEY_TAB, ModRole.ALT),
        item(ShortcutCategory.WINDOW_SYSTEM, "切换标签页/窗口", KeyboardLayouts.KEY_TAB, ModRole.PRIMARY),
        item(ShortcutCategory.WINDOW_SYSTEM, "关闭窗口", KeyboardLayouts.KEY_F4, ModRole.ALT),
        item(ShortcutCategory.WINDOW_SYSTEM, "任务管理器/强制退出", KeyboardLayouts.KEY_ESC, ModRole.PRIMARY, ModRole.SHIFT),
        item(ShortcutCategory.WINDOW_SYSTEM, "锁定屏幕", KeyboardLayouts.KEY_L, ModRole.SYSTEM),
        item(ShortcutCategory.WINDOW_SYSTEM, "显示桌面", KeyboardLayouts.KEY_D, ModRole.SYSTEM),
        item(ShortcutCategory.WINDOW_SYSTEM, "打开文件管理器", KeyboardLayouts.KEY_E, ModRole.SYSTEM),
        item(ShortcutCategory.WINDOW_SYSTEM, "运行", KeyboardLayouts.KEY_R, ModRole.SYSTEM),
        item(ShortcutCategory.WINDOW_SYSTEM, "打开设置", KeyboardLayouts.KEY_I, ModRole.SYSTEM),
        item(ShortcutCategory.WINDOW_SYSTEM, "任务视图", KeyboardLayouts.KEY_TAB, ModRole.SYSTEM),
        item(ShortcutCategory.WINDOW_SYSTEM, "表情符号", KeyboardLayouts.KEY_PERIOD, ModRole.SYSTEM),
        // Browser.
        item(ShortcutCategory.BROWSER, "刷新", KeyboardLayouts.KEY_F5),
        item(ShortcutCategory.BROWSER, "刷新", KeyboardLayouts.KEY_R, ModRole.PRIMARY),
        item(ShortcutCategory.BROWSER, "强制刷新", KeyboardLayouts.KEY_R, ModRole.PRIMARY, ModRole.SHIFT),
        item(ShortcutCategory.BROWSER, "后退", KeyboardLayouts.KEY_LEFT, ModRole.ALT),
        item(ShortcutCategory.BROWSER, "前进", KeyboardLayouts.KEY_RIGHT, ModRole.ALT),
        item(ShortcutCategory.BROWSER, "地址栏", KeyboardLayouts.KEY_L, ModRole.PRIMARY),
        item(ShortcutCategory.BROWSER, "新建标签页", KeyboardLayouts.KEY_T, ModRole.PRIMARY),
        item(ShortcutCategory.BROWSER, "关闭标签页", KeyboardLayouts.KEY_W, ModRole.PRIMARY),
        item(ShortcutCategory.BROWSER, "重新打开标签页", KeyboardLayouts.KEY_T, ModRole.PRIMARY, ModRole.SHIFT),
        item(ShortcutCategory.BROWSER, "无痕窗口", KeyboardLayouts.KEY_N, ModRole.PRIMARY, ModRole.SHIFT),
        item(ShortcutCategory.BROWSER, "关闭窗口", KeyboardLayouts.KEY_W, ModRole.PRIMARY, ModRole.SHIFT),
        item(ShortcutCategory.BROWSER, "添加书签", KeyboardLayouts.KEY_D, ModRole.PRIMARY),
        item(ShortcutCategory.BROWSER, "下载内容", KeyboardLayouts.KEY_J, ModRole.PRIMARY),
        item(ShortcutCategory.BROWSER, "查看源代码", KeyboardLayouts.KEY_U, ModRole.PRIMARY),
        item(ShortcutCategory.BROWSER, "放大", KeyboardLayouts.KEY_EQUAL, ModRole.PRIMARY),
        item(ShortcutCategory.BROWSER, "放大", KeyboardLayouts.KEY_EQUAL, ModRole.PRIMARY, ModRole.SHIFT),
        item(ShortcutCategory.BROWSER, "缩小", KeyboardLayouts.KEY_MINUS, ModRole.PRIMARY),
        item(ShortcutCategory.BROWSER, "重置缩放", KeyboardLayouts.KEY_0, ModRole.PRIMARY),
        item(ShortcutCategory.BROWSER, "全屏", KeyboardLayouts.KEY_F11),
        item(ShortcutCategory.BROWSER, "开发者工具", KeyboardLayouts.KEY_F12),
        item(ShortcutCategory.BROWSER, "开发者工具", KeyboardLayouts.KEY_I, ModRole.PRIMARY, ModRole.SHIFT),
        // Screenshots.
        item(ShortcutCategory.SCREENSHOT, "截图", KeyboardLayouts.KEY_PRINTSCREEN),
        item(ShortcutCategory.SCREENSHOT, "窗口截图", KeyboardLayouts.KEY_PRINTSCREEN, ModRole.ALT),
        item(ShortcutCategory.SCREENSHOT, "区域截图", KeyboardLayouts.KEY_S, ModRole.SYSTEM, ModRole.SHIFT),
        // Input method switch.
        item(ShortcutCategory.INPUT_METHOD, "切换输入法", KeyboardLayouts.KEY_SPACE, ModRole.SYSTEM),
        item(ShortcutCategory.INPUT_METHOD, "切换输入法", null, ModRole.PRIMARY, ModRole.SHIFT),
    )

    private val appleItems: List<ShortcutItem> = listOf(
        // Text editing.
        item(ShortcutCategory.TEXT_EDITING, "复制", KeyboardLayouts.KEY_C, ModRole.PRIMARY),
        item(ShortcutCategory.TEXT_EDITING, "粘贴", KeyboardLayouts.KEY_V, ModRole.PRIMARY),
        item(ShortcutCategory.TEXT_EDITING, "剪切", KeyboardLayouts.KEY_X, ModRole.PRIMARY),
        item(ShortcutCategory.TEXT_EDITING, "撤销", KeyboardLayouts.KEY_Z, ModRole.PRIMARY),
        item(ShortcutCategory.TEXT_EDITING, "重做", KeyboardLayouts.KEY_Z, ModRole.PRIMARY, ModRole.SHIFT),
        item(ShortcutCategory.TEXT_EDITING, "全选", KeyboardLayouts.KEY_A, ModRole.PRIMARY),
        item(ShortcutCategory.TEXT_EDITING, "保存", KeyboardLayouts.KEY_S, ModRole.PRIMARY),
        item(ShortcutCategory.TEXT_EDITING, "查找", KeyboardLayouts.KEY_F, ModRole.PRIMARY),
        item(ShortcutCategory.TEXT_EDITING, "打印", KeyboardLayouts.KEY_P, ModRole.PRIMARY),
        item(ShortcutCategory.TEXT_EDITING, "新建", KeyboardLayouts.KEY_N, ModRole.PRIMARY),
        item(ShortcutCategory.TEXT_EDITING, "打开", KeyboardLayouts.KEY_O, ModRole.PRIMARY),
        item(ShortcutCategory.TEXT_EDITING, "加粗", KeyboardLayouts.KEY_B, ModRole.PRIMARY),
        item(ShortcutCategory.TEXT_EDITING, "斜体", KeyboardLayouts.KEY_I, ModRole.PRIMARY),
        item(ShortcutCategory.TEXT_EDITING, "下划线", KeyboardLayouts.KEY_U, ModRole.PRIMARY),
        item(ShortcutCategory.TEXT_EDITING, "删除到行首", KeyboardLayouts.KEY_DELETE, ModRole.PRIMARY),
        item(ShortcutCategory.TEXT_EDITING, "删除到行尾/剪切", KeyboardLayouts.KEY_DELETE, ModRole.PRIMARY, ModRole.ALT),
        // Navigation / editing keys.
        item(ShortcutCategory.NAVIGATION, "行首", KeyboardLayouts.KEY_LEFT, ModRole.PRIMARY),
        item(ShortcutCategory.NAVIGATION, "行尾", KeyboardLayouts.KEY_RIGHT, ModRole.PRIMARY),
        item(ShortcutCategory.NAVIGATION, "文档开头", KeyboardLayouts.KEY_UP, ModRole.PRIMARY),
        item(ShortcutCategory.NAVIGATION, "文档结尾", KeyboardLayouts.KEY_DOWN, ModRole.PRIMARY),
        item(ShortcutCategory.NAVIGATION, "按词左移", KeyboardLayouts.KEY_LEFT, ModRole.ALT),
        item(ShortcutCategory.NAVIGATION, "按词右移", KeyboardLayouts.KEY_RIGHT, ModRole.ALT),
        item(ShortcutCategory.NAVIGATION, "查找下一个", KeyboardLayouts.KEY_G, ModRole.PRIMARY),
        item(ShortcutCategory.NAVIGATION, "上翻页", KeyboardLayouts.KEY_PAGEUP),
        item(ShortcutCategory.NAVIGATION, "下翻页", KeyboardLayouts.KEY_PAGEDOWN),
        // Window / system.
        item(ShortcutCategory.WINDOW_SYSTEM, "切换应用", KeyboardLayouts.KEY_TAB, ModRole.PRIMARY),
        item(ShortcutCategory.WINDOW_SYSTEM, "切换窗口", KeyboardLayouts.KEY_GRAVE, ModRole.PRIMARY),
        item(ShortcutCategory.WINDOW_SYSTEM, "退出应用", KeyboardLayouts.KEY_Q, ModRole.PRIMARY),
        item(ShortcutCategory.WINDOW_SYSTEM, "强制退出", KeyboardLayouts.KEY_ESC, ModRole.PRIMARY, ModRole.ALT),
        item(ShortcutCategory.WINDOW_SYSTEM, "锁定屏幕", KeyboardLayouts.KEY_Q, ModRole.PRIMARY, ModRole.CONTROL),
        item(ShortcutCategory.WINDOW_SYSTEM, "打开设置", KeyboardLayouts.KEY_COMMA, ModRole.PRIMARY),
        item(ShortcutCategory.WINDOW_SYSTEM, "表情符号", KeyboardLayouts.KEY_SPACE, ModRole.PRIMARY, ModRole.CONTROL),
        item(ShortcutCategory.WINDOW_SYSTEM, "调度中心/任务视图", KeyboardLayouts.KEY_UP, ModRole.CONTROL),
        item(ShortcutCategory.WINDOW_SYSTEM, "切换标签页", KeyboardLayouts.KEY_TAB, ModRole.CONTROL),
        item(ShortcutCategory.WINDOW_SYSTEM, "上一个标签页", KeyboardLayouts.KEY_TAB, ModRole.CONTROL, ModRole.SHIFT),
        // Browser.
        item(ShortcutCategory.BROWSER, "刷新", KeyboardLayouts.KEY_R, ModRole.PRIMARY),
        item(ShortcutCategory.BROWSER, "强制刷新", KeyboardLayouts.KEY_R, ModRole.PRIMARY, ModRole.SHIFT),
        item(ShortcutCategory.BROWSER, "后退", KeyboardLayouts.KEY_LBRACKET, ModRole.PRIMARY),
        item(ShortcutCategory.BROWSER, "前进", KeyboardLayouts.KEY_RBRACKET, ModRole.PRIMARY),
        item(ShortcutCategory.BROWSER, "地址栏", KeyboardLayouts.KEY_L, ModRole.PRIMARY),
        item(ShortcutCategory.BROWSER, "新建标签页", KeyboardLayouts.KEY_T, ModRole.PRIMARY),
        item(ShortcutCategory.BROWSER, "关闭标签页", KeyboardLayouts.KEY_W, ModRole.PRIMARY),
        item(ShortcutCategory.BROWSER, "重新打开标签页", KeyboardLayouts.KEY_T, ModRole.PRIMARY, ModRole.SHIFT),
        item(ShortcutCategory.BROWSER, "无痕窗口", KeyboardLayouts.KEY_N, ModRole.PRIMARY, ModRole.SHIFT),
        item(ShortcutCategory.BROWSER, "添加书签", KeyboardLayouts.KEY_D, ModRole.PRIMARY),
        item(ShortcutCategory.BROWSER, "查看源代码", KeyboardLayouts.KEY_U, ModRole.PRIMARY, ModRole.ALT),
        item(ShortcutCategory.BROWSER, "放大", KeyboardLayouts.KEY_EQUAL, ModRole.PRIMARY),
        item(ShortcutCategory.BROWSER, "缩小", KeyboardLayouts.KEY_MINUS, ModRole.PRIMARY),
        item(ShortcutCategory.BROWSER, "重置缩放", KeyboardLayouts.KEY_0, ModRole.PRIMARY),
        item(ShortcutCategory.BROWSER, "全屏", KeyboardLayouts.KEY_F, ModRole.PRIMARY, ModRole.CONTROL),
        item(ShortcutCategory.BROWSER, "开发者工具", KeyboardLayouts.KEY_I, ModRole.PRIMARY, ModRole.ALT),
        // Screenshots.
        item(ShortcutCategory.SCREENSHOT, "全屏截图", KeyboardLayouts.KEY_3, ModRole.PRIMARY, ModRole.SHIFT),
        item(ShortcutCategory.SCREENSHOT, "区域截图", KeyboardLayouts.KEY_4, ModRole.PRIMARY, ModRole.SHIFT),
        item(ShortcutCategory.SCREENSHOT, "截图/录屏", KeyboardLayouts.KEY_5, ModRole.PRIMARY, ModRole.SHIFT),
        // Input method switch.
        item(ShortcutCategory.INPUT_METHOD, "切换输入法", KeyboardLayouts.KEY_SPACE, ModRole.CONTROL),
    )

    fun itemsFor(style: KeyboardStyle): List<ShortcutItem> =
        if (style == KeyboardStyle.APPLE) appleItems else pcItems

    /** Hints shown on keycaps while the exact set of held modifiers is active. */
    fun hintMap(
        keyboardScheme: KeyboardScheme?,
        targetHostOs: TargetHostOs?,
        heldModifierKeys: Collection<Int>,
        autoTranslate: Boolean,
    ): Map<Int, String> {
        if (heldModifierKeys.isEmpty()) return emptyMap()
        val sourceStyle = keyboardSourceStyle(keyboardScheme, targetHostOs) ?: KeyboardStyle.PC
        val heldRoles = heldModifierKeys.mapNotNull { modifierRoleOf(it, sourceStyle) }.toSet()
        if (heldRoles.isEmpty()) return emptyMap()
        val result = LinkedHashMap<Int, String>()
        itemsFor(sourceStyle).forEach { item ->
            val keyCode = item.keyCode ?: return@forEach
            if (item.roles != heldRoles) return@forEach
            if (!result.containsKey(keyCode)) result[keyCode] = item.label
        }
        return result
    }

    /** Read-only overview groups, showing the translated result when it differs from the source combo. */
    fun overviewGroups(
        keyboardScheme: KeyboardScheme?,
        targetHostOs: TargetHostOs?,
        autoTranslate: Boolean,
    ): List<ShortcutOverviewGroup> {
        val sourceStyle = keyboardSourceStyle(keyboardScheme, targetHostOs) ?: KeyboardStyle.PC
        val targetStyle = keyboardTargetStyle(targetHostOs)
        val items = itemsFor(sourceStyle)
        return categories.mapNotNull { category ->
            val rows = items.filter { it.category == category }.map { item ->
                val sourceCombo = comboLabel(sourceStyle, item.roles, listOfNotNull(item.keyCode))
                val translation = translateShortcut(sourceStyle, targetHostOs, item.roles, item.keyCode, autoTranslate)
                val displayStyle = targetStyle ?: sourceStyle
                val translatedCombo = comboLabel(displayStyle, translation.outputRoles, translation.outputKeys)
                ShortcutOverviewRow(
                    combo = sourceCombo,
                    translatedCombo = translatedCombo.takeIf { targetStyle != null && it != sourceCombo },
                    description = item.label,
                )
            }
            rows.takeIf { it.isNotEmpty() }?.let { ShortcutOverviewGroup(category, it) }
        }
    }

    fun comboLabel(style: KeyboardStyle, roles: Set<ModRole>, keys: List<Int>): String {
        val parts = ArrayList<String>()
        parts += modifierLabels(style, roles)
        keys.forEach { parts += keyLegend(it) }
        return parts.joinToString(" + ")
    }

    private fun modifierLabels(style: KeyboardStyle, roles: Set<ModRole>): List<String> {
        val order = when (style) {
            KeyboardStyle.PC -> listOf(ModRole.PRIMARY, ModRole.ALT, ModRole.SHIFT, ModRole.SYSTEM, ModRole.CONTROL)
            KeyboardStyle.APPLE -> listOf(ModRole.CONTROL, ModRole.ALT, ModRole.SHIFT, ModRole.PRIMARY, ModRole.SYSTEM)
        }
        val names = order.filter { it in roles }.map { role ->
            when (style) {
                KeyboardStyle.PC -> when (role) {
                    ModRole.PRIMARY, ModRole.CONTROL -> "Ctrl"
                    ModRole.ALT -> "Alt"
                    ModRole.SHIFT -> "Shift"
                    ModRole.SYSTEM -> "Win"
                }
                KeyboardStyle.APPLE -> when (role) {
                    ModRole.PRIMARY, ModRole.SYSTEM -> "Command"
                    ModRole.ALT -> "Option"
                    ModRole.SHIFT -> "Shift"
                    ModRole.CONTROL -> "Control"
                }
            }
        }
        return names.distinct()
    }

    fun keyLegend(keyCode: Int): String = when (keyCode) {
        in KeyboardLayouts.KEY_A..KeyboardLayouts.KEY_Z ->
            ('A' + (keyCode - KeyboardLayouts.KEY_A)).toString()
        in KeyboardLayouts.KEY_1..KeyboardLayouts.KEY_9 ->
            ('1' + (keyCode - KeyboardLayouts.KEY_1)).toString()
        KeyboardLayouts.KEY_0 -> "0"
        in KeyboardLayouts.KEY_F1..KeyboardLayouts.KEY_F12 ->
            "F${keyCode - KeyboardLayouts.KEY_F1 + 1}"
        KeyboardLayouts.KEY_PRINTSCREEN -> "PrtSc"
        KeyboardLayouts.KEY_DELETE -> "Del"
        KeyboardLayouts.KEY_BACKSPACE -> "Backspace"
        KeyboardLayouts.KEY_ENTER -> "Enter"
        KeyboardLayouts.KEY_ESC -> "Esc"
        KeyboardLayouts.KEY_TAB -> "Tab"
        KeyboardLayouts.KEY_SPACE -> "Space"
        KeyboardLayouts.KEY_HOME -> "Home"
        KeyboardLayouts.KEY_END -> "End"
        KeyboardLayouts.KEY_PAGEUP -> "PgUp"
        KeyboardLayouts.KEY_PAGEDOWN -> "PgDn"
        KeyboardLayouts.KEY_LEFT -> "←"
        KeyboardLayouts.KEY_RIGHT -> "→"
        KeyboardLayouts.KEY_UP -> "↑"
        KeyboardLayouts.KEY_DOWN -> "↓"
        KeyboardLayouts.KEY_EQUAL -> "="
        KeyboardLayouts.KEY_MINUS -> "-"
        KeyboardLayouts.KEY_COMMA -> ","
        KeyboardLayouts.KEY_PERIOD -> "."
        KeyboardLayouts.KEY_LBRACKET -> "["
        KeyboardLayouts.KEY_RBRACKET -> "]"
        KeyboardLayouts.KEY_GRAVE -> "`"
        KeyboardLayouts.KEY_SLASH -> "/"
        else -> "0x%02X".format(keyCode)
    }
}
