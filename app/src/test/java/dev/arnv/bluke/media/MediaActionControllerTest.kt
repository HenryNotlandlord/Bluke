package dev.arnv.bluke.media

import dev.arnv.bluke.ui.KeyboardLayouts
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MediaActionControllerTest {
    private class RecordingTransport : MediaTransport {
        val events = mutableListOf<String>()
        var releaseAllCount = 0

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
            releaseAllCount++
        }
    }

    private fun profile(id: String = MediaDefaults.WEB_ID) =
        MediaDefaults.defaultProfiles().first { it.id == id }

    private fun customProfile(binding: ActionBinding, action: MediaAction = MediaAction.REWIND) =
        MediaProfile(
            id = "test",
            name = "测试预设",
            category = ProfileCategory.CUSTOM,
            builtIn = false,
            bindings = MediaAction.entries.associateWith {
                if (it == action) binding else ActionBinding()
            },
        )

    @Test
    fun kekeScriptActionsSendPlainFKeysAndLogReport1WithZeroModifiers() = runTest {
        MediaSendLog.clear()
        val transport = RecordingTransport()
        val controller = MediaActionController(transport, this)
        controller.setProfile(profile(MediaDefaults.KEKE_SCRIPT_ID))
        transport.events.clear()

        val expected = listOf(
            MediaAction.SOURCE_SWITCH to 0x3D,
            MediaAction.SPEED to 0x3F,
            MediaAction.PREV to 0x40,
            MediaAction.NEXT to 0x41,
            MediaAction.PLAY_PAUSE to 0x42,
            MediaAction.REWIND to 0x43,
            MediaAction.FAST_FORWARD to 0x44,
            MediaAction.VIDEO_FULLSCREEN to 0x45,
        )
        expected.forEach { (action, keyCode) ->
            transport.events.clear()
            assertTrue(controller.onActionDown(action, source = "按钮"))
            assertEquals(
                "先按下，至少保持短按时长再释放",
                listOf("key:0x${keyCode.toString(16)}:down"),
                transport.events,
            )
            advanceTimeBy(MediaActionController.DEFAULT_TAP_HOLD_MILLIS)
            runCurrent()
            assertEquals(
                listOf("key:0x${keyCode.toString(16)}:down", "key:0x${keyCode.toString(16)}:up"),
                transport.events,
            )
            controller.onActionUp(action)
        }
        val logs = MediaSendLog.snapshot()
        assertTrue(logs.any { it.contains("来源=按钮") && it.contains("预设=可可影视脚本") })
        assertTrue(logs.any { it.contains("动作=prev") && it.contains("报告1") && it.contains("键码=0x40") && it.contains("修饰位图=0x00") })
        assertTrue(logs.none { it.contains("键码=0x46") })
        MediaSendLog.clear()
    }

    @Test
    fun holdNativePressesOnceAndReleasesOnUp() = runTest {
        val transport = RecordingTransport()
        val controller = MediaActionController(transport, this)
        controller.setProfile(profile())
        assertTrue(controller.onActionDown(MediaAction.REWIND))
        assertEquals(listOf("key:0x50:down"), transport.events)
        controller.onActionUp(MediaAction.REWIND)
        assertEquals(listOf("key:0x50:down", "key:0x50:up"), transport.events)
    }

    @Test
    fun keyTapSendsOneTapAndDoesNotRepeatWhileHeld() = runTest {
        val transport = RecordingTransport()
        val controller = MediaActionController(transport, this)
        controller.setProfile(profile(MediaDefaults.WEB_ID))
        assertTrue(controller.onActionDown(MediaAction.PLAY_PAUSE))
        assertEquals(listOf("key:0x2c:down"), transport.events)
        advanceTimeBy(MediaActionController.DEFAULT_TAP_HOLD_MILLIS)
        runCurrent()
        assertEquals(listOf("key:0x2c:down", "key:0x2c:up"), transport.events)
        advanceTimeBy(500)
        runCurrent()
        controller.onActionUp(MediaAction.PLAY_PAUSE)
        assertEquals(listOf("key:0x2c:down", "key:0x2c:up"), transport.events)
    }

    @Test
    fun pulseRepeatSendsPeriodicPulsesAndStopsOnUp() = runTest {
        val transport = RecordingTransport()
        val controller = MediaActionController(transport, this)
        controller.setProfile(
            customProfile(
                ActionBinding(
                    channel = MediaChannel.PULSE_REPEAT,
                    keyCode = KeyboardLayouts.KEY_J,
                    repeatIntervalMs = 80,
                ),
            ),
        )
        assertTrue(controller.onActionDown(MediaAction.REWIND))
        runCurrent()
        assertEquals(listOf("key:0xd:down"), transport.events)
        advanceTimeBy(12)
        runCurrent()
        assertEquals(listOf("key:0xd:down", "key:0xd:up"), transport.events)
        advanceTimeBy(68)
        runCurrent()
        assertEquals(listOf("key:0xd:down", "key:0xd:up", "key:0xd:down"), transport.events)
        advanceTimeBy(12)
        runCurrent()
        assertEquals(
            listOf("key:0xd:down", "key:0xd:up", "key:0xd:down", "key:0xd:up"),
            transport.events,
        )
        controller.onActionUp(MediaAction.REWIND)
        val afterUp = transport.events.size
        advanceTimeBy(500)
        runCurrent()
        assertEquals(afterUp, transport.events.size)
    }

    @Test
    fun startingNewActionReleasesPreviousActionFirst() = runTest {
        val transport = RecordingTransport()
        val controller = MediaActionController(transport, this)
        controller.setProfile(profile())
        controller.onActionDown(MediaAction.REWIND)
        assertTrue(controller.onActionDown(MediaAction.FAST_FORWARD))
        assertEquals(
            listOf("key:0x50:down", "key:0x50:up", "key:0x4f:down"),
            transport.events,
        )
        controller.onActionUp(MediaAction.REWIND)
        assertEquals(3, transport.events.size)
        controller.onActionUp(MediaAction.FAST_FORWARD)
        assertEquals("key:0x4f:up", transport.events.last())
    }

    @Test
    fun comboOrderIsModifiersDownMainDownMainUpModifiersUp() = runTest {
        val transport = RecordingTransport()
        val controller = MediaActionController(transport, this)
        controller.setProfile(
            customProfile(
                ActionBinding(
                    channel = MediaChannel.COMBO,
                    keyCode = KeyboardLayouts.KEY_J,
                    modifiers = listOf(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.MOD_LSHIFT),
                ),
            ),
        )
        assertTrue(controller.onActionDown(MediaAction.REWIND))
        assertEquals(
            listOf("key:0xe0:down", "key:0xe1:down", "key:0xd:down"),
            transport.events,
        )
        controller.onActionUp(MediaAction.REWIND)
        assertEquals(
            listOf(
                "key:0xe0:down", "key:0xe1:down", "key:0xd:down",
                "key:0xd:up", "key:0xe1:up", "key:0xe0:up",
            ),
            transport.events,
        )
    }

    @Test
    fun comboPulseKeepsModifiersHeldAndReleasesOnlyHeldParts() = runTest {
        val transport = RecordingTransport()
        val controller = MediaActionController(transport, this)
        controller.setProfile(
            customProfile(
                ActionBinding(
                    channel = MediaChannel.COMBO,
                    keyCode = KeyboardLayouts.KEY_J,
                    modifiers = listOf(KeyboardLayouts.MOD_LCTRL),
                    comboPulse = true,
                    repeatIntervalMs = 80,
                ),
            ),
        )
        controller.onActionDown(MediaAction.REWIND)
        runCurrent()
        assertEquals(listOf("key:0xe0:down", "key:0xd:down"), transport.events)
        advanceTimeBy(12)
        runCurrent()
        assertEquals(listOf("key:0xe0:down", "key:0xd:down", "key:0xd:up"), transport.events)
        advanceTimeBy(68)
        runCurrent()
        assertEquals("key:0xd:down", transport.events.last())
        controller.onActionUp(MediaAction.REWIND)
        assertEquals("key:0xd:up", transport.events[transport.events.size - 2])
        assertEquals("key:0xe0:up", transport.events.last())
        val afterUp = transport.events.size
        advanceTimeBy(400)
        runCurrent()
        assertEquals(afterUp, transport.events.size)
    }

    @Test
    fun unboundActionSendsNothingForButtonsAndGestures() = runTest {
        val transport = RecordingTransport()
        val controller = MediaActionController(transport, this)
        controller.setProfile(customProfile(ActionBinding()))
        assertFalse(controller.canSend(MediaAction.REWIND))
        assertFalse(controller.onActionDown(MediaAction.REWIND))
        assertFalse(controller.onGestureAction(MediaAction.REWIND))
        assertFalse(controller.onGestureAction(MediaAction.SOURCE_SWITCH))
        assertTrue(transport.events.isEmpty())
    }

    @Test
    fun forceShowAllUsesFixedFallbackWithoutProbing() = runTest {
        val transport = RecordingTransport()
        val controller = MediaActionController(transport, this)
        controller.setProfile(profile(MediaDefaults.SYSTEM_ID))
        controller.setForceShowAll(true)
        assertTrue(controller.canSend(MediaAction.NEXT))
        // 场景能力矩阵之外的动作即使强制显示全部也不发送（音乐不发送快退/换源）。
        assertFalse(controller.canSend(MediaAction.REWIND))
        assertFalse(controller.onActionDown(MediaAction.REWIND))
        assertFalse(controller.onActionDown(MediaAction.SOURCE_SWITCH))
        assertTrue(transport.events.isEmpty())
        // 自定义空白预设开启强制显示时使用固定兜底。
        val blank = MediaProfile("blank", "空白场景", ProfileCategory.CUSTOM, false, emptyMap(), baseProfileId = null)
        controller.setProfile(blank)
        assertTrue(controller.onActionDown(MediaAction.REWIND))
        assertEquals(listOf("key:0x50:down"), transport.events)
        controller.onActionUp(MediaAction.REWIND)
        transport.events.clear()
        assertTrue(controller.onActionDown(MediaAction.SOURCE_SWITCH))
        assertEquals(listOf("key:0x3d:down"), transport.events)
        advanceTimeBy(MediaActionController.DEFAULT_TAP_HOLD_MILLIS)
        runCurrent()
        assertEquals(listOf("key:0x3d:down", "key:0x3d:up"), transport.events)
    }

    @Test
    fun watchdogDefaultsToFiveSecondsAndReleasesOnlyViaTransportReleaseAll() = runTest {
        val transport = RecordingTransport()
        val controller = MediaActionController(transport, this)
        assertEquals(5_000L, MediaActionController.DEFAULT_WATCHDOG_MILLIS)
        controller.setProfile(profile())
        transport.releaseAllCount = 0
        controller.onActionDown(MediaAction.REWIND)
        advanceTimeBy(4_999)
        runCurrent()
        assertEquals(listOf("key:0x50:down"), transport.events)
        advanceTimeBy(1)
        runCurrent()
        assertEquals("key:0x50:up", transport.events[1])
        assertEquals(1, transport.releaseAllCount)
        controller.onActionUp(MediaAction.REWIND)
        assertEquals(2, transport.events.size)
    }

    @Test
    fun watchdogIsAdjustableBetweenThreeAndFifteenSeconds() = runTest {
        val transport = RecordingTransport()
        val controller = MediaActionController(transport, this, watchdogMillis = 1_000L)
        // Clamped to the minimum of 3 seconds.
        controller.setProfile(profile())
        transport.releaseAllCount = 0
        controller.onActionDown(MediaAction.REWIND)
        advanceTimeBy(2_999)
        runCurrent()
        assertEquals(listOf("key:0x50:down"), transport.events)
        advanceTimeBy(1)
        runCurrent()
        assertEquals("key:0x50:up", transport.events[1])
    }

    @Test
    fun testBindingSendsCandidateWithoutChangingSavedProfile() = runTest {
        MediaSendLog.clear()
        val transport = RecordingTransport()
        val controller = MediaActionController(transport, this)
        val web = profile(MediaDefaults.WEB_ID)
        controller.setProfile(web)
        transport.events.clear()
        val candidate = MediaDefaults.candidatesFor(MediaAction.PREV, web).first()
        assertTrue(controller.testBinding(MediaAction.PREV, candidate, source = "测试"))
        assertEquals(listOf("key:0x40:down"), transport.events)
        advanceTimeBy(MediaActionController.DEFAULT_TAP_HOLD_MILLIS)
        runCurrent()
        assertEquals(listOf("key:0x40:down", "key:0x40:up"), transport.events)
        assertEquals(KeyboardLayouts.KEY_LBRACKET, controller.currentProfile().binding(MediaAction.PREV).keyCode)
        assertTrue(MediaSendLog.snapshot().any { it.contains("来源=测试") && it.contains("动作=prev") && it.contains("键码=0x40") })
        MediaSendLog.clear()
    }

    @Test
    fun releaseAllCancelsRepeatAndCallsMediaOnlyTransportReset() = runTest {
        val transport = RecordingTransport()
        val controller = MediaActionController(transport, this)
        controller.setProfile(
            customProfile(
                ActionBinding(
                    channel = MediaChannel.PULSE_REPEAT,
                    keyCode = KeyboardLayouts.KEY_J,
                    repeatIntervalMs = 80,
                ),
            ),
        )
        transport.releaseAllCount = 0
        transport.events.clear()
        controller.onActionDown(MediaAction.REWIND)
        runCurrent()
        controller.releaseAll()
        assertEquals(1, transport.releaseAllCount)
        assertEquals("key:0xd:up", transport.events.last())
        val after = transport.events.size
        advanceTimeBy(500)
        runCurrent()
        assertEquals(after, transport.events.size)
    }

    @Test
    fun switchingProfileReleasesActiveActionAndResetsMediaState() = runTest {
        val transport = RecordingTransport()
        val controller = MediaActionController(transport, this)
        controller.setProfile(profile(MediaDefaults.KEKE_SCRIPT_ID))
        transport.releaseAllCount = 0
        transport.events.clear()
        controller.onActionDown(MediaAction.REWIND)
        controller.setProfile(profile(MediaDefaults.WEB_ID))
        assertEquals("key:0x43:up", transport.events.last())
        assertEquals(1, transport.releaseAllCount)
        controller.onActionUp(MediaAction.REWIND)
        assertEquals(1, transport.releaseAllCount)
    }

    @Test
    fun gestureActionReleasesAfterBoundedHold() = runTest {
        val transport = RecordingTransport()
        val controller = MediaActionController(transport, this, gestureHoldMillis = 450L)
        controller.setProfile(profile())
        assertTrue(controller.onGestureAction(MediaAction.REWIND))
        assertEquals(listOf("key:0x50:down"), transport.events)
        advanceTimeBy(450)
        runCurrent()
        assertEquals(listOf("key:0x50:down", "key:0x50:up"), transport.events)
    }

    @Test
    fun consumerGestureSendsUsageThenReleases() = runTest {
        val transport = RecordingTransport()
        val controller = MediaActionController(transport, this)
        controller.setProfile(profile(MediaDefaults.SYSTEM_ID))
        assertTrue(controller.onGestureAction(MediaAction.PLAY_PAUSE))
        assertEquals(listOf("consumer:0xcd"), transport.events)
        advanceTimeBy(MediaActionController.CONSUMER_GESTURE_HOLD_MILLIS)
        runCurrent()
        assertEquals(listOf("consumer:0xcd", "consumer:release"), transport.events)
    }

    @Test
    fun shortVideoDefaultsAreMousePlayPauseAndAutoLongPressSlideMacros() = runTest {
        MediaSendLog.clear()
        val transport = RecordingTransport()
        val controller = MediaActionController(transport, this)
        controller.setProfile(profile(MediaDefaults.SHORT_VIDEO_ID))

        // 播放/暂停默认：鼠标左键，报告 2，按下保持至少 45 毫秒后抬起。
        assertTrue(controller.onActionDown(MediaAction.PLAY_PAUSE, source = "按钮"))
        assertEquals(listOf("mouse:down"), transport.events)
        advanceTimeBy(MediaActionController.DEFAULT_TAP_HOLD_MILLIS)
        runCurrent()
        assertEquals(listOf("mouse:down", "mouse:up"), transport.events)
        assertTrue(
            MediaSendLog.snapshot().any {
                it.contains("动作=play_pause") && it.contains("报告2") && it.contains("鼠标左键") &&
                    it.contains("短按保持=45毫秒")
            },
        )
        transport.events.clear()
        controller.onActionUp(MediaAction.PLAY_PAUSE)

        // 下一个默认：自动补长按 1100 毫秒，再连续 6 步上滑（每步 -4），最后释放并把鼠标归位。
        assertTrue(controller.onActionDown(MediaAction.NEXT, source = "按钮"))
        runCurrent()
        assertEquals(listOf("mouse:down"), transport.events)
        advanceTimeBy(MediaDefaults.AUTO_LONG_PRESS_DEFAULT.toLong() - 1)
        runCurrent()
        assertEquals("补长按未满前不应拖动: ${transport.events}", listOf("mouse:down"), transport.events)
        advanceTimeBy(1)
        runCurrent()
        assertEquals(listOf("mouse:down", "drag:0:-${MediaDefaults.MACRO_STEP_DEFAULT}"), transport.events)
        advanceTimeBy(MediaDefaults.MACRO_INTERVAL_DEFAULT.toLong() * 10L)
        runCurrent()
        assertEquals(
            listOf("mouse:down") +
                List(MediaDefaults.MACRO_STEPS_DEFAULT) { "drag:0:-${MediaDefaults.MACRO_STEP_DEFAULT}" } +
                listOf("mouse:up", "move:0:${MediaDefaults.MACRO_STEP_DEFAULT * MediaDefaults.MACRO_STEPS_DEFAULT}"),
            transport.events,
        )
        assertTrue(
            MediaSendLog.snapshot().any {
                it.contains("动作=next") && it.contains("自动补长按=${MediaDefaults.AUTO_LONG_PRESS_DEFAULT}毫秒") &&
                    it.contains("报告2")
            },
        )
        assertTrue(MediaSendLog.snapshot().any { it.contains("动作=鼠标归位") && it.contains("待确认") })
        transport.events.clear()

        // 抬手不会打断有界宏：自动补长按后仍会完成滑动并释放。
        assertTrue(controller.onActionDown(MediaAction.NEXT))
        controller.onActionUp(MediaAction.NEXT)
        advanceTimeBy(MediaDefaults.AUTO_LONG_PRESS_DEFAULT.toLong() + 600)
        runCurrent()
        assertEquals("mouse:up", transport.events[transport.events.size - 2])
        assertEquals("move:0:${MediaDefaults.MACRO_STEP_DEFAULT * MediaDefaults.MACRO_STEPS_DEFAULT}", transport.events.last())
        transport.events.clear()

        // 上一个默认：自动补长按后向下滑（每步 +4），反向归位。
        assertTrue(controller.onActionDown(MediaAction.PREV))
        advanceTimeBy(MediaDefaults.AUTO_LONG_PRESS_DEFAULT.toLong() + 600)
        runCurrent()
        assertTrue(transport.events.contains("drag:0:${MediaDefaults.MACRO_STEP_DEFAULT}"))
        assertEquals("mouse:up", transport.events[transport.events.size - 2])
        assertEquals("move:0:-${MediaDefaults.MACRO_STEP_DEFAULT * MediaDefaults.MACRO_STEPS_DEFAULT}", transport.events.last())
        MediaSendLog.clear()
    }

    @Test
    fun shortVideoGestureAutoLongPressCompletesAfterGestureEndAndCancelsSafely() = runTest {
        val transport = RecordingTransport()
        val controller = MediaActionController(transport, this)
        controller.setProfile(profile(MediaDefaults.SHORT_VIDEO_ID))

        assertTrue(controller.onGestureAction(MediaAction.PLAY_PAUSE))
        assertEquals(listOf("mouse:down"), transport.events)
        advanceTimeBy(MediaActionController.DEFAULT_TAP_HOLD_MILLIS)
        runCurrent()
        assertEquals(listOf("mouse:down", "mouse:up"), transport.events)
        transport.events.clear()

        // 上滑=下一个：手势触发后自动补长按再上滑；抬手不会打断有界宏。
        assertTrue(controller.onGestureAction(MediaAction.NEXT))
        runCurrent()
        assertEquals(listOf("mouse:down"), transport.events)
        controller.onGestureEnd()
        advanceTimeBy(MediaDefaults.AUTO_LONG_PRESS_DEFAULT.toLong() - 1)
        runCurrent()
        assertEquals(listOf("mouse:down"), transport.events)
        advanceTimeBy(MediaDefaults.AUTO_LONG_PRESS_DEFAULT.toLong() + 600)
        runCurrent()
        assertEquals(
            listOf("mouse:down") +
                List(MediaDefaults.MACRO_STEPS_DEFAULT) { "drag:0:-${MediaDefaults.MACRO_STEP_DEFAULT}" } +
                listOf("mouse:up", "move:0:${MediaDefaults.MACRO_STEP_DEFAULT * MediaDefaults.MACRO_STEPS_DEFAULT}"),
            transport.events,
        )
        transport.events.clear()

        // 下滑=上一个：反向滑动与反向归位。
        assertTrue(controller.onGestureAction(MediaAction.PREV))
        controller.onGestureEnd()
        advanceTimeBy(MediaDefaults.AUTO_LONG_PRESS_DEFAULT.toLong() + 600)
        runCurrent()
        assertTrue(transport.events.contains("drag:0:${MediaDefaults.MACRO_STEP_DEFAULT}"))
        assertEquals("move:0:-${MediaDefaults.MACRO_STEP_DEFAULT * MediaDefaults.MACRO_STEPS_DEFAULT}", transport.events.last())
        transport.events.clear()

        // 快手型快退/快进默认是鼠标宏：取消/多指立即补发左键释放。
        assertTrue(controller.onGestureAction(MediaAction.REWIND))
        assertEquals(listOf("mouse:down"), transport.events)
        controller.onGestureCancelled()
        assertEquals(listOf("mouse:down", "mouse:up"), transport.events)
        transport.events.clear()
        assertTrue(controller.onGestureAction(MediaAction.FAST_FORWARD))
        assertEquals(listOf("mouse:down"), transport.events)
        controller.onGestureCancelled()
        assertEquals(listOf("mouse:down", "mouse:up"), transport.events)
    }

    @Test
    fun shortVideoSeekAndBrightnessAndSpeedCandidatesUseDeclaredChannels() = runTest {
        val transport = RecordingTransport()
        val controller = MediaActionController(transport, this)
        val short = profile(MediaDefaults.SHORT_VIDEO_ID)
        controller.setProfile(short)

        // 快退：系统快退键 0xB4（报告 4，描述符已声明）可以测试发送。
        val rewindConsumer = MediaDefaults.candidatesFor(MediaAction.REWIND, short)
            .first { it.channel == MediaChannel.CONSUMER }
        assertEquals(0xB4, rewindConsumer.consumerUsage)
        assertTrue(controller.testBinding(MediaAction.REWIND, rewindConsumer, source = "测试"))
        assertEquals(listOf("consumer:0xb4"), transport.events)
        advanceTimeBy(MediaActionController.CONSUMER_GESTURE_HOLD_MILLIS)
        runCurrent()
        assertEquals(listOf("consumer:0xb4", "consumer:release"), transport.events)
        transport.events.clear()

        // 快进：系统快进键 0xB3。
        val forwardConsumer = MediaDefaults.candidatesFor(MediaAction.FAST_FORWARD, short)
            .first { it.channel == MediaChannel.CONSUMER }
        assertEquals(0xB3, forwardConsumer.consumerUsage)
        assertTrue(controller.testBinding(MediaAction.FAST_FORWARD, forwardConsumer, source = "测试"))
        assertEquals(listOf("consumer:0xb3"), transport.events)
        advanceTimeBy(MediaActionController.CONSUMER_GESTURE_HOLD_MILLIS)
        runCurrent()
        transport.events.clear()

        // 亮度：系统亮度键 0x6F/0x70。
        val brightnessUp = MediaDefaults.candidatesFor(MediaAction.BRIGHTNESS_UP, short).single()
        assertEquals(0x6F, brightnessUp.consumerUsage)
        assertTrue(controller.testBinding(MediaAction.BRIGHTNESS_UP, brightnessUp, source = "测试"))
        assertEquals(listOf("consumer:0x6f"), transport.events)
        advanceTimeBy(MediaActionController.CONSUMER_GESTURE_HOLD_MILLIS)
        runCurrent()
        transport.events.clear()

        // 快手型倍速默认：长按持续倍速（左键保持），松开才停止并归位；不锁定。
        assertTrue(controller.onActionDown(MediaAction.SPEED))
        assertEquals(listOf("mouse:down"), transport.events)
        advanceTimeBy(1_500)
        runCurrent()
        assertEquals("mouse:down", transport.events.first())
        assertTrue("持续倍速未松开前不应抬起左键: ${transport.events}", "mouse:up" !in transport.events)
        assertTrue(transport.events.contains("drag:0:-${MediaDefaults.MACRO_STEP_DEFAULT}"))
        assertFalse(controller.speedLocked)
        controller.onActionUp(MediaAction.SPEED)
        assertEquals("mouse:up", transport.events[transport.events.size - 2])
        assertEquals("move:0:${MediaDefaults.MACRO_STEP_DEFAULT * MediaDefaults.MACRO_STEPS_DEFAULT}", transport.events.last())
        assertFalse(controller.speedLocked)
        transport.events.clear()

        // 修复弹窗测试候选滚轮：走完整一轮长行程后自动停止。
        val wheelCandidate = MediaDefaults.candidatesFor(MediaAction.NEXT, short).first { it.channel == MediaChannel.WHEEL }
        assertTrue(controller.testBinding(MediaAction.NEXT, wheelCandidate, source = "测试"))
        advanceTimeBy(MediaDefaults.WHEEL_INTERVAL_DEFAULT.toLong() * 12L)
        runCurrent()
        assertEquals(List(MediaDefaults.SHORT_WHEEL_STEPS) { "wheel:-1" }, transport.events)
    }

    @Test
    fun shortVideoPlayPauseMouseAndConsumerCandidatesSendAndRelease() = runTest {
        val transport = RecordingTransport()
        val controller = MediaActionController(transport, this)
        val short = profile(MediaDefaults.SHORT_VIDEO_ID)
        controller.setProfile(short)
        val mouse = MediaDefaults.candidatesFor(MediaAction.PLAY_PAUSE, short)
            .first { it.channel == MediaChannel.MOUSE_CLICK }
        assertTrue(controller.testBinding(MediaAction.PLAY_PAUSE, mouse, source = "测试"))
        assertEquals(listOf("mouse:down"), transport.events)
        advanceTimeBy(MediaActionController.DEFAULT_TAP_HOLD_MILLIS)
        runCurrent()
        assertEquals(listOf("mouse:down", "mouse:up"), transport.events)
        transport.events.clear()
        val playConsumer = MediaDefaults.candidatesFor(MediaAction.PLAY_PAUSE, short)
            .first { it.channel == MediaChannel.CONSUMER }
        assertTrue(controller.testBinding(MediaAction.PLAY_PAUSE, playConsumer, source = "测试"))
        assertEquals(listOf("consumer:0xcd"), transport.events)
        advanceTimeBy(MediaActionController.CONSUMER_GESTURE_HOLD_MILLIS)
        runCurrent()
        assertEquals(listOf("consumer:0xcd", "consumer:release"), transport.events)
    }

    @Test
    fun kuaishouMacroPagingParametersAndDirectionReversalWork() = runTest {
        val transport = RecordingTransport()
        val controller = MediaActionController(transport, this)
        val base = profile(MediaDefaults.SHORT_VIDEO_ID)
        val tuned = base.copy(
            id = "tuned_kuaishou",
            category = ProfileCategory.CUSTOM,
            builtIn = false,
            baseProfileId = MediaDefaults.SHORT_VIDEO_ID,
            bindings = base.bindings +
                (MediaAction.NEXT to MediaDefaults.wheel(10, intervalMs = 40, grid = 2)) +
                (MediaAction.PREV to MediaDefaults.wheel(-10, intervalMs = 40, grid = 2)),
        )
        controller.setProfile(tuned)
        // 总格数 10 = 每步 2 格 × 5 次。
        assertTrue(controller.onActionDown(MediaAction.NEXT))
        runCurrent()
        assertEquals(listOf("wheel:2"), transport.events)
        controller.onActionUp(MediaAction.NEXT)
        advanceTimeBy(40L * 10L)
        runCurrent()
        assertEquals(List(5) { "wheel:2" }, transport.events)
        transport.events.clear()

        // 方向反转后 PREV 变成向下滚轮；候选反转也能直接保存。
        val reversedPrev = MediaDefaults.candidatesFor(MediaAction.PREV, base)
            .first { it.channel == MediaChannel.WHEEL && it.wheelSteps < 0 }
        assertEquals(-MediaDefaults.SHORT_WHEEL_STEPS, reversedPrev.wheelSteps)
        controller.setProfile(base.copy(id = "rev", category = ProfileCategory.CUSTOM, builtIn = false, baseProfileId = MediaDefaults.SHORT_VIDEO_ID, bindings = base.bindings + (MediaAction.PREV to reversedPrev)))
        assertTrue(controller.onActionDown(MediaAction.PREV))
        controller.onActionUp(MediaAction.PREV)
        advanceTimeBy(MediaDefaults.WHEEL_INTERVAL_DEFAULT.toLong() * 12L)
        runCurrent()
        assertEquals(List(MediaDefaults.SHORT_WHEEL_STEPS) { "wheel:-1" }, transport.events)
    }

    @Test
    fun kuaishouSeekMacroRunsHoldDragAndRelease() = runTest {
        val transport = RecordingTransport()
        val controller = MediaActionController(transport, this)
        controller.setProfile(profile(MediaDefaults.SHORT_VIDEO_ID))
        assertTrue(controller.onActionDown(MediaAction.REWIND))
        assertEquals(listOf("mouse:down"), transport.events)
        advanceTimeBy(MediaDefaults.AUTO_LONG_PRESS_DEFAULT.toLong() - 1)
        runCurrent()
        assertEquals("自动补长按未满前不应拖动", listOf("mouse:down"), transport.events)
        advanceTimeBy(200)
        runCurrent()
        assertTrue(transport.events.contains("drag:-${MediaDefaults.MACRO_STEP_DEFAULT}:0"))
        advanceTimeBy(600)
        runCurrent()
        assertEquals("mouse:up", transport.events[transport.events.size - 2])
        assertEquals("move:${MediaDefaults.MACRO_STEP_DEFAULT * MediaDefaults.MACRO_STEPS_DEFAULT}:0", transport.events.last())
        assertEquals(1 + MediaDefaults.MACRO_STEPS_DEFAULT + 2, transport.events.size)
        // 再次连点可累计：第二次单独一轮宏。
        transport.events.clear()
        assertTrue(controller.onActionDown(MediaAction.FAST_FORWARD))
        advanceTimeBy(2_000)
        runCurrent()
        assertEquals("mouse:up", transport.events[transport.events.size - 2])
        assertEquals("move:-${MediaDefaults.MACRO_STEP_DEFAULT * MediaDefaults.MACRO_STEPS_DEFAULT}:0", transport.events.last())
        assertTrue(transport.events.contains("drag:${MediaDefaults.MACRO_STEP_DEFAULT}:0"))
    }

    @Test
    fun fanqieSpeedLockBlocksCancelUntilLockedAndCanBeCorrected() = runTest {
        val transport = RecordingTransport()
        val controller = MediaActionController(transport, this)
        controller.setProfile(profile(MediaDefaults.FANQIE_DRAMA_ID))
        // 未锁定时取消倍速：不发送、不按左键。
        assertFalse(controller.onActionDown(MediaAction.CANCEL_SPEED))
        assertTrue(transport.events.isEmpty())
        assertFalse(controller.speedLocked)
        // 锁定宏：自动补长按→上拖→释放并归位，拖动行程加大（12 步），并把本地状态置为已锁。
        assertEquals(MediaDefaults.FANQIE_SPEED_TRAVEL_STEPS, profile(MediaDefaults.FANQIE_DRAMA_ID).binding(MediaAction.LOCK_SPEED).macroSteps)
        assertTrue(controller.onActionDown(MediaAction.LOCK_SPEED))
        advanceTimeBy(2_000)
        runCurrent()
        assertEquals("mouse:up", transport.events[transport.events.size - 2])
        assertEquals("move:0:${MediaDefaults.MACRO_STEP_DEFAULT * MediaDefaults.FANQIE_SPEED_TRAVEL_STEPS}", transport.events.last())
        assertTrue(transport.events.contains("drag:0:-${MediaDefaults.MACRO_STEP_DEFAULT}"))
        assertTrue(controller.speedLocked)
        transport.events.clear()
        // 已锁定时取消宏可用，发送后清为未锁。
        assertTrue(controller.onActionDown(MediaAction.CANCEL_SPEED))
        advanceTimeBy(2_000)
        runCurrent()
        assertTrue(transport.events.contains("drag:0:${MediaDefaults.MACRO_STEP_DEFAULT}"))
        assertEquals("move:0:-${MediaDefaults.MACRO_STEP_DEFAULT * MediaDefaults.FANQIE_SPEED_TRAVEL_STEPS}", transport.events.last())
        assertFalse(controller.speedLocked)
        // 手动纠正本地状态；切场景清除。
        controller.setSpeedLockedManually(true)
        assertTrue(controller.speedLocked)
        controller.setProfile(profile(MediaDefaults.FANQIE_DRAMA_ID))
        assertFalse(controller.speedLocked)
        // 测试发送取消倍速候选不要求已锁。
        transport.events.clear()
        val cancelCandidate = MediaDefaults.candidatesFor(MediaAction.CANCEL_SPEED, profile(MediaDefaults.FANQIE_DRAMA_ID)).first()
        assertTrue(controller.testBinding(MediaAction.CANCEL_SPEED, cancelCandidate, source = "测试"))
        advanceTimeBy(2_000)
        runCurrent()
        assertEquals("mouse:up", transport.events[transport.events.size - 2])
    }

    @Test
    fun fanqieTempSpeedAutoLongPressThenLightSlideReleasesAndReturns() = runTest {
        val transport = RecordingTransport()
        val controller = MediaActionController(transport, this)
        controller.setProfile(profile(MediaDefaults.FANQIE_DRAMA_ID))
        assertTrue(controller.onActionDown(MediaAction.TEMP_SPEED))
        assertEquals(listOf("mouse:down"), transport.events)
        advanceTimeBy(MediaDefaults.TEMP_SPEED_HOLD_DEFAULT.toLong() - 1)
        runCurrent()
        assertEquals(listOf("mouse:down"), transport.events)
        advanceTimeBy(1)
        runCurrent()
        // 只有一步轻滑：补长按结束后立即发送轻滑、释放并归位，避免被主机误判为左键单击。
        assertEquals(
            listOf(
                "mouse:down",
                "drag:0:-${MediaDefaults.TEMP_SPEED_STEP_Y}",
                "mouse:up",
                "move:0:${MediaDefaults.TEMP_SPEED_STEP_Y}",
            ),
            transport.events,
        )
    }

    @Test
    fun mouseMacroReleasesLeftButtonOnCancelSwitchAndProgressDragEnds() = runTest {
        val transport = RecordingTransport()
        val controller = MediaActionController(transport, this)
        controller.setProfile(profile(MediaDefaults.SHORT_VIDEO_ID))
        // 宏进行中取消：立即补发左键释放，宏不再继续拖。
        assertTrue(controller.onActionDown(MediaAction.SPEED))
        controller.onGestureCancelled()
        assertEquals("mouse:up", transport.events.last())
        advanceTimeBy(1_000)
        runCurrent()
        assertEquals("mouse:up", transport.events.last())
        // 切场景/断连（releaseAll）也补发左键释放。
        transport.events.clear()
        assertTrue(controller.onActionDown(MediaAction.REWIND))
        controller.setProfile(profile(MediaDefaults.FANQIE_DRAMA_ID))
        assertTrue(transport.events.contains("mouse:up"))
        // 进度滑块：按下立即按住左键，先自动补长按，随后左右相对位移发鼠标水平移动，松手释放并归位。
        transport.events.clear()
        controller.setProfile(profile(MediaDefaults.SHORT_VIDEO_ID))
        assertTrue(controller.startProgressDrag("滑块"))
        assertEquals(listOf("mouse:down"), transport.events)
        controller.progressDragBy(dxDp = 10f)
        controller.progressDragBy(dxDp = 5f)
        assertEquals("自动补长按未满前不应移动", listOf("mouse:down"), transport.events)
        advanceTimeBy(MediaDefaults.PROGRESS_HOLD_DEFAULT.toLong())
        runCurrent()
        assertEquals(listOf("mouse:down", "drag:30:0"), transport.events)
        controller.endProgressDrag()
        assertEquals(
            listOf("mouse:down", "drag:30:0", "mouse:up", "move:-30:0"),
            transport.events,
        )
    }

    @Test
    fun kuaishouSpeedContinuousStopsOnReleaseEvenBeforeAllDragStepsFinish() = runTest {
        val transport = RecordingTransport()
        val controller = MediaActionController(transport, this)
        controller.setProfile(profile(MediaDefaults.SHORT_VIDEO_ID))
        assertTrue(controller.onActionDown(MediaAction.SPEED))
        advanceTimeBy(MediaDefaults.AUTO_LONG_PRESS_DEFAULT.toLong() + 100)
        runCurrent()
        // 1100ms 后每 40ms 一步：此时已发 3 步（1100/1140/1180）。
        val sentDrags = transport.events.count { it.startsWith("drag:") }
        assertEquals(3, sentDrags)
        assertTrue("持续倍速未松开前不应抬起", "mouse:up" !in transport.events)
        controller.onActionUp(MediaAction.SPEED)
        assertEquals("mouse:up", transport.events[transport.events.size - 2])
        assertEquals("move:0:12", transport.events.last())
        val afterRelease = transport.events.size
        advanceTimeBy(600)
        runCurrent()
        assertEquals("松开后不再继续拖动: ${transport.events}", afterRelease, transport.events.size)
        assertFalse(controller.speedLocked)
    }

    @Test
    fun progressDragReleaseBeforeAutoLongPressFinishesSendsNoMovement() = runTest {
        val transport = RecordingTransport()
        val controller = MediaActionController(transport, this)
        controller.setProfile(profile(MediaDefaults.SHORT_VIDEO_ID))
        assertTrue(controller.startProgressDrag("滑块"))
        controller.progressDragBy(dxDp = 20f)
        advanceTimeBy(500)
        runCurrent()
        controller.endProgressDrag()
        assertEquals(listOf("mouse:down", "mouse:up"), transport.events)
        advanceTimeBy(1_000)
        runCurrent()
        assertEquals(listOf("mouse:down", "mouse:up"), transport.events)
    }

    @Test
    fun progressDragUsesConfigurableAutoLongPressAndReturnsPointer() = runTest {
        val transport = RecordingTransport()
        val controller = MediaActionController(transport, this)
        controller.setProfile(profile(MediaDefaults.SHORT_VIDEO_ID))
        controller.setProgressHoldMs(400)
        assertTrue(controller.startProgressDrag("滑块"))
        controller.progressDragBy(dxDp = -12f, dyDp = 5f)
        advanceTimeBy(399)
        runCurrent()
        assertEquals(listOf("mouse:down"), transport.events)
        advanceTimeBy(1)
        runCurrent()
        assertEquals(listOf("mouse:down", "drag:-24:0", "drag:0:5"), transport.events)
        controller.endProgressDrag()
        assertEquals(
            listOf("mouse:down", "drag:-24:0", "drag:0:5", "mouse:up", "move:24:-5"),
            transport.events,
        )
    }

    @Test
    fun blindGestureOverrideAppliesHoldAndRelativeTravelAndReturnsPointer() = runTest {
        val transport = RecordingTransport()
        val controller = MediaActionController(transport, this)
        controller.setProfile(profile(MediaDefaults.SHORT_VIDEO_ID))
        assertTrue(
            controller.onGestureAction(
                MediaAction.NEXT,
                holdOverrideMs = 900,
                travelOverrideUnits = 60,
            ),
        )
        assertEquals(listOf("mouse:down"), transport.events)
        advanceTimeBy(899)
        runCurrent()
        assertEquals(listOf("mouse:down"), transport.events)
        advanceTimeBy(1)
        runCurrent()
        assertEquals(
            listOf("mouse:down", "drag:0:-60", "mouse:up", "move:0:60"),
            transport.events,
        )
        transport.events.clear()
        assertTrue(
            controller.onGestureAction(
                MediaAction.PREV,
                holdOverrideMs = 800,
                travelOverrideUnits = 48,
            ),
        )
        advanceTimeBy(800)
        runCurrent()
        assertEquals(
            listOf("mouse:down", "drag:0:48", "mouse:up", "move:0:-48"),
            transport.events,
        )
    }

    @Test
    fun mouseReturnChunksLargeTravelAndCompensatesExactDistance() = runTest {
        val transport = RecordingTransport()
        val controller = MediaActionController(transport, this)
        val fanqie = profile(MediaDefaults.FANQIE_DRAMA_ID)
        val tuned = fanqie.copy(
            id = "tuned_fanqie",
            category = ProfileCategory.CUSTOM,
            builtIn = false,
            baseProfileId = MediaDefaults.FANQIE_DRAMA_ID,
            bindings = fanqie.bindings +
                (MediaAction.LOCK_SPEED to MediaDefaults.mouseMacro(holdMs = 0, stepY = 12, steps = 20, intervalMs = 20)),
        )
        controller.setProfile(tuned)
        assertTrue(controller.onActionDown(MediaAction.LOCK_SPEED))
        advanceTimeBy(1_000)
        runCurrent()
        val drags = transport.events.filter { it.startsWith("drag:") }
        assertEquals(20, drags.size)
        assertEquals("drag:0:12", drags.first())
        assertEquals("mouse:up", transport.events[transport.events.size - 3])
        assertEquals("move:0:-127", transport.events[transport.events.size - 2])
        assertEquals("move:0:-113", transport.events.last())
    }

    @Test
    fun invalidBindingInNonLocalProfileSendsNothing() = runTest {
        val transport = RecordingTransport()
        val controller = MediaActionController(transport, this)
        controller.setProfile(
            customProfile(
                ActionBinding(channel = MediaChannel.CONSUMER, consumerUsage = 0xB4),
            ),
        )
        assertFalse(controller.onActionDown(MediaAction.REWIND))
        assertTrue(transport.events.isEmpty())
    }

    @Test
    fun mediaSendLogRecordsTimeSourcePresetActionReportKeyAndModifierBitmap() = runTest {
        MediaSendLog.clear()
        val transport = RecordingTransport()
        val controller = MediaActionController(transport, this)
        controller.setProfile(profile(MediaDefaults.SYSTEM_ID))
        controller.onActionDown(MediaAction.MUTE, source = "音量键")
        val logs = MediaSendLog.snapshot()
        assertTrue(
            logs.any {
                it.startsWith("t=") && it.contains("来源=音量键") && it.contains("预设=通用/系统媒体") &&
                    it.contains("动作=mute") && it.contains("报告4") && it.contains("用途=0xE2")
            },
        )
        controller.releaseAll()
        MediaSendLog.clear()
    }
}
