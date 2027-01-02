package dev.arnv.bluke.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaGesturePolicyTest {
    private val config = MediaGestureConfig()

    @Test
    fun tapMapsToPlayPause() {
        val gesture = classifyMediaGesture(0f, 0f, 120, 1, config)
        assertEquals(MediaGesture.TAP, gesture)
        assertEquals(MediaAction.PLAY_PAUSE, mediaActionForGesture(gesture))
    }

    @Test
    fun swipesMapToSeekAndTrackActions() {
        assertEquals(MediaGesture.SWIPE_LEFT, classifyMediaGesture(-90f, 0f, 120, 1, config))
        assertEquals(MediaGesture.SWIPE_RIGHT, classifyMediaGesture(90f, 0f, 120, 1, config))
        assertEquals(MediaGesture.SWIPE_UP, classifyMediaGesture(0f, -90f, 120, 1, config))
        assertEquals(MediaGesture.SWIPE_DOWN, classifyMediaGesture(0f, 90f, 120, 1, config))
        assertEquals(MediaAction.REWIND, mediaActionForGesture(MediaGesture.SWIPE_LEFT))
        assertEquals(MediaAction.FAST_FORWARD, mediaActionForGesture(MediaGesture.SWIPE_RIGHT))
        assertEquals(MediaAction.NEXT, mediaActionForGesture(MediaGesture.SWIPE_UP))
        assertEquals(MediaAction.PREV, mediaActionForGesture(MediaGesture.SWIPE_DOWN))
    }

    @Test
    fun diagonalSwipeUsesDominantAxisOnly() {
        assertEquals(MediaGesture.SWIPE_LEFT, classifyMediaGesture(-90f, -30f, 100, 1, config))
        assertEquals(MediaGesture.SWIPE_DOWN, classifyMediaGesture(-30f, 90f, 100, 1, config))
        assertEquals(MediaGesture.SWIPE_UP, classifyMediaGesture(20f, -80f, 100, 1, config))
    }

    @Test
    fun slowOrSmallMovementDoesNotTriggerSwipe() {
        // 20dp in 120ms is below the 28dp swipe distance threshold.
        assertEquals(MediaGesture.NONE, classifyMediaGesture(-20f, 0f, 120, 1, config))
        // 90dp is a deliberate long drag (>= 1.5x threshold), so it still counts as a swipe.
        assertEquals(MediaGesture.SWIPE_LEFT, classifyMediaGesture(-90f, 0f, 600, 1, config))
        // 45dp slow drag also reaches the deliberate 42dp threshold.
        assertEquals(MediaGesture.SWIPE_LEFT, classifyMediaGesture(-45f, 0f, 600, 1, config))
        // A near-still slow hold stays a long press and is ignored.
        assertEquals(MediaGesture.LONG_PRESS, classifyMediaGesture(-10f, 0f, 600, 1, config))
        assertNull(mediaActionForGesture(MediaGesture.LONG_PRESS))
    }

    @Test
    fun longPressIsNotATap() {
        val gesture = classifyMediaGesture(0f, 0f, 600, 1, config)
        assertEquals(MediaGesture.LONG_PRESS, gesture)
        assertNull(mediaActionForGesture(gesture))
        // 300ms with no movement is neither a tap nor a long press.
        assertEquals(MediaGesture.NONE, classifyMediaGesture(0f, 0f, 300, 1, config))
    }

    @Test
    fun multiTouchIsRejected() {
        assertEquals(MediaGesture.MULTI_TOUCH, classifyMediaGesture(-120f, 0f, 100, 2, config))
        assertNull(mediaActionForGesture(MediaGesture.MULTI_TOUCH))
    }

    @Test
    fun sensitivityScalesThresholds() {
        assertEquals(MediaGesture.NONE, classifyMediaGesture(-20f, 0f, 120, 1, config))
        val sensitive = config.copy(sensitivity = 2f)
        assertEquals(MediaGesture.SWIPE_LEFT, classifyMediaGesture(-20f, 0f, 120, 1, sensitive))
    }

    @Test
    fun gestureLegendShowsCurrentPresetActionsAndMarksUnboundOnes() {
        val web = MediaDefaults.defaultProfiles().first { it.id == MediaDefaults.WEB_ID }
        val legend = mediaGestureLegend(web)
        assertTrue(legend.contains("单击 播放/暂停"))
        assertTrue(legend.contains("左滑 快退"))
        assertTrue(legend.contains("右滑 快进"))
        assertTrue(legend.contains("上滑 下一集"))
        assertTrue(legend.contains("下滑 上一集"))
        assertFalse(legend.contains("未绑定"))

        val shortVideo = MediaDefaults.defaultProfiles().first { it.id == MediaDefaults.SHORT_VIDEO_ID }
        val shortLegend = mediaGestureLegend(shortVideo)
        assertTrue(shortLegend.contains("上滑 下一个"))
        assertTrue(shortLegend.contains("下滑 上一个"))
        // 快手型：普通左右滑不发宏；长按本身即持续倍速（松开停止），长按住后可左右滑快退/快进，不混用。
        assertFalse(shortLegend.contains("左滑 快退"))
        assertTrue(shortLegend.contains("长按 倍速（松开停止）"))
        assertTrue(shortLegend.contains("长按后左/右滑 快退/快进"))
        val fanqie = MediaDefaults.defaultProfiles().first { it.id == MediaDefaults.FANQIE_DRAMA_ID }
        val fanqieLegend = mediaGestureLegend(fanqie)
        assertTrue(fanqieLegend.contains("长按 临时倍速"))
        assertTrue(fanqieLegend.contains("长按上滑 锁定倍速"))
        assertTrue(fanqieLegend.contains("长按下滑 取消倍速（仅已锁定时按）"))
        assertFalse(fanqieLegend.contains("长按后上/下滑 倍速"))

        // 通用/系统媒体（音乐）不显示上下条和快退快进，只显示单击播放/暂停。
        val system = MediaDefaults.defaultProfiles().first { it.id == MediaDefaults.SYSTEM_ID }
        val systemLegend = mediaGestureLegend(system)
        assertEquals("单击 播放/暂停", systemLegend)
        assertFalse(systemLegend.contains("上滑"))
        assertFalse(systemLegend.contains("下滑"))

        val blank = MediaProfile("blank", "空白场景", ProfileCategory.CUSTOM, false, emptyMap(), baseProfileId = null)
        assertTrue(mediaGestureLegend(blank).contains("未绑定"))

        // 主提示按场景能力动态显示。
        assertEquals("上滑 下一个 · 下滑 上一个 · 单击 播放/暂停", mediaGestureHint(shortVideo))
        assertEquals("上滑 下一个 · 下滑 上一个 · 单击 播放/暂停", mediaGestureHint(fanqie))
        assertEquals("上滑 下一集 · 下滑 上一集 · 单击 播放/暂停", mediaGestureHint(web))
        val keke = MediaDefaults.defaultProfiles().first { it.id == MediaDefaults.KEKE_SCRIPT_ID }
        assertEquals("上滑 下一集 · 下滑 上一集 · 单击 播放/暂停", mediaGestureHint(keke))
        assertEquals("单击 播放/暂停", mediaGestureHint(system))
        assertFalse(mediaGestureHint(system).contains("上滑"))
        assertFalse(mediaGestureHint(system).contains("下滑"))

        val tip = mediaPresetTip(web, isWebLike = true, gestureEnabled = true)
        assertTrue(tip.contains("先在主机点击视频画面或页面获取焦点"))
        assertTrue(tip.contains("手势："))
        assertTrue(tip.contains("未验证"))
        val shortTip = mediaPresetTip(shortVideo, isWebLike = false, gestureEnabled = false)
        assertTrue(shortTip.contains("需先把主机指针放到视频画面内"))
    }

    @Test
    fun shortVideoGestureMappingIsProfileSpecificAndNeverMixesMacros() {
        val kuaishou = MediaDefaults.defaultProfiles().first { it.id == MediaDefaults.SHORT_VIDEO_ID }
        val fanqie = MediaDefaults.defaultProfiles().first { it.id == MediaDefaults.FANQIE_DRAMA_ID }

        // 普通上下滑=切集，不按左键；普通左右滑不映射任何动作。
        assertEquals(MediaAction.NEXT, mediaActionForGesture(MediaGesture.SWIPE_UP, kuaishou))
        assertEquals(MediaAction.PREV, mediaActionForGesture(MediaGesture.SWIPE_DOWN, kuaishou))
        assertEquals(MediaAction.NEXT, mediaActionForGesture(MediaGesture.SWIPE_UP, fanqie))
        assertEquals(MediaAction.PREV, mediaActionForGesture(MediaGesture.SWIPE_DOWN, fanqie))
        assertNull(mediaActionForGesture(MediaGesture.SWIPE_LEFT, kuaishou))
        assertNull(mediaActionForGesture(MediaGesture.SWIPE_RIGHT, fanqie))

        // 快手型：长按本身=持续倍速（松开停止），长按后上下滑仍=倍速，左右=快退/快进。
        assertEquals(MediaAction.SPEED, mediaActionForGesture(MediaGesture.LONG_PRESS, kuaishou))
        assertEquals(MediaAction.SPEED, mediaActionForGesture(MediaGesture.LONG_PRESS_DRAG_UP, kuaishou))
        assertEquals(MediaAction.SPEED, mediaActionForGesture(MediaGesture.LONG_PRESS_DRAG_DOWN, kuaishou))
        assertEquals(MediaAction.REWIND, mediaActionForGesture(MediaGesture.LONG_PRESS_DRAG_LEFT, kuaishou))
        assertEquals(MediaAction.FAST_FORWARD, mediaActionForGesture(MediaGesture.LONG_PRESS_DRAG_RIGHT, kuaishou))

        // 番茄型长按=临时倍速，长按上滑=锁定，下滑=取消；不做左右进度，也不混入快手倍速。
        assertEquals(MediaAction.TEMP_SPEED, mediaActionForGesture(MediaGesture.LONG_PRESS, fanqie))
        assertEquals(MediaAction.LOCK_SPEED, mediaActionForGesture(MediaGesture.LONG_PRESS_DRAG_UP, fanqie))
        assertEquals(MediaAction.CANCEL_SPEED, mediaActionForGesture(MediaGesture.LONG_PRESS_DRAG_DOWN, fanqie))
        assertNull(mediaActionForGesture(MediaGesture.LONG_PRESS_DRAG_LEFT, fanqie))
        assertNull(mediaActionForGesture(MediaGesture.LONG_PRESS_DRAG_RIGHT, fanqie))

        assertEquals(MediaGesture.LONG_PRESS_DRAG_LEFT, classifyLongPressDrag(-60f, 5f, config))
        assertEquals(MediaGesture.LONG_PRESS_DRAG_UP, classifyLongPressDrag(5f, -60f, config))
        assertNull(classifyLongPressDrag(5f, 5f, config))
    }

    @Test
    fun blindShortSwipeUsesSpeedPrimaryAndDistanceAssistWithAdjustableThresholds() {
        // 速度为主：短距离但够快（10dp / 20ms = 500dp/s）即可上滑切下一个。
        assertEquals(MediaGesture.SWIPE_UP, classifyBlindShortSwipe(0f, -10f, 20, config))
        // 速度不够且距离短：不触发。
        assertEquals(MediaGesture.NONE, classifyBlindShortSwipe(0f, -10f, 200, config))
        // 行程辅助：慢但够长（40dp >= 32dp 辅助阈值）也可下滑切上一个。
        assertEquals(MediaGesture.SWIPE_DOWN, classifyBlindShortSwipe(0f, 40f, 500, config))
        // 极短拖动在死区内不误触。
        assertEquals(MediaGesture.NONE, classifyBlindShortSwipe(0f, -2f, 5, config))
        // 阈值可调：提高速度阈值并增大辅助行程后，10dp/20ms 不再触发。
        val strict = config.copy(
            blindSwipeMinVelocityDpPerSec = 1_200,
            blindSwipeMinDistanceDp = 60,
        )
        assertEquals(MediaGesture.NONE, classifyBlindShortSwipe(0f, -10f, 20, strict))
        assertEquals(MediaGesture.SWIPE_UP, classifyBlindShortSwipe(0f, -30f, 20, strict))
        // 普通左右滑不映射到短视频动作，避免混用长按宏。
        val kuaishou = MediaDefaults.defaultProfiles().first { it.id == MediaDefaults.SHORT_VIDEO_ID }
        assertEquals(MediaGesture.SWIPE_LEFT, classifyBlindShortSwipe(-12f, 0f, 10, config))
        assertNull(mediaActionForGesture(MediaGesture.SWIPE_LEFT, kuaishou))
    }

    @Test
    fun edgeSafeAreaExcludesSystemBackGestureEdges() {
        // 400x800 surface, 24px insets and 24px extra margin.
        assertTrue(isInGestureSafeArea(200f, 400f, 400f, 800f, 24f, 24f, 24f, 24f, 24f))
        assertFalse(isInGestureSafeArea(10f, 400f, 400f, 800f, 24f, 24f, 24f, 24f, 24f))
        assertFalse(isInGestureSafeArea(390f, 400f, 400f, 800f, 24f, 24f, 24f, 24f, 24f))
        assertFalse(isInGestureSafeArea(200f, 780f, 400f, 800f, 24f, 24f, 24f, 24f, 24f))
        // 50px from the bottom is inside after 24px inset + 24px margin (bottom limit 752).
        assertTrue(isInGestureSafeArea(200f, 750f, 400f, 800f, 24f, 24f, 24f, 24f, 24f))
    }
}
