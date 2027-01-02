package dev.arnv.bluke.media

import dev.arnv.bluke.bluetooth.CONSUMER_USAGE_FAST_FORWARD
import dev.arnv.bluke.bluetooth.CONSUMER_USAGE_REWIND
import dev.arnv.bluke.bluetooth.buildConsumerUsageReport
import dev.arnv.bluke.bluetooth.isConsumerUsageDeclared
import dev.arnv.bluke.ui.KeyboardLayouts
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaProfileTest {
    private fun profiles() = MediaDefaults.defaultProfiles()
    private fun profile(id: String) = profiles().first { it.id == id }

    @Test
    fun standardFunctionKeyCodesAreCorrectAndNeverPrintScreen() {
        assertEquals(0x3D, KeyboardLayouts.KEY_F4)
        assertEquals(0x3F, KeyboardLayouts.KEY_F6)
        assertEquals(0x40, KeyboardLayouts.KEY_F7)
        assertEquals(0x41, KeyboardLayouts.KEY_F8)
        assertEquals(0x42, KeyboardLayouts.KEY_F9)
        assertEquals(0x43, KeyboardLayouts.KEY_F10)
        assertEquals(0x44, KeyboardLayouts.KEY_F11)
        assertEquals(0x45, KeyboardLayouts.KEY_F12)
        assertEquals(0x46, KeyboardLayouts.KEY_PRINTSCREEN)
        assertTrue(KeyboardLayouts.KEY_F12 != KeyboardLayouts.KEY_PRINTSCREEN)
    }

    @Test
    fun presetListConvergesToBehaviorTypesWithNoBrandTemplatesOrYoutube() {
        val all = profiles()
        assertEquals(
            listOf(
                MediaDefaults.SYSTEM_ID,
                MediaDefaults.WEB_ID,
                MediaDefaults.KEKE_SCRIPT_ID,
                MediaDefaults.SHORT_VIDEO_ID,
                MediaDefaults.FANQIE_DRAMA_ID,
                MediaDefaults.CUSTOM_ID,
            ),
            all.map { it.id },
        )
        assertEquals("通用/系统媒体", profile(MediaDefaults.SYSTEM_ID).name)
        assertEquals("网页/浏览器视频（通用）", profile(MediaDefaults.WEB_ID).name)
        assertEquals("可可影视脚本（F4/F6/F7至F12）", profile(MediaDefaults.KEKE_SCRIPT_ID).name)
        assertEquals("快手型短视频（保守模板，未验证）", profile(MediaDefaults.SHORT_VIDEO_ID).name)
        assertEquals("番茄型短剧（保守模板，未验证）", profile(MediaDefaults.FANQIE_DRAMA_ID).name)
        assertEquals("我的自定义覆盖", profile(MediaDefaults.CUSTOM_ID).name)
        assertFalse(profile(MediaDefaults.CUSTOM_ID).builtIn)
        assertEquals(5, MediaDefaults.basePresets().size)
        assertEquals(ShortVideoFlavor.KUAISHOU, MediaDefaults.shortFlavorOf(profile(MediaDefaults.SHORT_VIDEO_ID)))
        assertEquals(ShortVideoFlavor.FANQIE, MediaDefaults.shortFlavorOf(profile(MediaDefaults.FANQIE_DRAMA_ID)))
        assertNull(MediaDefaults.shortFlavorOf(profile(MediaDefaults.WEB_ID)))

        // 品牌不再是独立模板。
        listOf("music_kugou", "music_cloud", "long_bilibili", "short_douyin", "youtube_template").forEach { oldId ->
            assertNull(oldId, all.firstOrNull { it.id == oldId })
        }
        assertTrue(all.none { it.name.contains("YouTube", ignoreCase = true) })
        assertTrue(all.none { it.id.contains("youtube", ignoreCase = true) })
        assertTrue(all.none { it.name.contains("酷狗音乐") || it.name.contains("哔哩哔哩") || it.name.contains("抖音") })

        // 状态标记。
        assertEquals(MediaVerification.VERIFIED, MediaDefaults.verificationOf(profile(MediaDefaults.KEKE_SCRIPT_ID)))
        assertEquals(MediaVerification.VERIFIED, MediaDefaults.verificationOf(profile(MediaDefaults.SYSTEM_ID)))
        assertEquals(MediaVerification.UNVERIFIED, MediaDefaults.verificationOf(profile(MediaDefaults.WEB_ID)))
        assertEquals(MediaVerification.UNVERIFIED, MediaDefaults.verificationOf(profile(MediaDefaults.SHORT_VIDEO_ID)))
        val blank = MediaProfile("blank", "空白场景", ProfileCategory.CUSTOM, false, emptyMap(), baseProfileId = null)
        assertEquals(MediaVerification.LOW_CONFIDENCE, MediaDefaults.verificationOf(blank))

        // 品牌只作为“适用软件”标签。
        assertTrue(MediaDefaults.applicableAppsOf(profile(MediaDefaults.SYSTEM_ID)).containsAll(listOf("酷狗音乐", "网易云音乐", "QQ音乐")))
        assertTrue(MediaDefaults.applicableAppsOf(profile(MediaDefaults.WEB_ID)).containsAll(listOf("哔哩哔哩", "腾讯视频", "芒果TV")))
        assertEquals(listOf("快手", "抖音"), MediaDefaults.applicableAppsOf(profile(MediaDefaults.SHORT_VIDEO_ID)))
        assertEquals(listOf("番茄短剧", "红果短剧"), MediaDefaults.applicableAppsOf(profile(MediaDefaults.FANQIE_DRAMA_ID)))
        assertTrue(MediaDefaults.applicableAppsOf(profile(MediaDefaults.KEKE_SCRIPT_ID)).any { it.contains("kkys04.com") })
    }

    @Test
    fun kekeScriptPresetSendsF4F6AndF7ToF12AsPlainKeyTaps() {
        val keke = profile(MediaDefaults.KEKE_SCRIPT_ID)
        val expected = mapOf(
            MediaAction.SOURCE_SWITCH to KeyboardLayouts.KEY_F4,
            MediaAction.SPEED to KeyboardLayouts.KEY_F6,
            MediaAction.PREV to KeyboardLayouts.KEY_F7,
            MediaAction.NEXT to KeyboardLayouts.KEY_F8,
            MediaAction.PLAY_PAUSE to KeyboardLayouts.KEY_F9,
            MediaAction.REWIND to KeyboardLayouts.KEY_F10,
            MediaAction.FAST_FORWARD to KeyboardLayouts.KEY_F11,
            MediaAction.VIDEO_FULLSCREEN to KeyboardLayouts.KEY_F12,
        )
        expected.forEach { (action, keyCode) ->
            val binding = keke.binding(action)
            assertEquals(MediaChannel.KEY_TAP, binding.channel)
            assertEquals(keyCode, binding.keyCode)
            assertTrue("修饰键必须为空", binding.modifiers.isEmpty())
            assertNull(MediaDefaults.validateBinding(binding, keke))
        }
        assertEquals("F4键", MediaDefaults.bindingDisplayName(MediaAction.SOURCE_SWITCH, keke.binding(MediaAction.SOURCE_SWITCH)))
        assertEquals("F6键", MediaDefaults.bindingDisplayName(MediaAction.SPEED, keke.binding(MediaAction.SPEED)))
        assertEquals("F7键", MediaDefaults.bindingDisplayName(MediaAction.PREV, keke.binding(MediaAction.PREV)))
        assertEquals("F8键", MediaDefaults.bindingDisplayName(MediaAction.NEXT, keke.binding(MediaAction.NEXT)))
        assertEquals("F9键", MediaDefaults.bindingDisplayName(MediaAction.PLAY_PAUSE, keke.binding(MediaAction.PLAY_PAUSE)))
        assertEquals("F10键", MediaDefaults.bindingDisplayName(MediaAction.REWIND, keke.binding(MediaAction.REWIND)))
        assertEquals("F11键", MediaDefaults.bindingDisplayName(MediaAction.FAST_FORWARD, keke.binding(MediaAction.FAST_FORWARD)))
        assertEquals("F12键", MediaDefaults.bindingDisplayName(MediaAction.VIDEO_FULLSCREEN, keke.binding(MediaAction.VIDEO_FULLSCREEN)))
        assertEquals(MediaChannel.CONSUMER, keke.binding(MediaAction.VOL_UP).channel)
        assertEquals(MediaChannel.CONSUMER, keke.binding(MediaAction.MUTE).channel)
        assertEquals(MediaChannel.CONSUMER, keke.binding(MediaAction.BRIGHTNESS_UP).channel)
        assertEquals(0x6F, keke.binding(MediaAction.BRIGHTNESS_UP).consumerUsage)
        assertEquals(0x70, keke.binding(MediaAction.BRIGHTNESS_DOWN).consumerUsage)
    }

    @Test
    fun webShortVideoAndSystemDefaultsMatchBehaviorTypes() {
        val web = profile(MediaDefaults.WEB_ID)
        assertEquals(MediaChannel.KEY_TAP, web.binding(MediaAction.PLAY_PAUSE).channel)
        assertEquals(KeyboardLayouts.KEY_SPACE, web.binding(MediaAction.PLAY_PAUSE).keyCode)
        assertEquals(MediaChannel.HOLD_NATIVE, web.binding(MediaAction.REWIND).channel)
        assertEquals(KeyboardLayouts.KEY_LEFT, web.binding(MediaAction.REWIND).keyCode)
        assertEquals(MediaChannel.HOLD_NATIVE, web.binding(MediaAction.FAST_FORWARD).channel)
        assertEquals(KeyboardLayouts.KEY_RIGHT, web.binding(MediaAction.FAST_FORWARD).keyCode)
        assertEquals(KeyboardLayouts.KEY_LBRACKET, web.binding(MediaAction.PREV).keyCode)
        assertEquals(KeyboardLayouts.KEY_RBRACKET, web.binding(MediaAction.NEXT).keyCode)
        assertEquals(KeyboardLayouts.KEY_F, web.binding(MediaAction.VIDEO_FULLSCREEN).keyCode)
        assertEquals(0xE9, web.binding(MediaAction.VOL_UP).consumerUsage)
        assertEquals(0xEA, web.binding(MediaAction.VOL_DOWN).consumerUsage)
        assertEquals(0xE2, web.binding(MediaAction.MUTE).consumerUsage)
        // 通用网页不默认绑 F4/F6；只有可可脚本默认 F4 换源 / F6 倍速。
        assertFalse(web.binding(MediaAction.SOURCE_SWITCH).isBound)
        assertFalse(web.binding(MediaAction.SPEED).isBound)
        assertEquals(KeyboardLayouts.KEY_F4, profile(MediaDefaults.KEKE_SCRIPT_ID).binding(MediaAction.SOURCE_SWITCH).keyCode)
        assertEquals(KeyboardLayouts.KEY_F6, profile(MediaDefaults.KEKE_SCRIPT_ID).binding(MediaAction.SPEED).keyCode)

        val short = profile(MediaDefaults.SHORT_VIDEO_ID)
        // 短视频默认：播放/暂停为鼠标左键点击画面中心；上/下条为自动补长按后上/下滑的鼠标宏。
        assertEquals(MediaChannel.MOUSE_CLICK, short.binding(MediaAction.PLAY_PAUSE).channel)
        assertEquals(MediaChannel.MOUSE_MACRO, short.binding(MediaAction.PREV).channel)
        assertEquals(MediaDefaults.AUTO_LONG_PRESS_DEFAULT, short.binding(MediaAction.PREV).macroHoldMs)
        assertTrue(short.binding(MediaAction.PREV).macroStepY > 0)
        assertEquals(MediaChannel.MOUSE_MACRO, short.binding(MediaAction.NEXT).channel)
        assertEquals(MediaDefaults.AUTO_LONG_PRESS_DEFAULT, short.binding(MediaAction.NEXT).macroHoldMs)
        assertTrue(short.binding(MediaAction.NEXT).macroStepY < 0)
        // 快手型：快退/快进/倍速都是鼠标宏；倍速为长按持续（松开停止）且不锁定。
        assertEquals(MediaChannel.MOUSE_MACRO, short.binding(MediaAction.REWIND).channel)
        assertEquals(MediaDefaults.AUTO_LONG_PRESS_DEFAULT, short.binding(MediaAction.REWIND).macroHoldMs)
        assertTrue(short.binding(MediaAction.REWIND).macroStepX < 0)
        assertEquals(MediaChannel.MOUSE_MACRO, short.binding(MediaAction.FAST_FORWARD).channel)
        assertTrue(short.binding(MediaAction.FAST_FORWARD).macroStepX > 0)
        assertEquals(MediaChannel.MOUSE_MACRO, short.binding(MediaAction.SPEED).channel)
        assertTrue(short.binding(MediaAction.SPEED).macroStepY < 0)
        assertTrue(short.binding(MediaAction.SPEED).macroContinuous)
        assertEquals(MediaChannel.CONSUMER, short.binding(MediaAction.BRIGHTNESS_UP).channel)
        val fanqieDefault = profile(MediaDefaults.FANQIE_DRAMA_ID)
        assertEquals(MediaChannel.MOUSE_CLICK, fanqieDefault.binding(MediaAction.PLAY_PAUSE).channel)
        assertEquals(MediaChannel.MOUSE_MACRO, fanqieDefault.binding(MediaAction.PREV).channel)
        assertEquals(MediaChannel.MOUSE_MACRO, fanqieDefault.binding(MediaAction.NEXT).channel)
        assertEquals(MediaDefaults.AUTO_LONG_PRESS_DEFAULT, fanqieDefault.binding(MediaAction.PREV).macroHoldMs)
        assertEquals(MediaChannel.MOUSE_MACRO, fanqieDefault.binding(MediaAction.TEMP_SPEED).channel)
        assertEquals(MediaDefaults.AUTO_LONG_PRESS_DEFAULT, fanqieDefault.binding(MediaAction.TEMP_SPEED).macroHoldMs)
        assertEquals(MediaDefaults.TEMP_SPEED_STEP_Y, -fanqieDefault.binding(MediaAction.TEMP_SPEED).macroStepY)
        assertEquals(1, fanqieDefault.binding(MediaAction.TEMP_SPEED).macroSteps)
        assertEquals(MediaChannel.MOUSE_MACRO, fanqieDefault.binding(MediaAction.LOCK_SPEED).channel)
        assertEquals(MediaDefaults.AUTO_LONG_PRESS_DEFAULT, fanqieDefault.binding(MediaAction.LOCK_SPEED).macroHoldMs)
        assertEquals(MediaDefaults.FANQIE_SPEED_TRAVEL_STEPS, fanqieDefault.binding(MediaAction.LOCK_SPEED).macroSteps)
        assertEquals(MediaChannel.MOUSE_MACRO, fanqieDefault.binding(MediaAction.CANCEL_SPEED).channel)
        assertEquals(MediaDefaults.FANQIE_SPEED_TRAVEL_STEPS, fanqieDefault.binding(MediaAction.CANCEL_SPEED).macroSteps)
        assertFalse(fanqieDefault.binding(MediaAction.REWIND).isBound)
        assertFalse(fanqieDefault.binding(MediaAction.FAST_FORWARD).isBound)
        assertEquals(MediaChannel.CONSUMER, fanqieDefault.binding(MediaAction.BRIGHTNESS_UP).channel)
        assertEquals("取消倍速（仅已锁定时按）", MediaDefaults.buttonLabel(MediaAction.CANCEL_SPEED, fanqieDefault))
        assertTrue(MediaDefaults.candidatesFor(MediaAction.REWIND, short).first().channel == MediaChannel.MOUSE_MACRO)
        assertTrue(MediaDefaults.candidatesFor(MediaAction.SPEED, short).last().keyCode == KeyboardLayouts.KEY_F6)
        assertTrue(MediaDefaults.candidatesFor(MediaAction.TEMP_SPEED, fanqieDefault).first().channel == MediaChannel.MOUSE_MACRO)
        assertNotNull(MediaDefaults.reversedBinding(short.binding(MediaAction.PREV)))
        assertNull(MediaDefaults.reversedBinding(MediaDefaults.mouseClick()))
        assertEquals(MediaChannel.CONSUMER, short.binding(MediaAction.BRIGHTNESS_UP).channel)
        assertEquals(0x6F, short.binding(MediaAction.BRIGHTNESS_UP).consumerUsage)
        assertEquals(MediaChannel.CONSUMER, short.binding(MediaAction.BRIGHTNESS_DOWN).channel)
        assertEquals(0x70, short.binding(MediaAction.BRIGHTNESS_DOWN).consumerUsage)
        assertEquals("鼠标左键（点击画面中心）", MediaDefaults.bindingDisplayName(MediaAction.PLAY_PAUSE, short.binding(MediaAction.PLAY_PAUSE)))
        assertEquals("鼠标宏（自动补长按后上滑）", MediaDefaults.bindingDisplayName(MediaAction.NEXT, short.binding(MediaAction.NEXT)))
        assertEquals("鼠标宏（自动补长按后下滑）", MediaDefaults.bindingDisplayName(MediaAction.PREV, short.binding(MediaAction.PREV)))
        assertEquals("鼠标宏（长按持续倍速）", MediaDefaults.bindingDisplayName(MediaAction.SPEED, short.binding(MediaAction.SPEED)))
        // 反向滚轮与 PageDown/PageUp 等仍在候选列表里，可一键反转方向。
        assertTrue(MediaDefaults.candidatesFor(MediaAction.NEXT, short).any { it.channel == MediaChannel.WHEEL && it.wheelSteps > 0 })
        assertTrue(MediaDefaults.candidatesFor(MediaAction.PREV, short).any { it.channel == MediaChannel.WHEEL && it.wheelSteps < 0 })
        assertTrue(MediaDefaults.candidatesFor(MediaAction.NEXT, short).any { it.channel == MediaChannel.KEY_TAP && it.keyCode == KeyboardLayouts.KEY_PAGEDOWN })
        assertTrue(MediaDefaults.candidatesFor(MediaAction.PREV, short).any { it.channel == MediaChannel.KEY_TAP && it.keyCode == KeyboardLayouts.KEY_PAGEUP })
        assertEquals("上一个", MediaDefaults.actionLabel(MediaAction.PREV, short))
        assertEquals("下一个", MediaDefaults.actionLabel(MediaAction.NEXT, short))
        assertEquals("上一个", MediaDefaults.buttonLabel(MediaAction.PREV, short))
        assertEquals("下一个", MediaDefaults.buttonLabel(MediaAction.NEXT, short))

        val system = profile(MediaDefaults.SYSTEM_ID)
        listOf(
            MediaAction.PLAY_PAUSE to 0xCD,
            MediaAction.PREV to 0xB6,
            MediaAction.NEXT to 0xB5,
            MediaAction.MUTE to 0xE2,
            MediaAction.VOL_UP to 0xE9,
            MediaAction.VOL_DOWN to 0xEA,
        ).forEach { (action, usage) ->
            val binding = system.binding(action)
            assertEquals(MediaChannel.CONSUMER, binding.channel)
            assertEquals(usage, binding.consumerUsage)
        }
        // 音乐/系统媒体叫“上一曲/下一曲”，不再绑定视频全屏/亮度/快退快进。
        assertEquals("上一曲", MediaDefaults.actionLabel(MediaAction.PREV, system))
        assertEquals("下一曲", MediaDefaults.actionLabel(MediaAction.NEXT, system))
        listOf(MediaAction.REWIND, MediaAction.FAST_FORWARD, MediaAction.VIDEO_FULLSCREEN,
            MediaAction.BRIGHTNESS_UP, MediaAction.BRIGHTNESS_DOWN, MediaAction.SOURCE_SWITCH,
            MediaAction.SPEED).forEach { action ->
            assertFalse("${system.name} ${action.label} 不应绑定", system.binding(action).isBound)
        }

        // 能力矩阵按场景过滤。
        val compact = setOf(
            MediaAction.PLAY_PAUSE, MediaAction.PREV, MediaAction.NEXT,
            MediaAction.VOL_UP, MediaAction.VOL_DOWN, MediaAction.MUTE,
        )
        val shortMatrix = setOf(
            MediaAction.PLAY_PAUSE, MediaAction.PREV, MediaAction.NEXT,
            MediaAction.REWIND, MediaAction.FAST_FORWARD, MediaAction.SPEED,
            MediaAction.BRIGHTNESS_UP, MediaAction.BRIGHTNESS_DOWN,
            MediaAction.VOL_UP, MediaAction.VOL_DOWN, MediaAction.MUTE,
        )
        val fanqieMatrix = setOf(
            MediaAction.PLAY_PAUSE, MediaAction.PREV, MediaAction.NEXT,
            MediaAction.TEMP_SPEED, MediaAction.LOCK_SPEED, MediaAction.CANCEL_SPEED,
            MediaAction.BRIGHTNESS_UP, MediaAction.BRIGHTNESS_DOWN,
            MediaAction.VOL_UP, MediaAction.VOL_DOWN, MediaAction.MUTE,
        )
        assertEquals(compact, MediaDefaults.allowedActions(system).toSet())
        assertEquals(shortMatrix, MediaDefaults.allowedActions(short).toSet())
        assertEquals(fanqieMatrix, MediaDefaults.allowedActions(profile(MediaDefaults.FANQIE_DRAMA_ID)).toSet())
        // 番茄倍速动作不进入其他场景；网页/长视频保留全部通用动作。
        assertEquals(MediaAction.entries.toSet() - MediaDefaults.FANQIE_ONLY_ACTIONS, MediaDefaults.allowedActions(web).toSet())

        // 网页/长视频保留全部通用能力：播放、选集、快退快进、音量、静音、视频全屏、换源、倍速、亮度都可用；仅番茄三个倍速宏不进入。
        assertEquals(MediaAction.entries.toSet() - MediaDefaults.FANQIE_ONLY_ACTIONS, MediaDefaults.allowedActions(web).toSet())
        val webShown = MediaDefaults.panelRows(web, forceShowAll = false).flatten()
        assertTrue(webShown.containsAll(listOf(
            MediaAction.PLAY_PAUSE, MediaAction.PREV, MediaAction.NEXT,
            MediaAction.REWIND, MediaAction.FAST_FORWARD, MediaAction.VIDEO_FULLSCREEN,
            MediaAction.VOL_UP, MediaAction.VOL_DOWN, MediaAction.MUTE,
            MediaAction.BRIGHTNESS_UP, MediaAction.BRIGHTNESS_DOWN,
        )))
        // 通用网页不默认显示换源/倍速（未绑定）；强制显示全部时仍作为可用动作列出。
        assertFalse(MediaAction.SOURCE_SWITCH in webShown)
        assertFalse(MediaAction.SPEED in webShown)
        val webForced = MediaDefaults.panelRows(web, forceShowAll = true).flatten()
        assertTrue(webForced.containsAll(listOf(MediaAction.SOURCE_SWITCH, MediaAction.SPEED)))
        // 音乐/系统媒体只显示 6 个有效键，不出现视频全屏/亮度/上一集/快退/快进。
        val systemShown = MediaDefaults.panelRows(system, forceShowAll = false).flatten()
        assertEquals(compact, systemShown.toSet())
        MediaAction.entries.filter { it !in compact }.forEach { action ->
            assertFalse("${system.name} 不应显示 ${action.label}", action in systemShown)
            assertNull("${system.name} 不应发送 ${action.label}", MediaDefaults.effectiveBinding(action, system, forceShowAll = true))
        }
        // 快手型动作矩阵：含快退/快进、倍速、亮度±，不显示视频全屏/换源。
        val shortShown = MediaDefaults.panelRows(short, forceShowAll = false).flatten()
        assertEquals(shortMatrix, shortShown.toSet())
        listOf(MediaAction.VIDEO_FULLSCREEN, MediaAction.SOURCE_SWITCH).forEach { action ->
            assertFalse("${short.name} 不应显示 ${action.label}", action in shortShown)
            assertNull("${short.name} 不应发送 ${action.label}", MediaDefaults.effectiveBinding(action, short, forceShowAll = true))
        }
        // 番茄型动作矩阵：三个倍速宏 + 共用基础动作；不出现快退/快进/视频全屏/换源。
        val fanqie = profile(MediaDefaults.FANQIE_DRAMA_ID)
        val fanqieShown = MediaDefaults.panelRows(fanqie, forceShowAll = false).flatten()
        assertEquals(fanqieMatrix, fanqieShown.toSet())
        listOf(MediaAction.REWIND, MediaAction.FAST_FORWARD, MediaAction.VIDEO_FULLSCREEN, MediaAction.SOURCE_SWITCH).forEach { action ->
            assertFalse("${fanqie.name} 不应显示 ${action.label}", action in fanqieShown)
            assertNull("${fanqie.name} 不应发送 ${action.label}", MediaDefaults.effectiveBinding(action, fanqie, forceShowAll = true))
        }
    }

    @Test
    fun buttonLabelsAreShortChineseWithoutKeyNames() {
        val web = profile(MediaDefaults.WEB_ID)
        assertEquals("视频全屏", MediaDefaults.buttonLabel(MediaAction.VIDEO_FULLSCREEN, web))
        assertEquals("播放/暂停", MediaDefaults.buttonLabel(MediaAction.PLAY_PAUSE, web))
        assertEquals("亮度加", MediaDefaults.buttonLabel(MediaAction.BRIGHTNESS_UP, web))
        assertEquals("亮度减", MediaDefaults.buttonLabel(MediaAction.BRIGHTNESS_DOWN, web))
        assertEquals("换源", MediaDefaults.buttonLabel(MediaAction.SOURCE_SWITCH, web))
        assertEquals("倍速", MediaDefaults.buttonLabel(MediaAction.SPEED, web))
        assertEquals("视频全屏/退出全屏", MediaDefaults.actionLabel(MediaAction.VIDEO_FULLSCREEN, web))
    }

    @Test
    fun candidateListsFollowTheRequiredPriorityOrderAndIncludeBrightness() {
        val web = profile(MediaDefaults.WEB_ID)
        fun names(action: MediaAction, p: MediaProfile = web) =
            MediaDefaults.candidatesFor(action, p).map { MediaDefaults.bindingDisplayName(action, it) }

        assertEquals(
            listOf("F7键", "左方括号键", "右方括号键", "上一页键", "上档键+P键", "N键"),
            names(MediaAction.PREV),
        )
        assertEquals(
            listOf("F8键", "右方括号键", "左方括号键", "下一页键", "上档键+N键", "P键"),
            names(MediaAction.NEXT),
        )
        assertEquals(listOf("F9键", "空格键", "K键"), names(MediaAction.PLAY_PAUSE))
        assertEquals(listOf("F10键", "左方向键（按住）", "J键（连发）"), names(MediaAction.REWIND))
        assertEquals(listOf("F11键", "右方向键（按住）", "L键（连发）"), names(MediaAction.FAST_FORWARD))
        assertEquals(
            listOf("F12键", "F11键", "F键", "控制键+命令键+F键"),
            names(MediaAction.VIDEO_FULLSCREEN),
        )
        assertEquals(listOf("F4键"), names(MediaAction.SOURCE_SWITCH))
        assertEquals(listOf("F6键"), names(MediaAction.SPEED))
        assertEquals(listOf("系统静音键", "M键"), names(MediaAction.MUTE))
        assertEquals(listOf("系统音量加键"), names(MediaAction.VOL_UP))
        assertEquals(listOf("系统音量减键"), names(MediaAction.VOL_DOWN))
        assertEquals(listOf("系统亮度加键"), names(MediaAction.BRIGHTNESS_UP))
        assertEquals(listOf("系统亮度减键"), names(MediaAction.BRIGHTNESS_DOWN))

        // 亮度候选走现有描述符已声明的 Consumer 用途。
        val brightnessUp = MediaDefaults.candidatesFor(MediaAction.BRIGHTNESS_UP, web).single()
        assertEquals(MediaChannel.CONSUMER, brightnessUp.channel)
        assertEquals(0x6F, brightnessUp.consumerUsage)
        assertNull(MediaDefaults.validateBinding(brightnessUp, web))
        val brightnessDown = MediaDefaults.candidatesFor(MediaAction.BRIGHTNESS_DOWN, web).single()
        assertEquals(0x70, brightnessDown.consumerUsage)
        assertNull(MediaDefaults.validateBinding(brightnessDown, web))

        // 旧音乐类别（仅旧配置/旧副本可能保留）的候选顺序保持。
        val legacyMusic = MediaProfile(
            id = "legacy_music", name = "旧音乐预设",
            category = ProfileCategory.MUSIC, builtIn = false, bindings = emptyMap(),
        )
        assertEquals(listOf("系统播放/暂停键", "空格键"), names(MediaAction.PLAY_PAUSE, legacyMusic))
        assertEquals(listOf("系统上一曲键", "上一页键", "左方括号键"), names(MediaAction.PREV, legacyMusic))
        assertEquals(listOf("系统下一曲键", "下一页键", "右方括号键"), names(MediaAction.NEXT, legacyMusic))

        // 短视频候选修复：上下条优先自动补长按后滑动的鼠标宏，紧跟反向宏、长行程滚轮、PageDown/PageUp、方向键、系统上下曲键。
        val short = profile(MediaDefaults.SHORT_VIDEO_ID)
        assertEquals(
            listOf(
                "鼠标宏（自动补长按后上滑）", "鼠标宏（自动补长按后下滑）",
                "滚轮向下（长行程）", "滚轮向上（长行程）", "下一页键", "下方向键",
                "系统下一曲键", "F8键", "右方括号键", "P键",
            ),
            names(MediaAction.NEXT, short),
        )
        assertEquals(
            listOf(
                "鼠标宏（自动补长按后下滑）", "鼠标宏（自动补长按后上滑）",
                "滚轮向上（长行程）", "滚轮向下（长行程）", "上一页键", "上方向键",
                "系统上一曲键", "F7键", "左方括号键", "N键",
            ),
            names(MediaAction.PREV, short),
        )
        // 播放/暂停默认和首选候选都是鼠标左键点击画面中心；空格、系统播放暂停键、F9、K 作候选。
        assertEquals(
            listOf("鼠标左键（点击画面中心）", "空格键", "系统播放/暂停键", "F9键", "K键"),
            names(MediaAction.PLAY_PAUSE, short),
        )
        // 快手型快退/快进候选：默认自动补长按后水平微调宏 + 反向宏，后才轮到侧边点击、方向键、系统快退快进键。
        assertEquals(
            listOf(
                "鼠标宏（自动补长按左移）", "鼠标宏（反向右移微调）", "鼠标左键（屏幕左侧点击）",
                "左方向键（按住）", "左方向键（连发）", "左方向键", "系统快退键", "J键",
            ),
            names(MediaAction.REWIND, short),
        )
        assertEquals(
            listOf(
                "鼠标宏（自动补长按右移）", "鼠标宏（反向左移微调）", "鼠标左键（屏幕右侧点击）",
                "右方向键（按住）", "右方向键（连发）", "右方向键", "系统快进键", "L键",
            ),
            names(MediaAction.FAST_FORWARD, short),
        )
        // 快手型倍速默认长按持续倍速宏，候选反向持续宏、点击倍速菜单、F6 弱候选；亮度走已声明的系统亮度键。
        assertEquals(
            listOf("鼠标宏（长按持续倍速）", "鼠标宏（长按持续倍速）", "鼠标左键（点击倍速菜单）", "F6键"),
            names(MediaAction.SPEED, short),
        )
        assertEquals(listOf("系统亮度加键"), names(MediaAction.BRIGHTNESS_UP, short))
        assertEquals(listOf("系统亮度减键"), names(MediaAction.BRIGHTNESS_DOWN, short))
        // 番茄型三个倍速宏候选，默认都是自动补长按鼠标宏。
        val fanqie = profile(MediaDefaults.FANQIE_DRAMA_ID)
        assertEquals("鼠标宏（自动补长按后轻滑）", names(MediaAction.TEMP_SPEED, fanqie).first())
        assertEquals("鼠标宏（自动补长按后上拖锁定）", names(MediaAction.LOCK_SPEED, fanqie).first())
        assertEquals("鼠标宏（自动补长按后下拖取消）", names(MediaAction.CANCEL_SPEED, fanqie).first())

        // The fullscreen combo must be Ctrl+Cmd+F.
        val combo = MediaDefaults.candidatesFor(MediaAction.VIDEO_FULLSCREEN, web).last()
        assertEquals(MediaChannel.COMBO, combo.channel)
        assertEquals(listOf(KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.MOD_LWIN), combo.modifiers)
        assertEquals(KeyboardLayouts.KEY_F, combo.keyCode)
    }

    @Test
    fun candidateSwitchingCyclesFromTheCurrentBinding() {
        val web = profile(MediaDefaults.WEB_ID)
        val current = web.binding(MediaAction.PREV)
        assertEquals("左方括号键", MediaDefaults.bindingDisplayName(MediaAction.PREV, current))
        val next = MediaDefaults.nextCandidate(MediaAction.PREV, web, current)!!
        assertEquals(KeyboardLayouts.KEY_RBRACKET, next.keyCode)
        val after = MediaDefaults.nextCandidate(MediaAction.PREV, web, next)!!
        assertEquals(KeyboardLayouts.KEY_PAGEUP, after.keyCode)
        val last = MediaDefaults.candidatesFor(MediaAction.PREV, web).last()
        assertEquals(
            MediaDefaults.candidatesFor(MediaAction.PREV, web).first(),
            MediaDefaults.nextCandidate(MediaAction.PREV, web, last),
        )
    }

    @Test
    fun allDisplayedKeyNamesAreChineseAndHaveNoEnglishOrTechnicalWords() {
        val banned = listOf(
            "Close", "Multimedia", "No Host", "offline", "Space", "Left", "Right",
            "PageUp", "PageDown", "Enter", "Tab", "Ctrl", "Alt", "Shift", "Win", "Cmd",
            "Profile", "profile", "CONSUMER", "KEY_TAP", "HOLD_NATIVE", "PULSE_REPEAT", "COMBO",
            "内置候选", "系统媒体键", "触发方式",
        )
        profiles().forEach { p ->
            MediaAction.entries.forEach { action ->
                val binding = p.binding(action)
                val names = listOf(
                    MediaDefaults.actionLabel(action, p),
                    MediaDefaults.buttonLabel(action, p),
                    MediaDefaults.bindingDisplayName(action, binding),
                ) + MediaDefaults.candidatesFor(action, p).map { MediaDefaults.bindingDisplayName(action, it) }
                names.forEach { text ->
                    banned.forEach { word ->
                        assertFalse("界面文字“$text”出现了禁用词 $word", text.contains(word))
                    }
                }
            }
        }
        assertEquals("空格键", MediaDefaults.keyName(KeyboardLayouts.KEY_SPACE))
        assertEquals("左方向键", MediaDefaults.keyName(KeyboardLayouts.KEY_LEFT))
        assertEquals("右方向键", MediaDefaults.keyName(KeyboardLayouts.KEY_RIGHT))
        assertEquals("上一页键", MediaDefaults.keyName(KeyboardLayouts.KEY_PAGEUP))
        assertEquals("下一页键", MediaDefaults.keyName(KeyboardLayouts.KEY_PAGEDOWN))
        assertEquals("回车键", MediaDefaults.keyName(KeyboardLayouts.KEY_ENTER))
        assertEquals("退出键", MediaDefaults.keyName(KeyboardLayouts.KEY_ESC))
        assertEquals("制表键", MediaDefaults.keyName(KeyboardLayouts.KEY_TAB))
        assertEquals("F12键", MediaDefaults.keyName(KeyboardLayouts.KEY_F12))
        assertEquals("打印屏幕键", MediaDefaults.keyName(KeyboardLayouts.KEY_PRINTSCREEN))
        assertEquals("系统静音键", MediaKeyNames.consumerName(0xE2))
        assertEquals("系统亮度加键", MediaKeyNames.consumerName(0x6F))
        assertEquals("系统亮度减键", MediaKeyNames.consumerName(0x70))
        assertEquals("系统播放/暂停键", MediaKeyNames.consumerName(0xCD))
    }

    @Test
    fun customPresetAndCopiesInheritBaseSemantics() {
        val custom = profile(MediaDefaults.CUSTOM_ID)
        assertFalse(custom.builtIn)
        assertEquals(MediaDefaults.WEB_ID, custom.baseProfileId)
        assertEquals(MediaChannel.KEY_TAP, custom.binding(MediaAction.PLAY_PAUSE).channel)
        assertEquals(MediaVerification.UNVERIFIED, MediaDefaults.verificationOf(custom))

        val shortCopy = profile(MediaDefaults.SHORT_VIDEO_ID).copy(
            id = "custom_short_site",
            name = "我的-某短视频网站",
            category = ProfileCategory.CUSTOM,
            builtIn = false,
            baseProfileId = MediaDefaults.SHORT_VIDEO_ID,
        )
        assertEquals("上一个", MediaDefaults.actionLabel(MediaAction.PREV, shortCopy))
        assertEquals(MediaDefaults.SHORT_VIDEO_ID, MediaDefaults.applicableAppsOf(shortCopy).let { apps ->
            if (apps.contains("抖音")) MediaDefaults.SHORT_VIDEO_ID else "missing"
        })
        val fanqieCopy = profile(MediaDefaults.FANQIE_DRAMA_ID).copy(
            id = "custom_fanqie",
            name = "我的-番茄",
            category = ProfileCategory.CUSTOM,
            builtIn = false,
            baseProfileId = MediaDefaults.FANQIE_DRAMA_ID,
        )
        assertEquals(ShortVideoFlavor.FANQIE, MediaDefaults.shortFlavorOf(fanqieCopy))
        assertEquals(listOf("番茄短剧", "红果短剧"), MediaDefaults.applicableAppsOf(fanqieCopy))
        assertEquals("上一个", MediaDefaults.actionLabel(MediaAction.PREV, fanqieCopy))

        val legacyMusic = MediaProfile(
            id = "legacy_music", name = "旧音乐预设",
            category = ProfileCategory.MUSIC, builtIn = false, bindings = emptyMap(),
        )
        assertEquals("上一曲", MediaDefaults.actionLabel(MediaAction.PREV, legacyMusic))
    }

    @Test
    fun descriptorDeclarationCoversStandardAndBrightnessUsagesAndRejectsOutOfRange() {
        listOf(0xCD, 0xB5, 0xB6, 0xE2, 0xE9, 0xEA, 0xB3, 0xB4, 0x6F, 0x70).forEach { usage ->
            assertTrue("描述符应已声明 0x${usage.toString(16)}", isConsumerUsageDeclared(usage))
        }
        assertFalse(isConsumerUsageDeclared(0x400))
        assertArrayEquals(byteArrayOf(0xB5.toByte(), 0x00), buildConsumerUsageReport(0xB5))
        assertArrayEquals(byteArrayOf(0x6F.toByte(), 0x00), buildConsumerUsageReport(0x6F))
        assertArrayEquals(byteArrayOf(0x70.toByte(), 0x00), buildConsumerUsageReport(0x70))
        assertArrayEquals(byteArrayOf(0x00, 0x00), buildConsumerUsageReport(null))
        assertNotNull(
            MediaDefaults.validateBinding(
                ActionBinding(channel = MediaChannel.CONSUMER, consumerUsage = 0x400),
                profiles().first(),
            ),
        )
        // 描述符未声明的亮度用途不会盲发：校验直接拒绝。
        assertNotNull(
            MediaDefaults.validateBinding(
                ActionBinding(channel = MediaChannel.CONSUMER, consumerUsage = 0x400),
                profile(MediaDefaults.WEB_ID),
            ),
        )
        // 系统快退/快进用途 0xB4/0xB3 描述符已声明；仅本地播放器预设和短视频预设允许作为候选发送。
        val web = profile(MediaDefaults.WEB_ID)
        val illegal = ActionBinding(channel = MediaChannel.CONSUMER, consumerUsage = CONSUMER_USAGE_REWIND)
        assertNotNull(MediaDefaults.validateBinding(illegal, web))
        val local = MediaProfile("local", "本地播放器", ProfileCategory.LOCAL_PLAYER, true, emptyMap())
        assertNull(MediaDefaults.validateBinding(illegal, local))
        val shortProfile = profile(MediaDefaults.SHORT_VIDEO_ID)
        assertNull(MediaDefaults.validateBinding(illegal, shortProfile))
        assertNull(
            MediaDefaults.validateBinding(
                ActionBinding(channel = MediaChannel.CONSUMER, consumerUsage = CONSUMER_USAGE_FAST_FORWARD),
                shortProfile,
            ),
        )
        // Forced fallback never uses B3/B4 in generic profiles and never uses undeclared usages.
        MediaAction.entries.forEach { action ->
            val fallback = MediaDefaults.forcedFallback(action)
            if (fallback.channel == MediaChannel.CONSUMER) {
                assertTrue(isConsumerUsageDeclared(fallback.consumerUsage!!))
                assertFalse(dev.arnv.bluke.bluetooth.isLocalPlayerOnlyConsumerUsage(fallback.consumerUsage!!))
            }
        }
        assertTrue(CONSUMER_USAGE_FAST_FORWARD == 0xB3)
    }

    @Test
    fun hostCoarseDetectionAndManualOverride() {
        assertEquals(HostFamily.IOS, detectHostFamilyFromDeviceName("iPad Pro"))
        assertEquals(HostFamily.IOS, detectHostFamilyFromDeviceName("iPhone 15"))
        assertEquals(HostFamily.WINDOWS, detectHostFamilyFromDeviceName("DESKTOP-ABC PC"))
        assertEquals(HostFamily.MACOS, detectHostFamilyFromDeviceName("MacBook Pro"))
        assertEquals(HostFamily.LINUX, detectHostFamilyFromDeviceName("ubuntu-laptop"))
        assertEquals(HostFamily.ANDROID, detectHostFamilyFromDeviceName("Pixel 9"))
        assertNull(detectHostFamilyFromDeviceName("Living Room TV"))
        assertEquals(HostFamily.OTHER, resolveHostFamily(null, "Living Room TV"))
        assertEquals(HostFamily.WINDOWS, resolveHostFamily(HostFamily.WINDOWS, "iPad Pro"))
        assertEquals(HostFamily.IOS, resolveHostFamily(null, "iPad Pro"))
    }

    @Test
    fun effectiveBindingRespectsUnboundAndForceFallback() {
        val system = profile(MediaDefaults.SYSTEM_ID)
        // 音乐/系统媒体不支持换源、倍速、亮度、快退，强制显示全部也不能绕过能力矩阵。
        assertNull(MediaDefaults.effectiveBinding(MediaAction.SOURCE_SWITCH, system, forceShowAll = false))
        assertNull(MediaDefaults.effectiveBinding(MediaAction.SOURCE_SWITCH, system, forceShowAll = true))
        assertNull(MediaDefaults.effectiveBinding(MediaAction.SPEED, system, forceShowAll = true))
        assertNull(MediaDefaults.effectiveBinding(MediaAction.BRIGHTNESS_UP, system, forceShowAll = false))
        assertNull(MediaDefaults.effectiveBinding(MediaAction.REWIND, system, forceShowAll = true))

        val web = profile(MediaDefaults.WEB_ID)
        val brightness = MediaDefaults.effectiveBinding(MediaAction.BRIGHTNESS_UP, web, forceShowAll = false)
        assertEquals(MediaChannel.CONSUMER, brightness!!.channel)
        assertEquals(0x6F, brightness.consumerUsage)
        val forcedSource = MediaDefaults.effectiveBinding(MediaAction.SOURCE_SWITCH, web, forceShowAll = true)
        assertEquals(KeyboardLayouts.KEY_F4, forcedSource!!.keyCode)

        val blank = MediaProfile("blank", "空白场景", ProfileCategory.CUSTOM, false, emptyMap(), baseProfileId = null)
        assertNull(MediaDefaults.effectiveBinding(MediaAction.REWIND, blank, forceShowAll = false))
        val forced = MediaDefaults.effectiveBinding(MediaAction.REWIND, blank, forceShowAll = true)
        assertNotNull(forced)
        assertEquals(MediaChannel.HOLD_NATIVE, forced!!.channel)
        assertEquals(KeyboardLayouts.KEY_LEFT, forced.keyCode)
    }

    @Test
    fun displayNamesDropStatusSuffixAndShortenTopBarNames() {
        val shortVideo = profile(MediaDefaults.SHORT_VIDEO_ID)
        assertEquals("快手型短视频（保守模板）", MediaDefaults.displayName(shortVideo))
        assertEquals("快手型短视频", MediaDefaults.shortName(shortVideo))
        val fanqie = profile(MediaDefaults.FANQIE_DRAMA_ID)
        assertEquals("番茄型短剧（保守模板）", MediaDefaults.displayName(fanqie))
        assertEquals("番茄型短剧", MediaDefaults.shortName(fanqie))
        val keke = profile(MediaDefaults.KEKE_SCRIPT_ID)
        assertEquals("可可影视脚本（F4/F6/F7至F12）", MediaDefaults.displayName(keke))
        assertEquals("可可影视脚本", MediaDefaults.shortName(keke))
        val web = profile(MediaDefaults.WEB_ID)
        assertEquals("网页/浏览器视频（通用）", MediaDefaults.displayName(web))
        assertEquals("网页/浏览器视频", MediaDefaults.shortName(web))
        val custom = MediaProfile("c", "我的-快手型短视频（保守模板，未验证）", ProfileCategory.CUSTOM, false, emptyMap())
        assertEquals("我的-快手型短视频（保守模板）", MediaDefaults.displayName(custom))
        assertEquals("我的-快手型短视频", MediaDefaults.shortName(custom))
        val low = MediaProfile("l", "某场景（已验证）", ProfileCategory.CUSTOM, false, emptyMap())
        assertEquals("某场景", MediaDefaults.displayName(low))
    }

    @Test
    fun pulseRepeatAndHoldNativeAreDistinctChannels() {
        val p = profiles().first()
        val hold = ActionBinding(channel = MediaChannel.HOLD_NATIVE, keyCode = KeyboardLayouts.KEY_LEFT)
        val pulse = ActionBinding(
            channel = MediaChannel.PULSE_REPEAT,
            keyCode = KeyboardLayouts.KEY_J,
            repeatIntervalMs = 80,
        )
        assertNull(MediaDefaults.validateBinding(hold, p))
        assertNull(MediaDefaults.validateBinding(pulse, p))
        assertNotNull(MediaDefaults.validateBinding(pulse.copy(repeatIntervalMs = 40), p))
        assertNotNull(
            MediaDefaults.validateBinding(
                ActionBinding(channel = MediaChannel.COMBO, keyCode = 0x0D, modifiers = listOf(0xE0), comboPulse = true, repeatIntervalMs = 200),
                p,
            ),
        )
        assertEquals(
            "控制键+J键",
            MediaDefaults.bindingDisplayName(
                MediaAction.PLAY_PAUSE,
                ActionBinding(channel = MediaChannel.COMBO, keyCode = 0x0D, modifiers = listOf(0xE0)),
            ),
        )
    }
}
