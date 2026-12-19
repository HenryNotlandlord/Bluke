package dev.arnv.bluke.ui

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Single-finger touchpad gesture: a short tap is a left click, movement is plain relative movement,
 * and holding still for [LONG_PRESS_MILLIS] presses the left button for a drag until release.
 * A quick second tap no longer starts a drag.
 */
internal class TouchpadTapDragGesture(
    private val scope: CoroutineScope,
    private val sendButton: (Byte) -> Unit,
    private val vibrate: (Long) -> Unit,
    private val longPressMillis: Long = TouchpadGesturePolicy.LONG_PRESS_DRAG_MILLIS,
) {
    companion object {
        const val LONG_PRESS_MILLIS = 350L
    }

    private var longPressJob: Job? = null
    private var down = false
    private var downX = 0f
    private var downY = 0f
    private var slopPx = 0f
    private var moved = false
    private var dragging = false

    fun down(timeMillis: Long, x: Float, y: Float, slopPx: Float = 0f) {
        cancel()
        down = true
        downX = x
        downY = y
        this.slopPx = slopPx
        moved = false
        dragging = false
        longPressJob = scope.launch {
            delay(longPressMillis)
            if (down && !moved && !dragging) {
                dragging = true
                sendButton(1)
                vibrate(20)
            }
        }
    }

    /** Call before sending a movement report. Returns true while the drag button is held. */
    fun move(x: Float, y: Float): Boolean {
        if (!down) return false
        if (dragging) return true
        if (!moved) {
            val dx = x - downX
            val dy = y - downY
            if (dx * dx + dy * dy > slopPx * slopPx) {
                moved = true
                longPressJob?.cancel()
                longPressJob = null
            }
        }
        return dragging
    }

    /**
     * Ends the gesture. Returns true when it was a tap (click sent) or a drag release (left
     * released); false when the finger only moved.
     */
    fun release(): Boolean {
        if (!down) return false
        down = false
        longPressJob?.cancel()
        longPressJob = null
        if (dragging) {
            dragging = false
            sendButton(0)
            vibrate(15)
            return true
        }
        if (!moved) {
            click()
            vibrate(15)
            return true
        }
        return false
    }

    fun cancel() {
        longPressJob?.cancel()
        longPressJob = null
        if (dragging) sendButton(0)
        dragging = false
        moved = false
        down = false
    }

    private fun click() {
        sendButton(1)
        sendButton(0)
    }
}
