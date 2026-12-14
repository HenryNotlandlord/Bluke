package dev.arnv.bluke.ui

object TouchpadGesturePolicy {
    const val TAP_TIMEOUT_MILLIS = 250L
    const val DOUBLE_TAP_TIMEOUT_MILLIS = 300L
    const val TAP_SLOP_DP = 12f

    fun isTap(durationMillis: Long, distanceSquaredPx: Float, tapSlopPx: Float): Boolean =
        durationMillis in 0 until TAP_TIMEOUT_MILLIS &&
            distanceSquaredPx <= tapSlopPx * tapSlopPx

    // Time eligibility only; the tap-drag sequencer also checks main's landing tolerance.
    fun isSecondTap(elapsedSinceReleaseMillis: Long): Boolean =
        elapsedSinceReleaseMillis in 0..DOUBLE_TAP_TIMEOUT_MILLIS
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
