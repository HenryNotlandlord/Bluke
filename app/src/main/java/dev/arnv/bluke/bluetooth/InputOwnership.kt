package dev.arnv.bluke.bluetooth

/** 输入归属标签：媒体、键盘、鼠标。释放时只松自己归属的按键。 */
enum class InputOwner {
    MEDIA,
    KEYBOARD,
    MOUSE,
}

/**
 * 按下注册表（键盘按键、修饰键、系统媒体键、鼠标按键）带归属标签。
 * 报告 1 固定 8 字节：修饰位图 + 保留位 + 6 个键码槽位。
 * 同一个键可同时被多个归属按住；只有所有归属都松开才从报告中移除。
 */
class InputOwnershipRegistry {
    private data class HeldKey(val keyCode: Int, val owners: MutableSet<InputOwner>)

    private val keys = mutableListOf<HeldKey>()
    /** 8 个修饰键位，每位保存哪些归属按住了该修饰键（位掩码）。 */
    private val modifierOwners = IntArray(8)
    private val mouseButtons = IntArray(InputOwner.entries.size)
    private var consumerUsage: Int = 0
    private var consumerOwner: InputOwner? = null

    fun pressKey(keyCode: Int, owner: InputOwner): Boolean {
        if (keyCode in 0xE0..0xE7) {
            val index = keyCode - 0xE0
            val bit = 1 shl owner.ordinal
            if (modifierOwners[index] and bit != 0) return false
            modifierOwners[index] = modifierOwners[index] or bit
            return true
        }
        if (keyCode !in 0x04..0xE7) return false
        val existing = keys.firstOrNull { it.keyCode == keyCode }
        if (existing != null) return existing.owners.add(owner)
        if (keys.size >= 6) return false
        keys += HeldKey(keyCode, mutableSetOf(owner))
        return true
    }

    fun releaseKey(keyCode: Int, owner: InputOwner): Boolean {
        if (keyCode in 0xE0..0xE7) {
            val index = keyCode - 0xE0
            val bit = 1 shl owner.ordinal
            if (modifierOwners[index] and bit == 0) return false
            modifierOwners[index] = modifierOwners[index] and bit.inv()
            return true
        }
        val existing = keys.firstOrNull { it.keyCode == keyCode } ?: return false
        if (!existing.owners.remove(owner)) return false
        if (existing.owners.isEmpty()) keys.remove(existing)
        return true
    }

    /** 只移除某个归属按住的按键、修饰键和鼠标按键；返回键盘报告是否变化。 */
    fun releaseOwner(owner: InputOwner): Boolean {
        var changed = false
        val iterator = keys.iterator()
        while (iterator.hasNext()) {
            val held = iterator.next()
            if (held.owners.remove(owner)) {
                changed = true
                if (held.owners.isEmpty()) iterator.remove()
            }
        }
        val bit = 1 shl owner.ordinal
        for (i in 0..7) {
            if (modifierOwners[i] and bit != 0) {
                modifierOwners[i] = modifierOwners[i] and bit.inv()
                changed = true
            }
        }
        if (mouseButtons[owner.ordinal] != 0) {
            mouseButtons[owner.ordinal] = 0
            changed = true
        }
        return changed
    }

    fun clear() {
        keys.clear()
        modifierOwners.fill(0)
        mouseButtons.fill(0)
        consumerUsage = 0
        consumerOwner = null
    }

    fun clearKeyboardAndMouse() {
        keys.clear()
        modifierOwners.fill(0)
        mouseButtons.fill(0)
    }

    /** 报告编号 1 的 8 字节键盘报告。 */
    fun keyboardReport(): ByteArray {
        val report = ByteArray(8)
        var modifiers = 0
        for (i in 0..7) {
            if (modifierOwners[i] != 0) modifiers = modifiers or (1 shl i)
        }
        report[0] = modifiers.toByte()
        report[1] = 0
        keys.take(6).forEachIndexed { index, held ->
            report[index + 2] = held.keyCode.toByte()
        }
        return report
    }

    fun activeModifiers(): Int = keyboardReport()[0].toInt() and 0xFF

    fun heldKeys(): List<Int> = keys.map { it.keyCode }

    fun ownersOfKey(keyCode: Int): Set<InputOwner> =
        keys.firstOrNull { it.keyCode == keyCode }?.owners?.toSet() ?: emptySet()

    fun modifierOwnersOf(modifierKeyCode: Int): Set<InputOwner> {
        if (modifierKeyCode !in 0xE0..0xE7) return emptySet()
        val mask = modifierOwners[modifierKeyCode - 0xE0]
        return InputOwner.entries.filter { mask and (1 shl it.ordinal) != 0 }.toSet()
    }

    fun setConsumer(usage: Int, owner: InputOwner) {
        consumerUsage = usage
        consumerOwner = owner
    }

    fun consumerUsage(): Int? = consumerUsage.takeIf { consumerOwner != null }

    fun consumerOwner(): InputOwner? = consumerOwner

    /** 只释放指定归属持有的系统媒体键；返回是否真的需要发送零报告。 */
    fun releaseConsumer(owner: InputOwner): Boolean {
        if (consumerOwner == owner) {
            consumerUsage = 0
            consumerOwner = null
            return true
        }
        return false
    }

    fun clearConsumer(): Boolean {
        if (consumerOwner == null && consumerUsage == 0) return false
        consumerUsage = 0
        consumerOwner = null
        return true
    }

    fun setMouseButtons(buttons: Int, owner: InputOwner) {
        mouseButtons[owner.ordinal] = buttons and 0xFF
    }

    fun mouseButtons(): Int = mouseButtons.fold(0) { acc, value -> acc or value }

    fun mouseButtons(owner: InputOwner): Int = mouseButtons[owner.ordinal]
}
