package dev.arnv.bluke.ui

object TouchpadGesturePolicy {
    const val TAP_TIMEOUT_MILLIS = 250L
    const val TAP_SLOP_DP = 12f

    /** Hold time with little movement before a touch becomes a left-button drag. */
    const val LONG_PRESS_DRAG_MILLIS = 350L

    /** Minimum interval between pointer movement reports; float residuals keep small moves. */
    const val MOVE_REPORT_INTERVAL_MILLIS = 8L

    /** Minimum interval between touch indicator UI updates to avoid a recomposition per move. */
    const val TOUCH_INDICATOR_INTERVAL_MILLIS = 32L

    fun isTap(durationMillis: Long, distanceSquaredPx: Float, tapSlopPx: Float): Boolean =
        durationMillis in 0 until TAP_TIMEOUT_MILLIS &&
            distanceSquaredPx <= tapSlopPx * tapSlopPx
}

internal class MouseWheelScrollAccumulator(
    private val thresholdPx: Float,
    private val direction: Int = 1,
) {
    private var accumulatedY = 0f

    init {
        require(thresholdPx > 0f)
        require(direction == -1 || direction == 1)
    }

    fun add(deltaY: Float): Int {
        accumulatedY += deltaY
        var steps = 0
        while (accumulatedY <= -thresholdPx) {
            steps += direction
            accumulatedY += thresholdPx
        }
        while (accumulatedY >= thresholdPx) {
            steps -= direction
            accumulatedY -= thresholdPx
        }
        return steps
    }

    fun reset() {
        accumulatedY = 0f
    }

}
