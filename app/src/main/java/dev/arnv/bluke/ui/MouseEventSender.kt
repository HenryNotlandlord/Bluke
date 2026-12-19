package dev.arnv.bluke.ui

import dev.arnv.bluke.bluetooth.BluetoothKeyboardManager
import dev.arnv.bluke.sound.MouseSoundButton
import dev.arnv.bluke.sound.MouseSoundPlayer

/**
 * One serialized mouse event path for the multi-function mouse and the embedded touchpad.
 * All reports reuse the existing 4-byte mouse HID report and the existing keyboard Shift key.
 */
class MouseEventSender(
    private val btManager: BluetoothKeyboardManager,
    private val soundPlayer: MouseSoundPlayer? = null,
) {
    companion object {
        const val LEFT = 0x01
        const val RIGHT = 0x02
        const val MIDDLE = 0x04
        const val BACK = 0x08
        const val FORWARD = 0x10
        private const val SHIFT_KEY = 0xE1

        /** Inverts the vertical wheel report so finger-up/down match the user's scroll direction. */
        private const val WHEEL_REPORT_SIGN = -1
    }

    private val lock = Any()
    private var buttons = 0

    fun move(dx: Int, dy: Int) {
        if (dx == 0 && dy == 0) return
        synchronized(lock) {
            var restX = dx
            var restY = dy
            while (restX != 0 || restY != 0) {
                val stepX = restX.coerceIn(-127, 127)
                val stepY = restY.coerceIn(-127, 127)
                btManager.sendMouseReport(buttons.toByte(), stepX.toByte(), stepY.toByte(), 0)
                restX -= stepX
                restY -= stepY
            }
        }
    }

    fun setButton(mask: Int, pressed: Boolean) {
        synchronized(lock) {
            val next = if (pressed) buttons or mask else buttons and mask.inv()
            if (next == buttons) return
            buttons = next
            btManager.sendMouseReport(buttons.toByte(), 0, 0, 0)
            soundForMask(mask)?.let { button ->
                if (mask == LEFT || mask == RIGHT || mask == MIDDLE) {
                    soundPlayer?.playButton(button, pressed)
                }
            }
        }
    }

    fun click(mask: Int) {
        synchronized(lock) {
            buttons = buttons or mask
            btManager.sendMouseReport(buttons.toByte(), 0, 0, 0)
            soundForMask(mask)?.let { if (mask == LEFT || mask == RIGHT || mask == MIDDLE) soundPlayer?.playButton(it, true) }
            buttons = buttons and mask.inv()
            btManager.sendMouseReport(buttons.toByte(), 0, 0, 0)
            soundForMask(mask)?.let { if (mask == LEFT || mask == RIGHT || mask == MIDDLE) soundPlayer?.playButton(it, false) }
        }
    }

    /**
     * Sends vertical wheel steps. Positive [steps] means one direction and negative the other;
     * the HID wheel byte is inverted here so every caller shares the same scroll direction.
     */
    fun wheel(steps: Int) {
        if (steps == 0) return
        synchronized(lock) {
            val direction = (if (steps > 0) 1 else -1) * WHEEL_REPORT_SIGN
            repeat(kotlin.math.abs(steps)) {
                btManager.sendMouseReport(buttons.toByte(), 0, 0, direction.toByte())
                soundPlayer?.playWheel(up = direction > 0)
            }
        }
    }

    /** Horizontal scroll uses Shift + vertical wheel on the existing reports (no HID change). */
    fun horizontalWheel(steps: Int) {
        if (steps == 0) return
        synchronized(lock) {
            val direction = if (steps > 0) 1 else -1
            btManager.sendKey(SHIFT_KEY, true)
            repeat(kotlin.math.abs(steps)) {
                btManager.sendMouseReport(buttons.toByte(), 0, 0, direction.toByte())
            }
            btManager.sendKey(SHIFT_KEY, false)
        }
    }

    fun releaseAll() {
        synchronized(lock) {
            buttons = 0
            btManager.sendMouseReport(0, 0, 0, 0)
        }
    }

    private fun soundForMask(mask: Int): MouseSoundButton? = when (mask) {
        RIGHT -> MouseSoundButton.RIGHT
        MIDDLE -> MouseSoundButton.MIDDLE
        LEFT -> MouseSoundButton.LEFT
        else -> null
    }
}
