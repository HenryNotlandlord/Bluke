package dev.arnv.bluke.ui

import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.SharedPreferences
import android.hardware.SensorManager
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.KeyEvent
import android.view.OrientationEventListener
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.BrightnessHigh
import androidx.compose.material.icons.filled.BrightnessLow
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import androidx.core.content.edit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.arnv.bluke.QuickCycleActivity
import dev.arnv.bluke.R
import dev.arnv.bluke.RemoteVolumeKeyHost
import dev.arnv.bluke.bluetooth.BluetoothKeyboardManager
import dev.arnv.bluke.bluetooth.ConsumerControl
import dev.arnv.bluke.bluetooth.InputOwner
import dev.arnv.bluke.media.ActionBinding
import dev.arnv.bluke.media.MediaAction
import dev.arnv.bluke.media.MediaActionController
import dev.arnv.bluke.media.MediaChannel
import dev.arnv.bluke.media.MediaDefaults
import dev.arnv.bluke.media.MediaGestureConfig
import dev.arnv.bluke.media.MediaProfile
import dev.arnv.bluke.media.MediaProfileStore
import dev.arnv.bluke.media.MediaTransport
import dev.arnv.bluke.media.MediaVerification
import dev.arnv.bluke.media.ProfileCategory
import dev.arnv.bluke.media.ShortVideoFlavor
import dev.arnv.bluke.media.mediaGestureHint
import dev.arnv.bluke.media.mediaPresetTip
import dev.arnv.bluke.media.resolveHostFamily
import dev.arnv.bluke.sound.MouseSoundButton
import dev.arnv.bluke.sound.MouseSoundPlayer
import kotlin.math.abs
import kotlin.math.min
import kotlinx.coroutines.delay

// 明度分层（由暗到亮）：画布 → 控制面板 → 面板/顶栏 → 次要按钮 → 常用媒体按钮 → 选中态。
// 颜色从 LocalMediaPalette 读取，支持深蓝 / 深灰两套持久化配色。
private val RemoteCanvasColor: Color
    @Composable get() = LocalMediaPalette.current.canvas
private val MediaControlPanelColor: Color
    @Composable get() = LocalMediaPalette.current.controlPanel
private val MediaPanelColor: Color
    @Composable get() = LocalMediaPalette.current.panel
private val MediaBorderColor: Color
    @Composable get() = LocalMediaPalette.current.border
private val RemoteFixedButtonColor: Color
    @Composable get() = LocalMediaPalette.current.fixedButton
private val RemoteToolButtonColor: Color
    @Composable get() = LocalMediaPalette.current.toolButton
private val RemoteButtonColor: Color
    @Composable get() = LocalMediaPalette.current.button
private val RemoteTouchpadColor: Color
    @Composable get() = LocalMediaPalette.current.touchpad
private val RemoteContentColor: Color
    @Composable get() = LocalMediaPalette.current.content
private val RemoteMutedColor: Color
    @Composable get() = LocalMediaPalette.current.muted
private val MediaSelectedColor: Color
    @Composable get() = LocalMediaPalette.current.selected
private val MediaSelectedBorder: Color
    @Composable get() = LocalMediaPalette.current.selectedBorder
private val MediaSelectedTextColor: Color
    @Composable get() = LocalMediaPalette.current.selectedText
private val MediaAccentColor: Color
    @Composable get() = LocalMediaPalette.current.accent
private val MediaSwitchOnColor: Color
    @Composable get() = LocalMediaPalette.current.switchOn
private val TipWarmColor: Color
    @Composable get() = LocalMediaPalette.current.tipWarm.copy(alpha = 0.94f)
private val TipWarmText: Color
    @Composable get() = LocalMediaPalette.current.tipWarmText
private val TipWarmAccent: Color
    @Composable get() = LocalMediaPalette.current.tipWarmAccent
private val MediaDialogCardColor: Color
    @Composable get() = LocalMediaPalette.current.dialogCard

private fun isToolAction(action: MediaAction): Boolean = when (action) {
    MediaAction.SOURCE_SWITCH, MediaAction.SPEED,
    MediaAction.TEMP_SPEED, MediaAction.LOCK_SPEED, MediaAction.CANCEL_SPEED,
    MediaAction.BRIGHTNESS_UP, MediaAction.BRIGHTNESS_DOWN -> true
    else -> false
}

@Composable
private fun mediaButtonColor(action: MediaAction): Color =
    if (isToolAction(action)) RemoteToolButtonColor else RemoteButtonColor

/** 柔和彩色图标：只改图标颜色，不改变按钮底色和文字对比。 */
@Composable
private fun mediaActionIconTint(action: MediaAction): Color = when (action) {
    MediaAction.PLAY_PAUSE -> Color(0xFF9AD6A8)
    MediaAction.PREV, MediaAction.NEXT -> Color(0xFF9DC2F0)
    MediaAction.REWIND, MediaAction.FAST_FORWARD -> Color(0xFFE6BE86)
    MediaAction.VIDEO_FULLSCREEN -> Color(0xFF8ECFD2)
    MediaAction.SOURCE_SWITCH -> Color(0xFFE7A98A)
    MediaAction.SPEED, MediaAction.TEMP_SPEED, MediaAction.LOCK_SPEED, MediaAction.CANCEL_SPEED -> Color(0xFFC2B2EF)
    MediaAction.VOL_UP, MediaAction.VOL_DOWN, MediaAction.MUTE -> Color(0xFF9DC2F0)
    MediaAction.BRIGHTNESS_UP, MediaAction.BRIGHTNESS_DOWN -> Color(0xFFE8D08E)
}

internal enum class MultimediaPosture {
    LANDSCAPE,
    PORTRAIT_HELD,
}

internal fun multimediaPostureForDegrees(
    degrees: Int,
    current: MultimediaPosture,
): MultimediaPosture {
    if (degrees == OrientationEventListener.ORIENTATION_UNKNOWN) return current
    val normalized = ((degrees % 360) + 360) % 360
    fun distanceTo(target: Int): Int {
        val direct = abs(normalized - target)
        return min(direct, 360 - direct)
    }
    val portraitDistance = min(distanceTo(0), distanceTo(180))
    val landscapeDistance = min(distanceTo(90), distanceTo(270))
    return when {
        portraitDistance <= POSTURE_ENTRY_DEGREES -> MultimediaPosture.PORTRAIT_HELD
        landscapeDistance <= POSTURE_ENTRY_DEGREES -> MultimediaPosture.LANDSCAPE
        else -> current
    }
}

internal class MultimediaPostureStabilizer(
    initial: MultimediaPosture,
    private val stabilityMillis: Long = POSTURE_STABILITY_MILLIS,
) {
    var current: MultimediaPosture = initial
        private set
    private var candidate: MultimediaPosture? = null
    private var candidateSinceMillis = 0L

    fun update(degrees: Int, nowMillis: Long): MultimediaPosture {
        val next = multimediaPostureForDegrees(degrees, current)
        if (next == current) {
            candidate = null
            return current
        }
        if (candidate != next) {
            candidate = next
            candidateSinceMillis = nowMillis
            return current
        }
        if (nowMillis - candidateSinceMillis >= stabilityMillis) {
            current = next
            candidate = null
        }
        return current
    }
}

internal fun consumerControlForHardwareVolumeKey(keyCode: Int): ConsumerControl? = when (keyCode) {
    KeyEvent.KEYCODE_VOLUME_UP -> ConsumerControl.VOLUME_UP
    KeyEvent.KEYCODE_VOLUME_DOWN -> ConsumerControl.VOLUME_DOWN
    else -> null
}

internal fun mediaActionForHardwareVolumeKey(keyCode: Int): MediaAction? = when (keyCode) {
    KeyEvent.KEYCODE_VOLUME_UP -> MediaAction.VOL_UP
    KeyEvent.KEYCODE_VOLUME_DOWN -> MediaAction.VOL_DOWN
    else -> null
}

