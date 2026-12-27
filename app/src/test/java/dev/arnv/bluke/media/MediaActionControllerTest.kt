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
    fun shortVideoGestureSendsPageDownPageUpAndConsumerPlayPause() = runTest {
        val transport = RecordingTransport()
        val controller = MediaActionController(transport, this)
        controller.setProfile(profile(MediaDefaults.SHORT_VIDEO_ID))
        assertTrue(controller.onGestureAction(MediaAction.NEXT))
        assertEquals(listOf("key:0x4e:down"), transport.events)
        advanceTimeBy(MediaActionController.DEFAULT_TAP_HOLD_MILLIS)
        runCurrent()
        assertEquals(listOf("key:0x4e:down", "key:0x4e:up"), transport.events)
        transport.events.clear()
        assertTrue(controller.onGestureAction(MediaAction.PREV))
        assertEquals(listOf("key:0x4b:down"), transport.events)
        advanceTimeBy(MediaActionController.DEFAULT_TAP_HOLD_MILLIS)
        runCurrent()
        assertEquals(listOf("key:0x4b:down", "key:0x4b:up"), transport.events)
        transport.events.clear()
        assertTrue(controller.onGestureAction(MediaAction.PLAY_PAUSE))
        assertEquals(listOf("consumer:0xcd"), transport.events)
        advanceTimeBy(MediaActionController.CONSUMER_GESTURE_HOLD_MILLIS)
        runCurrent()
        assertEquals(listOf("consumer:0xcd", "consumer:release"), transport.events)
        // 短视频不支持快进/快退：手势不发送。
        transport.events.clear()
        assertFalse(controller.onGestureAction(MediaAction.REWIND))
        assertFalse(controller.onGestureAction(MediaAction.FAST_FORWARD))
        assertTrue(transport.events.isEmpty())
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
