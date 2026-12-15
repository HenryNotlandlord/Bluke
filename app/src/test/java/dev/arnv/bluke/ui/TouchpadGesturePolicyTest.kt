package dev.arnv.bluke.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TouchpadGesturePolicyTest {
    @Test
    fun tapAllowsNormalFingerMotionButRejectsLongPressOrDrag() {
        assertTrue(TouchpadGesturePolicy.isTap(120, distanceSquaredPx = 100f, tapSlopPx = 12f))
        assertFalse(TouchpadGesturePolicy.isTap(250, distanceSquaredPx = 0f, tapSlopPx = 12f))
        assertFalse(TouchpadGesturePolicy.isTap(120, distanceSquaredPx = 145f, tapSlopPx = 12f))
    }

    @Test
    fun secondTapTimeEligibilityIsBounded() {
        assertTrue(TouchpadGesturePolicy.isSecondTap(300))
        assertFalse(TouchpadGesturePolicy.isSecondTap(301))
        assertFalse(TouchpadGesturePolicy.isSecondTap(-1))
    }

    @Test
    fun timingHelperAcceptsAQuickSecondTap() {
        assertTrue(
            TouchpadGesturePolicy.isSecondTap(elapsedSinceReleaseMillis = 120)
        )
    }

    @Test
    fun mouseWheelEmitsOneUnitPerThresholdAndKeepsSubThresholdMotion() {
        val scroll = MouseWheelScrollAccumulator(thresholdPx = 16f)

        assertEquals(0, scroll.add(-10f))
        assertEquals(1, scroll.add(-6f))
        assertEquals(2, scroll.add(-32f))
        assertEquals(-1, scroll.add(16f))
    }

    @Test
    fun mouseWheelDirectionCanBeInverted() {
        val scroll = MouseWheelScrollAccumulator(thresholdPx = 16f, direction = -1)

        assertEquals(-1, scroll.add(-16f))
        assertEquals(1, scroll.add(16f))
    }
}
