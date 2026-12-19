package dev.arnv.bluke.ui

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TouchpadTapDragGestureTest {
    @Test
    fun shortTapClicksOnRelease() = runTest {
        val reports = mutableListOf<Byte>()
        val gesture = TouchpadTapDragGesture(this, reports::add, {})
        gesture.down(100, 20f, 20f, 12f)
        advanceTimeBy(100)
        assertTrue(reports.isEmpty())
        assertTrue(gesture.release())
        assertEquals(listOf<Byte>(1, 0), reports)
    }

    @Test
    fun movingFingerDoesNotClickOrPressLeft() = runTest {
        val reports = mutableListOf<Byte>()
        val gesture = TouchpadTapDragGesture(this, reports::add, {})
        gesture.down(100, 20f, 20f, 12f)
        assertFalse(gesture.move(35f, 20f))
        advanceTimeBy(500) // Movement cancels the long press.
        assertFalse(gesture.move(60f, 20f))
        assertFalse(gesture.release())
        assertTrue(reports.isEmpty())
    }

    @Test
    fun holdingStillStartsDragAfterThresholdAndReleasesOnUp() = runTest {
        val reports = mutableListOf<Byte>()
        val gesture = TouchpadTapDragGesture(this, reports::add, {})
        gesture.down(100, 20f, 20f, 12f)
        advanceTimeBy(349)
        runCurrent()
        assertTrue(reports.isEmpty())
        advanceTimeBy(1)
        runCurrent()
        assertEquals(listOf<Byte>(1), reports)
        assertTrue(gesture.move(24f, 24f))
        assertTrue(gesture.move(80f, 60f))
        assertEquals(listOf<Byte>(1), reports)
        assertTrue(gesture.release())
        assertEquals(listOf<Byte>(1, 0), reports)
    }

    @Test
    fun quickDoubleTapDoesNotEnterDrag() = runTest {
        val reports = mutableListOf<Byte>()
        val gesture = TouchpadTapDragGesture(this, reports::add, {})
        gesture.down(100, 20f, 20f, 12f)
        gesture.release()
        advanceTimeBy(100)
        gesture.down(200, 20f, 20f, 12f)
        assertFalse(gesture.move(35f, 20f))
        assertFalse(gesture.move(60f, 20f))
        assertFalse(gesture.release())
        assertEquals(listOf<Byte>(1, 0), reports)
    }

    @Test
    fun quickDoubleTapWithoutMovementSendsTwoClicks() = runTest {
        val reports = mutableListOf<Byte>()
        val gesture = TouchpadTapDragGesture(this, reports::add, {})
        gesture.down(100, 20f, 20f, 12f)
        assertTrue(gesture.release())
        advanceTimeBy(100)
        gesture.down(200, 20f, 20f, 12f)
        assertTrue(gesture.release())
        assertEquals(listOf<Byte>(1, 0, 1, 0), reports)
    }

    @Test
    fun cancellationReleasesActiveDragAndDropsPendingLongPress() = runTest {
        val reports = mutableListOf<Byte>()
        val gesture = TouchpadTapDragGesture(this, reports::add, {})
        gesture.down(100, 20f, 20f, 12f)
        advanceTimeBy(350)
        runCurrent()
        assertEquals(listOf<Byte>(1), reports)
        gesture.cancel()
        gesture.cancel()
        assertEquals(listOf<Byte>(1, 0), reports)
        assertFalse(gesture.move(40f, 40f))
        assertFalse(gesture.release())

        gesture.down(500, 20f, 20f, 12f)
        gesture.cancel()
        advanceTimeBy(1_000)
        assertEquals(listOf<Byte>(1, 0), reports)
    }
}
