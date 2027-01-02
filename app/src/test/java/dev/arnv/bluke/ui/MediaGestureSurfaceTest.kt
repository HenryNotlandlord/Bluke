package dev.arnv.bluke.ui

import android.os.Looper
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class MediaGestureSurfaceTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    private val webProfile = MediaDefaults.defaultProfiles().first { it.id == MediaDefaults.WEB_ID }
    private val shortProfile = MediaDefaults.defaultProfiles().first { it.id == MediaDefaults.SHORT_VIDEO_ID }
    private val fanqieProfile = MediaDefaults.defaultProfiles().first { it.id == MediaDefaults.FANQIE_DRAMA_ID }
    private val systemProfile = MediaDefaults.defaultProfiles().first { it.id == MediaDefaults.SYSTEM_ID }

    private class RecordingTransport : MediaTransport {
        val events = mutableListOf<String>()
        override fun sendConsumer(usageId: Int?) {
            events += if (usageId == null) "consumer:release" else "consumer:0x${usageId.toString(16)}"
        }
        override fun sendKey(keyCode: Int, isPress: Boolean) {
            events += "key:0x${keyCode.toString(16)}:${if (isPress) "down" else "up"}"
        }
        override fun sendWheel(steps: Int) {
            events += "wheel:$steps"
        }
        override fun sendMouseClick(isPress: Boolean) {
            events += "mouse:${if (isPress) "down" else "up"}"
        }
        override fun sendMouseDrag(dx: Int, dy: Int) {
            events += "drag:$dx:$dy"
        }
        override fun sendMouseMove(dx: Int, dy: Int) {
            events += "move:$dx:$dy"
        }
        override fun releaseAll() {
            // Reset is counted by the controller; not part of the key event stream.
        }
    }

    /** Run delayed coroutine releases (Handler.postDelayed) on the Robolectric main looper. */
    private fun idleMainLooper(millis: Long) {
        composeTestRule.mainClock.advanceTimeBy(millis)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis))
        composeTestRule.waitForIdle()
    }

    private fun assertTapEvents(events: List<String>, down: String, up: String) {
        assertEquals(listOf(down, up), events)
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
    fun enabledTapSendsPlayPauseTapWithShortHold() {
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
        assertEquals(listOf("key:0x2c:down"), transport.events)
        idleMainLooper(MediaActionController.DEFAULT_TAP_HOLD_MILLIS + 30)
        assertTapEvents(transport.events, "key:0x2c:down", "key:0x2c:up")
    }

    @Test
    fun enabledSwipeLeftSendsRewindHoldAndReleasesAfterHold() {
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
        idleMainLooper(MediaActionController.DEFAULT_GESTURE_HOLD_MILLIS + 30)
        assertEquals("key:0x50:up", transport.events.last())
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
        idleMainLooper(MediaActionController.DEFAULT_TAP_HOLD_MILLIS + 30)
        assertTapEvents(transport.events, "key:0x2c:down", "key:0x2c:up")
        assertEquals(0, underClicks)
        // Tap on the scrim title area (not pad, not exit): consumed, under button still gets nothing.
        composeTestRule.onNodeWithTag("media_gesture_overlay").performTouchInput {
            click(Offset(20f, 20f))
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

    @Test
    fun shortVideoBlindSwipeUpAndDownAutoLongPressAndSlideMacros() {
        val transport = RecordingTransport()
        composeTestRule.setContent {
            val scope = rememberCoroutineScope()
            val controller = remember {
                MediaActionController(transport, scope).also { it.setProfile(shortProfile) }
            }
            Box(Modifier.size(320.dp)) {
                MediaGestureOverlay(
                    profile = shortProfile,
                    config = MediaGestureConfig(sensitivity = 1f),
                    controller = controller,
                    triggerVibration = {},
                    onExit = {},
                )
            }
        }
        composeTestRule.onNodeWithTag("media_gesture_overlay_pad").performTouchInput {
            swipeUp(startY = bottom - 20f, endY = top + 20f, durationMillis = 100)
        }
        composeTestRule.waitForIdle()
        assertEquals("一次上滑先按住左键: ${transport.events}", "mouse:down", transport.events.firstOrNull())
        idleMainLooper(MediaDefaults.BLIND_HOLD_DEFAULT.toLong() + 100L)
        assertEquals(
            "一次上滑自动补长按后按可调相对行程上滑并归位: ${transport.events}",
            listOf(
                "mouse:down",
                "drag:0:-${MediaDefaults.BLIND_SWIPE_TRAVEL_DEFAULT}",
                "mouse:up",
                "move:0:${MediaDefaults.BLIND_SWIPE_TRAVEL_DEFAULT}",
            ),
            transport.events,
        )
        idleMainLooper(500)
        assertEquals("有界宏完成后不再多发", 4, transport.events.size)
        transport.events.clear()
        composeTestRule.onNodeWithTag("media_gesture_overlay_pad").performTouchInput {
            swipeDown(startY = top + 20f, endY = bottom - 20f, durationMillis = 100)
        }
        composeTestRule.waitForIdle()
        idleMainLooper(MediaDefaults.BLIND_HOLD_DEFAULT.toLong() + 100L)
        assertEquals(
            "一次下滑自动补长按后向下滑并归位: ${transport.events}",
            listOf(
                "mouse:down",
                "drag:0:${MediaDefaults.BLIND_SWIPE_TRAVEL_DEFAULT}",
                "mouse:up",
                "move:0:-${MediaDefaults.BLIND_SWIPE_TRAVEL_DEFAULT}",
            ),
            transport.events,
        )
    }

    @Test
    fun shortVideoTapSendsMouseClickAtCenterWithMinimumHold() {
        val transport = RecordingTransport()
        composeTestRule.setContent {
            val scope = rememberCoroutineScope()
            val controller = remember {
                MediaActionController(transport, scope).also { it.setProfile(shortProfile) }
            }
            Box(Modifier.size(320.dp)) {
                MediaGestureOverlay(
                    profile = shortProfile,
                    config = MediaGestureConfig(sensitivity = 1f),
                    controller = controller,
                    triggerVibration = {},
                    onExit = {},
                )
            }
        }
        composeTestRule.onNodeWithTag("media_gesture_overlay_pad").performClick()
        composeTestRule.waitForIdle()
        assertEquals(listOf("mouse:down"), transport.events)
        idleMainLooper(MediaActionController.DEFAULT_TAP_HOLD_MILLIS + 30)
        assertEquals(listOf("mouse:down", "mouse:up"), transport.events)
    }

    @Test
    fun singleLongSwipeWithManyMoveEventsTriggersOnlyOneAction() {
        val transport = RecordingTransport()
        composeTestRule.setContent {
            val scope = rememberCoroutineScope()
            val controller = remember {
                MediaActionController(transport, scope).also { it.setProfile(shortProfile) }
            }
            Box(Modifier.size(320.dp)) {
                MediaGestureOverlay(
                    profile = shortProfile,
                    config = MediaGestureConfig(sensitivity = 1f),
                    controller = controller,
                    triggerVibration = {},
                    onExit = {},
                )
            }
        }
        composeTestRule.onNodeWithTag("media_gesture_overlay_pad").performTouchInput {
            val start = center
            down(start)
            repeat(8) {
                advanceEventTime(16)
                moveBy(Offset(0f, -40f))
            }
            advanceEventTime(16)
            up()
        }
        composeTestRule.waitForIdle()
        idleMainLooper(MediaDefaults.BLIND_HOLD_DEFAULT.toLong() + 100L)
        assertEquals(
            "一次滑动只触发一次自动补长按宏: ${transport.events}",
            listOf(
                "mouse:down",
                "drag:0:-${MediaDefaults.BLIND_SWIPE_TRAVEL_DEFAULT}",
                "mouse:up",
                "move:0:${MediaDefaults.BLIND_SWIPE_TRAVEL_DEFAULT}",
            ),
            transport.events,
        )
    }

    @Test
    fun shortVideoPlainLeftRightSwipeSendsNothingToAvoidMacroMix() {
        val transport = RecordingTransport()
        composeTestRule.setContent {
            val scope = rememberCoroutineScope()
            val controller = remember {
                MediaActionController(transport, scope).also { it.setProfile(shortProfile) }
            }
            Box(Modifier.size(320.dp)) {
                MediaGestureOverlay(
                    profile = shortProfile,
                    config = MediaGestureConfig(sensitivity = 1f),
                    controller = controller,
                    triggerVibration = {},
                    onExit = {},
                )
            }
        }
        composeTestRule.onNodeWithTag("media_gesture_overlay_pad").performTouchInput {
            swipeLeft(startX = right - 20f, endX = left + 20f, durationMillis = 100)
        }
        composeTestRule.waitForIdle()
        assertTrue("普通左右滑不发任何键: ${transport.events}", transport.events.isEmpty())
        composeTestRule.onNodeWithTag("media_gesture_overlay_pad").performTouchInput {
            swipeRight(startX = left + 20f, endX = right - 20f, durationMillis = 100)
        }
        composeTestRule.waitForIdle()
        assertTrue("普通左右滑不发任何键: ${transport.events}", transport.events.isEmpty())
    }

    @Test
    fun kuaishouLongPressDragMapsToSeekMacroAndNeverSendsWheel() {
        val transport = RecordingTransport()
        composeTestRule.setContent {
            val scope = rememberCoroutineScope()
            val controller = remember {
                MediaActionController(transport, scope).also { it.setProfile(shortProfile) }
            }
            Box(Modifier.size(320.dp)) {
                MediaGestureOverlay(
                    profile = shortProfile,
                    config = MediaGestureConfig(sensitivity = 1f),
                    controller = controller,
                    triggerVibration = {},
                    onExit = {},
                )
            }
        }
        composeTestRule.onNodeWithTag("media_gesture_overlay_pad").performTouchInput {
            val start = center
            down(start)
            advanceEventTime(600)
            moveBy(Offset(-90f, 0f))
            advanceEventTime(16)
            moveBy(Offset(-60f, 0f))
            up()
        }
        composeTestRule.waitForIdle()
        assertEquals("长按后左滑应发鼠标宏而不是滚轮: ${transport.events}", "mouse:down", transport.events.firstOrNull())
        assertTrue(transport.events.none { it.startsWith("wheel") })
        idleMainLooper(MediaDefaults.BLIND_HOLD_DEFAULT.toLong() + 400L)
        assertEquals("events=${transport.events}", "mouse:up", transport.events[transport.events.size - 2])
        assertEquals(
            "events=${transport.events}",
            "move:${MediaDefaults.MACRO_STEP_DEFAULT * MediaDefaults.MACRO_STEPS_DEFAULT}:0",
            transport.events.last(),
        )
    }

    @Test
    fun fanqieLongPressReleaseRunsTempSpeedHoldMacroAndLockUnlocksCancel() {
        val transport = RecordingTransport()
        composeTestRule.setContent {
            val scope = rememberCoroutineScope()
            val controller = remember {
                MediaActionController(transport, scope).also { it.setProfile(fanqieProfile) }
            }
            Box(Modifier.size(320.dp)) {
                MediaGestureOverlay(
                    profile = fanqieProfile,
                    config = MediaGestureConfig(sensitivity = 1f),
                    controller = controller,
                    triggerVibration = {},
                    onExit = {},
                )
            }
        }
        // 长按不拖动后释放 = 临时2倍速：自动补长按后轻滑再释放，避免误判为左键单击。
        composeTestRule.onNodeWithTag("media_gesture_overlay_pad").performTouchInput {
            down(center)
            advanceEventTime(600)
            up()
        }
        composeTestRule.waitForIdle()
        assertEquals(listOf("mouse:down"), transport.events)
        idleMainLooper(MediaDefaults.TEMP_SPEED_HOLD_DEFAULT.toLong() + 100L)
        assertEquals(
            listOf(
                "mouse:down",
                "drag:0:-${MediaDefaults.TEMP_SPEED_STEP_Y}",
                "mouse:up",
                "move:0:${MediaDefaults.TEMP_SPEED_STEP_Y}",
            ),
            transport.events,
        )
        transport.events.clear()
        // 未锁定时长按下滑取消：不发左键，并给出仅已锁定时按的提示。
        composeTestRule.onNodeWithTag("media_gesture_overlay_pad").performTouchInput {
            down(center)
            advanceEventTime(600)
            moveBy(Offset(0f, 120f))
            advanceEventTime(16)
            up()
        }
        composeTestRule.waitForIdle()
        assertTrue("未锁定时取消倍速不应发鼠标键: ${transport.events}", transport.events.isEmpty())
        composeTestRule.onNodeWithText("倍速尚未锁定", substring = true).assertExists()
    }

    @Test
    fun shortVideoOverlayHintIsScenarioAwareAndLegendListsSeekCandidates() {
        val transport = RecordingTransport()
        composeTestRule.setContent {
            val scope = rememberCoroutineScope()
            val controller = remember {
                MediaActionController(transport, scope).also { it.setProfile(shortProfile) }
            }
            Box(Modifier.size(320.dp)) {
                MediaGestureOverlay(
                    profile = shortProfile,
                    config = MediaGestureConfig(sensitivity = 1f),
                    controller = controller,
                    triggerVibration = {},
                    onExit = {},
                )
            }
        }
        composeTestRule.onNodeWithText("上滑 下一个 · 下滑 上一个 · 单击 播放/暂停").assertExists()
        composeTestRule.onNodeWithText("鼠标动作前先把主机指针放到视频画面内").assertExists()
        composeTestRule.onNodeWithTag("media_gesture_help_toggle").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("长按后左/右滑 快退/快进", substring = true).assertExists()
        composeTestRule.onNodeWithText("长按 倍速（松开停止）", substring = true).assertExists()
    }

    @Test
    fun systemMediaOverlayHintShowsOnlyTapAndNoPrevNext() {
        val transport = RecordingTransport()
        composeTestRule.setContent {
            val scope = rememberCoroutineScope()
            val controller = remember {
                MediaActionController(transport, scope).also { it.setProfile(systemProfile) }
            }
            Box(Modifier.size(320.dp)) {
                MediaGestureOverlay(
                    profile = systemProfile,
                    config = MediaGestureConfig(sensitivity = 1f),
                    controller = controller,
                    triggerVibration = {},
                    onExit = {},
                )
            }
        }
        composeTestRule.onNodeWithText("单击 播放/暂停").assertExists()
        composeTestRule.onNodeWithText("上滑", substring = true).assertDoesNotExist()
        composeTestRule.onNodeWithText("下滑", substring = true).assertDoesNotExist()
        // 系统媒体手势上滑映射到下一曲仍是可用动作，但界面不显示上下条提示。
        composeTestRule.onNodeWithTag("media_gesture_overlay_pad").performTouchInput {
            swipeUp(startY = bottom - 20f, endY = top + 20f, durationMillis = 100)
        }
        composeTestRule.waitForIdle()
        assertEquals(listOf("consumer:0xb5"), transport.events)
    }

    @Test
    fun unboundGestureShowsLightHintInsteadOfSilentlySending() {
        val blank = dev.arnv.bluke.media.MediaProfile(
            id = "blank", name = "空白场景",
            category = dev.arnv.bluke.media.ProfileCategory.CUSTOM,
            builtIn = false, bindings = emptyMap(), baseProfileId = null,
        )
        val transport = RecordingTransport()
        composeTestRule.setContent {
            val scope = rememberCoroutineScope()
            val controller = remember {
                MediaActionController(transport, scope).also { it.setProfile(blank) }
            }
            Box(Modifier.size(320.dp)) {
                MediaGestureOverlay(
                    profile = blank,
                    config = MediaGestureConfig(sensitivity = 1f),
                    controller = controller,
                    triggerVibration = {},
                    onExit = {},
                )
            }
        }
        composeTestRule.onNodeWithTag("media_gesture_overlay_pad").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("当前场景未绑定：播放/暂停").assertExists()
        assertTrue("未绑定时不应发送任何按键: ${transport.events}", transport.events.isEmpty())
    }
}