@Composable
internal fun MediaPresentationView(
    btManager: BluetoothKeyboardManager,
    onClose: () -> Unit,
    launchMode: Int,
    onModeChange: (Int) -> Unit,
    sharedPrefs: SharedPreferences,
    isConnected: Boolean,
    postureOverride: MultimediaPosture? = null,
    mouseSoundPlayer: MouseSoundPlayer? = null,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val volumeKeyHost = remember(context) { context.findRemoteVolumeKeyHost() }
    val useHardwareVolumeButtons = sharedPrefs.getBoolean(HARDWARE_VOLUME_REMOTE_PREFERENCE, false)
    var isForeground by remember {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
    }
    var posture by rememberSaveable { mutableStateOf(MultimediaPosture.LANDSCAPE) }
    var sensitivity by remember {
        mutableFloatStateOf(sharedPrefs.getFloat("touchpad_sensitivity", 1.5f))
    }
    var scrollSensitivity by remember {
        mutableFloatStateOf(sharedPrefs.getFloat("touchpad_scroll_sensitivity", 1f))
    }
    var isVibrationEnabled by remember {
        mutableStateOf(sharedPrefs.getBoolean("touchpad_vibration_enabled", true))
    }
    val mediaStore = remember(sharedPrefs) { MediaProfileStore(sharedPrefs) }
    var mediaConfig by remember { mutableStateOf(mediaStore.load()) }
    var showProfilePicker by remember { mutableStateOf(false) }
    var repairTarget by remember { mutableStateOf<MediaAction?>(null) }
    var interfaceFullscreen by remember {
        mutableStateOf(sharedPrefs.getBoolean(INTERFACE_FULLSCREEN_PREFERENCE, false))
    }
    var editMode by rememberSaveable { mutableStateOf(false) }
    var bottomMode by rememberSaveable { mutableIntStateOf(0) }
    var tipExpanded by rememberSaveable { mutableStateOf(false) }
    var tipSuppressed by remember {
        mutableStateOf(sharedPrefs.getBoolean(TIP_SUPPRESSED_PREFERENCE, false))
    }
    var paletteMode by remember {
        mutableStateOf(sharedPrefs.getString(PALETTE_PREFERENCE, PALETTE_BLUE) ?: PALETTE_BLUE)
    }
    val palette = if (paletteMode == PALETTE_GRAY) MediaPalette.Gray else MediaPalette.Blue
    val connectedDevice by btManager.connectedDevice.collectAsState()
    val connectedDeviceName = try {
        (connectedDevice ?: btManager.getReconnectTarget())?.name
    } catch (_: SecurityException) {
        null
    }
    val connectedAddress = try {
        connectedDevice?.address
    } catch (_: SecurityException) {
        null
    }
    val configuration = LocalConfiguration.current
    val hostFamily = resolveHostFamily(mediaConfig.manualHost, connectedDeviceName)
    val activeProfile = mediaConfig.activeProfile(hostFamily)
    val gestureConfig = remember(
        mediaConfig.gestureSensitivity,
        mediaConfig.longPressThresholdMs,
        mediaConfig.blindHoldMs,
        mediaConfig.blindSwipeTravelUnits,
        mediaConfig.blindSwipeMinVelocityDpPerSec,
        mediaConfig.blindSwipeMinDistanceDp,
    ) {
        MediaGestureConfig(
            sensitivity = mediaConfig.gestureSensitivity,
            longPressMinMs = mediaConfig.longPressThresholdMs.toLong(),
            blindHoldMs = mediaConfig.blindHoldMs,
            blindSwipeTravelUnits = mediaConfig.blindSwipeTravelUnits,
            blindSwipeMinVelocityDpPerSec = mediaConfig.blindSwipeMinVelocityDpPerSec,
            blindSwipeMinDistanceDp = mediaConfig.blindSwipeMinDistanceDp,
        )
    }
    val mediaScope = rememberCoroutineScope()
    val mediaController = remember(btManager) {
        MediaActionController(
            transport = object : MediaTransport {
                override fun sendConsumer(usageId: Int?) = btManager.sendMediaConsumerUsage(usageId)
                override fun sendKey(keyCode: Int, isPress: Boolean) = btManager.sendMediaKey(keyCode, isPress)
                override fun sendWheel(steps: Int) = btManager.sendMouseReport(
                    buttons = 0,
                    x = 0,
                    y = 0,
                    wheel = steps.coerceIn(-127, 127).toByte(),
                    owner = InputOwner.MEDIA,
                )
                override fun sendMouseClick(isPress: Boolean) = btManager.sendMouseReport(
                    buttons = if (isPress) 1 else 0,
                    x = 0,
                    y = 0,
                    wheel = 0,
                    owner = InputOwner.MEDIA,
                )
                override fun sendMouseDrag(dx: Int, dy: Int) = btManager.sendMouseReport(
                    buttons = 1,
                    x = dx.coerceIn(-127, 127).toByte(),
                    y = dy.coerceIn(-127, 127).toByte(),
                    wheel = 0,
                    owner = InputOwner.MEDIA,
                )
                override fun sendMouseMove(dx: Int, dy: Int) = btManager.sendMouseReport(
                    buttons = 0,
                    x = dx.coerceIn(-127, 127).toByte(),
                    y = dy.coerceIn(-127, 127).toByte(),
                    wheel = 0,
                    owner = InputOwner.MEDIA,
                )
                override fun releaseAll() = btManager.releaseMediaInputs()
            },
            scope = mediaScope,
            watchdogMillis = mediaConfig.watchdogMillis.toLong(),
        )
    }
    val selectProfile: (String) -> Unit = { profileId ->
        val updated = if (mediaConfig.manualHost == null) {
            mediaConfig.copy(activeProfileIdByHost = dev.arnv.bluke.media.HostFamily.entries.associateWith { profileId })
        } else {
            mediaConfig.withActiveProfile(hostFamily, profileId)
        }
        mediaConfig = mediaStore.save(updated)
        showProfilePicker = false
    }
    // 手势开关即“盲操手势遮罩模式”：开启立即显示遮罩并挂真实手势监听；关闭立即移除遮罩和监听。
    val setGestureMode: (Boolean) -> Unit = { enabled ->
        if (mediaConfig.gestureEnabled != enabled) {
            mediaController.releaseAll()
            mediaConfig = mediaStore.save(mediaConfig.copy(gestureEnabled = enabled))
        }
    }
    val toggleGesture: () -> Unit = { setGestureMode(!mediaConfig.gestureEnabled) }
    val togglePalette: () -> Unit = {
        val next = if (paletteMode == PALETTE_GRAY) PALETTE_BLUE else PALETTE_GRAY
        paletteMode = next
        sharedPrefs.edit { putString(PALETTE_PREFERENCE, next) }
    }
    val updateInterfaceFullscreen: (Boolean) -> Unit = { value ->
        interfaceFullscreen = value
        sharedPrefs.edit { putBoolean(INTERFACE_FULLSCREEN_PREFERENCE, value) }
    }

    DisposableEffect(mediaController) {
        onDispose {
            mediaController.releaseAll()
            mediaController.clearSpeedLock()
        }
    }
    LaunchedEffect(activeProfile, mediaConfig.forceShowAll) {
        mediaController.setForceShowAll(mediaConfig.forceShowAll)
        mediaController.setProfile(activeProfile)
    }
    LaunchedEffect(mediaConfig.watchdogMillis) {
        mediaController.setWatchdogMillis(mediaConfig.watchdogMillis.toLong())
    }
    LaunchedEffect(mediaConfig.progressHoldMs) {
        mediaController.setProgressHoldMs(mediaConfig.progressHoldMs)
    }
    val updateShortBinding: (MediaAction, (ActionBinding) -> ActionBinding) -> Unit = { action, transform ->
        val current = mediaConfig.activeProfile(hostFamily)
        val updated = transform(current.binding(action))
        mediaConfig = mediaStore.saveBindingEdit(mediaConfig, current.id, action, updated)
    }
    LaunchedEffect(isConnected, connectedAddress) {
        mediaController.releaseAll()
        mediaController.clearSpeedLock()
        if (!isConnected) {
            val latest = mediaStore.load()
            if (latest.gestureEnabled) mediaConfig = mediaStore.save(latest.copy(gestureEnabled = false))
        }
    }
    // Rotation or fold/unfold changes the configuration size; release held input first.
    LaunchedEffect(configuration.screenWidthDp, configuration.screenHeightDp) {
        mediaController.releaseAll()
    }
    val isWebLike = MediaDefaults.presetCategory(activeProfile) == ProfileCategory.WEB ||
        MediaDefaults.presetCategory(activeProfile) == ProfileCategory.SCRIPT
    val presetTipText = remember(activeProfile.id, activeProfile.bindings, mediaConfig.gestureEnabled, isWebLike) {
        mediaPresetTip(activeProfile, isWebLike, mediaConfig.gestureEnabled)
    }
    val tipText = if (editMode) {
        "编辑模式：点媒体按钮修改按键；中间的上下方向键、左方向键、右方向键、回车键、退格键、空格键、退出键和触控板/滚轮是固定按键，不随预设变化。"
    } else if (isConnected) {
        presetTipText
    } else {
        presetTipText + " · 未连接主机：只能编辑和修复预设，按键不会发送。"
    }
    LaunchedEffect(activeProfile.id, mediaConfig.gestureEnabled) {
        if (mediaConfig.gestureEnabled) {
            // 盲操遮罩开启时不展开长提示条，避免占用空间或遮挡手势区。
            tipExpanded = false
        } else if (!tipSuppressed && !editMode) {
            tipExpanded = true
            delay(3500)
            if (!editMode && !mediaConfig.gestureEnabled) tipExpanded = false
        }
    }
    LaunchedEffect(editMode) {
        if (editMode) {
            tipExpanded = true
        } else if (!tipSuppressed) {
            tipExpanded = true
            delay(2800)
            if (!editMode) tipExpanded = false
        }
    }
    BackHandler(enabled = interfaceFullscreen) { updateInterfaceFullscreen(false) }
    // 系统返回键优先退出盲操手势遮罩。
    BackHandler(enabled = mediaConfig.gestureEnabled) { setGestureMode(false) }

    @Suppress("DEPRECATION")
    fun triggerVibration(milliseconds: Long) {
        if (!isVibrationEnabled) return
        runCatching {
            val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            vibrator?.vibrate(
                VibrationEffect.createOneShot(milliseconds, VibrationEffect.DEFAULT_AMPLITUDE),
            )
        }
    }

    DisposableEffect(context, postureOverride) {
        if (postureOverride != null) {
            posture = postureOverride
            onDispose {}
        } else {
            val stabilizer = MultimediaPostureStabilizer(posture)
            val listener = object : OrientationEventListener(context, SensorManager.SENSOR_DELAY_UI) {
                override fun onOrientationChanged(orientation: Int) {
                    posture = stabilizer.update(orientation, SystemClock.elapsedRealtime())
                }
            }
            if (listener.canDetectOrientation()) listener.enable()
            onDispose { listener.disable() }
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> isForeground = true
                Lifecycle.Event.ON_RESUME -> mediaConfig = mediaStore.load()
                Lifecycle.Event.ON_PAUSE -> {
                    mediaController.releaseAll()
                    mediaController.clearSpeedLock()
                    val latest = mediaStore.load()
                    if (latest.gestureEnabled) {
                        mediaConfig = mediaStore.save(latest.copy(gestureEnabled = false))
                    }
                }
                Lifecycle.Event.ON_STOP -> {
                    isForeground = false
                    mediaController.releaseAll()
                    mediaController.clearSpeedLock()
                    val latest = mediaStore.load()
                    if (latest.gestureEnabled) {
                        mediaConfig = mediaStore.save(latest.copy(gestureEnabled = false))
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    DisposableEffect(volumeKeyHost, useHardwareVolumeButtons, isForeground, btManager) {
        if (useHardwareVolumeButtons && isForeground) {
            volumeKeyHost?.setRemoteVolumeKeyHandler { keyCode, isPressed ->
                mediaActionForHardwareVolumeKey(keyCode)?.let { action ->
                    if (isPressed) {
                        mediaController.onActionDown(action, source = "音量键")
                    } else {
                        mediaController.onActionUp(action)
                    }
                }
            }
        }
        onDispose {
            volumeKeyHost?.setRemoteVolumeKeyHandler(null)
            mediaController.releaseAll()
        }
    }

    // 以真实屏幕方向/宽高比判断竖屏：竖屏立即走竖屏重排，不依赖方向传感器是否可用。
    val configurationPortrait = configuration.screenWidthDp <= configuration.screenHeightDp
    val resolvedPosture = postureOverride ?: if (configurationPortrait) {
        MultimediaPosture.PORTRAIT_HELD
    } else {
        posture
    }
    LaunchedEffect(resolvedPosture) {
        mediaController.releaseAll()
    }
    LaunchedEffect(hostFamily) {
        mediaController.releaseAll()
        mediaController.clearSpeedLock()
        val latest = mediaStore.load()
        if (latest.gestureEnabled) mediaConfig = mediaStore.save(latest.copy(gestureEnabled = false))
    }
    LaunchedEffect(activeProfile.id) {
        mediaController.releaseAll()
        mediaController.clearSpeedLock()
        val latest = mediaStore.load()
        if (latest.gestureEnabled) mediaConfig = mediaStore.save(latest.copy(gestureEnabled = false))
    }
    // 离开多媒体模块时关闭遮罩，避免下次进入仍停在盲操遮罩。
    DisposableEffect(mediaStore) {
        onDispose {
            val latest = mediaStore.load()
            if (latest.gestureEnabled) mediaStore.save(latest.copy(gestureEnabled = false))
        }
    }
    val cycleSensitivity = {
        sensitivity = nextTouchpadSpeed(sensitivity)
        sharedPrefs.edit { putFloat("touchpad_sensitivity", sensitivity) }
        triggerVibration(15)
    }
    val cycleScrollSensitivity = {
        scrollSensitivity = nextTouchpadSpeed(scrollSensitivity)
        sharedPrefs.edit { putFloat("touchpad_scroll_sensitivity", scrollSensitivity) }
        triggerVibration(15)
    }
    val cycleMode = {
        onModeChange(nextEnabledInputModeId(launchMode, sharedPrefs.enabledInputModes()))
    }
    val toggleVibration = {
        isVibrationEnabled = !isVibrationEnabled
        sharedPrefs.edit { putBoolean("touchpad_vibration_enabled", isVibrationEnabled) }
        triggerVibration(35)
    }
    val rootModifier = Modifier
        .fillMaxSize()
        .background(palette.canvas)
        .testTag("media_presentation_view_root")

    val tipCollapse: () -> Unit = { tipExpanded = false }
    val tipNever: () -> Unit = {
        tipSuppressed = true
        sharedPrefs.edit { putBoolean(TIP_SUPPRESSED_PREFERENCE, true) }
        tipExpanded = false
    }
    CompositionLocalProvider(LocalMediaPalette provides palette) {
        Box(modifier = rootModifier) {
            if (resolvedPosture == MultimediaPosture.LANDSCAPE) {
                Column(modifier = Modifier.fillMaxSize()) {
                    if (interfaceFullscreen) {
                        FullscreenExitBar(onExit = { updateInterfaceFullscreen(false) })
                    } else {
                        MultimediaTopBar(
                            btManager = btManager,
                            onClose = onClose,
                            launchMode = launchMode,
                            onModeChange = onModeChange,
                            sharedPrefs = sharedPrefs,
                            isConnected = isConnected,
                            sensitivity = sensitivity,
                            onSensitivityChange = cycleSensitivity,
                            scrollSensitivity = scrollSensitivity,
                            onScrollSensitivityChange = cycleScrollSensitivity,
                            isVibrationEnabled = isVibrationEnabled,
                            onToggleVibration = toggleVibration,
                            profileName = MediaDefaults.shortName(activeProfile),
                            gestureEnabled = mediaConfig.gestureEnabled,
                            onProfileClick = { showProfilePicker = true },
                            onToggleGesture = toggleGesture,
                            palette = palette,
                            onTogglePalette = togglePalette,
                            onInterfaceFullscreenToggle = { updateInterfaceFullscreen(true) },
                            editMode = editMode,
                            onEditToggle = { editMode = !editMode },
                            onTipClick = { tipExpanded = true },
                            tipExpanded = tipExpanded,
                        )
                    }
                    TipBarHost(
                        visible = tipExpanded && !interfaceFullscreen && !mediaConfig.gestureEnabled,
                        text = tipText,
                        onCollapse = tipCollapse,
                        onNever = tipNever,
                    )
                    Box(Modifier.fillMaxSize()) {
                        MultimediaControlCanvas(
                            btManager = btManager,
                            posture = resolvedPosture,
                            sensitivity = sensitivity,
                            scrollSensitivity = scrollSensitivity,
                            triggerVibration = ::triggerVibration,
                            mouseSoundPlayer = mouseSoundPlayer,
                            profile = activeProfile,
                            forceShowAll = mediaConfig.forceShowAll,
                            mediaController = mediaController,
                            editMode = editMode,
                            onRepair = { repairTarget = it },
                            onUpdateBinding = updateShortBinding,
                            modifier = Modifier.fillMaxSize().zIndex(1f),
                        )
                    }
                }
            } else {
                Column(modifier = Modifier.fillMaxSize()) {
                    if (interfaceFullscreen) {
                        FullscreenExitBar(onExit = { updateInterfaceFullscreen(false) })
                    } else {
                        MultimediaPortraitTopBar(
                            btManager = btManager,
                            onClose = onClose,
                            isConnected = isConnected,
                            profileName = MediaDefaults.shortName(activeProfile),
                            onProfileClick = { showProfilePicker = true },
                            onInterfaceFullscreenToggle = { updateInterfaceFullscreen(true) },
                            palette = palette,
                            onTogglePalette = togglePalette,
                            editMode = editMode,
                            onEditToggle = { editMode = !editMode },
                            onTipClick = { tipExpanded = true },
                            tipExpanded = tipExpanded,
                        )
                    }
                    TipBarHost(
                        visible = tipExpanded && !interfaceFullscreen && !mediaConfig.gestureEnabled,
                        text = tipText,
                        onCollapse = tipCollapse,
                        onNever = tipNever,
                    )
                    Box(Modifier.fillMaxSize()) {
                        MultimediaPortraitControls(
                            btManager = btManager,
                            sensitivity = sensitivity,
                            scrollSensitivity = scrollSensitivity,
                            triggerVibration = ::triggerVibration,
                            mouseSoundPlayer = mouseSoundPlayer,
                            profile = activeProfile,
                            forceShowAll = mediaConfig.forceShowAll,
                            mediaController = mediaController,
                            editMode = editMode,
                            gestureConfig = gestureConfig,
                            bottomMode = bottomMode,
                            onBottomModeChange = { bottomMode = it },
                            gestureEnabled = mediaConfig.gestureEnabled,
                            onToggleGesture = toggleGesture,
                            onRepair = { repairTarget = it },
                            onUpdateBinding = updateShortBinding,
                            modifier = Modifier.fillMaxSize().zIndex(1f),
                        )
                    }
                }
            }

            if (showProfilePicker) {
                MediaProfilePickerDialog(
                    profiles = mediaConfig.profiles,
                    activeProfileId = activeProfile.id,
                    isConnected = isConnected,
                    onSelect = { selectProfile(it) },
                    onDismiss = { showProfilePicker = false },
                )
            }

            // 盲操手势遮罩：位于所有按钮和顶栏之上，覆盖并锁住下方控件，只保留中央手势区和退出按钮。
            if (mediaConfig.gestureEnabled) {
                MediaGestureOverlay(
                    profile = activeProfile,
                    config = gestureConfig,
                    controller = mediaController,
                    triggerVibration = ::triggerVibration,
                    onExit = { setGestureMode(false) },
                    modifier = Modifier.fillMaxSize().zIndex(10f),
                )
            }
        }

        repairTarget?.let { action ->
            MediaRepairDialog(
                action = action,
                profile = activeProfile,
                currentBinding = activeProfile.binding(action),
                onDismiss = { repairTarget = null },
                onTest = { binding -> mediaController.testBinding(action, binding, "测试") },
                onSave = { binding ->
                    mediaConfig = mediaStore.saveBindingEdit(mediaConfig, activeProfile.id, action, binding)
                    repairTarget = null
                },
                onRestoreDefault = {
                    mediaConfig = mediaStore.restoreBinding(mediaConfig, activeProfile.id, action)
                    repairTarget = null
                },
            )
        }
    }
}

private const val PALETTE_PREFERENCE = "media_palette_mode"
private const val PALETTE_BLUE = "blue"
private const val PALETTE_GRAY = "gray"

private const val INTERFACE_FULLSCREEN_PREFERENCE = "media_interface_fullscreen"
private const val TIP_SUPPRESSED_PREFERENCE = "media_tip_suppressed"

/** 半透明暖灰提示条：位于布局流中，不覆盖按钮、滚轮和触控区；自动淡出后收起为顶部“提示”图标。 */
@Composable
private fun TipBarHost(
    visible: Boolean,
    text: String,
    onCollapse: () -> Unit,
    onNever: () -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + expandVertically(),
        exit = fadeOut() + shrinkVertically(),
    ) {
        Surface(
            color = TipWarmColor,
            shape = RoundedCornerShape(bottomStart = 10.dp, bottomEnd = 10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("media_tip_bar"),
        ) {
            Row(
                modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 3.dp, bottom = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Default.Info, null, tint = TipWarmAccent, modifier = Modifier.size(13.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    text,
                    color = TipWarmText,
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = onCollapse,
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                ) { Text("收起", color = TipWarmAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                TextButton(
                    onClick = onNever,
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                ) { Text("不再提示", color = TipWarmAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
            }
        }
    }
}

/** 界面全屏时唯一保留的退出按钮，位于布局流中，不遮挡任何媒体按钮。 */
@Composable
private fun FullscreenExitBar(onExit: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ToolbarPill(
            onClick = onExit,
            containerColor = MediaSelectedColor,
            modifier = Modifier.testTag("media_interface_fullscreen_exit_btn"),
        ) {
            Icon(Icons.Default.FullscreenExit, "退出全屏", tint = Color.White, modifier = Modifier.size(12.dp))
            Spacer(Modifier.width(4.dp))
            Text("退出全屏", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun MediaProfilePickerDialog(
    profiles: List<MediaProfile>,
    activeProfileId: String,
    isConnected: Boolean,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val basePresets = profiles.filter { it.builtIn && it.category != ProfileCategory.CUSTOM }
    val customProfiles = profiles.filter { !it.builtIn }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        val screenHeight = LocalConfiguration.current.screenHeightDp.dp
        val listMaxHeight = (screenHeight - 168.dp).coerceAtLeast(120.dp)
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MediaDialogCardColor,
            contentColor = RemoteContentColor,
            tonalElevation = 0.dp,
            shadowElevation = 12.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .testTag("media_profile_picker"),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    "选择软件 / 场景",
                    color = RemoteContentColor,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = listMaxHeight)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (!isConnected) {
                        Surface(shape = RoundedCornerShape(8.dp), color = Color(0xFF4A3614)) {
                            Text(
                                "未连接主机：可以切换、编辑和修复预设；连接主机后按键才会发送。",
                                color = Color(0xFFFFE0B2),
                                fontSize = 11.sp,
                                lineHeight = 15.sp,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            )
                        }
                    }
                    Text("按行为类型", color = RemoteMutedColor, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    basePresets.forEach { profile ->
                        PickerProfileRow(profile, profile.id == activeProfileId, onSelect)
                    }
                    if (customProfiles.isNotEmpty()) {
                        Text("我的自定义覆盖", color = RemoteMutedColor, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        customProfiles.forEach { profile ->
                            PickerProfileRow(profile, profile.id == activeProfileId, onSelect)
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("media_profile_picker_close"),
                    ) {
                        Text("关闭", color = Color(0xFFA9C8F5), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun PickerProfileRow(
    profile: MediaProfile,
    selected: Boolean,
    onSelect: (String) -> Unit,
) {
    val status = MediaDefaults.verificationOf(profile)
    val apps = MediaDefaults.applicableAppsOf(profile)
    Surface(
        onClick = { onSelect(profile.id) },
        shape = RoundedCornerShape(12.dp),
        color = if (selected) Color(0xFF2E4668) else Color(0xFF27313D),
        border = BorderStroke(1.dp, if (selected) MediaSelectedBorder else MediaBorderColor),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    (if (selected) "● " else "○ ") + MediaDefaults.displayName(profile),
                    color = RemoteContentColor,
                    fontSize = 13.sp,
                    lineHeight = 17.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                PresetStatusBadge(status)
            }
            if (apps.isNotEmpty()) {
                Text(
                    "适用软件：${apps.joinToString("、")}",
                    color = RemoteMutedColor,
                    fontSize = 10.sp,
                    lineHeight = 14.sp,
                )
            }
        }
    }
}

@Composable
private fun PresetStatusBadge(status: MediaVerification) {
    val (container, content) = when (status) {
        MediaVerification.VERIFIED -> Color(0xFF2E5944) to Color(0xFFD8F2E2)
        MediaVerification.UNVERIFIED -> Color(0xFF5A4526) to Color(0xFFFFE0B2)
        MediaVerification.LOW_CONFIDENCE -> Color(0xFF46505D) to Color(0xFFE3E9F1)
    }
    Surface(shape = RoundedCornerShape(6.dp), color = container) {
        Text(
            status.label,
            color = content,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun MultimediaControlCanvas(
    btManager: BluetoothKeyboardManager,
    posture: MultimediaPosture,
    sensitivity: Float,
    scrollSensitivity: Float,
    triggerVibration: (Long) -> Unit,
    mouseSoundPlayer: MouseSoundPlayer?,
    profile: MediaProfile,
    forceShowAll: Boolean,
    mediaController: MediaActionController,
    editMode: Boolean,
    onRepair: (MediaAction) -> Unit,
    onUpdateBinding: (MediaAction, (ActionBinding) -> ActionBinding) -> Unit,
    modifier: Modifier,
) {
    BoxWithConstraints(
        modifier = modifier.padding(
            start = if (posture == MultimediaPosture.LANDSCAPE) 32.dp else 24.dp,
            top = if (posture == MultimediaPosture.LANDSCAPE) 4.dp else 28.dp,
            end = if (posture == MultimediaPosture.LANDSCAPE) 13.dp else 23.dp,
            bottom = if (posture == MultimediaPosture.LANDSCAPE) 22.dp else 28.dp,
        ),
    ) {
        val compact = maxHeight < 320.dp
        val controlWidth = when {
            posture == MultimediaPosture.PORTRAIT_HELD -> 48.5f.dp
            compact -> 46.dp
            else -> 52.dp
        }
        val controlHeight = when {
            posture == MultimediaPosture.PORTRAIT_HELD -> 70.dp
            compact -> 46.dp
            else -> 52.dp
        }
        val horizontalGap = when {
            posture == MultimediaPosture.PORTRAIT_HELD -> 7.5f.dp
            compact -> 7.dp
            else -> 8.dp
        }
        val verticalGap = if (compact) 7.dp else 8.dp
        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(if (compact) 18.dp else 24.dp),
        ) {
            MultimediaButtonDeck(
                btManager = btManager,
                posture = posture,
                buttonWidth = controlWidth,
                buttonHeight = controlHeight,
                horizontalGap = horizontalGap,
                verticalGap = verticalGap,
                triggerVibration = triggerVibration,
                profile = profile,
                forceShowAll = forceShowAll,
                mediaController = mediaController,
                editMode = editMode,
                onRepair = onRepair,
                modifier = Modifier
                    .weight(if (posture == MultimediaPosture.LANDSCAPE) 1.025f else 1f)
                    .fillMaxHeight(),
            )
            MultimediaPointerDeck(
                btManager = btManager,
                posture = posture,
                sensitivity = sensitivity,
                scrollSensitivity = scrollSensitivity,
                triggerVibration = triggerVibration,
                mouseSoundPlayer = mouseSoundPlayer,
                compact = compact,
                profile = profile,
                mediaController = mediaController,
                editMode = editMode,
                onSpeedTravelDelta = { delta ->
                    onUpdateBinding(MediaAction.SPEED) { b ->
                        if (b.channel == MediaChannel.MOUSE_MACRO) {
                            b.copy(macroSteps = (b.macroSteps + delta).coerceIn(1, MediaDefaults.MACRO_STEPS_MAX))
                        } else {
                            b
                        }
                    }
                },
                modifier = Modifier
                    .weight(if (posture == MultimediaPosture.LANDSCAPE) 0.975f else 1.08f)
                    .fillMaxHeight(),
            )
        }
    }
}

@Composable
private fun MultimediaButtonDeck(
    btManager: BluetoothKeyboardManager,
    posture: MultimediaPosture,
    buttonWidth: Dp,
    buttonHeight: Dp,
    horizontalGap: Dp,
    verticalGap: Dp,
    triggerVibration: (Long) -> Unit,
    profile: MediaProfile,
    forceShowAll: Boolean,
    mediaController: MediaActionController,
    editMode: Boolean,
    onRepair: (MediaAction) -> Unit,
    modifier: Modifier,
) {
    val contentRotation = if (posture == MultimediaPosture.PORTRAIT_HELD) -90f else 0f
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(horizontalGap * 3),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 按当前预设显示全部已绑定动作；未绑定动作隐藏；强制显示全部时才显示兜底。
        val actionRows = MediaDefaults.panelRows(profile, forceShowAll)
        Column(verticalArrangement = Arrangement.spacedBy(verticalGap)) {
            actionRows.forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(horizontalGap)) {
                    row.forEach { action ->
                        MultimediaMediaActionButton(
                            action = action,
                            profile = profile,
                            forceShowAll = forceShowAll,
                            mediaController = mediaController,
                            width = buttonWidth,
                            height = buttonHeight,
                            contentRotation = contentRotation,
                            triggerVibration = triggerVibration,
                            editMode = editMode,
                            onLongPress = { onRepair(action) },
                        )
                    }
                    repeat(3 - row.size) {
                        Spacer(Modifier.width(buttonWidth).height(buttonHeight))
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(verticalGap)) {
            Row(
                modifier = Modifier.width(buttonWidth * 3 + horizontalGap * 2),
                horizontalArrangement = Arrangement.Center,
            ) {
                MultimediaActionButton(
                    RemoteAction.Key("上方向键", Icons.Default.KeyboardArrowUp, KeyboardLayouts.KEY_UP),
                    btManager,
                    buttonWidth,
                    buttonHeight,
                    triggerVibration = triggerVibration,
                    editMode = editMode,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(horizontalGap)) {
                MultimediaActionButton(
                    RemoteAction.Key("左方向键", Icons.AutoMirrored.Filled.KeyboardArrowLeft, KeyboardLayouts.KEY_LEFT),
                    btManager,
                    buttonWidth,
                    buttonHeight,
                    triggerVibration = triggerVibration,
                    editMode = editMode,
                )
                MultimediaActionButton(
                    RemoteAction.Key("回车", null, KeyboardLayouts.KEY_ENTER),
                    btManager,
                    buttonWidth,
                    buttonHeight,
                    contentRotation,
                    triggerVibration,
                    editMode,
                )
                MultimediaActionButton(
                    RemoteAction.Key("右方向键", Icons.AutoMirrored.Filled.KeyboardArrowRight, KeyboardLayouts.KEY_RIGHT),
                    btManager,
                    buttonWidth,
                    buttonHeight,
                    triggerVibration = triggerVibration,
                    editMode = editMode,
                )
            }
            Row(
                modifier = Modifier.width(buttonWidth * 3 + horizontalGap * 2),
                horizontalArrangement = Arrangement.Center,
            ) {
                MultimediaActionButton(
                    RemoteAction.Key("下方向键", Icons.Default.KeyboardArrowDown, KeyboardLayouts.KEY_DOWN),
                    btManager,
                    buttonWidth,
                    buttonHeight,
                    triggerVibration = triggerVibration,
                    editMode = editMode,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(horizontalGap)) {
                MultimediaActionButton(
                    RemoteAction.Key("退格", null, KeyboardLayouts.KEY_BACKSPACE),
                    btManager,
                    buttonWidth,
                    buttonHeight,
                    contentRotation,
                    triggerVibration,
                    editMode,
                )
                MultimediaActionButton(
                    RemoteAction.Key("空格", null, KeyboardLayouts.KEY_SPACE),
                    btManager,
                    buttonWidth,
                    buttonHeight,
                    contentRotation,
                    triggerVibration,
                    editMode,
                )
                MultimediaActionButton(
                    RemoteAction.Key("退出", null, KeyboardLayouts.KEY_ESC),
                    btManager,
                    buttonWidth,
                    buttonHeight,
                    contentRotation,
                    triggerVibration,
                    editMode,
                )
            }
        }
    }
}

@Composable
private fun MultimediaPointerDeck(
    btManager: BluetoothKeyboardManager,
    posture: MultimediaPosture,
    sensitivity: Float,
    scrollSensitivity: Float,
    triggerVibration: (Long) -> Unit,
    mouseSoundPlayer: MouseSoundPlayer?,
    compact: Boolean,
    profile: MediaProfile,
    mediaController: MediaActionController,
    editMode: Boolean,
    onSpeedTravelDelta: (Int) -> Unit,
    modifier: Modifier,
) {
    val gap = if (compact) 7.dp else 8.dp
    val navigationWidth = if (compact) 52.dp else 60.dp
    val mouseThickness = if (compact) 38.dp else 42.dp
    val flavor = MediaDefaults.shortFlavorOf(profile)
    if (posture == MultimediaPosture.LANDSCAPE) {
        Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(gap)) {
            Column(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(gap),
            ) {
                MultimediaTouchpad(
                    btManager,
                    sensitivity,
                    scrollSensitivity,
                    triggerVibration,
                    mouseSoundPlayer,
                    Modifier.weight(1f).fillMaxWidth(),
                )
                if (flavor == ShortVideoFlavor.FANQIE) {
                    FanqieSpeedLockBar(mediaController, compact = true, modifier = Modifier.fillMaxWidth())
                }
                if (flavor == ShortVideoFlavor.KUAISHOU && !editMode) {
                    Row(
                        modifier = Modifier.fillMaxWidth().height(if (compact) 44.dp else 52.dp),
                        horizontalArrangement = Arrangement.spacedBy(gap),
                    ) {
                        KuaishouSpeedTravelSlider(
                            steps = profile.binding(MediaAction.SPEED).macroSteps,
                            onDelta = onSpeedTravelDelta,
                            compact = true,
                            modifier = Modifier.width(40.dp).fillMaxHeight(),
                        )
                        KuaishouProgressSlider(
                            mediaController,
                            compact = true,
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        )
                    }
                }
                MouseButtonRow(btManager, Modifier.fillMaxWidth().height(mouseThickness), gap, triggerVibration, mouseSoundPlayer)
            }
            SlideNavigationColumn(btManager, Modifier.width(navigationWidth).fillMaxHeight(), gap, triggerVibration)
        }
    } else {
        Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(gap)) {
            Column(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(gap),
            ) {
                SlideNavigationRow(btManager, Modifier.fillMaxWidth().height(mouseThickness), gap, triggerVibration)
                MultimediaTouchpad(
                    btManager,
                    sensitivity,
                    scrollSensitivity,
                    triggerVibration,
                    mouseSoundPlayer,
                    Modifier.weight(1f).fillMaxWidth(),
                )
                if (flavor == ShortVideoFlavor.FANQIE) {
                    FanqieSpeedLockBar(mediaController, compact = true, modifier = Modifier.fillMaxWidth())
                }
                if (flavor == ShortVideoFlavor.KUAISHOU && !editMode) {
                    Row(
                        modifier = Modifier.fillMaxWidth().height(if (compact) 44.dp else 52.dp),
                        horizontalArrangement = Arrangement.spacedBy(gap),
                    ) {
                        KuaishouSpeedTravelSlider(
                            steps = profile.binding(MediaAction.SPEED).macroSteps,
                            onDelta = onSpeedTravelDelta,
                            compact = true,
                            modifier = Modifier.width(40.dp).fillMaxHeight(),
                        )
                        KuaishouProgressSlider(
                            mediaController,
                            compact = true,
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        )
                    }
                }
            }
            MouseButtonColumn(btManager, Modifier.width(mouseThickness).fillMaxHeight(), gap, triggerVibration, mouseSoundPlayer)
        }
    }
}

/**
 * 快手型竖向滑块：上下拖动调整倍速行程（拖动步数），只改行程参数，不锁定倍速。
 */
@Composable
private fun KuaishouSpeedTravelSlider(
    steps: Int,
    onDelta: (Int) -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val currentOnDelta by rememberUpdatedState(onDelta)
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(RemoteTouchpadColor)
            .border(1.dp, MediaBorderColor, RoundedCornerShape(8.dp))
            .testTag("kuaishou_speed_travel_slider")
            .semantics { contentDescription = "竖向滑块调倍速行程，当前${steps}步，不锁定" }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    var lastY = down.position.y
                    var accum = 0f
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            event.changes.forEach { it.consume() }
                            if (event.changes.count { it.pressed } > 1) break
                            val change = event.changes.firstOrNull { it.id == down.id }
                            if (change == null || !change.pressed) break
                            accum += change.position.y - lastY
                            lastY = change.position.y
                            val threshold = 24f
                            while (accum > threshold) {
                                currentOnDelta(+1)
                                accum -= threshold
                            }
                            while (accum < -threshold) {
                                currentOnDelta(-1)
                                accum += threshold
                            }
                        }
                    } finally {
                        // 仅调整行程参数，不发送任何按键，也不改变锁定状态。
                    }
                }
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text("行程", color = RemoteMutedColor, fontSize = if (compact) 6.sp else 7.sp, maxLines = 1)
        Text(
            "${steps}步",
            color = RemoteContentColor,
            fontSize = if (compact) 8.sp else 9.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
    }
}

/**
 * 快手型短剧的进度拖动滑块：按住立即按下左键并保持，先自动补长按，随后左右相对位移发鼠标水平移动；
 * 松手立即补发左键释放并做鼠标归位补偿，滑块回到中间初始位置。纯 HID 无法知道主机进度，未验证。
 */
@Composable
private fun KuaishouProgressSlider(
    mediaController: MediaActionController,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val density = LocalDensity.current
    var dragging by remember { mutableStateOf(false) }
    var thumbOffsetDp by remember { mutableStateOf(0f) }
    Column(modifier = modifier.testTag("kuaishou_progress_slider")) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                "进度拖动",
                color = RemoteContentColor,
                fontSize = if (compact) 9.sp else 10.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                if (dragging) "松手中…" else "左退右进 · 初始在中间",
                color = RemoteMutedColor,
                fontSize = if (compact) 8.sp else 9.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(2.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (compact) 26.dp else 32.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(RemoteTouchpadColor)
                .border(1.dp, MediaBorderColor, RoundedCornerShape(8.dp))
                .testTag("kuaishou_progress_slider_track")
                .pointerInput(mediaController) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
                        if (!mediaController.startProgressDrag("滑块")) return@awaitEachGesture
                        dragging = true
                        thumbOffsetDp = 0f
                        var lastX = down.position.x
                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val pressedCount = event.changes.count { it.pressed }
                                event.changes.forEach { it.consume() }
                                if (pressedCount > 1) break
                                val change = event.changes.firstOrNull { it.id == down.id }
                                if (change == null || !change.pressed) break
                                val dxPx = change.position.x - lastX
                                lastX = change.position.x
                                if (dxPx != 0f) {
                                    val dxDp = dxPx / density.density
                                    mediaController.progressDragBy(dxDp = dxDp)
                                    thumbOffsetDp = (thumbOffsetDp + dxDp).coerceIn(-140f, 140f)
                                }
                            }
                        } finally {
                            // 松手、多指、取消、离开页面都强制补发左键释放，滑块回初始位置。
                            mediaController.endProgressDrag()
                            dragging = false
                            thumbOffsetDp = 0f
                        }
                    }
                },
        ) {
            Box(
                Modifier
                    .align(Alignment.Center)
                    .fillMaxWidth(0.72f)
                    .height(2.dp)
                    .background(MediaBorderColor),
            )
            Box(
                Modifier
                    .align(Alignment.Center)
                    .graphicsLayer { translationX = with(density) { thumbOffsetDp.dp.toPx() } }
                    .size(if (compact) 16.dp else 20.dp)
                    .clip(CircleShape)
                    .background(if (dragging) MediaSwitchOnColor else MediaSelectedBorder),
            )
            Text(
                "需先把主机指针放到视频画面内",
                color = RemoteMutedColor.copy(alpha = 0.85f),
                fontSize = if (compact) 6.sp else 7.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = 4.dp),
            )
        }
    }
}

/** 番茄型本地倍速锁定状态条：纯 HID 无回执，可手动纠正“已锁/未锁”。 */
@Composable
private fun FanqieSpeedLockBar(
    mediaController: MediaActionController,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val locked = mediaController.speedLocked
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(MediaSelectedColor.copy(alpha = 0.55f))
            .border(1.dp, MediaBorderColor, RoundedCornerShape(8.dp))
            .padding(horizontal = 7.dp, vertical = 3.dp)
            .testTag("fanqie_speed_lock_bar"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            "倍速：${if (locked) "已锁定" else "未锁定"}",
            color = RemoteContentColor,
            fontSize = if (compact) 9.sp else 10.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
        Text(
            "本地标记，不代表主机状态",
            color = RemoteMutedColor,
            fontSize = if (compact) 6.sp else 7.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Surface(
            onClick = { mediaController.setSpeedLockedManually(!locked) },
            shape = RoundedCornerShape(6.dp),
            color = RemoteToolButtonColor,
            border = BorderStroke(1.dp, MediaBorderColor),
            modifier = Modifier
                .height(if (compact) 22.dp else 26.dp)
                .testTag("fanqie_speed_lock_toggle"),
        ) {
            Box(
                modifier = Modifier.padding(horizontal = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    if (locked) "手动改为未锁" else "手动改为已锁",
                    color = RemoteContentColor,
                    fontSize = if (compact) 7.sp else 8.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun MultimediaTouchpad(
    btManager: BluetoothKeyboardManager,
    sensitivity: Float,
    scrollSensitivity: Float,
    triggerVibration: (Long) -> Unit,
    mouseSoundPlayer: MouseSoundPlayer?,
    modifier: Modifier,
) {
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(
            modifier = Modifier.weight(1f).fillMaxHeight()
                .clip(RoundedCornerShape(10.dp))
                .background(RemoteTouchpadColor)
                .border(1.dp, MediaBorderColor, RoundedCornerShape(10.dp))
                .testTag("multimedia_touchpad"),
        ) {
            TouchGestureLayer(
                btManager = btManager,
                sensitivity = sensitivity,
                scrollSensitivity = scrollSensitivity,
                buttonMode = TrackpadButtonMode.CLICKPAD,
                triggerVibration = triggerVibration,
                showNumpadLed = false,
                mouseSoundPlayer = mouseSoundPlayer,
            )
            // 触控提示不拦截触摸，只说明操作方式，避免看起来是一大块空白。
            Column(
                modifier = Modifier.align(Alignment.Center).padding(horizontal = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Icon(
                    Icons.Default.Gesture,
                    null,
                    tint = RemoteMutedColor.copy(alpha = 0.5f),
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    "触控板",
                    color = RemoteMutedColor.copy(alpha = 0.72f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    "滑动移动指针 · 轻点单击",
                    color = RemoteMutedColor.copy(alpha = 0.55f),
                    fontSize = 9.sp,
                    textAlign = TextAlign.Center,
                )
            }
        }
        MouseWheelStrip(
            btManager = btManager,
            modifier = Modifier.width(34.dp).fillMaxHeight(),
            mouseSoundPlayer = mouseSoundPlayer,
        )
    }
}

@Composable
private fun SlideNavigationColumn(
    btManager: BluetoothKeyboardManager,
    modifier: Modifier,
    gap: Dp,
    triggerVibration: (Long) -> Unit,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(gap)) {
        MultimediaActionButton(
            RemoteAction.Key("上一页键", Icons.Default.KeyboardArrowUp, KeyboardLayouts.KEY_PAGEUP),
            btManager,
            Modifier.weight(1f).fillMaxWidth(),
            triggerVibration = triggerVibration,
        )
        MultimediaActionButton(
            RemoteAction.Key("下一页键", Icons.Default.KeyboardArrowDown, KeyboardLayouts.KEY_PAGEDOWN),
            btManager,
            Modifier.weight(1f).fillMaxWidth(),
            triggerVibration = triggerVibration,
        )
    }
}

@Composable
private fun SlideNavigationRow(
    btManager: BluetoothKeyboardManager,
    modifier: Modifier,
    gap: Dp,
    triggerVibration: (Long) -> Unit,
) {
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(gap)) {
        MultimediaActionButton(
            RemoteAction.Key("上一页键", Icons.AutoMirrored.Filled.KeyboardArrowLeft, KeyboardLayouts.KEY_PAGEUP),
            btManager,
            Modifier.weight(1f).fillMaxHeight(),
            triggerVibration = triggerVibration,
        )
        MultimediaActionButton(
            RemoteAction.Key("下一页键", Icons.AutoMirrored.Filled.KeyboardArrowRight, KeyboardLayouts.KEY_PAGEDOWN),
            btManager,
            Modifier.weight(1f).fillMaxHeight(),
            triggerVibration = triggerVibration,
        )
    }
}

@Composable
private fun MouseButtonRow(
    btManager: BluetoothKeyboardManager,
    modifier: Modifier,
    gap: Dp,
    triggerVibration: (Long) -> Unit,
    mouseSoundPlayer: MouseSoundPlayer?,
) {
    val resourceContext = androidx.compose.ui.platform.LocalContext.current
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(gap)) {
        MouseHoldButton(resourceContext.getString(R.string.ui_left_mouse_button), 0x01, btManager, Modifier.weight(1f).fillMaxHeight(), triggerVibration, mouseSoundPlayer)
        MouseHoldButton(resourceContext.getString(R.string.ui_middle_mouse_button), 0x04, btManager, Modifier.weight(1f).fillMaxHeight(), triggerVibration, mouseSoundPlayer)
        MouseHoldButton(resourceContext.getString(R.string.ui_right_mouse_button), 0x02, btManager, Modifier.weight(1f).fillMaxHeight(), triggerVibration, mouseSoundPlayer)
    }
}

@Composable
private fun MouseButtonColumn(
    btManager: BluetoothKeyboardManager,
    modifier: Modifier,
    gap: Dp,
    triggerVibration: (Long) -> Unit,
    mouseSoundPlayer: MouseSoundPlayer?,
) {
    val resourceContext = androidx.compose.ui.platform.LocalContext.current
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(gap)) {
        MouseHoldButton(resourceContext.getString(R.string.ui_left_mouse_button), 0x01, btManager, Modifier.weight(1f).fillMaxWidth(), triggerVibration, mouseSoundPlayer)
        MouseHoldButton(resourceContext.getString(R.string.ui_middle_mouse_button), 0x04, btManager, Modifier.weight(1f).fillMaxWidth(), triggerVibration, mouseSoundPlayer)
        MouseHoldButton(resourceContext.getString(R.string.ui_right_mouse_button), 0x02, btManager, Modifier.weight(1f).fillMaxWidth(), triggerVibration, mouseSoundPlayer)
    }
}

@Composable
private fun MouseHoldButton(
    label: String,
    mask: Int,
    btManager: BluetoothKeyboardManager,
    modifier: Modifier,
    triggerVibration: (Long) -> Unit,
    mouseSoundPlayer: MouseSoundPlayer?,
) {
    val soundButton = when (mask) {
        0x02 -> MouseSoundButton.RIGHT
        0x04 -> MouseSoundButton.MIDDLE
        else -> MouseSoundButton.LEFT
    }
    RemoteHoldButton(
        label = label,
        icon = null,
        modifier = modifier,
        fillHeight = true,
        showLabel = false,
        cornerRadius = 8.dp,
        showBorder = false,
        containerColor = RemoteFixedButtonColor,
        contentColor = RemoteContentColor,
        onPressFeedback = { triggerVibration(15) },
        onPressedChange = { pressed ->
            btManager.sendMouseReport(if (pressed) mask.toByte() else 0, 0, 0, 0)
            mouseSoundPlayer?.playButton(soundButton, pressed)
        },
    )
}

@Composable
private fun MultimediaMediaActionButton(
    action: MediaAction,
    profile: MediaProfile,
    forceShowAll: Boolean,
    mediaController: MediaActionController,
    width: Dp,
    height: Dp,
    contentRotation: Float = 0f,
    triggerVibration: (Long) -> Unit,
    editMode: Boolean = false,
    onLongPress: () -> Unit,
) {
    val binding = remember(profile, action, forceShowAll) {
        MediaDefaults.effectiveBinding(action, profile, forceShowAll)
    }
    val savedBinding = profile.binding(action)
    val lockBlocked = action == MediaAction.CANCEL_SPEED &&
        MediaDefaults.shortFlavorOf(profile) == ShortVideoFlavor.FANQIE &&
        !mediaController.speedLocked && !editMode
    val enabled = binding != null && !lockBlocked
    val mouseBound = savedBinding.channel == MediaChannel.MOUSE_CLICK ||
        savedBinding.channel == MediaChannel.MOUSE_MACRO
    val icon = mediaActionIcon(action)
    // 正常模式只显示大图标 + 中文功能名；键名只在编辑/修复/提示模式显示。
    val label = MediaDefaults.buttonLabel(action, profile)
    val badgeName = when {
        savedBinding.isBound -> MediaDefaults.bindingDisplayName(action, savedBinding)
        binding != null -> MediaDefaults.bindingDisplayName(action, binding)
        else -> "未绑定"
    }
    Box(Modifier.width(width).height(height)) {
        RemoteHoldButton(
            label = label,
            icon = icon,
            iconTint = mediaActionIconTint(action),
            iconSize = 16.dp,
            labelFontSize = 9.sp,
            labelMaxLines = 2,
            modifier = Modifier.fillMaxSize(),
            fillHeight = true,
            showLabel = true,
            compactLabel = true,
            contentRotation = contentRotation,
            cornerRadius = 8.dp,
            showBorder = false,
            containerColor = mediaButtonColor(action),
            contentColor = RemoteContentColor,
            enabled = enabled,
            onPressFeedback = { if (enabled) triggerVibration(15) },
            // 已取消长按进入编辑：只能通过顶部“编辑”按钮进入编辑/修改。
            onLongPress = null,
            onPressedChange = { pressed ->
                if (editMode) {
                    if (pressed) onLongPress()
                } else if (pressed) {
                    mediaController.onActionDown(action, source = "按钮")
                } else {
                    mediaController.onActionUp(action)
                }
            },
        )
        if (editMode) {
            Surface(
                shape = RoundedCornerShape(4.dp),
                color = Color(0xFF11151B).copy(alpha = 0.94f),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 2.dp, vertical = 2.dp),
            ) {
                Text(
                    text = "$badgeName · 改",
                    color = Color(0xFFFFE082),
                    fontSize = 6.sp,
                    lineHeight = 7.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .graphicsLayer { rotationZ = contentRotation }
                        .padding(horizontal = 3.dp, vertical = 1.dp),
                )
            }
        } else if (mouseBound) {
            Text(
                text = "需先放指针到画面",
                color = Color(0xFFFFE082),
                fontSize = 5.sp,
                lineHeight = 6.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .graphicsLayer { rotationZ = contentRotation }
                    .padding(horizontal = 1.dp),
            )
        }
    }
}

private fun mediaActionIcon(action: MediaAction): ImageVector? = when (action) {
    MediaAction.PLAY_PAUSE -> Icons.Default.PlayArrow
    MediaAction.NEXT -> Icons.Default.SkipNext
    MediaAction.PREV -> Icons.Default.SkipPrevious
    MediaAction.REWIND -> Icons.Default.FastRewind
    MediaAction.FAST_FORWARD -> Icons.Default.FastForward
    MediaAction.VIDEO_FULLSCREEN -> Icons.Default.Fullscreen
    MediaAction.SOURCE_SWITCH -> Icons.Default.SwapHoriz
    MediaAction.SPEED -> Icons.Default.Speed
    MediaAction.TEMP_SPEED -> Icons.Default.Speed
    MediaAction.LOCK_SPEED -> Icons.Default.Lock
    MediaAction.CANCEL_SPEED -> Icons.Default.LockOpen
    MediaAction.VOL_UP -> Icons.AutoMirrored.Filled.VolumeUp
    MediaAction.VOL_DOWN -> Icons.AutoMirrored.Filled.VolumeDown
    MediaAction.MUTE -> Icons.AutoMirrored.Filled.VolumeOff
    MediaAction.BRIGHTNESS_UP -> Icons.Default.BrightnessHigh
    MediaAction.BRIGHTNESS_DOWN -> Icons.Default.BrightnessLow
}

@Composable
private fun MultimediaActionButton(
    action: RemoteAction.Key,
    btManager: BluetoothKeyboardManager,
    width: Dp,
    height: Dp,
    contentRotation: Float = 0f,
    triggerVibration: (Long) -> Unit,
    editMode: Boolean = false,
) {
    Box(Modifier.width(width).height(height)) {
        MultimediaActionButton(action, btManager, Modifier.fillMaxSize(), contentRotation, triggerVibration)
        if (editMode) {
            Surface(
                shape = RoundedCornerShape(4.dp),
                color = Color(0xFF11151B).copy(alpha = 0.92f),
                modifier = Modifier.align(Alignment.BottomCenter).padding(1.dp),
            ) {
                Text(
                    text = "固定",
                    color = Color(0xFFB7C0CE),
                    fontSize = 6.sp,
                    lineHeight = 7.sp,
                    modifier = Modifier.graphicsLayer { rotationZ = contentRotation }.padding(horizontal = 3.dp),
                )
            }
        }
    }
}

@Composable
private fun MultimediaActionButton(
    action: RemoteAction.Key,
    btManager: BluetoothKeyboardManager,
    modifier: Modifier,
    contentRotation: Float = 0f,
    triggerVibration: (Long) -> Unit,
) {
    RemoteHoldButton(
        label = action.label,
        icon = action.icon,
        iconTint = Color(0xFFD5DFEC),
        iconSize = 16.dp,
        labelFontSize = 10.sp,
        labelMaxLines = 1,
        modifier = modifier,
        fillHeight = true,
        showLabel = action.icon == null,
        contentRotation = contentRotation,
        cornerRadius = 8.dp,
        showBorder = false,
        containerColor = RemoteFixedButtonColor,
        contentColor = RemoteContentColor,
        onPressFeedback = { triggerVibration(15) },
        onPressedChange = { pressed -> btManager.sendKey(action.keyCode, pressed) },
    )
}

private sealed interface RemoteAction {
    val label: String
    val icon: ImageVector?

    data class Key(
        override val label: String,
        override val icon: ImageVector?,
        val keyCode: Int,
    ) : RemoteAction
}

@Composable
private fun MultimediaPortraitTopBar(
    btManager: BluetoothKeyboardManager,
    onClose: () -> Unit,
    isConnected: Boolean,
    profileName: String,
    onProfileClick: () -> Unit,
    onInterfaceFullscreenToggle: () -> Unit,
    palette: MediaPalette,
    onTogglePalette: () -> Unit,
    editMode: Boolean,
    onEditToggle: () -> Unit,
    onTipClick: () -> Unit,
    tipExpanded: Boolean,
) {
    val connectedDevice by btManager.connectedDevice.collectAsState()
    val hostLabel = try {
        (connectedDevice ?: btManager.getReconnectTarget())?.name
            ?: if (isConnected) "主机" else "未连接主机"
    } catch (_: SecurityException) {
        if (isConnected) "主机" else "未连接主机"
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MediaPanelColor)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            ToolbarPill(
                onClick = onClose,
                containerColor = RemoteToolButtonColor,
                modifier = Modifier.semantics { contentDescription = "关闭多媒体" },
            ) {
                Icon(Icons.Default.Close, null, tint = RemoteContentColor, modifier = Modifier.size(12.dp))
                Spacer(Modifier.width(3.dp))
                Text("关闭", color = RemoteContentColor, fontSize = 9.sp, fontWeight = FontWeight.Bold)
            }
            Box(
                Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(if (isConnected) Color(0xFF7BD69A) else Color(0xFFE6B26A)),
            )
            Text(
                hostLabel,
                color = RemoteContentColor,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            ToolbarPill(
                onClick = onTipClick,
                containerColor = if (tipExpanded) MediaSelectedColor else RemoteToolButtonColor,
                modifier = Modifier.testTag("media_tip_btn"),
            ) {
                Icon(Icons.Default.Info, null, tint = if (tipExpanded) MediaAccentColor else RemoteContentColor, modifier = Modifier.size(12.dp))
                Spacer(Modifier.width(3.dp))
                Text("提示", color = RemoteContentColor, fontSize = 9.sp, fontWeight = FontWeight.Bold)
            }
            ToolbarPill(
                onClick = onInterfaceFullscreenToggle,
                containerColor = RemoteToolButtonColor,
                modifier = Modifier
                    .testTag("media_interface_fullscreen_btn")
                    .semantics { contentDescription = "界面全屏" },
            ) {
                Icon(Icons.Default.Fullscreen, null, tint = RemoteContentColor, modifier = Modifier.size(12.dp))
                Spacer(Modifier.width(3.dp))
                Text("全屏", color = RemoteContentColor, fontSize = 9.sp, fontWeight = FontWeight.Bold)
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            ToolbarPill(
                onClick = onProfileClick,
                containerColor = RemoteToolButtonColor,
                modifier = Modifier.weight(1f).testTag("media_profile_btn"),
            ) {
                Icon(Icons.Default.Tune, "当前软件/场景选择", tint = MediaAccentColor, modifier = Modifier.size(12.dp))
                Spacer(Modifier.width(4.dp))
                Text(
                    "当前场景：$profileName",
                    color = RemoteContentColor,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Surface(
                onClick = onTogglePalette,
                shape = RoundedCornerShape(8.dp),
                color = RemoteToolButtonColor,
                border = BorderStroke(1.dp, MediaBorderColor),
                modifier = Modifier
                    .height(28.dp)
                    .testTag("media_palette_toggle")
                    .semantics { contentDescription = if (palette.isGray) "当前配色深灰，点按切换深蓝" else "当前配色深蓝，点按切换深灰" },
            ) {
                Box(modifier = Modifier.padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
                    Text(
                        if (palette.isGray) "深灰" else "深蓝",
                        color = MediaSelectedTextColor,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                    )
                }
            }
            Surface(
                onClick = onEditToggle,
                shape = RoundedCornerShape(8.dp),
                color = if (editMode) MediaSelectedColor else RemoteToolButtonColor,
                border = BorderStroke(1.dp, if (editMode) MediaSelectedBorder else MediaBorderColor),
                modifier = Modifier.height(28.dp).testTag("media_edit_toggle_btn"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Default.Edit, "编辑按键", tint = if (editMode) MediaAccentColor else RemoteContentColor, modifier = Modifier.size(12.dp))
                    Spacer(Modifier.width(3.dp))
                    Text(
                        if (editMode) "完成编辑" else "编辑按键",
                        color = RemoteContentColor,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

private fun portraitGridActions(
    profile: MediaProfile,
    forceShowAll: Boolean,
): List<MediaAction> {
    val order = listOf(
        MediaAction.PLAY_PAUSE, MediaAction.PREV, MediaAction.NEXT,
        MediaAction.REWIND, MediaAction.FAST_FORWARD,
        MediaAction.VOL_UP, MediaAction.VOL_DOWN, MediaAction.MUTE,
        MediaAction.SOURCE_SWITCH, MediaAction.SPEED,
        MediaAction.TEMP_SPEED, MediaAction.LOCK_SPEED, MediaAction.CANCEL_SPEED,
        MediaAction.BRIGHTNESS_UP, MediaAction.BRIGHTNESS_DOWN,
        MediaAction.VIDEO_FULLSCREEN,
    )
    // 按场景能力矩阵过滤：音乐/系统媒体、短视频不显示视频全屏/亮度/快退快进等无效键。
    val allowed = MediaDefaults.allowedActions(profile).toSet()
    return order.filter { action ->
        action in allowed && (forceShowAll || profile.binding(action).isBound)
    }
}

@Composable
private fun MultimediaPortraitControls(
    btManager: BluetoothKeyboardManager,
    sensitivity: Float,
    scrollSensitivity: Float,
    triggerVibration: (Long) -> Unit,
    mouseSoundPlayer: MouseSoundPlayer?,
    profile: MediaProfile,
    forceShowAll: Boolean,
    mediaController: MediaActionController,
    gestureConfig: MediaGestureConfig,
    editMode: Boolean,
    bottomMode: Int,
    onBottomModeChange: (Int) -> Unit,
    gestureEnabled: Boolean,
    onToggleGesture: () -> Unit,
    onRepair: (MediaAction) -> Unit,
    onUpdateBinding: (MediaAction, (ActionBinding) -> ActionBinding) -> Unit,
    modifier: Modifier,
) {
    val bottomModes = listOf("触控板/滚轮", "方向盘/确认", "盲操手势区")
    val actions = remember(profile, forceShowAll) {
        portraitGridActions(profile, forceShowAll)
    }
    Column(
        modifier = modifier.padding(horizontal = 10.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // 上部：中文大图标功能网格（一次显示当前预设的全部已绑定动作）。
        Surface(
            modifier = Modifier.fillMaxWidth().weight(1f),
            shape = RoundedCornerShape(14.dp),
            color = MediaPanelColor,
            border = BorderStroke(1.dp, MediaBorderColor),
        ) {
            Column(
                modifier = Modifier.fillMaxSize().padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    "媒体控制",
                    color = RemoteMutedColor,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 2.dp),
                )
                if (actions.isEmpty()) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                        Text(
                            "当前预设没有已绑定动作；点顶部“编辑按键”添加或修改。",
                            color = RemoteMutedColor,
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        actions.chunked(3).forEach { rowActions ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                rowActions.forEach { action ->
                                    MultimediaGridActionButton(
                                        action = action,
                                        profile = profile,
                                        forceShowAll = forceShowAll,
                                        mediaController = mediaController,
                                        editMode = editMode,
                                        triggerVibration = triggerVibration,
                                        onRepair = { onRepair(action) },
                                        modifier = Modifier.weight(1f).height(78.dp),
                                    )
                                }
                                repeat(3 - rowActions.size) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
        }
        // 番茄型：本地倍速锁定状态与手动纠正入口（纯 HID 无回执）。
        if (MediaDefaults.shortFlavorOf(profile) == ShortVideoFlavor.FANQIE) {
            FanqieSpeedLockBar(mediaController, modifier = Modifier.fillMaxWidth())
        }
        // 中部：直白的控制区模式切换。
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            bottomModes.forEachIndexed { index, label ->
                val selected = bottomMode == index
                Surface(
                    onClick = { onBottomModeChange(index) },
                    shape = RoundedCornerShape(10.dp),
                    color = if (selected) MediaSelectedColor else RemoteToolButtonColor,
                    border = BorderStroke(1.dp, if (selected) MediaSelectedBorder else MediaBorderColor),
                    modifier = Modifier.weight(1f).height(34.dp).testTag("media_bottom_mode_$index"),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            label,
                            color = if (selected) MediaSelectedTextColor else RemoteMutedColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
        // 下部：独立面板色的控制区，与上方图标网格明显区分。
        Surface(
            modifier = Modifier.fillMaxWidth().height(196.dp),
            shape = RoundedCornerShape(14.dp),
            color = MediaControlPanelColor,
            border = BorderStroke(1.dp, MediaBorderColor),
        ) {
            Column(Modifier.fillMaxSize().padding(8.dp)) {
                if (MediaDefaults.shortFlavorOf(profile) == ShortVideoFlavor.KUAISHOU && !editMode) {
                    val speedSteps = profile.binding(MediaAction.SPEED).macroSteps
                    Row(
                        modifier = Modifier.fillMaxWidth().height(44.dp).padding(bottom = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        KuaishouSpeedTravelSlider(
                            steps = speedSteps,
                            onDelta = { delta ->
                                onUpdateBinding(MediaAction.SPEED) { b ->
                                    if (b.channel == MediaChannel.MOUSE_MACRO) {
                                        b.copy(macroSteps = (b.macroSteps + delta).coerceIn(1, MediaDefaults.MACRO_STEPS_MAX))
                                    } else {
                                        b
                                    }
                                }
                            },
                            compact = true,
                            modifier = Modifier.width(40.dp).fillMaxHeight(),
                        )
                        KuaishouProgressSlider(
                            mediaController = mediaController,
                            compact = true,
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        )
                    }
                }
                Box(Modifier.fillMaxWidth().weight(1f)) {
                when (bottomMode) {
                    0 -> Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            "触控板 / 滚轮",
                            color = RemoteMutedColor,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        MultimediaTouchpad(
                            btManager = btManager,
                            sensitivity = sensitivity,
                            scrollSensitivity = scrollSensitivity,
                            triggerVibration = triggerVibration,
                            mouseSoundPlayer = mouseSoundPlayer,
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                        )
                    }
                    1 -> PortraitDpad(
                        btManager = btManager,
                        triggerVibration = triggerVibration,
                        editMode = editMode,
                        modifier = Modifier.fillMaxSize(),
                    )
                    else -> PortraitGesturePanel(
                        profile = profile,
                        gestureEnabled = gestureEnabled,
                        onToggleGesture = onToggleGesture,
                        config = gestureConfig,
                        controller = mediaController,
                        triggerVibration = triggerVibration,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                }
            }
        }
    }
}

@Composable
private fun MultimediaGridActionButton(
    action: MediaAction,
    profile: MediaProfile,
    forceShowAll: Boolean,
    mediaController: MediaActionController,
    editMode: Boolean,
    triggerVibration: (Long) -> Unit,
    onRepair: () -> Unit,
    modifier: Modifier,
) {
    val binding = remember(profile, action, forceShowAll) {
        MediaDefaults.effectiveBinding(action, profile, forceShowAll)
    }
    val savedBinding = profile.binding(action)
    val lockBlocked = action == MediaAction.CANCEL_SPEED &&
        MediaDefaults.shortFlavorOf(profile) == ShortVideoFlavor.FANQIE &&
        !mediaController.speedLocked && !editMode
    val enabled = binding != null && !lockBlocked
    val mouseBound = savedBinding.channel == MediaChannel.MOUSE_CLICK ||
        savedBinding.channel == MediaChannel.MOUSE_MACRO
    val label = MediaDefaults.buttonLabel(action, profile)
    val badgeName = when {
        savedBinding.isBound -> MediaDefaults.bindingDisplayName(action, savedBinding)
        binding != null -> MediaDefaults.bindingDisplayName(action, binding)
        else -> "未绑定"
    }
    Box(modifier) {
        RemoteHoldButton(
            label = label,
            icon = mediaActionIcon(action),
            iconTint = mediaActionIconTint(action),
            iconSize = 24.dp,
            labelFontSize = 12.sp,
            labelMaxLines = 2,
            modifier = Modifier.fillMaxSize(),
            fillHeight = true,
            showLabel = true,
            cornerRadius = 10.dp,
            showBorder = false,
            containerColor = mediaButtonColor(action),
            contentColor = RemoteContentColor,
            enabled = enabled,
            onPressFeedback = { if (enabled) triggerVibration(15) },
            // 已取消长按进入编辑：只能通过顶部“编辑”按钮进入编辑/修改。
            onLongPress = null,
            onPressedChange = { pressed ->
                if (editMode) {
                    if (pressed) onRepair()
                } else if (pressed) {
                    mediaController.onActionDown(action, source = "按钮")
                } else {
                    mediaController.onActionUp(action)
                }
            },
        )
        if (editMode) {
            Surface(
                shape = RoundedCornerShape(4.dp),
                color = Color(0xFF11151B).copy(alpha = 0.94f),
                modifier = Modifier.align(Alignment.TopEnd).padding(3.dp),
            ) {
                Text(
                    "$badgeName · 改",
                    color = Color(0xFFFFE082),
                    fontSize = 8.sp,
                    lineHeight = 10.sp,
                    maxLines = 2,
                    modifier = Modifier.padding(horizontal = 3.dp, vertical = 1.dp),
                )
            }
        } else if (mouseBound) {
            Surface(
                shape = RoundedCornerShape(4.dp),
                color = Color(0xFF11151B).copy(alpha = 0.86f),
                modifier = Modifier.align(Alignment.TopStart).padding(3.dp),
            ) {
                Text(
                    "需先放指针到画面",
                    color = Color(0xFFFFE082),
                    fontSize = 7.sp,
                    lineHeight = 9.sp,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 3.dp, vertical = 1.dp),
                )
            }
        }
    }
}

@Composable
private fun PortraitFixedKeyButton(
    label: String,
    icon: ImageVector?,
    keyCode: Int,
    btManager: BluetoothKeyboardManager,
    triggerVibration: (Long) -> Unit,
    modifier: Modifier,
    showLabel: Boolean = true,
    editMode: Boolean = false,
) {
    Box(modifier) {
        RemoteHoldButton(
            label = label,
            icon = icon,
            iconTint = Color(0xFFD5DFEC),
            iconSize = 18.dp,
            labelFontSize = 10.sp,
            labelMaxLines = 1,
            modifier = Modifier.fillMaxSize(),
            fillHeight = true,
            showLabel = showLabel,
            cornerRadius = 8.dp,
            showBorder = false,
            containerColor = RemoteFixedButtonColor,
            contentColor = RemoteContentColor,
            onPressFeedback = { triggerVibration(15) },
            onPressedChange = { pressed -> btManager.sendKey(keyCode, pressed) },
        )
        if (editMode) {
            Surface(
                shape = RoundedCornerShape(4.dp),
                color = Color(0xFF11151B).copy(alpha = 0.9f),
                modifier = Modifier.align(Alignment.TopEnd).padding(2.dp),
            ) {
                Text(
                    "固定",
                    color = Color(0xFFB7C3D3),
                    fontSize = 6.sp,
                    lineHeight = 7.sp,
                    modifier = Modifier.padding(horizontal = 3.dp),
                )
            }
        }
    }
}

@Composable
private fun PortraitDpad(
    btManager: BluetoothKeyboardManager,
    triggerVibration: (Long) -> Unit,
    editMode: Boolean,
    modifier: Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            "固定按键（不随预设变化，不可改；编辑模式会标注“固定”）",
            color = RemoteMutedColor,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Row(
            modifier = Modifier.fillMaxWidth().weight(1f),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Column(
                modifier = Modifier.weight(1.4f).fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(modifier = Modifier.fillMaxWidth().weight(1f)) {
                    Spacer(Modifier.weight(1f))
                    PortraitFixedKeyButton(
                        "上方向键", Icons.Default.KeyboardArrowUp, KeyboardLayouts.KEY_UP,
                        btManager, triggerVibration, Modifier.weight(1f).fillMaxHeight(),
                        showLabel = false, editMode = editMode,
                    )
                    Spacer(Modifier.weight(1f))
                }
                Row(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    PortraitFixedKeyButton(
                        "左方向键", Icons.AutoMirrored.Filled.KeyboardArrowLeft, KeyboardLayouts.KEY_LEFT,
                        btManager, triggerVibration, Modifier.weight(1f).fillMaxHeight(),
                        showLabel = false, editMode = editMode,
                    )
                    PortraitFixedKeyButton(
                        "回车", null, KeyboardLayouts.KEY_ENTER,
                        btManager, triggerVibration, Modifier.weight(1f).fillMaxHeight(),
                        editMode = editMode,
                    )
                    PortraitFixedKeyButton(
                        "右方向键", Icons.AutoMirrored.Filled.KeyboardArrowRight, KeyboardLayouts.KEY_RIGHT,
                        btManager, triggerVibration, Modifier.weight(1f).fillMaxHeight(),
                        showLabel = false, editMode = editMode,
                    )
                }
                Row(modifier = Modifier.fillMaxWidth().weight(1f)) {
                    Spacer(Modifier.weight(1f))
                    PortraitFixedKeyButton(
                        "下方向键", Icons.Default.KeyboardArrowDown, KeyboardLayouts.KEY_DOWN,
                        btManager, triggerVibration, Modifier.weight(1f).fillMaxHeight(),
                        showLabel = false, editMode = editMode,
                    )
                    Spacer(Modifier.weight(1f))
                }
            }
            Column(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                PortraitFixedKeyButton(
                    "空格", null, KeyboardLayouts.KEY_SPACE,
                    btManager, triggerVibration, Modifier.weight(1f).fillMaxWidth(),
                    editMode = editMode,
                )
                PortraitFixedKeyButton(
                    "退格", null, KeyboardLayouts.KEY_BACKSPACE,
                    btManager, triggerVibration, Modifier.weight(1f).fillMaxWidth(),
                    editMode = editMode,
                )
                PortraitFixedKeyButton(
                    "退出", null, KeyboardLayouts.KEY_ESC,
                    btManager, triggerVibration, Modifier.weight(1f).fillMaxWidth(),
                    editMode = editMode,
                )
            }
        }
    }
}

@Composable
private fun PortraitGesturePanel(
    profile: MediaProfile,
    gestureEnabled: Boolean,
    onToggleGesture: () -> Unit,
    config: MediaGestureConfig,
    controller: MediaActionController,
    triggerVibration: (Long) -> Unit,
    modifier: Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "盲操手势区",
                color = RemoteContentColor,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = if (gestureEnabled) MediaSwitchOnColor else Color(0xFF4A3A22),
            ) {
                Text(
                    if (gestureEnabled) "手势已开启" else "手势未开启",
                    color = if (gestureEnabled) Color(0xFFD8F2E2) else Color(0xFFFFE0B2),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(10.dp))
                .background(RemoteTouchpadColor)
                .border(1.dp, if (gestureEnabled) MediaSelectedBorder else MediaBorderColor, RoundedCornerShape(10.dp))
                .testTag("media_gesture_pad_area"),
        ) {
            MediaGesturePad(
                enabled = gestureEnabled,
                config = config,
                controller = controller,
                triggerVibration = triggerVibration,
                profile = profile,
                blind = true,
                modifier = Modifier.fillMaxSize(),
            ) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        if (gestureEnabled) "在此框内单击或滑动" else "手势未开启：不会监听触摸，也不会拦截任何操作。",
                        color = if (gestureEnabled) MediaSelectedTextColor else Color(0xFFFFD9A3),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        mediaGestureHint(profile).ifBlank { "当前场景未绑定手势动作" },
                        color = RemoteMutedColor,
                        fontSize = 9.sp,
                        lineHeight = 13.sp,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                "按钮不受手势影响；手势只在空白区和此框内生效。",
                color = RemoteMutedColor,
                fontSize = 9.sp,
                modifier = Modifier.weight(1f),
            )
            Surface(
                onClick = onToggleGesture,
                shape = RoundedCornerShape(8.dp),
                color = if (gestureEnabled) MediaSelectedColor else MediaSwitchOnColor,
                modifier = Modifier.height(28.dp).testTag("media_gesture_panel_toggle"),
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        if (gestureEnabled) "关闭手势" else "开启手势",
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

@Composable
private fun MultimediaUprightBar(
    btManager: BluetoothKeyboardManager,
    onClose: () -> Unit,
    onModeSelect: () -> Unit,
    onModeDisplayClick: () -> Unit,
    isConnected: Boolean,
    sensitivity: Float,
    onSensitivityChange: () -> Unit,
    scrollSensitivity: Float,
    onScrollSensitivityChange: () -> Unit,
    isVibrationEnabled: Boolean,
    onToggleVibration: () -> Unit,
    profileName: String,
    gestureEnabled: Boolean,
    onProfileClick: () -> Unit,
    onToggleGesture: () -> Unit,
    onInterfaceFullscreenToggle: () -> Unit,
) {
    val resourceContext = androidx.compose.ui.platform.LocalContext.current
    val hostStatusDescription = if (isConnected) "主机已连接" else "未连接主机"
    Column(
        modifier = Modifier
            .width(42.dp)
            .fillMaxHeight()
            .background(Color.Black.copy(alpha = 0.45f))
            .padding(horizontal = 4.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        UprightToolbarButton("关闭多媒体", onClose) {
            Icon(Icons.Default.Close, null, tint = Color.White, modifier = Modifier.size(13.dp))
        }
        UprightToolbarButton("下一个输入模式", onModeSelect) {
            Icon(Icons.Default.MoreVert, null, tint = Color.White, modifier = Modifier.size(13.dp))
        }
        UprightToolbarButton("多媒体", onModeDisplayClick) {
            Icon(Icons.Default.SmartDisplay, null, tint = Color.White, modifier = Modifier.size(13.dp))
        }
        UprightToolbarButton("当前软件：$profileName", onProfileClick) {
            Icon(Icons.Default.Tune, null, tint = Color.White, modifier = Modifier.size(13.dp))
        }
        UprightToolbarButton(
            if (gestureEnabled) "关闭媒体手势" else "开启媒体手势",
            onToggleGesture,
        ) {
            Icon(
                Icons.Default.Gesture,
                null,
                tint = if (gestureEnabled) Color(0xFF39FF14) else Color.White,
                modifier = Modifier.size(13.dp),
            )
        }
        UprightToolbarButton("界面全屏", onInterfaceFullscreenToggle) {
            Icon(Icons.Default.Fullscreen, null, tint = Color.White, modifier = Modifier.size(13.dp))
        }
        Box(
            Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(if (isConnected) Color(0xFF39FF14) else Color(0xFFFF9800))
                .semantics {
                    contentDescription = hostStatusDescription
                },
        )
        ReconnectHostButton(btManager, iconOnly = true)
        Spacer(Modifier.weight(1f))
        UprightToolbarButton("指针灵敏度：$sensitivity 倍", onSensitivityChange) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Default.Speed, null, tint = Color.White, modifier = Modifier.size(10.dp))
                Text("${sensitivity}倍", color = Color.White, fontSize = 7.sp, fontWeight = FontWeight.Bold)
            }
        }
        UprightToolbarButton("滚动灵敏度：$scrollSensitivity 倍", onScrollSensitivityChange) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Default.KeyboardArrowUp, null, tint = Color.White, modifier = Modifier.size(10.dp))
                Text("${scrollSensitivity}倍", color = Color.White, fontSize = 7.sp, fontWeight = FontWeight.Bold)
            }
        }
        UprightToolbarButton(
            if (isVibrationEnabled) "关闭震动" else "开启震动",
            onToggleVibration,
        ) {
            Icon(
                Icons.Default.Vibration,
                null,
                tint = if (isVibrationEnabled) Color.White else Color.White.copy(alpha = 0.4f),
                modifier = Modifier.size(13.dp),
            )
        }
    }
}

@Composable
private fun UprightToolbarButton(
    description: String,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    Surface(
        onClick = onClick,
        modifier = Modifier
            .size(34.dp)
            .semantics { contentDescription = description },
        color = Color.White.copy(alpha = 0.15f),
        shape = RoundedCornerShape(7.dp),
    ) {
        Box(
            modifier = Modifier.graphicsLayer { rotationZ = -90f },
            contentAlignment = Alignment.Center,
        ) {
            content()
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MultimediaTopBar(
    btManager: BluetoothKeyboardManager,
    onClose: () -> Unit,
    launchMode: Int,
    onModeChange: (Int) -> Unit,
    sharedPrefs: SharedPreferences,
    isConnected: Boolean,
    sensitivity: Float,
    onSensitivityChange: () -> Unit,
    scrollSensitivity: Float,
    onScrollSensitivityChange: () -> Unit,
    isVibrationEnabled: Boolean,
    onToggleVibration: () -> Unit,
    profileName: String,
    gestureEnabled: Boolean,
    onProfileClick: () -> Unit,
    onToggleGesture: () -> Unit,
    palette: MediaPalette,
    onTogglePalette: () -> Unit,
    onInterfaceFullscreenToggle: () -> Unit,
    editMode: Boolean,
    onEditToggle: () -> Unit,
    onTipClick: () -> Unit,
    tipExpanded: Boolean,
) {
    val context = LocalContext.current
    val connectedDevice by btManager.connectedDevice.collectAsState()
    val hostLabel = try {
        (connectedDevice ?: btManager.getReconnectTarget())?.name
            ?: if (isConnected) "主机" else "未连接主机"
    } catch (_: SecurityException) {
        if (isConnected) "主机" else "未连接主机"
    }
    val hostStatusDescription = if (isConnected) "主机已连接" else "未连接主机"
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(42.dp)
            .background(MediaPanelColor)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            ToolbarPill(
                onClick = onClose,
                containerColor = RemoteToolButtonColor,
                modifier = Modifier.semantics { contentDescription = "关闭多媒体" },
            ) {
                Icon(Icons.Default.Close, null, tint = RemoteContentColor, modifier = Modifier.size(12.dp))
                Spacer(Modifier.width(3.dp))
                Text("关闭", color = RemoteContentColor, fontSize = 9.sp, fontWeight = FontWeight.Bold)
            }
            ToolbarPill(
                onClick = {
                    onModeChange(nextEnabledInputModeId(launchMode, sharedPrefs.enabledInputModes()))
                },
                onLongClick = {
                    context.startActivity(Intent(context, QuickCycleActivity::class.java))
                },
                containerColor = RemoteToolButtonColor,
                modifier = Modifier
                    .testTag("media_mode_select_btn")
                    .semantics { contentDescription = "切换输入" },
            ) {
                Icon(Icons.Default.MoreVert, null, tint = RemoteContentColor, modifier = Modifier.size(14.dp))
            }
            ToolbarPill(
                onClick = { modeDisplayTarget(launchMode)?.let(onModeChange) },
                containerColor = RemoteToolButtonColor,
                modifier = Modifier
                    .testTag("media_mode_display_btn")
                    .semantics { contentDescription = "多媒体" },
            ) {
                Icon(Icons.Default.SmartDisplay, null, tint = MediaAccentColor, modifier = Modifier.size(13.dp))
                Spacer(Modifier.width(3.dp))
                Text("多媒体", color = RemoteContentColor, fontSize = 9.sp, fontWeight = FontWeight.Bold)
            }
            Box(
                Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(if (isConnected) Color(0xFF7BD69A) else Color(0xFFE6B26A))
                    .semantics {
                        contentDescription = hostStatusDescription
                    },
            )
            Text(
                hostLabel,
                color = RemoteContentColor,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 96.dp),
            )
            ReconnectHostButton(btManager, iconOnly = true)
            ToolbarPill(
                onClick = onProfileClick,
                containerColor = RemoteToolButtonColor,
                modifier = Modifier.testTag("media_profile_btn"),
            ) {
                Icon(Icons.Default.Tune, "当前软件/场景选择", tint = MediaAccentColor, modifier = Modifier.size(12.dp))
                Spacer(Modifier.width(3.dp))
                Text(
                    "软件：$profileName",
                    color = RemoteContentColor,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
            }
            // 有中文标签和开/关状态的开关，不再使用无文字图标。
            ToolbarPill(
                onClick = onToggleGesture,
                containerColor = if (gestureEnabled) MediaSelectedColor else RemoteToolButtonColor,
                modifier = Modifier
                    .testTag("media_gesture_toggle")
                    .semantics {
                        contentDescription = if (gestureEnabled) "媒体手势已开启，点按关闭" else "媒体手势已关闭，点按开启"
                    },
            ) {
                Icon(
                    Icons.Default.Gesture,
                    null,
                    tint = if (gestureEnabled) MediaAccentColor else RemoteMutedColor,
                    modifier = Modifier.size(12.dp),
                )
                Spacer(Modifier.width(3.dp))
                Text(
                    "手势",
                    color = if (gestureEnabled) MediaSelectedTextColor else RemoteMutedColor,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
            }
            ToolbarPill(
                onClick = onTogglePalette,
                containerColor = RemoteToolButtonColor,
                modifier = Modifier
                    .testTag("media_palette_toggle")
                    .semantics { contentDescription = if (palette.isGray) "当前配色深灰，点按切换深蓝" else "当前配色深蓝，点按切换深灰" },
            ) {
                Text(
                    if (palette.isGray) "深灰" else "深蓝",
                    color = MediaSelectedTextColor,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
            }
            ToolbarPill(
                onClick = onEditToggle,
                containerColor = if (editMode) MediaSelectedColor else RemoteToolButtonColor,
                modifier = Modifier
                    .testTag("media_edit_toggle_btn")
                    .semantics { contentDescription = if (editMode) "完成编辑" else "编辑按键" },
            ) {
                Icon(Icons.Default.Edit, null, tint = if (editMode) MediaAccentColor else RemoteContentColor, modifier = Modifier.size(12.dp))
                Spacer(Modifier.width(3.dp))
                Text(
                    if (editMode) "完成" else "编辑",
                    color = RemoteContentColor,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            ToolbarPill(
                onClick = onTipClick,
                containerColor = if (tipExpanded) MediaSelectedColor else RemoteToolButtonColor,
                modifier = Modifier
                    .testTag("media_tip_btn")
                    .semantics { contentDescription = "提示" },
            ) {
                Icon(Icons.Default.Info, null, tint = if (tipExpanded) MediaAccentColor else RemoteContentColor, modifier = Modifier.size(13.dp))
            }
            ToolbarPill(
                onClick = onInterfaceFullscreenToggle,
                containerColor = RemoteToolButtonColor,
                modifier = Modifier
                    .testTag("media_interface_fullscreen_btn")
                    .semantics { contentDescription = "界面全屏" },
            ) {
                Icon(Icons.Default.Fullscreen, null, tint = RemoteContentColor, modifier = Modifier.size(13.dp))
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            ToolbarPill(onClick = onSensitivityChange, containerColor = RemoteToolButtonColor) {
                Icon(Icons.Default.Speed, "指针灵敏度", tint = RemoteContentColor, modifier = Modifier.size(12.dp))
                Spacer(Modifier.width(3.dp))
                Text("${sensitivity}倍", color = RemoteContentColor, fontSize = 9.sp, fontWeight = FontWeight.Bold)
            }
            ToolbarPill(onClick = onScrollSensitivityChange, containerColor = RemoteToolButtonColor) {
                Icon(Icons.Default.KeyboardArrowUp, "滚动灵敏度", tint = RemoteContentColor, modifier = Modifier.size(12.dp))
                Spacer(Modifier.width(3.dp))
                Text("${scrollSensitivity}倍", color = RemoteContentColor, fontSize = 9.sp, fontWeight = FontWeight.Bold)
            }
            ToolbarPill(
                onClick = onToggleVibration,
                containerColor = if (isVibrationEnabled) MediaSwitchOnColor else RemoteToolButtonColor,
                modifier = Modifier
                    .testTag("media_vibration_toggle")
                    .semantics {
                        contentDescription = if (isVibrationEnabled) "震动已开启，点按关闭" else "震动已关闭，点按开启"
                    },
            ) {
                Icon(
                    Icons.Default.Vibration,
                    null,
                    tint = if (isVibrationEnabled) Color(0xFFD8F2E2) else RemoteMutedColor,
                    modifier = Modifier.size(13.dp),
                )
            }
        }
    }
}

private const val POSTURE_ENTRY_DEGREES = 20
internal const val POSTURE_STABILITY_MILLIS = 500L

private tailrec fun Context.findRemoteVolumeKeyHost(): RemoteVolumeKeyHost? = when (this) {
    is RemoteVolumeKeyHost -> this
    is ContextWrapper -> if (baseContext === this) null else baseContext.findRemoteVolumeKeyHost()
    else -> null
}
