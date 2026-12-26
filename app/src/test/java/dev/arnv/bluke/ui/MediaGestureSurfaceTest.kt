package dev.arnv.bluke.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.zIndex
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.unit.dp
import dev.arnv.bluke.media.MediaActionController
import dev.arnv.bluke.media.MediaDefaults
import dev.arnv.bluke.media.MediaGestureConfig
import dev.arnv.bluke.media.MediaTransport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class MediaGestureSurfaceTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    private val webProfile = MediaDefaults.defaultProfiles().first { it.id == MediaDefaults.WEB_ID }

    private class RecordingTransport : MediaTransport {
        val events = mutableListOf<String>()
        override fun sendConsumer(usageId: Int?) {
            events += if (usageId == null) "consumer:release" else "consumer:0x${usageId.toString(16)}"
        }
        override fun sendKey(keyCode: Int, isPress: Boolean) {
            events += "key:0x${keyCode.toString(16)}:${if (isPress) "down" else "up"}"
        }
        override fun releaseAll() {
            // Reset is counted by the controller; not part of the key event stream.
        }
    }

    @Test
    fun disabledGestureAreaDoesNotInterceptTouches() {
        val transport = RecordingTransport()
        var underClicks = 0
        composeTestRule.setContent {
            val scope = rememberCoroutineScope()
            val controller = remember {
                MediaActionController(transport, scope).also { it.setProfile(webProfile) }
            }
            Box(Modifier.size(320.dp)) {
                Box(
                    Modifier
                        .matchParentSize()
                        .testTag("under_button")
                        .clickable { underClicks++ },
                )
                MediaGestureSurface(
                    enabled = false,
                    config = MediaGestureConfig(),
                    profile = webProfile,
                    controller = controller,
                    triggerVibration = {},
                )
            }
        }
        composeTestRule.onNodeWithTag("under_button").performClick()
        assertEquals(1, underClicks)
        assertTrue(transport.events.isEmpty())
    }

    @Test
    fun enabledTapSendsPlayPauseTap() {
        val transport = RecordingTransport()
        composeTestRule.setContent {
            val scope = rememberCoroutineScope()
            val controller = remember {
                MediaActionController(transport, scope).also { it.setProfile(webProfile) }
            }
            Box(Modifier.size(320.dp)) {
                MediaGestureSurface(
                    enabled = true,
                    config = MediaGestureConfig(sensitivity = 1f),
                    profile = webProfile,
                    controller = controller,
                    triggerVibration = {},
                )
            }
        }
        composeTestRule.onNodeWithTag("media_gesture_surface").performClick()
        composeTestRule.waitForIdle()
        assertEquals(listOf("key:0x2c:down", "key:0x2c:up"), transport.events)
    }

    @Test
    fun enabledSwipeLeftSendsRewindHold() {
        val transport = RecordingTransport()
        composeTestRule.setContent {
            val scope = rememberCoroutineScope()
            val controller = remember {
                MediaActionController(transport, scope).also { it.setProfile(webProfile) }
            }
            Box(Modifier.size(320.dp)) {
                MediaGestureSurface(
                    enabled = true,
                    config = MediaGestureConfig(sensitivity = 1f),
                    profile = webProfile,
                    controller = controller,
                    triggerVibration = {},
                )
            }
        }
        composeTestRule.onNodeWithTag("media_gesture_surface").performTouchInput {
            // Start inside the 48dp fallback safe margin away from the system edge.
            swipeLeft(startX = right - 80f, endX = left + 80f, durationMillis = 100)
        }
        composeTestRule.waitForIdle()
        assertEquals("events=${transport.events}", "key:0x50:down", transport.events.firstOrNull())
    }

    @Test
    fun overlayBlocksUnderlyingButtonSendsGestureFromPadAndExitIsClickable() {
        val transport = RecordingTransport()
        var underClicks = 0
        var exits = 0
        composeTestRule.setContent {
            val scope = rememberCoroutineScope()
            val controller = remember {
                MediaActionController(transport, scope).also { it.setProfile(webProfile) }
            }
            Box(Modifier.size(320.dp)) {
                Box(
                    Modifier
                        .matchParentSize()
                        .testTag("under_button")
                        .clickable { underClicks++ },
                )
                MediaGestureOverlay(
                    profile = webProfile,
                    config = MediaGestureConfig(sensitivity = 1f),
                    controller = controller,
                    triggerVibration = {},
                    onExit = { exits++ },
                )
            }
        }
        // Tap in the pad: real gesture reaches pad and sends play/pause, under button gets nothing.
        composeTestRule.onNodeWithTag("media_gesture_overlay_pad").performClick()
        composeTestRule.waitForIdle()
        assertEquals(listOf("key:0x2c:down", "key:0x2c:up"), transport.events)
        assertEquals(0, underClicks)
        // Tap on the scrim title area (not pad, not exit): consumed, under button still gets nothing.
        composeTestRule.onNodeWithTag("media_gesture_overlay").performTouchInput {
            click(androidx.compose.ui.geometry.Offset(20f, 20f))
        }
        composeTestRule.waitForIdle()
        assertEquals(0, underClicks)
        // Exit button is above overlay and stays clickable.
        composeTestRule.onNodeWithTag("media_gesture_exit_btn").performClick()
        composeTestRule.waitForIdle()
        assertEquals(1, exits)
    }

    @Test
    fun controlButtonAboveGestureLayerReceivesClickWithoutSendingPlay() {
        val transport = RecordingTransport()
        var buttonClicks = 0
        composeTestRule.setContent {
            val scope = rememberCoroutineScope()
            val controller = remember {
                MediaActionController(transport, scope).also { it.setProfile(webProfile) }
            }
            Box(Modifier.size(320.dp)) {
                // Same stacking as the media panel: gesture surface below, controls above.
                MediaGestureSurface(
                    enabled = true,
                    config = MediaGestureConfig(sensitivity = 1f),
                    profile = webProfile,
                    controller = controller,
                    triggerVibration = {},
                    modifier = Modifier.zIndex(0f),
                )
                Box(
                    Modifier
                        .matchParentSize()
                        .zIndex(1f)
                        .testTag("control_above")
                        .clickable { buttonClicks++ },
                )
            }
        }
        composeTestRule.onNodeWithTag("control_above").performClick()
        composeTestRule.waitForIdle()
        assertEquals(1, buttonClicks)
        assertTrue("按钮点击不应触发手势播放: ${transport.events}", transport.events.isEmpty())
    }
}
