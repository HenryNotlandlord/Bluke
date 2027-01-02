package dev.arnv.bluke.screencast

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CastControlTest {
    @Test
    fun audioOutputMapsThreeModes() {
        val receiver = CastAudioOutput.fromKey("receiver")
        assertTrue(receiver.capturesAudio)
        assertTrue(receiver.receiverPlays)
        assertTrue(receiver.mutesLocalMedia(sourceIsMicrophone = false))
        assertFalse(receiver.mutesLocalMedia(sourceIsMicrophone = true))

        val sender = CastAudioOutput.fromKey("sender")
        assertFalse(sender.capturesAudio)
        assertFalse(sender.receiverPlays)
        assertFalse(sender.mutesLocalMedia(false))

        val both = CastAudioOutput.fromKey("both")
        assertTrue(both.capturesAudio)
        assertTrue(both.receiverPlays)
        assertFalse(both.mutesLocalMedia(false))

        assertEquals(CastAudioOutput.RECEIVER, CastAudioOutput.fromKey(null))
        assertEquals(CastAudioOutput.RECEIVER, CastAudioOutput.fromKey("future-value"))
    }

    @Test
    fun dimPolicySavesOriginalOnceAndRestoresOnlyMatchingValues() {
        val first = CastDimPolicy.planEnable(
            existing = null,
            currentBrightness = 120,
            currentMode = CastDimPolicy.MODE_AUTOMATIC,
            requestedLevel = 7,
            pendingMarker = false,
        )
        assertTrue(first.saveOriginal)
        assertEquals(120, first.session.originalBrightness)
        assertEquals(CastDimPolicy.MODE_AUTOMATIC, first.session.originalMode)
        assertEquals(7, first.writeBrightness)
        assertEquals(CastDimPolicy.MODE_MANUAL, first.writeMode)

        val again = CastDimPolicy.planEnable(
            existing = first.session,
            currentBrightness = 7,
            currentMode = CastDimPolicy.MODE_MANUAL,
            requestedLevel = 9,
            pendingMarker = true,
        )
        assertFalse(again.saveOriginal)
        assertEquals(120, again.session.originalBrightness)
        assertEquals(CastDimPolicy.MODE_AUTOMATIC, again.session.originalMode)
        assertEquals(9, again.writeBrightness)

        val restored = CastDimPolicy.planRestore(
            session = again.session,
            currentBrightness = 9,
            currentMode = CastDimPolicy.MODE_MANUAL,
            pendingMarker = true,
        )
        assertEquals(120, restored.brightness)
        assertEquals(CastDimPolicy.MODE_AUTOMATIC, restored.mode)

        val changedByUser = CastDimPolicy.planRestore(
            session = again.session,
            currentBrightness = 80,
            currentMode = CastDimPolicy.MODE_MANUAL,
            pendingMarker = true,
        )
        assertNull(changedByUser.brightness)
        assertEquals(CastDimPolicy.MODE_AUTOMATIC, changedByUser.mode)

        val userSwitchedAuto = CastDimPolicy.planRestore(
            session = again.session,
            currentBrightness = 9,
            currentMode = CastDimPolicy.MODE_AUTOMATIC,
            pendingMarker = true,
        )
        assertEquals(120, userSwitchedAuto.brightness)
        assertNull(userSwitchedAuto.mode)
    }

    @Test
    fun dimPolicyClampsLevelAndHandlesMissingSession() {
        assertEquals(CastDimPolicy.MIN_BRIGHTNESS, CastDimPolicy.normalizeBrightness(1))
        assertEquals(CastDimPolicy.MAX_BRIGHTNESS, CastDimPolicy.normalizeBrightness(99))
        assertEquals(CastDimPolicy.DEFAULT_BRIGHTNESS, CastDimPolicy.normalizeBrightness(5))
        assertEquals(CastDimPolicy.MIN_BRIGHTNESS, CastDimPolicy.normalizeBrightness(-4))
        assertEquals(CastDimPolicy.DEFAULT_BRIGHTNESS, CastDimPolicy.normalizeBrightness(CastDimPolicy.DEFAULT_BRIGHTNESS))
        val empty = CastDimPolicy.planRestore(
            session = null,
            currentBrightness = 7,
            currentMode = CastDimPolicy.MODE_MANUAL,
            pendingMarker = true,
        )
        assertNull(empty.brightness)
        assertNull(empty.mode)
    }

    @Test
    fun matrixInverseRoundTrips() {
        val transform = CastViewState(rotationQuarterTurns = 1, scale = 2f, panX = 0.1f, panY = -0.05f)
        val matrix = CastViewport.imageMatrix(transform, 1000f, 600f, 1080f, 1920f)
        val inverse = matrix.invert()
        assertNotNull(inverse)
        val mapped = matrix.map(321f, 654f)
        val back = inverse!!.map(mapped[0], mapped[1])
        assertEquals(321f, back[0], 0.05f)
        assertEquals(654f, back[1], 0.05f)
        val identity = matrix.multiply(inverse)
        assertEquals(1f, identity.a, 0.001f)
        assertEquals(0f, identity.b, 0.001f)
        assertEquals(0f, identity.c, 0.001f)
        assertEquals(1f, identity.d, 0.001f)
        assertEquals(0f, identity.e, 0.01f)
        assertEquals(0f, identity.f, 0.01f)
    }

    @Test
    fun rotationCyclesAndFitMatrixKeepsAspect() {
        val state = CastViewState()
        assertEquals(1, state.rotatedClockwise().rotationQuarterTurns)
        assertEquals(2, state.rotatedClockwise().rotatedClockwise().rotationQuarterTurns)
        assertEquals(3, state.rotatedClockwise().rotatedClockwise().rotatedClockwise().rotationQuarterTurns)
        assertEquals(0, state.rotatedClockwise().rotatedClockwise().rotatedClockwise().rotatedClockwise().rotationQuarterTurns)
        assertEquals(3, CastViewState(rotationQuarterTurns = -1).normalized().rotationQuarterTurns)
        assertEquals(1f, CastViewState(scale = Float.NaN).normalized().scale)

        // 100x50 content rotated 90deg inside a 100x100 view: fit is 1, displayed box is 50x100.
        val matrix = CastViewport.imageMatrix(
            CastViewState(rotationQuarterTurns = 1),
            100f,
            100f,
            100f,
            50f,
        )
        val topLeft = matrix.map(0f, 0f)
        val bottomRight = matrix.map(100f, 50f)
        assertEquals(75f, topLeft[0], 0.01f)
        assertEquals(0f, topLeft[1], 0.01f)
        assertEquals(25f, bottomRight[0], 0.01f)
        assertEquals(100f, bottomRight[1], 0.01f)
    }

    @Test
    fun textureMatrixBaseFitRemovesStretch() {
        // Decoded 100x50 video is stretched to 100x100 by default; base fit should letterbox to 100x50.
        val matrix = CastViewport.textureMatrix(
            CastViewState(),
            100f,
            100f,
            100f,
            50f,
        )
        val topLeft = matrix.map(0f, 0f)
        val bottomRight = matrix.map(100f, 100f)
        assertEquals(0f, topLeft[0], 0.01f)
        assertEquals(25f, topLeft[1], 0.01f)
        assertEquals(100f, bottomRight[0], 0.01f)
        assertEquals(75f, bottomRight[1], 0.01f)
    }

    @Test
    fun panClampAndOneXNoPan() {
        val oneX = CastViewport.clamp(
            CastViewState(scale = 1f, panX = 0.4f, panY = -0.3f),
            viewW = 100f,
            viewH = 100f,
            contentW = 100f,
            contentH = 50f,
        )
        assertEquals(0f, oneX.panX, 0.0001f)
        assertEquals(0f, oneX.panY, 0.0001f)

        val twoX = CastViewport.clamp(
            CastViewState(scale = 2f, panX = 2f, panY = 2f),
            viewW = 100f,
            viewH = 100f,
            contentW = 100f,
            contentH = 50f,
        )
        assertEquals(0.5f, twoX.panX, 0.001f)
        assertEquals(0f, twoX.panY, 0.001f)
    }

    @Test
    fun gesturesClampScaleAndPan() {
        val zoomed = CastGestureMath.applyGesture(
            state = CastViewState(),
            zoomFactor = 2f,
            panDxPx = 0f,
            panDyPx = 0f,
            viewW = 100f,
            viewH = 100f,
            contentW = 100f,
            contentH = 100f,
        )
        assertEquals(2f, zoomed.scale, 0.001f)

        val maxed = CastGestureMath.applyGesture(
            state = zoomed,
            zoomFactor = 10f,
            panDxPx = 0f,
            panDyPx = 0f,
            viewW = 100f,
            viewH = 100f,
            contentW = 100f,
            contentH = 100f,
        )
        assertEquals(CastViewport.MAX_SCALE, maxed.scale, 0.001f)

        val panned = CastGestureMath.applyGesture(
            state = zoomed,
            zoomFactor = 1f,
            panDxPx = 20f,
            panDyPx = -10f,
            viewW = 100f,
            viewH = 100f,
            contentW = 100f,
            contentH = 100f,
        )
        assertEquals(0.2f, panned.panX, 0.001f)
        assertEquals(-0.1f, panned.panY, 0.001f)

        val backToOne = CastGestureMath.applyGesture(
            state = panned,
            zoomFactor = 0.1f,
            panDxPx = 50f,
            panDyPx = 50f,
            viewW = 100f,
            viewH = 100f,
            contentW = 100f,
            contentH = 100f,
        )
        assertEquals(1f, backToOne.scale, 0.001f)
        assertEquals(0f, backToOne.panX, 0.001f)
        assertEquals(0f, backToOne.panY, 0.001f)
    }
}
