package dev.arnv.bluke.ui

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import dev.arnv.bluke.bluetooth.BluetoothKeyboardManager
import dev.arnv.bluke.media.ActionBinding
import dev.arnv.bluke.media.HostFamily
import dev.arnv.bluke.media.MediaAction
import dev.arnv.bluke.media.MediaDefaults
import dev.arnv.bluke.media.MediaProfileStore
import dev.arnv.bluke.ui.theme.MyApplicationTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-port-xhdpi")
class MediaUiContractTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val manager by lazy { BluetoothKeyboardManager(context) }

    @After
    fun closeManager() {
        runCatching { manager.close() }
    }

    @Test
    fun repairDialogShowsPlainChineseTestFeedbackSwitchesCandidateAndSaves() {
        val web = MediaDefaults.defaultProfiles().first { it.id == MediaDefaults.WEB_ID }
        val current = web.binding(MediaAction.PREV)
        var tested: ActionBinding? = null
        var saved: ActionBinding? = null
        composeTestRule.setContent {
            MyApplicationTheme {
                MediaRepairDialog(
                    action = MediaAction.PREV,
                    profile = web,
                    currentBinding = current,
                    onDismiss = {},
                    onTest = {
                        tested = it
                        true
                    },
                    onSave = { saved = it },
                    onRestoreDefault = {},
                )
            }
        }
        composeTestRule.onNodeWithText("可试按键 2/6：左方括号键").assertExists()
        composeTestRule.onNodeWithText("内置候选", substring = true).assertDoesNotExist()
        composeTestRule.onNodeWithText("系统媒体键", substring = true).assertDoesNotExist()
        composeTestRule.onNodeWithText("测试发送").performClick()
        composeTestRule.onNodeWithText("已发送，请在主机确认；没反应就换下一个").assertExists()
        composeTestRule.onNodeWithText("没反应，换下一个").performClick()
        composeTestRule.onNodeWithText("可试按键 3/6：右方括号键").assertExists()
        assertEquals(KeyboardLayouts.KEY_RBRACKET, tested!!.keyCode)
        composeTestRule.onNodeWithText("这个有效，保存").performClick()
        assertEquals(KeyboardLayouts.KEY_RBRACKET, saved!!.keyCode)
    }

    @Test
    fun portraitNormalModeShowsShortChineseLabelsEditEntryAndFullscreenWorks() {
        val prefs = context.getSharedPreferences("media-ui-contract-portrait", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        // 使用可可脚本预设验证长视频/脚本场景的完整功能与编辑入口。
        MediaProfileStore(prefs).save(
            MediaDefaults.defaultConfig().withActiveProfile(HostFamily.OTHER, MediaDefaults.KEKE_SCRIPT_ID),
        )
        composeTestRule.setContent {
            MyApplicationTheme {
                MediaPresentationView(
                    btManager = manager,
                    onClose = {},
                    launchMode = InputMode.MEDIA_PRESENTATION.id,
                    onModeChange = {},
                    sharedPrefs = prefs,
                    isConnected = false,
                    // 不传 postureOverride：由真实屏幕宽高（qualifiers 为竖屏）决定竖屏重排。
                )
            }
        }
        composeTestRule.waitForIdle()
        if (composeTestRule.onAllNodesWithTag("media_tip_bar").fetchSemanticsNodes().isNotEmpty()) {
            composeTestRule.onNodeWithText("收起").performClick()
            composeTestRule.waitForIdle()
        }
        composeTestRule.onNodeWithText("关闭").assertExists()
        composeTestRule.onNodeWithText("退出媒体模式").assertDoesNotExist()
        composeTestRule.onNodeWithText("编辑按键").assertExists()
        composeTestRule.onNodeWithText("播放/暂停").assertExists()
        composeTestRule.onNodeWithText("视频全屏").assertExists()
        // 正常模式不显示键名小字。
        composeTestRule.onNodeWithText("F9键", substring = true).assertDoesNotExist()
        composeTestRule.onNodeWithText("F7键", substring = true).assertDoesNotExist()
        composeTestRule.onNodeWithText("空格键", substring = true).assertDoesNotExist()

        // 显式“编辑按键”入口进入编辑模式后显示中文键名。
        composeTestRule.onNodeWithText("编辑按键").performClick()
        composeTestRule.onNodeWithText("完成编辑").assertExists()
        composeTestRule.onNodeWithText("F9键 · 改", substring = true).assertExists()
        composeTestRule.onNodeWithText("完成编辑").performClick()

        // 界面全屏：顶部栏收起，但媒体按钮仍可用，并有退出全屏按钮。
        composeTestRule.onNodeWithTag("media_interface_fullscreen_btn").performClick()
        composeTestRule.onNodeWithText("退出全屏").assertExists()
        composeTestRule.onNodeWithText("播放/暂停").assertExists()
        composeTestRule.onNodeWithText("编辑按键").assertDoesNotExist()

        // 系统返回键退出界面全屏并恢复布局。
        composeTestRule.runOnUiThread {
            composeTestRule.activity.onBackPressedDispatcher.onBackPressed()
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("退出全屏").assertDoesNotExist()
        composeTestRule.onNodeWithText("编辑按键").assertExists()
        composeTestRule.onNodeWithText("播放/暂停").assertExists()
    }

    @Test
    fun portraitGridShowsAllFunctionsAndBlindGesturePanelMatchesSwitch() {
        val prefs = context.getSharedPreferences("media-ui-contract-portrait-grid", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        MediaProfileStore(prefs).save(
            MediaDefaults.defaultConfig().withActiveProfile(HostFamily.OTHER, MediaDefaults.KEKE_SCRIPT_ID),
        )
        composeTestRule.setContent {
            MyApplicationTheme {
                MediaPresentationView(
                    btManager = manager,
                    onClose = {},
                    launchMode = InputMode.MEDIA_PRESENTATION.id,
                    onModeChange = {},
                    sharedPrefs = prefs,
                    isConnected = false,
                    postureOverride = MultimediaPosture.PORTRAIT_HELD,
                )
            }
        }
        composeTestRule.waitForIdle()
        // 顶部只显示短场景名，不带键位细节，不截断。
        composeTestRule.onNodeWithText("当前场景：可可影视脚本").assertExists()
        // 竖屏上部一次显示全部中文功能名，不再有“常用 / 播放与选集 / 工具与自定义”分页。
        listOf(
            "播放/暂停", "上一集", "下一集", "快退", "快进",
            "音量加", "音量减", "静音", "换源", "倍速",
            "亮度加", "亮度减", "视频全屏",
        ).forEach { label ->
            composeTestRule.onNodeWithText(label).assertExists()
        }
        composeTestRule.onNodeWithText("工具与自定义").assertDoesNotExist()
        composeTestRule.onNodeWithText("播放与选集").assertDoesNotExist()
        // 中部模式切换 + 下部控制面板；盲操区状态与开关一致。
        composeTestRule.onNodeWithText("方向盘/确认").assertExists()
        composeTestRule.onNodeWithText("盲操手势区").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("手势未开启：不会监听触摸，也不会拦截任何操作。").assertExists()
        composeTestRule.onNodeWithText("开启手势").performClick()
        composeTestRule.waitForIdle()
        // 竖屏开启手势后同样出现真实遮罩和手势区，并有可点的退出按钮。
        composeTestRule.onNodeWithTag("media_gesture_overlay").assertExists()
        composeTestRule.onNodeWithTag("media_gesture_overlay_pad").assertExists()
        composeTestRule.onNodeWithText("盲操手势模式").assertExists()
        composeTestRule.onNodeWithTag("media_gesture_exit_btn").assertExists()
        composeTestRule.onNodeWithText("退出盲操").assertExists()
        composeTestRule.onNodeWithText("手势已开启").assertExists()
        composeTestRule.onNodeWithText("关闭手势").assertExists()
        // 盲操开启时不展开长提示条，手势区是大的方形滑块。
        composeTestRule.onNodeWithTag("media_tip_bar").assertDoesNotExist()
        val rootHeight = composeTestRule.onNodeWithTag("media_presentation_view_root").fetchSemanticsNode().size.height
        val rootWidth = composeTestRule.onNodeWithTag("media_presentation_view_root").fetchSemanticsNode().size.width
        val padSize = composeTestRule.onNodeWithTag("media_gesture_overlay_pad").fetchSemanticsNode().size
        assert(padSize.width == padSize.height) { "盲操手势区应为方形，实际 ${padSize.width}x${padSize.height}" }
        assert(padSize.height >= rootWidth * 0.75) { "方形滑块应足够大，实际 ${padSize.height}px，屏幕宽 ${rootWidth}px，高 ${rootHeight}px" }
        // 手势提示按当前场景能力动态显示：可可脚本显示上下一集。
        composeTestRule.onAllNodesWithText("上滑 下一集 · 下滑 上一集 · 单击 播放/暂停").onFirst().assertExists()
        // 详细说明默认收起，点“说明”才展开。
        composeTestRule.onNodeWithText("收起说明").assertDoesNotExist()
        composeTestRule.onNodeWithTag("media_gesture_help_toggle").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("收起说明").assertExists()
        composeTestRule.onNodeWithTag("media_gesture_help_toggle").performClick()
        composeTestRule.waitForIdle()
        // 退出后遮罩消失，原界面和按钮恢复，状态与遮罩一致。
        composeTestRule.onNodeWithTag("media_gesture_exit_btn").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("media_gesture_overlay").assertDoesNotExist()
        composeTestRule.onNodeWithText("手势未开启：不会监听触摸，也不会拦截任何操作。").assertExists()
        composeTestRule.onNodeWithText("开启手势").assertExists()
        composeTestRule.onNodeWithText("手势已开启").assertDoesNotExist()
        // 关闭手势后原按钮可正常点击切换。
        composeTestRule.onNodeWithText("触控板/滚轮").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("multimedia_touchpad").assertExists()
        composeTestRule.onNodeWithText("滑动移动指针 · 轻点单击").assertExists()
        composeTestRule.onNodeWithText("盲操手势区").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("手势未开启：不会监听触摸，也不会拦截任何操作。").assertExists()
    }

    @Test
    @Config(sdk = [36], qualifiers = "w1200dp-h420dp-land-xhdpi")
    fun landscapeTopBarUsesLabeledSwitchesAndUntruncatedProfileName() {
        val prefs = context.getSharedPreferences("media-ui-contract-landscape", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        MediaProfileStore(prefs).save(
            MediaDefaults.defaultConfig().withActiveProfile(HostFamily.OTHER, MediaDefaults.KEKE_SCRIPT_ID),
        )
        composeTestRule.setContent {
            MyApplicationTheme {
                MediaPresentationView(
                    btManager = manager,
                    onClose = {},
                    launchMode = InputMode.MEDIA_PRESENTATION.id,
                    onModeChange = {},
                    sharedPrefs = prefs,
                    isConnected = false,
                    // 不传 postureOverride：由真实屏幕宽高（qualifiers 为横屏）决定横屏布局。
                )
            }
        }
        composeTestRule.waitForIdle()
        // 顶栏回归简洁：关闭（不是“退出媒体模式”）、三点仅图标、媒体图标、精简开关。
        composeTestRule.onNodeWithText("关闭").assertExists()
        composeTestRule.onNodeWithText("退出媒体模式").assertDoesNotExist()
        composeTestRule.onNodeWithText("切换输入").assertDoesNotExist()
        composeTestRule.onNodeWithContentDescription("切换输入").assertExists()
        composeTestRule.onNodeWithText("多媒体").assertExists()
        composeTestRule.onNodeWithText("震动：开").assertDoesNotExist()
        composeTestRule.onNodeWithText("震动：关").assertDoesNotExist()
        composeTestRule.onNodeWithText("手势：关").assertDoesNotExist()
        composeTestRule.onNodeWithText("手势：开").assertDoesNotExist()
        composeTestRule.onNodeWithText("软件：可可影视脚本").assertExists()
        composeTestRule.onNodeWithContentDescription("媒体手势已关闭，点按开启").assertExists()
        composeTestRule.onNodeWithTag("media_gesture_overlay").assertDoesNotExist()
        // 点顶栏手势按钮：立即出现可见的盲操手势遮罩、中央手势区和退出按钮。
        composeTestRule.onNodeWithTag("media_gesture_toggle").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("media_gesture_overlay").assertExists()
        composeTestRule.onNodeWithTag("media_gesture_overlay_pad").assertExists()
        composeTestRule.onNodeWithText("盲操手势模式").assertExists()
        composeTestRule.onNodeWithText("退出盲操").assertExists()
        composeTestRule.onNodeWithTag("media_gesture_exit_btn").assertExists()
        composeTestRule.onNodeWithContentDescription("媒体手势已开启，点按关闭").assertExists()
        // 遮罩盖在按钮层之上：真实触摸中央只进手势区，不会点到下方按钮。
        composeTestRule.onNodeWithTag("media_gesture_overlay_pad").performClick()
        composeTestRule.waitForIdle()
        // 退出按钮可点，退出后遮罩消失，原横屏界面和按钮恢复，手势状态回到关闭。
        composeTestRule.onNodeWithTag("media_gesture_exit_btn").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("media_gesture_overlay").assertDoesNotExist()
        composeTestRule.onNodeWithContentDescription("媒体手势已关闭，点按开启").assertExists()
        composeTestRule.onNodeWithText("播放/暂停").assertExists()
        composeTestRule.onNodeWithContentDescription("震动已开启，点按关闭").assertExists()
        composeTestRule.onNodeWithTag("media_vibration_toggle").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithContentDescription("震动已关闭，点按开启").assertExists()
        composeTestRule.onNodeWithText("播放/暂停").assertExists()
        // 系统返回键也能退出遮罩。
        composeTestRule.onNodeWithTag("media_gesture_toggle").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("media_gesture_overlay").assertExists()
        composeTestRule.runOnUiThread {
            composeTestRule.activity.onBackPressedDispatcher.onBackPressed()
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("media_gesture_overlay").assertDoesNotExist()
        composeTestRule.onNodeWithContentDescription("媒体手势已关闭，点按开启").assertExists()
    }

    @Test
    @Config(sdk = [36], qualifiers = "w1200dp-h420dp-land-xhdpi")
    fun paletteToggleSwitchesAndPersistsBetweenDeepBlueAndDeepGray() {
        val prefs = context.getSharedPreferences("media-ui-contract-palette", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        composeTestRule.setContent {
            MyApplicationTheme {
                MediaPresentationView(
                    btManager = manager,
                    onClose = {},
                    launchMode = InputMode.MEDIA_PRESENTATION.id,
                    onModeChange = {},
                    sharedPrefs = prefs,
                    isConnected = false,
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("深蓝").assertExists()
        composeTestRule.onNodeWithTag("media_palette_toggle").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("深灰").assertExists()
        composeTestRule.onNodeWithText("深蓝").assertDoesNotExist()
        assertEquals("gray", prefs.getString("media_palette_mode", null))
        composeTestRule.onNodeWithTag("media_palette_toggle").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("深蓝").assertExists()
        assertEquals("blue", prefs.getString("media_palette_mode", null))
    }

    @Test
    fun profilePickerShowsStatusOnceWithoutTruncatingCustomProfile() {
        val prefs = context.getSharedPreferences("media-ui-contract-picker", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        MediaProfileStore(prefs).save(MediaDefaults.defaultConfig())
        composeTestRule.setContent {
            MyApplicationTheme {
                MediaPresentationView(
                    btManager = manager,
                    onClose = {},
                    launchMode = InputMode.MEDIA_PRESENTATION.id,
                    onModeChange = {},
                    sharedPrefs = prefs,
                    isConnected = false,
                    postureOverride = MultimediaPosture.PORTRAIT_HELD,
                )
            }
        }
        composeTestRule.waitForIdle()
        if (composeTestRule.onAllNodesWithTag("media_tip_bar").fetchSemanticsNodes().isNotEmpty()) {
            composeTestRule.onNodeWithText("收起").performClick()
            composeTestRule.waitForIdle()
        }
        composeTestRule.onNodeWithTag("media_profile_btn").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("media_profile_picker").assertExists()
        composeTestRule.onNodeWithText("快手型短视频（保守模板）", substring = true).assertExists()
        composeTestRule.onNodeWithText("番茄型短剧（保守模板）", substring = true).assertExists()
        composeTestRule.onNodeWithText("（保守模板，未验证）（未验证）", substring = true).assertDoesNotExist()
        composeTestRule.onNodeWithText("（未验证）", substring = true).assertDoesNotExist()
        composeTestRule.onNodeWithText("已验证）", substring = true).assertDoesNotExist()
        composeTestRule.onNodeWithText("○ 我的自定义覆盖").assertExists()
        composeTestRule.onNodeWithText("适用软件：可可影视（kkys04.com）").assertExists()
        composeTestRule.onNodeWithTag("media_profile_picker_close").performClick()
    }

    @Test
    fun tipBarCollapsesReopensAndCanBeSuppressed() {
        val prefs = context.getSharedPreferences("media-ui-contract-tip", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        MediaProfileStore(prefs).save(
            MediaDefaults.defaultConfig().withActiveProfile(HostFamily.OTHER, MediaDefaults.WEB_ID),
        )
        composeTestRule.setContent {
            MyApplicationTheme {
                MediaPresentationView(
                    btManager = manager,
                    onClose = {},
                    launchMode = InputMode.MEDIA_PRESENTATION.id,
                    onModeChange = {},
                    sharedPrefs = prefs,
                    isConnected = false,
                    postureOverride = MultimediaPosture.PORTRAIT_HELD,
                )
            }
        }
        composeTestRule.waitForIdle()
        if (composeTestRule.onAllNodesWithTag("media_tip_bar").fetchSemanticsNodes().isNotEmpty()) {
            composeTestRule.onNodeWithText("收起").performClick()
            composeTestRule.waitForIdle()
        }
        composeTestRule.onNodeWithTag("media_tip_bar").assertDoesNotExist()

        // 点顶部“提示”可再看；提示条包含网页焦点提醒，不是常驻黄底遮挡条。
        composeTestRule.onNodeWithTag("media_tip_btn").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("media_tip_bar").assertExists()
        composeTestRule.onNodeWithText("先在主机点击视频画面或页面获取焦点", substring = true).assertExists()

        // “不再提示”收起；仍可手动再看，再点“收起”收起。
        composeTestRule.onNodeWithText("不再提示").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("media_tip_bar").assertDoesNotExist()
        composeTestRule.onNodeWithTag("media_tip_btn").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("media_tip_bar").assertExists()
        composeTestRule.onNodeWithText("收起").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("media_tip_bar").assertDoesNotExist()
    }

    @Test
    fun portraitMusicAndShortVideoUseScenarioCapabilityMatrix() {
        val prefs = context.getSharedPreferences("media-ui-contract-capability", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        MediaProfileStore(prefs).save(
            MediaDefaults.defaultConfig().withActiveProfile(HostFamily.OTHER, MediaDefaults.SYSTEM_ID),
        )
        composeTestRule.setContent {
            MyApplicationTheme {
                MediaPresentationView(
                    btManager = manager,
                    onClose = {},
                    launchMode = InputMode.MEDIA_PRESENTATION.id,
                    onModeChange = {},
                    sharedPrefs = prefs,
                    isConnected = false,
                )
            }
        }
        composeTestRule.waitForIdle()
        // 音乐/通用系统媒体：只显示播放/暂停、上一曲、下一曲、音量±、静音。
        listOf("播放/暂停", "上一曲", "下一曲", "音量加", "音量减", "静音").forEach { label ->
            composeTestRule.onNodeWithText(label).assertExists()
        }
        listOf("视频全屏", "亮度加", "亮度减", "上一集", "下一集", "快退", "快进", "换源", "倍速").forEach { label ->
            composeTestRule.onNodeWithText(label).assertDoesNotExist()
        }
    }

    @Test
    fun systemMediaBlindOverlayShowsOnlyTapHintAndNoPrevNext() {
        val prefs = context.getSharedPreferences("media-ui-contract-system-overlay", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        MediaProfileStore(prefs).save(
            MediaDefaults.defaultConfig().withActiveProfile(HostFamily.OTHER, MediaDefaults.SYSTEM_ID),
        )
        composeTestRule.setContent {
            MyApplicationTheme {
                MediaPresentationView(
                    btManager = manager,
                    onClose = {},
                    launchMode = InputMode.MEDIA_PRESENTATION.id,
                    onModeChange = {},
                    sharedPrefs = prefs,
                    isConnected = false,
                    postureOverride = MultimediaPosture.PORTRAIT_HELD,
                )
            }
        }
        composeTestRule.waitForIdle()
        if (composeTestRule.onAllNodesWithTag("media_tip_bar").fetchSemanticsNodes().isNotEmpty()) {
            composeTestRule.onNodeWithText("收起").performClick()
            composeTestRule.waitForIdle()
        }
        composeTestRule.onNodeWithText("盲操手势区").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("开启手势").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("media_gesture_overlay").assertExists()
        composeTestRule.onAllNodesWithText("单击 播放/暂停").onFirst().assertExists()
        composeTestRule.onNodeWithText("上滑", substring = true).assertDoesNotExist()
        composeTestRule.onNodeWithText("下滑", substring = true).assertDoesNotExist()
    }

    @Test
    @Config(sdk = [36], qualifiers = "w360dp-h780dp-port-xhdpi")
    fun shortVideoShowsFullActionMatrixAndExcludesFullscreenAndSource() {
        val prefs = context.getSharedPreferences("media-ui-contract-short", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        MediaProfileStore(prefs).save(
            MediaDefaults.defaultConfig().withActiveProfile(HostFamily.OTHER, MediaDefaults.SHORT_VIDEO_ID),
        )
        composeTestRule.setContent {
            MyApplicationTheme {
                MediaPresentationView(
                    btManager = manager,
                    onClose = {},
                    launchMode = InputMode.MEDIA_PRESENTATION.id,
                    onModeChange = {},
                    sharedPrefs = prefs,
                    isConnected = false,
                )
            }
        }
        composeTestRule.waitForIdle()
        // 短视频/短剧动作矩阵：播放/暂停、上一个/下一个、快退/快进、倍速、亮度±、音量±、静音。
        listOf(
            "播放/暂停", "上一个", "下一个", "快退", "快进", "倍速",
            "亮度加", "亮度减", "音量加", "音量减", "静音",
        ).forEach { label ->
            composeTestRule.onNodeWithText(label).assertExists()
        }
        listOf("上一集", "下一集", "视频全屏", "换源").forEach { label ->
            composeTestRule.onNodeWithText(label).assertDoesNotExist()
        }
        // 快手型独有：进度滑块、竖向倍速行程滑块（不锁定）、指针常驻提示；不出现番茄三个倍速宏。
        composeTestRule.onNodeWithText("进度拖动").assertExists()
        composeTestRule.onNodeWithText("左退右进 · 初始在中间").assertExists()
        composeTestRule.onNodeWithText("需先把主机指针放到视频画面内").assertExists()
        composeTestRule.onAllNodesWithText("需先放指针到画面").onFirst().assertExists()
        composeTestRule.onNodeWithTag("kuaishou_speed_travel_slider").assertExists()
        composeTestRule.onNodeWithContentDescription("竖向滑块调倍速行程，当前6步，不锁定").assertExists()
        composeTestRule.onNodeWithText("倍速：已锁定").assertDoesNotExist()
        listOf("临时倍速", "锁定倍速", "取消倍速（仅已锁定时按）").forEach { label ->
            composeTestRule.onNodeWithText(label).assertDoesNotExist()
        }
    }

    @Test
    @Config(sdk = [36], qualifiers = "w360dp-h780dp-port-xhdpi")
    fun longPressOnMediaButtonDoesNotEnterEditOrOpenRepair() {
        val prefs = context.getSharedPreferences("media-ui-contract-longpress", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        MediaProfileStore(prefs).save(
            MediaDefaults.defaultConfig().withActiveProfile(HostFamily.OTHER, MediaDefaults.SHORT_VIDEO_ID),
        )
        composeTestRule.setContent {
            MyApplicationTheme {
                MediaPresentationView(
                    btManager = manager,
                    onClose = {},
                    launchMode = InputMode.MEDIA_PRESENTATION.id,
                    onModeChange = {},
                    sharedPrefs = prefs,
                    isConnected = false,
                    postureOverride = MultimediaPosture.PORTRAIT_HELD,
                )
            }
        }
        composeTestRule.waitForIdle()
        if (composeTestRule.onAllNodesWithTag("media_tip_bar").fetchSemanticsNodes().isNotEmpty()) {
            composeTestRule.onNodeWithText("收起").performClick()
            composeTestRule.waitForIdle()
        }
        composeTestRule.onNodeWithContentDescription("快退").performTouchInput { longClick() }
        composeTestRule.waitForIdle()
        // 长按不再进入编辑/修复；编辑只走顶部“编辑按键”按钮。
        composeTestRule.onNodeWithText("测试发送").assertDoesNotExist()
        composeTestRule.onAllNodesWithText("· 改", substring = true).assertCountEquals(0)
        composeTestRule.onNodeWithText("编辑按键").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("完成编辑").assertExists()
        composeTestRule.onAllNodesWithText("· 改", substring = true).onFirst().assertExists()
    }

    @Test
    @Config(sdk = [36], qualifiers = "w360dp-h780dp-port-xhdpi")
    fun fanqieDramaShowsThreeSpeedMacrosLocalLockAndDisabledCancel() {
        val prefs = context.getSharedPreferences("media-ui-contract-fanqie", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        MediaProfileStore(prefs).save(
            MediaDefaults.defaultConfig().withActiveProfile(HostFamily.OTHER, MediaDefaults.FANQIE_DRAMA_ID),
        )
        composeTestRule.setContent {
            MyApplicationTheme {
                MediaPresentationView(
                    btManager = manager,
                    onClose = {},
                    launchMode = InputMode.MEDIA_PRESENTATION.id,
                    onModeChange = {},
                    sharedPrefs = prefs,
                    isConnected = false,
                )
            }
        }
        composeTestRule.waitForIdle()
        if (composeTestRule.onAllNodesWithTag("media_tip_bar").fetchSemanticsNodes().isNotEmpty()) {
            composeTestRule.onNodeWithText("收起").performClick()
            composeTestRule.waitForIdle()
        }
        listOf("临时倍速", "锁定倍速", "取消倍速（仅已锁定时按）", "播放/暂停", "上一个", "下一个").forEach { label ->
            composeTestRule.onNodeWithText(label).assertExists()
        }
        // 番茄不做快进快退滑块，也不混入快手进度/倍速动作。
        composeTestRule.onNodeWithText("进度拖动").assertDoesNotExist()
        composeTestRule.onNodeWithText("快退").assertDoesNotExist()
        composeTestRule.onNodeWithText("快进").assertDoesNotExist()
        // 未锁定时取消倍速禁用并标“仅已锁定时按”；本地状态可手动纠正。
        composeTestRule.onNodeWithText("倍速：未锁定").assertExists()
        composeTestRule.onNodeWithContentDescription("取消倍速（仅已锁定时按）（不可用）").assertExists()
        composeTestRule.onNodeWithTag("fanqie_speed_lock_toggle").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("倍速：已锁定").assertExists()
        composeTestRule.onNodeWithContentDescription("取消倍速（仅已锁定时按）").assertExists()
        composeTestRule.onNodeWithTag("fanqie_speed_lock_toggle").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("倍速：未锁定").assertExists()
    }

    @Test
    @Config(sdk = [36], qualifiers = "w360dp-h780dp-port-xhdpi")
    fun shortVideoParamsCardEditsAutoLongPressMacroAndAutoCopiesBuiltIn() {
        val prefs = context.getSharedPreferences("media-ui-contract-short-params", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        MediaProfileStore(prefs).save(
            MediaDefaults.defaultConfig().withActiveProfile(HostFamily.OTHER, MediaDefaults.SHORT_VIDEO_ID),
        )
        composeTestRule.setContent {
            MyApplicationTheme {
                MediaSettingsScreen(sharedPrefs = prefs, onBack = {})
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("短视频参数").assertExists()
        composeTestRule.onNodeWithText("展开参数").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("上/下集自动补长按宏").assertExists()
        composeTestRule.onNodeWithText("上/下集长按保持").assertExists()
        composeTestRule.onNodeWithText("长按阈值").assertExists()
        composeTestRule.onNodeWithText("盲操切集（大的方形滑块）").assertExists()
        composeTestRule.onNodeWithText("盲操相对行程").assertExists()
        composeTestRule.onNodeWithText("快手型短视频（保守模板）").assertExists()
        composeTestRule.onNodeWithTag("step_plus_上/下集拖动步数").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        // 改内置预设参数后自动生成“我的”副本并记住；内置模板不变。
        val saved = MediaProfileStore(prefs).load()
        val active = saved.activeProfile(HostFamily.OTHER)
        assert(active.id.startsWith("custom_")) { "应自动生成我的副本，实际=${active.id}" }
        assertEquals(MediaDefaults.MACRO_STEPS_DEFAULT + 1, active.binding(MediaAction.PREV).macroSteps)
        assertEquals(MediaDefaults.MACRO_STEPS_DEFAULT + 1, active.binding(MediaAction.NEXT).macroSteps)
        assertEquals(MediaDefaults.MACRO_STEPS_DEFAULT, saved.profileById(MediaDefaults.SHORT_VIDEO_ID)!!.binding(MediaAction.PREV).macroSteps)
        assertEquals(MediaDefaults.AUTO_LONG_PRESS_DEFAULT, active.binding(MediaAction.PREV).macroHoldMs)
        composeTestRule.onNodeWithTag("short_episode_reverse_btn").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        val reversed = MediaProfileStore(prefs).load().activeProfile(HostFamily.OTHER)
        assert(reversed.binding(MediaAction.PREV).macroStepY < 0)
        assert(reversed.binding(MediaAction.NEXT).macroStepY > 0)
        // 盲操相对行程可调并持久化。
        val beforeBlind = MediaProfileStore(prefs).load().blindSwipeTravelUnits
        composeTestRule.onNodeWithTag("step_plus_盲操相对行程").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        val afterBlind = MediaProfileStore(prefs).load().blindSwipeTravelUnits
        assertEquals((beforeBlind + 8).coerceAtMost(MediaDefaults.BLIND_SWIPE_TRAVEL_MAX), afterBlind)
        composeTestRule.onNodeWithText("收起参数").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("上/下集自动补长按宏").assertDoesNotExist()
    }

    @Test
    fun shortVideoRepairDialogCyclesReverseWheelAndSavesWithGuidance() {
        val short = MediaDefaults.defaultProfiles().first { it.id == MediaDefaults.SHORT_VIDEO_ID }
        val current = short.binding(MediaAction.NEXT)
        var tested: ActionBinding? = null
        var saved: ActionBinding? = null
        composeTestRule.setContent {
            MyApplicationTheme {
                MediaRepairDialog(
                    action = MediaAction.NEXT,
                    profile = short,
                    currentBinding = current,
                    onDismiss = {},
                    onTest = {
                        tested = it
                        true
                    },
                    onSave = { saved = it },
                    onRestoreDefault = {},
                )
            }
        }
        composeTestRule.onNodeWithText("可试按键 1/10：鼠标宏（自动补长按后上滑）").assertExists()
        composeTestRule.onNodeWithText("测试发送").performClick()
        assert(tested!!.channel == dev.arnv.bluke.media.MediaChannel.MOUSE_MACRO && tested!!.macroStepY < 0)
        composeTestRule.onNodeWithText("没反应，换下一个").performClick()
        composeTestRule.onNodeWithText("可试按键 2/10：鼠标宏（自动补长按后下滑）").assertExists()
        assert(tested!!.macroStepY > 0)
        composeTestRule.onNodeWithText("没反应，换下一个").performClick()
        composeTestRule.onNodeWithText("可试按键 3/10：滚轮向下（长行程）").assertExists()
        composeTestRule.onNodeWithText("测试发送").performClick()
        assertEquals(-MediaDefaults.SHORT_WHEEL_STEPS, tested!!.wheelSteps)
        composeTestRule.onNodeWithText("这个有效，保存").performClick()
        assertEquals(-MediaDefaults.SHORT_WHEEL_STEPS, saved!!.wheelSteps)
        composeTestRule.onNodeWithText("该App可能不支持外部键", substring = true).assertExists()
        composeTestRule.onNodeWithText("触控板", substring = true).assertExists()
    }
}
