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
        // 短视频已纳入快退/快进候选（未经真机验证），手势说明列出左右滑。
        assertTrue(shortLegend.contains("左滑 快退"))
        assertTrue(shortLegend.contains("右滑 快进"))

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
