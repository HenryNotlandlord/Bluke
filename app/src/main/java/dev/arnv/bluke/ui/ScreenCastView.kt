package dev.arnv.bluke.ui

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.projection.MediaProjectionManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import android.view.Surface
import android.view.TextureView
import android.widget.ImageView
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Mouse
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import dev.arnv.bluke.QuickCycleActivity
import dev.arnv.bluke.R
import dev.arnv.bluke.ScreenCastForegroundService
import dev.arnv.bluke.ScreenCastRuntime
import dev.arnv.bluke.screencast.CastAudioOutput
import dev.arnv.bluke.screencast.CastGestureMath
import dev.arnv.bluke.screencast.CastMatrix
import dev.arnv.bluke.screencast.CastPreferenceKeys
import dev.arnv.bluke.screencast.CastPrefs
import dev.arnv.bluke.screencast.CastReceiverError
import dev.arnv.bluke.screencast.CastViewState
import dev.arnv.bluke.screencast.CastViewport
import dev.arnv.bluke.screencast.ImageCastFrame
import dev.arnv.bluke.screencast.PcCastFrameBus
import dev.arnv.bluke.screencast.ReverseTouchController
import dev.arnv.bluke.screencast.ScreenCastProtocol
import dev.arnv.bluke.screencast.ScreenCastReceiver
import dev.arnv.bluke.screencast.WebCastFrameBus
import dev.arnv.bluke.screencast.WebCastProtocol
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.SocketException
import java.util.Collections
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private enum class CastTab { COMPUTER, WEB, MOBILE }
private enum class ProjectionPermissionStep { IDLE, CHECK_MICROPHONE, CHECK_NOTIFICATIONS, WAIT_NOTIFICATIONS, LAUNCH_PROJECTION }
private enum class CastAudioSource { SYSTEM, MICROPHONE }

private data class CastPalette(
    val page: Color,
    val card: Color,
    val bar: Color,
    val inset: Color,
    val preview: Color,
    val text: Color,
    val subtext: Color,
    val muted: Color,
    val accent: Color,
    val onAccent: Color,
    val chipBg: Color,
    val badgeBg: Color,
    val badgeOffBg: Color,
    val stepBg: Color,
    val errorBg: Color,
    val errorBorder: Color,
    val errorText: Color,
    val errorAccent: Color,
    val warnText: Color,
    val okText: Color,
)

private val CastDarkPalette = CastPalette(
    // Near-black page stays dark; cards use a clearly lighter gray so surfaces separate.
    page = Color(0xFF0F1115),
    card = Color(0xFF303540),
    bar = Color(0xFF1A1D24),
    inset = Color(0xFF3A404E),
    preview = Color(0xFF000000),
    text = Color(0xFFF5F7FA),
    subtext = Color(0xFFD0D6E0),
    muted = Color(0xFFBAC2D0),
    accent = Color(0xFFA9C1FF),
    onAccent = Color(0xFF0B1A3A),
    chipBg = Color(0xFF3A414F),
    badgeBg = Color(0xFF363D4A),
    badgeOffBg = Color(0xFF4B5464),
    stepBg = Color(0xFF3F4C68),
    errorBg = Color(0xFF3A1C23),
    errorBorder = Color(0xFFE06C7A),
    errorText = Color(0xFFFFD9DD),
    errorAccent = Color(0xFFFF9AA6),
    warnText = Color(0xFFFFD28A),
    okText = Color(0xFF7DE2B0),
)

private val CastLightPalette = CastPalette(
    page = Color(0xFFF5F6F8),
    card = Color(0xFFFFFFFF),
    bar = Color(0xFFEDEFF3),
    inset = Color(0xFFE9EDF3),
    preview = Color(0xFF0B0D12),
    text = Color(0xFF0E1116),
    subtext = Color(0xFF333B4A),
    muted = Color(0xFF596273),
    accent = Color(0xFF0B4FBE),
    onAccent = Color.White,
    chipBg = Color(0xFFE3E8F0),
    badgeBg = Color(0xFFE3EBF9),
    badgeOffBg = Color(0xFFD6DCE6),
    stepBg = Color(0xFF0B4FBE),
    errorBg = Color(0xFFFDECEF),
    errorBorder = Color(0xFFC02A38),
    errorText = Color(0xFF8A1420),
    errorAccent = Color(0xFFB4232F),
    warnText = Color(0xFF7A4300),
    okText = Color(0xFF0E6B3F),
)

private val CastLightColorScheme: ColorScheme = lightColorScheme(
    primary = Color(0xFF0B4FBE),
    onPrimary = Color.White,
    surface = Color.White,
    onSurface = Color(0xFF0E1116),
    background = Color(0xFFF5F6F8),
    onBackground = Color(0xFF0E1116),
    secondaryContainer = Color(0xFFE3EBF9),
    onSecondaryContainer = Color(0xFF0B1A3A),
    outline = Color(0xFF6B7280),
)

private val CastDarkColorScheme: ColorScheme = darkColorScheme(
    primary = Color(0xFF9EB8FF),
    onPrimary = Color(0xFF0B1A3A),
    surface = Color(0xFF1B1E26),
    onSurface = Color(0xFFF5F7FA),
    background = Color(0xFF0F1115),
    onBackground = Color(0xFFF5F7FA),
    secondaryContainer = Color(0xFF2D3342),
    onSecondaryContainer = Color(0xFFE1E6F2),
    outline = Color(0xFF8E97A8),
)

private val LocalCastPalette = staticCompositionLocalOf { CastDarkPalette }

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ScreenCastView(
    launchMode: Int,
    onModeChange: (Int) -> Unit,
    onClose: () -> Unit,
    sharedPrefs: android.content.SharedPreferences,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val runtime by ScreenCastRuntime.state.collectAsState()
    val webFrame by WebCastFrameBus.frame.collectAsState()
    val pcFrame by PcCastFrameBus.frame.collectAsState()
    var modeMenuExpanded by remember { mutableStateOf(false) }
    var selectedTab by rememberSaveable { mutableIntStateOf(CastTab.COMPUTER.ordinal) }
    var connected by rememberSaveable { mutableStateOf(false) }
    var isSender by rememberSaveable { mutableStateOf(true) }
    var audioOutput by rememberSaveable { mutableStateOf(CastPrefs.getAudioOutput(sharedPrefs)) }
    var receiverAudioEnabled by rememberSaveable {
        mutableStateOf(CastPrefs.getBoolean(sharedPrefs, CastPreferenceKeys.RECEIVER_AUDIO_ENABLED, true))
    }
    var portraitPhone by rememberSaveable { mutableStateOf(true) }
    var audioSource by rememberSaveable {
        mutableStateOf(
            if (CastPrefs.getString(sharedPrefs, SCREEN_CAST_AUDIO_SOURCE_KEY, AUDIO_SOURCE_SYSTEM) == AUDIO_SOURCE_MICROPHONE) {
                CastAudioSource.MICROPHONE
            } else {
                CastAudioSource.SYSTEM
            },
        )
    }
    var quality by rememberSaveable { mutableIntStateOf(1) }
    var frameRate by rememberSaveable { mutableIntStateOf(1) }
    var pcAddress by rememberSaveable { mutableStateOf("") }
    var mobileAddress by rememberSaveable { mutableStateOf("") }
    var pcPort by rememberSaveable { mutableStateOf(DEFAULT_CAST_PORT.toString()) }
    var mobilePort by rememberSaveable { mutableStateOf(DEFAULT_CAST_PORT.toString()) }
    var permissionStep by remember { mutableStateOf(ProjectionPermissionStep.IDLE) }
    var localError by remember { mutableStateOf<String?>(null) }
    var receiverSurface by remember { mutableStateOf<Surface?>(null) }
    var receiverConnecting by remember { mutableStateOf(false) }
    var receiverConnected by remember { mutableStateOf(false) }
    var receiverError by remember { mutableStateOf<String?>(null) }
    var receiverVideoWidth by remember { mutableIntStateOf(0) }
    var receiverVideoHeight by remember { mutableIntStateOf(0) }
    var receiverInstance by remember { mutableStateOf<ScreenCastReceiver?>(null) }
    var pcConnected by remember { mutableStateOf(false) }
    var pcConnecting by remember { mutableStateOf(false) }
    var pcCasting by remember { mutableStateOf(false) }
    var pcError by remember { mutableStateOf<String?>(null) }
    var pcReconnectToken by remember { mutableIntStateOf(0) }
    var pcReceiverInstance by remember { mutableStateOf<ScreenCastReceiver?>(null) }
    var pendingOverlayShow by remember { mutableStateOf(false) }
    var pendingNotificationAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var webReverseMode by rememberSaveable { mutableStateOf(false) }
    var projectionForWebReverse by remember { mutableStateOf(false) }
    var castLightTheme by rememberSaveable {
        mutableStateOf(CastPrefs.getBoolean(sharedPrefs, SCREEN_CAST_LIGHT_THEME_KEY, false))
    }
    var touchAccessibilityEnabled by remember { mutableStateOf(ReverseTouchController.isEnabled(context)) }
    var rootSize by remember { mutableStateOf(IntSize.Zero) }
    var capsulePosition by remember { mutableStateOf<IntOffset?>(null) }
    var capsulePositionLoaded by remember { mutableStateOf(false) }

    val projectionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val resultData = result.data
        if (result.resultCode == Activity.RESULT_OK && resultData != null) {
            val serviceIntent = Intent(context, ScreenCastForegroundService::class.java).apply {
                action = ScreenCastForegroundService.ACTION_START_PROJECTION
                putExtra(ScreenCastForegroundService.EXTRA_RESULT_CODE, result.resultCode)
                putExtra(ScreenCastForegroundService.EXTRA_RESULT_DATA, resultData)
                putExtra(
                    ScreenCastForegroundService.EXTRA_USE_MICROPHONE,
                    audioOutput.capturesAudio && audioSource == CastAudioSource.MICROPHONE,
                )
                putExtra(ScreenCastForegroundService.EXTRA_AUDIO_ENABLED, audioOutput.capturesAudio)
                putExtra(ScreenCastForegroundService.EXTRA_AUDIO_OUTPUT, audioOutput.key)
                putExtra(ScreenCastForegroundService.EXTRA_QUALITY, quality)
                putExtra(ScreenCastForegroundService.EXTRA_FRAME_RATE, frameRate)
                putExtra(ScreenCastForegroundService.EXTRA_PORTRAIT, portraitPhone)
                putExtra(ScreenCastForegroundService.EXTRA_PORT, DEFAULT_CAST_PORT)
            }
            try {
                ContextCompat.startForegroundService(context, serviceIntent)
                localError = null
            } catch (error: SecurityException) {
                Log.e("ScreenCastView", "Unable to start projection service", error)
                localError = context.getString(R.string.screen_cast_service_permission_error)
            }
        } else {
            localError = context.getString(R.string.screen_cast_capture_denied)
        }
    }

    val webReverseLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val resultData = result.data
        if (result.resultCode == Activity.RESULT_OK && resultData != null) {
            val serviceIntent = Intent(context, ScreenCastForegroundService::class.java).apply {
                action = ScreenCastForegroundService.ACTION_START_BROWSER_CAST
                putExtra(ScreenCastForegroundService.EXTRA_RESULT_CODE, result.resultCode)
                putExtra(ScreenCastForegroundService.EXTRA_RESULT_DATA, resultData)
                putExtra(
                    ScreenCastForegroundService.EXTRA_USE_MICROPHONE,
                    audioOutput.capturesAudio && audioSource == CastAudioSource.MICROPHONE,
                )
                putExtra(ScreenCastForegroundService.EXTRA_AUDIO_ENABLED, audioOutput.capturesAudio)
                putExtra(ScreenCastForegroundService.EXTRA_AUDIO_OUTPUT, audioOutput.key)
                putExtra(ScreenCastForegroundService.EXTRA_QUALITY, quality)
                putExtra(ScreenCastForegroundService.EXTRA_FRAME_RATE, frameRate)
                putExtra(ScreenCastForegroundService.EXTRA_LIGHT_THEME, castLightTheme)
            }
            try {
                ContextCompat.startForegroundService(context, serviceIntent)
                localError = null
            } catch (error: SecurityException) {
                Log.e("ScreenCastView", "Unable to start browser cast service", error)
                localError = context.getString(R.string.screen_cast_service_permission_error)
            }
        } else {
            localError = context.getString(R.string.screen_cast_capture_denied)
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) {
        val action = pendingNotificationAction
        pendingNotificationAction = null
        if (permissionStep == ProjectionPermissionStep.WAIT_NOTIFICATIONS) {
            permissionStep = ProjectionPermissionStep.LAUNCH_PROJECTION
        }
        action?.invoke()
    }
    val microphonePermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            permissionStep = ProjectionPermissionStep.CHECK_NOTIFICATIONS
        } else {
            // Keep casting video working without audio after the user denies the microphone.
            audioOutput = CastAudioOutput.SENDER_ONLY
            sharedPrefs.edit().putString(CastPreferenceKeys.AUDIO_OUTPUT, audioOutput.key).apply()
            localError = context.getString(R.string.screen_cast_microphone_permission_required)
            permissionStep = ProjectionPermissionStep.CHECK_NOTIFICATIONS
        }
    }
    val audioPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            localError = null
            if (runtime.isProjectionActive || runtime.isOverlayVisible || runtime.isWebBrowserRunning) {
                sendAudioUpdate(
                    context,
                    output = audioOutput,
                    useMicrophone = audioOutput.capturesAudio && audioSource == CastAudioSource.MICROPHONE,
                )
            }
        } else {
            audioOutput = CastAudioOutput.SENDER_ONLY
            sharedPrefs.edit().putString(CastPreferenceKeys.AUDIO_OUTPUT, audioOutput.key).apply()
            localError = context.getString(R.string.screen_cast_microphone_permission_required)
            if (runtime.isProjectionActive || runtime.isOverlayVisible || runtime.isWebBrowserRunning) {
                sendAudioUpdate(context, output = audioOutput, useMicrophone = false)
            }
        }
    }

    LaunchedEffect(permissionStep) {
        when (permissionStep) {
            ProjectionPermissionStep.IDLE,
            ProjectionPermissionStep.WAIT_NOTIFICATIONS -> Unit
            ProjectionPermissionStep.CHECK_MICROPHONE -> {
                if (!audioOutput.capturesAudio ||
                    ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                ) {
                    permissionStep = ProjectionPermissionStep.CHECK_NOTIFICATIONS
                } else {
                    microphonePermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            }
            ProjectionPermissionStep.CHECK_NOTIFICATIONS -> {
                if (shouldRequestNotificationPermission(context, sharedPrefs)) {
                    sharedPrefs.edit().putBoolean(SCREEN_CAST_NOTIFICATION_PROMPTED_KEY, true).apply()
                    permissionStep = ProjectionPermissionStep.WAIT_NOTIFICATIONS
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    permissionStep = ProjectionPermissionStep.LAUNCH_PROJECTION
                }
            }
            ProjectionPermissionStep.LAUNCH_PROJECTION -> {
                val manager = context.getSystemService(MediaProjectionManager::class.java)
                if (manager == null) {
                    localError = context.getString(R.string.screen_cast_projection_unavailable)
                } else if (projectionForWebReverse) {
                    projectionForWebReverse = false
                    webReverseLauncher.launch(manager.createScreenCaptureIntent())
                } else {
                    projectionLauncher.launch(manager.createScreenCaptureIntent())
                }
                permissionStep = ProjectionPermissionStep.IDLE
            }
        }
    }

    val overlayPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) {
        if (Settings.canDrawOverlays(context)) {
            pendingOverlayShow = true
        } else {
            localError = context.getString(R.string.screen_cast_overlay_permission_required)
        }
    }

    val activeTab = CastTab.entries[selectedTab.coerceIn(CastTab.entries.indices)]
    val overlayPcOwnsReceiver = runtime.isOverlayVisible && runtime.overlayMode == ScreenCastForegroundService.OVERLAY_MODE_PC
    val overlayMobileOwnsReceiver = runtime.isOverlayVisible && runtime.overlayMode == ScreenCastForegroundService.OVERLAY_MODE_MOBILE
    val reverseCastingActive = runtime.isWebBrowserRunning || runtime.isWebBrowserCasting

    DisposableEffect(reverseCastingActive, runtime.isDimEnabled) {
        view.keepScreenOn = reverseCastingActive || runtime.isDimEnabled
        onDispose { view.keepScreenOn = false }
    }

    // Match system bar icons to the current cast page theme.
    DisposableEffect(context, view, castLightTheme) {
        val window = (context as? Activity)?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        val previousLightStatusBars = controller?.isAppearanceLightStatusBars
        val previousLightNavigationBars = controller?.isAppearanceLightNavigationBars
        if (controller != null) {
            controller.isAppearanceLightStatusBars = castLightTheme
            controller.isAppearanceLightNavigationBars = castLightTheme
        }
        onDispose {
            if (controller != null) {
                if (previousLightStatusBars != null) {
                    controller.isAppearanceLightStatusBars = previousLightStatusBars
                }
                if (previousLightNavigationBars != null) {
                    controller.isAppearanceLightNavigationBars = previousLightNavigationBars
                }
            }
        }
    }

    DisposableEffect(connected, isSender, activeTab, receiverSurface, mobileAddress, mobilePort, overlayMobileOwnsReceiver) {
        val surface = receiverSurface
        val host = mobileAddress.trim()
        val port = mobilePort.toIntOrNull() ?: DEFAULT_CAST_PORT
        if (connected && !isSender && activeTab == CastTab.MOBILE && !overlayMobileOwnsReceiver && surface != null && surface.isValid && host.isNotBlank()) {
            var disposed = false
            receiverConnecting = true
            receiverError = null
            val receiver = ScreenCastReceiver(
                host = host,
                port = port,
                surface = surface,
                audioEnabled = receiverAudioEnabled,
                listener = object : ScreenCastReceiver.Listener {
                    override fun onConnecting() {
                        if (disposed) return
                        receiverConnecting = true
                        receiverConnected = false
                    }

                    override fun onStreamStarted(width: Int, height: Int, orientation: Int) {
                        if (disposed) return
                        receiverConnecting = false
                        receiverConnected = true
                        receiverError = null
                        receiverVideoWidth = width
                        receiverVideoHeight = height
                    }

                    override fun onStopped(error: CastReceiverError?) {
                        if (disposed) return
                        receiverConnecting = false
                        receiverConnected = false
                        receiverVideoWidth = 0
                        receiverVideoHeight = 0
                        if (error != null) {
                            connected = false
                            receiverError = receiverErrorMessage(context, error)
                        }
                    }
                },
            )
            receiverInstance = receiver
            receiver.start()
            onDispose {
                disposed = true
                if (receiverInstance === receiver) receiverInstance = null
                receiver.stop()
                receiverConnecting = false
                receiverConnected = false
            }
        } else {
            onDispose {}
        }
    }

    DisposableEffect(pcConnected, activeTab, pcAddress, pcPort, pcReconnectToken, overlayPcOwnsReceiver) {
        val host = pcAddress.trim()
        val port = pcPort.toIntOrNull() ?: DEFAULT_CAST_PORT
        if (pcConnected && activeTab == CastTab.COMPUTER && !overlayPcOwnsReceiver && host.isNotBlank()) {
            var disposed = false
            pcConnecting = true
            val receiver = ScreenCastReceiver(
                host = host,
                port = port,
                surface = null,
                audioEnabled = receiverAudioEnabled,
                imageFrameBus = PcCastFrameBus,
                initialControlJson = pcControlJson(quality, frameRate, portraitPhone, true),
                listener = object : ScreenCastReceiver.Listener {
                    override fun onConnecting() {
                        if (disposed) return
                        pcConnecting = true
                        pcCasting = false
                    }

                    override fun onStreamStarted(width: Int, height: Int, orientation: Int) {
                        if (disposed) return
                        pcConnecting = false
                        pcCasting = true
                        pcError = null
                    }

                    override fun onStopped(error: CastReceiverError?) {
                        if (disposed) return
                        pcConnecting = false
                        pcCasting = false
                        if (error == CastReceiverError.STREAM_TIMEOUT || error == CastReceiverError.DISCONNECTED) {
                            if (pcReconnectToken < MAX_PC_RECONNECT) {
                                pcReconnectToken += 1
                                return
                            }
                        }
                        if (error != null) {
                            pcConnected = false
                            pcError = receiverErrorMessage(context, error)
                            PcCastFrameBus.clear()
                        }
                    }
                },
            )
            pcReceiverInstance = receiver
            receiver.start()
            onDispose {
                disposed = true
                if (pcReceiverInstance === receiver) pcReceiverInstance = null
                receiver.stop()
                pcConnecting = false
                pcCasting = false
            }
        } else {
            onDispose {}
        }
    }

    LaunchedEffect(receiverAudioEnabled) {
        receiverInstance?.setAudioEnabled(receiverAudioEnabled)
        pcReceiverInstance?.setAudioEnabled(receiverAudioEnabled)
    }

    var projectionSettingsReady by remember { mutableStateOf(false) }
    LaunchedEffect(quality, frameRate, portraitPhone, audioOutput, audioSource) {
        if (!projectionSettingsReady) {
            projectionSettingsReady = true
            return@LaunchedEffect
        }
        if (runtime.isProjectionActive) {
            requestProjectionConfigUpdate(
                context = context,
                quality = quality,
                frameRate = frameRate,
                portrait = portraitPhone,
                audioOutput = audioOutput,
                useMicrophone = audioOutput.capturesAudio && audioSource == CastAudioSource.MICROPHONE,
            )
        }
    }

    LaunchedEffect(quality, frameRate, portraitPhone) {
        pcReceiverInstance?.sendControl(pcControlJson(quality, frameRate, portraitPhone, true))
    }

    LaunchedEffect(receiverAudioEnabled, quality, frameRate, portraitPhone) {
        val state = ScreenCastRuntime.state.value
        if (state.isWebServiceRunning || state.isOverlayVisible) {
            sendCastConfig(
                context = context,
                audioEnabled = receiverAudioEnabled,
                quality = quality,
                frameRate = frameRate,
                portrait = portraitPhone,
                controlJson = pcControlJson(quality, frameRate, portraitPhone, true),
            )
        }
    }

    LaunchedEffect(quality, frameRate, audioOutput, audioSource, castLightTheme) {
        val state = ScreenCastRuntime.state.value
        if (state.isWebBrowserRunning) {
            requestBrowserConfigUpdate(
                context = context,
                audioOutput = audioOutput,
                quality = quality,
                frameRate = frameRate,
                useMicrophone = audioOutput.capturesAudio && audioSource == CastAudioSource.MICROPHONE,
                lightTheme = castLightTheme,
            )
        }
    }

    LaunchedEffect(activeTab, webReverseMode) {
        while (activeTab == CastTab.WEB && webReverseMode) {
            touchAccessibilityEnabled = ReverseTouchController.isEnabled(context)
            delay(1000L)
        }
    }

    LaunchedEffect(
        pendingOverlayShow,
        activeTab,
        receiverAudioEnabled,
        quality,
        frameRate,
        portraitPhone,
        pcAddress,
        pcPort,
        mobileAddress,
        mobilePort,
        isSender,
        connected,
    ) {
        if (!pendingOverlayShow) return@LaunchedEffect
        pendingOverlayShow = false
        val targetTab = activeTab
        val needsNetwork = when (targetTab) {
            CastTab.COMPUTER -> true
            CastTab.WEB -> true
            CastTab.MOBILE -> !isSender && connected
        }
        if (needsNetwork && !hasLocalNetwork(context)) {
            localError = context.getString(R.string.screen_cast_network_unavailable)
            return@LaunchedEffect
        }
        val host = when (targetTab) {
            CastTab.COMPUTER -> pcAddress.trim()
            CastTab.MOBILE -> if (!isSender && connected) mobileAddress.trim() else null
            CastTab.WEB -> null
        }
        val port = when (targetTab) {
            CastTab.COMPUTER -> pcPort.toIntOrNull() ?: DEFAULT_CAST_PORT
            CastTab.MOBILE -> mobilePort.toIntOrNull() ?: DEFAULT_CAST_PORT
            CastTab.WEB -> DEFAULT_CAST_PORT
        }
        if (targetTab == CastTab.COMPUTER && !isValidEndpoint(pcAddress, pcPort)) {
            localError = context.getString(R.string.screen_cast_invalid_address)
            return@LaunchedEffect
        }
        if (!Settings.canDrawOverlays(context)) {
            localError = context.getString(R.string.screen_cast_overlay_permission_required)
            return@LaunchedEffect
        }
        val action = {
            requestOverlay(
                context = context,
                show = true,
                host = host,
                port = port,
                portrait = portraitPhone,
                audioEnabled = receiverAudioEnabled,
                webCast = targetTab == CastTab.WEB,
                pcCast = targetTab == CastTab.COMPUTER,
                quality = quality,
                frameRate = frameRate,
                controlJson = pcControlJson(quality, frameRate, portraitPhone, true),
            )
        }
        if (shouldRequestNotificationPermission(context, sharedPrefs)) {
            sharedPrefs.edit().putBoolean(SCREEN_CAST_NOTIFICATION_PROMPTED_KEY, true).apply()
            pendingNotificationAction = action
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            action()
        }
    }

    // When the user leaves the screen-cast page without a floating window, stop the service and
    // release ports/resources. With a floating window visible, the foreground service keeps running.
    DisposableEffect(Unit) {
        onDispose {
            if (!ScreenCastRuntime.state.value.isOverlayVisible) {
                requestWebStop(context)
                requestProjectionStop(context)
                requestBrowserCastStop(context)
            }
        }
    }


    fun applyAudioOutput(next: CastAudioOutput) {
        audioOutput = next
        sharedPrefs.edit().putString(CastPreferenceKeys.AUDIO_OUTPUT, next.key).apply()
        localError = null
        val needPermission = next.capturesAudio
        if (
            needPermission &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED
        ) {
            audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        } else if (runtime.isProjectionActive || runtime.isOverlayVisible || runtime.isWebBrowserRunning) {
            sendAudioUpdate(context, next, next.capturesAudio && audioSource == CastAudioSource.MICROPHONE)
        }
    }

    fun applyAudioSource(source: CastAudioSource) {
        audioSource = source
        sharedPrefs.edit().putString(
            SCREEN_CAST_AUDIO_SOURCE_KEY,
            if (source == CastAudioSource.MICROPHONE) AUDIO_SOURCE_MICROPHONE else AUDIO_SOURCE_SYSTEM,
        ).apply()
        val needPermission = audioOutput.capturesAudio
        val needMicrophone = audioOutput.capturesAudio && source == CastAudioSource.MICROPHONE
        if (
            needPermission &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        } else if (runtime.isProjectionActive || runtime.isOverlayVisible || runtime.isWebBrowserRunning) {
            sendAudioUpdate(context, audioOutput, needMicrophone)
        }
    }

    fun applyReceiverAudio(enabled: Boolean) {
        receiverAudioEnabled = enabled
        sharedPrefs.edit().putBoolean(CastPreferenceKeys.RECEIVER_AUDIO_ENABLED, enabled).apply()
        receiverInstance?.setAudioEnabled(enabled)
        pcReceiverInstance?.setAudioEnabled(enabled)
        requestReceiverAudio(context, enabled)
    }

    fun applyDim(enabled: Boolean) {
        if (!enabled) {
            localError = null
            requestDim(context, false)
            return
        }
        val writeAllowed = Settings.System.canWrite(context)
        val overlayAllowed = Settings.canDrawOverlays(context)
        if (!writeAllowed || !overlayAllowed) {
            localError = context.getString(R.string.screen_cast_dim_permission_required)
            if (!writeAllowed) {
                openWriteSettings(context)
            } else {
                openOverlaySettings(context)
            }
            return
        }
        localError = null
        requestDim(context, true)
    }

    val pageBackground = if (castLightTheme) CastLightPalette.page else CastDarkPalette.page
    val enabledModes = sharedPrefs.enabledInputModes().let { enabled ->
        if (enabled.any { it.id == launchMode }) enabled else InputMode.entries.filter { it.id == launchMode || it in enabled }
    }
    CompositionLocalProvider(LocalCastPalette provides if (castLightTheme) CastLightPalette else CastDarkPalette) {
    MaterialTheme(colorScheme = if (castLightTheme) CastLightColorScheme else CastDarkColorScheme) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(pageBackground)
            .onSizeChanged { rootSize = it },
    ) {
    Scaffold(
        modifier = Modifier.fillMaxSize().background(pageBackground).testTag("screen_cast_view"),
        containerColor = pageBackground,
        contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal),
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(pageBackground)
                    .windowInsetsPadding(
                        WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                    )
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                IconButton(onClick = onClose, modifier = Modifier.testTag("screen_cast_back")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, context.getString(R.string.ui_back), tint = LocalCastPalette.current.text)
                }
                Box {
                    Row(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(LocalCastPalette.current.chipBg)
                            .combinedClickable(
                                onClickLabel = context.getString(R.string.ui_switch_input_mode),
                                onLongClickLabel = context.getString(R.string.ui_configure_input_mode_cycle),
                                onClick = { modeMenuExpanded = true },
                                onLongClick = {
                                    context.startActivity(Intent(context, QuickCycleActivity::class.java))
                                },
                            )
                            .testTag("screen_cast_mode_select_btn"),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Default.MoreVert,
                            context.getString(R.string.ui_switch_input_mode),
                            tint = LocalCastPalette.current.text,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    DropdownMenu(
                        expanded = modeMenuExpanded,
                        onDismissRequest = { modeMenuExpanded = false },
                        containerColor = LocalCastPalette.current.card,
                    ) {
                        enabledModes.forEach { mode ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = inputModeLabel(context, mode),
                                        color = LocalCastPalette.current.text,
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = inputModeIcon(mode),
                                        contentDescription = null,
                                        tint = LocalCastPalette.current.accent,
                                    )
                                },
                                trailingIcon = if (mode.id == launchMode) {
                                    {
                                        Icon(
                                            Icons.Default.Check,
                                            contentDescription = context.getString(R.string.ui_selected),
                                            tint = LocalCastPalette.current.accent,
                                        )
                                    }
                                } else {
                                    null
                                },
                                onClick = {
                                    modeMenuExpanded = false
                                    if (mode.id != launchMode) {
                                        if (CastPrefs.getBoolean(sharedPrefs, "haptics_enabled", true)) {
                                            view.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
                                        }
                                        onModeChange(mode.id)
                                    }
                                },
                                modifier = Modifier.testTag("screen_cast_mode_option_${mode.preferenceKey}"),
                            )
                        }
                    }
                }
                // Mode-name button follows the shared rule: screen cast does not switch to keyboard/touchpad.
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(32.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(LocalCastPalette.current.chipBg)
                        .clickable {
                            modeDisplayTarget(launchMode)?.let(onModeChange)
                        }
                        .padding(horizontal = 10.dp)
                        .testTag("screen_cast_mode_display_btn"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.Cast,
                        contentDescription = context.getString(R.string.ui_switch_mode_action),
                        tint = LocalCastPalette.current.text,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = modeDisplayLabel(launchMode) ?: context.getString(R.string.screen_cast_title),
                        color = LocalCastPalette.current.text,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Surface(
                    color = LocalCastPalette.current.badgeBg,
                    shape = RoundedCornerShape(50),
                ) {
                    Text(
                        context.getString(R.string.screen_cast_preview_badge),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        color = LocalCastPalette.current.accent,
                        fontSize = 10.sp,
                    )
                }
            }
        },
        bottomBar = {
            NavigationBar(
                containerColor = LocalCastPalette.current.bar,
                windowInsets = WindowInsets.safeDrawing.only(
                    WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal,
                ),
            ) {
                CastTab.entries.forEachIndexed { index, tab ->
                    val (label, icon) = when (tab) {
                        CastTab.COMPUTER -> R.string.screen_cast_tab_computer to Icons.Default.Computer
                        CastTab.WEB -> R.string.screen_cast_tab_web to Icons.Default.Language
                        CastTab.MOBILE -> R.string.screen_cast_tab_mobile to Icons.Default.PhoneAndroid
                    }
                    NavigationBarItem(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        icon = { Icon(icon, null) },
                        label = { Text(context.getString(label), maxLines = 1) },
                    )
                }
            }
        },
    ) { contentPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            PreviewPanel(
                connected = when (activeTab) {
                    CastTab.COMPUTER -> pcConnected && (pcCasting || (overlayPcOwnsReceiver && pcFrame != null))
                    CastTab.WEB -> if (webReverseMode) runtime.isWebBrowserCasting else runtime.isWebCasting
                    CastTab.MOBILE -> if (isSender) runtime.hasCastClient else receiverConnected
                },
                connecting = when (activeTab) {
                    CastTab.COMPUTER -> pcConnecting || (pcConnected && !pcCasting && !(overlayPcOwnsReceiver && pcFrame != null))
                    CastTab.WEB -> if (webReverseMode) {
                        runtime.isWebBrowserRunning && !runtime.isWebBrowserCasting
                    } else {
                        runtime.isWebServiceRunning && !runtime.isWebCasting
                    }
                    CastTab.MOBILE -> (isSender && runtime.isProjectionActive && !runtime.hasCastClient) ||
                        (!isSender && (receiverConnecting || overlayMobileOwnsReceiver))
                },
                disconnected = (activeTab == CastTab.MOBILE && receiverError != null) ||
                    (activeTab == CastTab.COMPUTER && pcError != null),
                portraitMode = if (activeTab == CastTab.MOBILE && receiverVideoWidth > 0 && receiverVideoHeight > 0) {
                    receiverVideoHeight >= receiverVideoWidth
                } else {
                    portraitPhone
                },
                showVideo = activeTab == CastTab.MOBILE && !isSender && connected,
                showImage = (activeTab == CastTab.WEB && !webReverseMode) || activeTab == CastTab.COMPUTER,
                imageFrame = when (activeTab) {
                    CastTab.WEB -> if (webReverseMode) null else webFrame
                    CastTab.COMPUTER -> pcFrame
                    else -> null
                },
                videoWidth = receiverVideoWidth,
                videoHeight = receiverVideoHeight,
                statusText = when {
                    activeTab == CastTab.MOBILE && isSender -> context.getString(
                        if (runtime.isProjectionActive) R.string.screen_cast_sender_mode_casting
                        else R.string.screen_cast_sender_mode_receiver_unavailable,
                    )
                    activeTab == CastTab.MOBILE && !isSender -> context.getString(R.string.screen_cast_no_signal)
                    else -> null
                },
                onSurfaceAvailable = { receiverSurface = it },
            )
            // One compact surface replaces the old separate toggle cards.
            CastCard {
                if (!(activeTab == CastTab.WEB && webReverseMode)) {
                    InlineSwitchRow(
                        title = context.getString(R.string.screen_cast_floating_mode),
                        checked = runtime.isOverlayVisible,
                        onCheckedChange = { enabled ->
                            if (!enabled) {
                                requestOverlay(context, show = false)
                            } else if (!Settings.canDrawOverlays(context)) {
                                openOverlaySettings(context)
                                localError = context.getString(R.string.screen_cast_overlay_permission_required)
                            } else {
                                pendingOverlayShow = true
                            }
                        },
                    )
                    HorizontalDivider(color = LocalCastPalette.current.inset)
                }
                InlineSwitchRow(
                    title = context.getString(R.string.screen_cast_light_theme),
                    checked = castLightTheme,
                    onCheckedChange = { enabled ->
                        castLightTheme = enabled
                        sharedPrefs.edit().putBoolean(SCREEN_CAST_LIGHT_THEME_KEY, enabled).apply()
                    },
                )
            }
            runtime.errorMessage?.let { ErrorBanner(it) }
            localError?.let { ErrorBanner(it) }
            receiverError?.let { ErrorBanner(it) }
            pcError?.let { ErrorBanner(it) }

            when (activeTab) {
                CastTab.COMPUTER -> ComputerCastPage(
                    address = pcAddress,
                    onAddressChange = { pcAddress = it },
                    port = pcPort,
                    onPortChange = { pcPort = it },
                    connected = pcConnected,
                    connecting = pcConnecting,
                    casting = pcCasting,
                    quality = quality,
                    onQualityChange = { quality = it },
                    frameRate = frameRate,
                    onFrameRateChange = { frameRate = it },
                    portraitPhone = portraitPhone,
                    onPortraitChange = { portraitPhone = it },
                    receiverAudioEnabled = receiverAudioEnabled,
                    onReceiverAudioChange = { applyReceiverAudio(it) },
                    onConnect = {
                        if (!isValidEndpoint(pcAddress, pcPort)) {
                            localError = context.getString(R.string.screen_cast_invalid_address)
                        } else if (!hasLocalNetwork(context)) {
                            localError = context.getString(R.string.screen_cast_network_unavailable)
                        } else {
                            pcReconnectToken = 0
                            pcError = null
                            pcConnected = true
                            localError = null
                        }
                    },
                    onDisconnect = {
                        pcConnected = false
                        pcReconnectToken = 0
                        pcConnecting = false
                        pcCasting = false
                        pcError = null
                        PcCastFrameBus.clear()
                    },
                )
                CastTab.WEB -> WebCastPage(
                    address = localIpv4Address(),
                    port = DEFAULT_WEB_CAST_PORT,
                    serviceStarted = runtime.isWebServiceRunning,
                    onToggleService = {
                        if (runtime.isWebServiceRunning) {
                            requestWebStop(context)
                        } else if (!hasLocalNetwork(context)) {
                            localError = context.getString(R.string.screen_cast_network_unavailable)
                        } else {
                            localError = null
                            val action = {
                                requestWebStart(context, receiverAudioEnabled, quality, frameRate, portraitPhone)
                            }
                            if (shouldRequestNotificationPermission(context, sharedPrefs)) {
                                sharedPrefs.edit().putBoolean(SCREEN_CAST_NOTIFICATION_PROMPTED_KEY, true).apply()
                                pendingNotificationAction = action
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                action()
                            }
                        }
                    },
                    onCopy = { copyToClipboard(context, it) },
                    reverseMode = webReverseMode,
                    onReverseModeChange = { reverse ->
                        if (!reverse && runtime.isWebBrowserRunning) {
                            requestBrowserCastStop(context)
                        }
                        webReverseMode = reverse
                        localError = null
                    },
                    reverseRunning = runtime.isWebBrowserRunning,
                    reverseClientConnected = runtime.hasWebBrowserClient,
                    reverseCasting = runtime.isWebBrowserCasting,
                    onStartReverse = {
                        if (!hasLocalNetwork(context)) {
                            localError = context.getString(R.string.screen_cast_network_unavailable)
                        } else {
                            localError = null
                            projectionForWebReverse = true
                            permissionStep = ProjectionPermissionStep.CHECK_MICROPHONE
                        }
                    },
                    onStopReverse = {
                        requestBrowserCastStop(context)
                    },
                    quality = quality,
                    onQualityChange = { quality = it },
                    frameRate = frameRate,
                    onFrameRateChange = { frameRate = it },
                    audioOutput = audioOutput,
                    onAudioOutputChange = { applyAudioOutput(it) },
                    audioSource = audioSource,
                    onAudioSourceChange = { applyAudioSource(it) },
                    receiverAudioEnabled = receiverAudioEnabled,
                    onReceiverAudioChange = { applyReceiverAudio(it) },
                    dimEnabled = runtime.isDimEnabled,
                    onDimChange = { applyDim(it) },
                    touchEnabled = touchAccessibilityEnabled,
                    onOpenAccessibility = {
                        try {
                            context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                        } catch (error: Exception) {
                            Log.w("ScreenCastView", "Unable to open accessibility settings", error)
                        }
                    },
                )
                CastTab.MOBILE -> MobileCastPage(
                    isSender = isSender,
                    onSenderChange = {
                        isSender = it
                        connected = false
                        receiverConnecting = false
                        receiverConnected = false
                        receiverVideoWidth = 0
                        receiverVideoHeight = 0
                        receiverError = null
                        localError = null
                    },
                    address = mobileAddress,
                    onAddressChange = { mobileAddress = it },
                    port = mobilePort,
                    onPortChange = { mobilePort = it },
                    audioOutput = audioOutput,
                    onAudioOutputChange = { applyAudioOutput(it) },
                    audioSource = audioSource,
                    onAudioSourceChange = { applyAudioSource(it) },
                    receiverAudioEnabled = receiverAudioEnabled,
                    onReceiverAudioChange = { applyReceiverAudio(it) },
                    quality = quality,
                    onQualityChange = { quality = it },
                    frameRate = frameRate,
                    onFrameRateChange = { frameRate = it },
                    connected = if (isSender) runtime.hasCastClient else connected,
                    receiverConnecting = receiverConnecting,
                    receiverConnected = receiverConnected,
                    senderListening = runtime.isSenderListening,
                    dimEnabled = runtime.isDimEnabled,
                    onDimChange = { applyDim(it) },
                    onConnect = {
                        if (!isValidEndpoint(mobileAddress, mobilePort)) {
                            localError = context.getString(R.string.screen_cast_invalid_address)
                        } else if (!hasLocalNetwork(context)) {
                            localError = context.getString(R.string.screen_cast_network_unavailable)
                        } else {
                            connected = true
                            receiverError = null
                            localError = null
                        }
                    },
                    onDisconnect = {
                        connected = false
                        receiverConnecting = false
                        receiverConnected = false
                        receiverVideoWidth = 0
                        receiverVideoHeight = 0
                        receiverError = null
                    },
                    onStartCasting = {
                        if (runtime.isProjectionActive) {
                            requestProjectionStop(context)
                        } else {
                            permissionStep = ProjectionPermissionStep.CHECK_MICROPHONE
                        }
                    },
                    projectionActive = runtime.isProjectionActive,
                    onCopy = { copyToClipboard(context, it) },
                )
            }
            Text(
                context.getString(R.string.screen_cast_placeholder_notice),
                color = LocalCastPalette.current.muted,
                fontSize = 11.sp,
                lineHeight = 15.sp,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            Spacer(Modifier.height(8.dp))
        }
    }
    if (runtime.isDimEnabled && rootSize.width > 0 && rootSize.height > 0) {
        val density = LocalDensity.current
        val marginPx = with(density) { 12.dp.roundToPx() }
        val initialX = (rootSize.width - with(density) { 132.dp.roundToPx() } - marginPx).coerceAtLeast(0)
        val initialY = with(density) { 56.dp.roundToPx() }
        LaunchedEffect(runtime.isDimEnabled, rootSize) {
            if (!capsulePositionLoaded && rootSize.width > 0) {
                val savedX = CastPrefs.getInt(sharedPrefs, CastPreferenceKeys.DIM_CAPSULE_X, Integer.MIN_VALUE)
                val savedY = CastPrefs.getInt(sharedPrefs, CastPreferenceKeys.DIM_CAPSULE_Y, Integer.MIN_VALUE)
                val x = if (savedX == Integer.MIN_VALUE) initialX else savedX
                val y = if (savedY == Integer.MIN_VALUE) initialY else savedY
                capsulePosition = IntOffset(
                    x.coerceIn(0, (rootSize.width - marginPx).coerceAtLeast(0)),
                    y.coerceIn(0, (rootSize.height - marginPx).coerceAtLeast(0)),
                )
                capsulePositionLoaded = true
            }
        }
        val position = capsulePosition ?: IntOffset(initialX, initialY)
        Surface(
            modifier = Modifier
                .offset { position }
                .clip(RoundedCornerShape(50))
                .border(1.dp, LocalCastPalette.current.accent, RoundedCornerShape(50))
                .pointerInput(rootSize, runtime.isDimEnabled) {
                    detectDragGestures(
                        onDragEnd = {
                            val current = capsulePosition
                            if (current != null) {
                                sharedPrefs.edit()
                                    .putInt(CastPreferenceKeys.DIM_CAPSULE_X, current.x)
                                    .putInt(CastPreferenceKeys.DIM_CAPSULE_Y, current.y)
                                    .apply()
                            }
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            val current = capsulePosition ?: IntOffset(initialX, initialY)
                            val maxX = (rootSize.width - size.width).coerceAtLeast(0)
                            val maxY = (rootSize.height - size.height).coerceAtLeast(0)
                            capsulePosition = IntOffset(
                                (current.x + dragAmount.x.roundToInt()).coerceIn(0, maxX),
                                (current.y + dragAmount.y.roundToInt()).coerceIn(0, maxY),
                            )
                        },
                    )
                }
                .clickable { requestDim(context, false) }
                .testTag("screen_cast_dim_capsule"),
            color = Color(0xFF111318),
            shape = RoundedCornerShape(50),
            shadowElevation = 6.dp,
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = context.getString(R.string.screen_cast_dim_screen),
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "ON",
                    color = Color(0xFF7DE2B0),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
    }
    }
    }
}

@Composable
private fun PreviewPanel(
    connected: Boolean,
    connecting: Boolean,
    disconnected: Boolean,
    portraitMode: Boolean,
    showVideo: Boolean = false,
    showImage: Boolean = false,
    imageFrame: ImageCastFrame? = null,
    videoWidth: Int = 0,
    videoHeight: Int = 0,
    statusText: String? = null,
    onSurfaceAvailable: (Surface?) -> Unit = {},
) {
    val context = LocalContext.current
    val currentOnSurfaceAvailable = rememberUpdatedState(onSurfaceAvailable)
    var viewTransform by remember { mutableStateOf(CastViewState()) }
    var viewSize by remember { mutableStateOf(IntSize.Zero) }
    val contentWidth = when {
        showVideo -> videoWidth
        showImage -> imageFrame?.bitmap?.width ?: 0
        else -> 0
    }
    val contentHeight = when {
        showVideo -> videoHeight
        showImage -> imageFrame?.bitmap?.height ?: 0
        else -> 0
    }
    LaunchedEffect(connected, showVideo, showImage) {
        viewTransform = CastViewState()
    }
    LaunchedEffect(imageFrame == null) {
        if (imageFrame == null) viewTransform = CastViewState()
    }

    val statusLabel = context.getString(
        when {
            connecting -> R.string.screen_cast_status_connecting
            connected -> R.string.screen_cast_status_connected
            disconnected -> R.string.screen_cast_status_disconnected
            else -> R.string.screen_cast_status_no_signal
        },
    )
    val gestureModifier = Modifier
        .fillMaxSize()
        .pointerInput(contentWidth, contentHeight, showVideo, showImage) {
            awaitEachGesture {
                val first = awaitFirstDown(requireUnconsumed = false)
                var lastCentroid = first.position
                var lastSpan = 0f
                var zoomStarted = false
                while (true) {
                    val event = awaitPointerEvent()
                    val pressed = event.changes.filter { it.pressed }
                    if (pressed.isEmpty()) break
                    if (pressed.size >= 2) {
                        val a = pressed[0]
                        val b = pressed[1]
                        val span = (a.position - b.position).getDistance().coerceAtLeast(1f)
                        val centroid = Offset((a.position.x + b.position.x) / 2f, (a.position.y + b.position.y) / 2f)
                        if (!zoomStarted || lastSpan <= 0f) {
                            lastSpan = span
                            lastCentroid = centroid
                            zoomStarted = true
                        } else {
                            val factor = span / lastSpan
                            val dx = centroid.x - lastCentroid.x
                            val dy = centroid.y - lastCentroid.y
                            viewTransform = CastGestureMath.applyGesture(
                                state = viewTransform,
                                zoomFactor = factor,
                                panDxPx = dx,
                                panDyPx = dy,
                                viewW = viewSize.width.toFloat(),
                                viewH = viewSize.height.toFloat(),
                                contentW = contentWidth.toFloat(),
                                contentH = contentHeight.toFloat(),
                            )
                            lastSpan = span
                            lastCentroid = centroid
                        }
                        pressed.forEach { it.consume() }
                    } else {
                        val change = pressed[0]
                        if (zoomStarted) {
                            lastSpan = 0f
                            lastCentroid = change.position
                            change.consume()
                        } else if (viewTransform.scale > 1.001f) {
                            val dx = change.position.x - lastCentroid.x
                            val dy = change.position.y - lastCentroid.y
                            viewTransform = CastGestureMath.applyGesture(
                                state = viewTransform,
                                zoomFactor = 1f,
                                panDxPx = dx,
                                panDyPx = dy,
                                viewW = viewSize.width.toFloat(),
                                viewH = viewSize.height.toFloat(),
                                contentW = contentWidth.toFloat(),
                                contentH = contentHeight.toFloat(),
                            )
                            lastCentroid = change.position
                            change.consume()
                        } else {
                            lastCentroid = change.position
                        }
                    }
                }
            }
        }

    Card(
        modifier = Modifier.fillMaxWidth().height(190.dp).testTag("screen_cast_preview"),
        colors = CardDefaults.cardColors(containerColor = LocalCastPalette.current.preview),
        shape = RoundedCornerShape(20.dp),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .onSizeChanged { viewSize = it }
                .clipToBounds()
                .background(LocalCastPalette.current.preview),
        ) {
            if (showVideo) {
                Box(Modifier.fillMaxSize()) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { viewContext ->
                            TextureView(viewContext).apply {
                                isOpaque = false
                                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                                    private var surface: Surface? = null

                                    override fun onSurfaceTextureAvailable(
                                        surfaceTexture: SurfaceTexture,
                                        width: Int,
                                        height: Int,
                                    ) {
                                        val created = Surface(surfaceTexture)
                                        surface?.release()
                                        surface = created
                                        currentOnSurfaceAvailable.value(created)
                                    }

                                    override fun onSurfaceTextureSizeChanged(
                                        surfaceTexture: SurfaceTexture,
                                        width: Int,
                                        height: Int,
                                    ) = Unit

                                    override fun onSurfaceTextureDestroyed(surfaceTexture: SurfaceTexture): Boolean {
                                        currentOnSurfaceAvailable.value(null)
                                        surface?.release()
                                        surface = null
                                        return true
                                    }

                                    override fun onSurfaceTextureUpdated(surfaceTexture: SurfaceTexture) = Unit
                                }
                            }
                        },
                        update = { textureView ->
                            val matrix = if (
                                viewSize.width > 0 && viewSize.height > 0 &&
                                contentWidth > 0 && contentHeight > 0
                            ) {
                                CastViewport.textureMatrix(
                                    viewTransform,
                                    viewSize.width.toFloat(),
                                    viewSize.height.toFloat(),
                                    contentWidth.toFloat(),
                                    contentHeight.toFloat(),
                                )
                            } else {
                                CastMatrix.IDENTITY
                            }
                            textureView.setTransform(
                                Matrix().apply { setValues(matrix.toAndroidMatrixValues()) },
                            )
                        },
                    )
                }
            } else if (showImage && imageFrame != null) {
                val bitmap = imageFrame.bitmap
                Box(Modifier.fillMaxSize()) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { viewContext ->
                            ImageView(viewContext).apply {
                                scaleType = ImageView.ScaleType.MATRIX
                                setBackgroundColor(android.graphics.Color.BLACK)
                            }
                        },
                        update = { imageView ->
                            if (imageView.tag !== bitmap) {
                                imageView.tag = bitmap
                                imageView.setImageBitmap(bitmap)
                            }
                            if (viewSize.width > 0 && viewSize.height > 0) {
                                val matrix = CastViewport.imageMatrix(
                                    viewTransform,
                                    viewSize.width.toFloat(),
                                    viewSize.height.toFloat(),
                                    bitmap.width.toFloat(),
                                    bitmap.height.toFloat(),
                                )
                                imageView.imageMatrix = Matrix().apply {
                                    setValues(matrix.toAndroidMatrixValues())
                                }
                            }
                        },
                    )
                }
            } else {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .width(if (statusText != null) (if (portraitMode) 160.dp else 310.dp) else if (portraitMode) 100.dp else 250.dp)
                        .height(if (statusText != null) (if (portraitMode) 150.dp else 120.dp) else if (portraitMode) 145.dp else 105.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(LocalCastPalette.current.inset),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Spacer(Modifier.weight(1f))
                    Text(
                        statusText ?: statusLabel,
                        color = LocalCastPalette.current.subtext,
                        fontSize = 14.sp,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 10.dp),
                    )
                    Spacer(Modifier.weight(1f))
                }
            }
            if (showVideo || (showImage && imageFrame != null)) {
                Box(gestureModifier)
            }
            if ((showVideo && connected) || (showImage && imageFrame != null)) {
                Row(
                    modifier = Modifier.align(Alignment.TopStart).padding(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    PreviewActionChip(
                        label = context.getString(R.string.screen_cast_view_rotate),
                        testTag = "screen_cast_preview_rotate",
                    ) {
                        viewTransform = CastViewport.clamp(
                            viewTransform.rotatedClockwise(),
                            viewSize.width.toFloat(),
                            viewSize.height.toFloat(),
                            contentWidth.toFloat(),
                            contentHeight.toFloat(),
                        )
                    }
                    PreviewActionChip(
                        label = context.getString(R.string.screen_cast_view_reset),
                        testTag = "screen_cast_preview_reset",
                    ) {
                        viewTransform = CastViewState()
                    }
                }
            }
            Surface(
                modifier = Modifier.align(Alignment.BottomEnd).padding(10.dp),
                color = if (connected) Color(0xFF155D3A) else LocalCastPalette.current.badgeOffBg,
                shape = RoundedCornerShape(50),
            ) {
                Text(
                    text = statusLabel,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    color = if (connected) Color.White else LocalCastPalette.current.text,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}

@Composable
private fun PreviewActionChip(
    label: String,
    testTag: String,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .clickable { onClick() }
            .testTag(testTag),
        color = Color(0xCC111318),
        shape = RoundedCornerShape(50),
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
            color = Color.White,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun CastCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = LocalCastPalette.current.card),
        shape = RoundedCornerShape(16.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content,
        )
    }
}

@Composable
private fun InlineSwitchRow(
    title: String,
    checked: Boolean,
    subtitle: String? = null,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = LocalCastPalette.current.text,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    color = LocalCastPalette.current.muted,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                )
            }
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun ComputerCastPage(
    address: String,
    onAddressChange: (String) -> Unit,
    port: String,
    onPortChange: (String) -> Unit,
    connected: Boolean,
    connecting: Boolean,
    casting: Boolean,
    quality: Int,
    onQualityChange: (Int) -> Unit,
    frameRate: Int,
    onFrameRateChange: (Int) -> Unit,
    portraitPhone: Boolean,
    onPortraitChange: (Boolean) -> Unit,
    receiverAudioEnabled: Boolean,
    onReceiverAudioChange: (Boolean) -> Unit,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
) {
    val context = LocalContext.current
    val palette = LocalCastPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionCard(title = context.getString(R.string.screen_cast_connection)) {
            EndpointFields(
                address = address,
                onAddressChange = onAddressChange,
                port = port,
                onPortChange = onPortChange,
            )
            val statusText = when {
                casting -> context.getString(R.string.screen_cast_pc_status_connected)
                connected || connecting -> context.getString(R.string.screen_cast_pc_status_connecting, address, port)
                else -> context.getString(R.string.screen_cast_pc_status_disconnected)
            }
            Text(
                text = statusText,
                color = if (casting) palette.okText else palette.subtext,
                fontSize = 13.sp,
            )
            Button(
                onClick = if (connected) onDisconnect else onConnect,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(context.getString(if (connected) R.string.ui_disconnect else R.string.ui_connect))
            }
            InlineSwitchRow(
                title = context.getString(R.string.screen_cast_receiver_audio),
                subtitle = context.getString(R.string.screen_cast_receiver_audio_help),
                checked = receiverAudioEnabled,
                onCheckedChange = onReceiverAudioChange,
            )
            Text(
                context.getString(R.string.screen_cast_connection_placeholder),
                color = palette.muted,
                fontSize = 12.sp,
                lineHeight = 17.sp,
            )
        }
        SectionCard(title = context.getString(R.string.screen_cast_settings)) {
            Text(context.getString(R.string.screen_cast_quality), color = palette.subtext, fontSize = 13.sp)
            ChoiceRow(
                options = listOf(
                    context.getString(R.string.screen_cast_quality_fluent),
                    context.getString(R.string.screen_cast_quality_standard),
                    context.getString(R.string.screen_cast_quality_high),
                    context.getString(R.string.screen_cast_quality_original),
                ),
                selectedIndex = quality,
                onSelected = onQualityChange,
            )
            Text(context.getString(R.string.screen_cast_frame_rate), color = palette.subtext, fontSize = 13.sp)
            ChoiceRow(
                options = listOf("15", "30", "60"),
                selectedIndex = frameRate,
                onSelected = onFrameRateChange,
                suffix = " fps",
            )
            InlineSwitchRow(
                title = context.getString(R.string.screen_cast_portrait_phone),
                subtitle = context.getString(R.string.screen_cast_portrait_help),
                checked = portraitPhone,
                onCheckedChange = onPortraitChange,
            )
        }
        SectionCard(title = context.getString(R.string.screen_cast_computer_download)) {
            Text(
                context.getString(R.string.screen_cast_computer_download_description),
                color = palette.subtext,
                fontSize = 13.sp,
                lineHeight = 18.sp,
            )
            Text(
                PC_SERVER_DOC_URL,
                color = palette.accent,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable { copyToClipboard(context, PC_SERVER_DOC_URL) },
            )
            OutlinedButton(
                onClick = { copyToClipboard(context, PC_SERVER_DOC_URL) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(context.getString(R.string.screen_cast_copy_pc_server_link))
            }
            Text(
                context.getString(R.string.screen_cast_computer_script_hint),
                color = palette.muted,
                fontSize = 12.sp,
                lineHeight = 17.sp,
            )
            StepsList(
                listOf(
                    context.getString(R.string.screen_cast_pc_step_one),
                    context.getString(R.string.screen_cast_pc_step_two),
                    context.getString(R.string.screen_cast_pc_step_three),
                    context.getString(R.string.screen_cast_pc_step_four),
                ),
            )
        }
    }
}

@Composable
private fun WebCastPage(
    address: String,
    port: Int,
    serviceStarted: Boolean,
    onToggleService: () -> Unit,
    reverseMode: Boolean,
    onReverseModeChange: (Boolean) -> Unit,
    reverseRunning: Boolean,
    reverseClientConnected: Boolean,
    reverseCasting: Boolean,
    onStartReverse: () -> Unit,
    onStopReverse: () -> Unit,
    quality: Int,
    onQualityChange: (Int) -> Unit,
    frameRate: Int,
    onFrameRateChange: (Int) -> Unit,
    audioOutput: CastAudioOutput,
    onAudioOutputChange: (CastAudioOutput) -> Unit,
    audioSource: CastAudioSource,
    onAudioSourceChange: (CastAudioSource) -> Unit,
    receiverAudioEnabled: Boolean,
    onReceiverAudioChange: (Boolean) -> Unit,
    dimEnabled: Boolean,
    onDimChange: (Boolean) -> Unit,
    touchEnabled: Boolean,
    onOpenAccessibility: () -> Unit,
    onCopy: (String) -> Unit,
) {
    val context = LocalContext.current
    val palette = LocalCastPalette.current
    val displayAddress = if (address.isBlank() || address == "—") "127.0.0.1" else address
    val serviceAddress = "https://$displayAddress:$port"
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionCard(title = context.getString(R.string.screen_cast_title)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ChoiceChip(
                    selected = !reverseMode,
                    label = context.getString(R.string.screen_cast_web_mode_receive),
                    onClick = { onReverseModeChange(false) },
                    modifier = Modifier.weight(1f),
                )
                ChoiceChip(
                    selected = reverseMode,
                    label = context.getString(R.string.screen_cast_web_mode_send),
                    onClick = { onReverseModeChange(true) },
                    modifier = Modifier.weight(1f),
                )
            }
            Text(
                context.getString(
                    if (reverseMode) R.string.screen_cast_web_reverse_hint
                    else R.string.screen_cast_web_mode_receive_hint,
                ),
                color = palette.muted,
                fontSize = 12.sp,
                lineHeight = 17.sp,
            )
            if (!reverseMode) {
                Text(
                    context.getString(R.string.screen_cast_web_warning),
                    color = palette.warnText,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                )
                Text(
                    serviceAddress,
                    color = palette.text,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clickable { onCopy(serviceAddress) },
                )
                OutlinedButton(onClick = { onCopy(serviceAddress) }, modifier = Modifier.fillMaxWidth()) {
                    Text(context.getString(R.string.screen_cast_copy_address))
                }
                Button(onClick = onToggleService, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        context.getString(
                            if (serviceStarted) R.string.screen_cast_stop_service
                            else R.string.screen_cast_start_service,
                        ),
                    )
                }
                Text(
                    context.getString(
                        if (serviceStarted) R.string.screen_cast_service_placeholder_running
                        else R.string.screen_cast_service_placeholder_stopped,
                    ),
                    color = if (serviceStarted) palette.okText else palette.warnText,
                    fontSize = 12.sp,
                )
                InlineSwitchRow(
                    title = context.getString(R.string.screen_cast_receiver_audio),
                    subtitle = context.getString(R.string.screen_cast_receiver_audio_help),
                    checked = receiverAudioEnabled,
                    onCheckedChange = onReceiverAudioChange,
                )
                StepsList(
                    listOf(
                        context.getString(R.string.screen_cast_web_step_one),
                        context.getString(R.string.screen_cast_web_step_two),
                        context.getString(R.string.screen_cast_web_step_three),
                        context.getString(R.string.screen_cast_web_step_four),
                        context.getString(R.string.screen_cast_web_step_five),
                        context.getString(R.string.screen_cast_web_step_six),
                    ),
                )
            } else {
                Text(
                    serviceAddress,
                    color = palette.text,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clickable { onCopy(serviceAddress) },
                )
                OutlinedButton(onClick = { onCopy(serviceAddress) }, modifier = Modifier.fillMaxWidth()) {
                    Text(context.getString(R.string.screen_cast_copy_address))
                }
                Button(onClick = if (reverseRunning) onStopReverse else onStartReverse, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        context.getString(
                            if (reverseRunning) R.string.screen_cast_stop_casting
                            else R.string.screen_cast_start_casting,
                        ),
                    )
                }
                val statusText = when {
                    reverseRunning && reverseCasting -> context.getString(R.string.screen_cast_web_reverse_status_casting)
                    reverseRunning && reverseClientConnected -> context.getString(R.string.screen_cast_web_reverse_status_connected)
                    reverseRunning -> context.getString(R.string.screen_cast_web_reverse_status_waiting)
                    else -> context.getString(R.string.screen_cast_web_reverse_status_stopped)
                }
                Text(
                    statusText,
                    color = if (reverseRunning && reverseClientConnected) palette.okText else palette.warnText,
                    fontSize = 12.sp,
                )
                Text(
                    context.getString(
                        if (touchEnabled) R.string.screen_cast_touch_accessibility_on
                        else R.string.screen_cast_touch_accessibility_off,
                    ),
                    color = if (touchEnabled) palette.okText else palette.warnText,
                    fontSize = 12.sp,
                )
                if (!touchEnabled) {
                    OutlinedButton(onClick = onOpenAccessibility, modifier = Modifier.fillMaxWidth()) {
                        Text(context.getString(R.string.screen_cast_open_accessibility_settings))
                    }
                }
                if (reverseRunning) {
                    InlineSwitchRow(
                        title = context.getString(R.string.screen_cast_dim_screen),
                        subtitle = context.getString(R.string.screen_cast_dim_screen_help),
                        checked = dimEnabled,
                        onCheckedChange = onDimChange,
                    )
                }
                StepsList(
                    listOf(
                        context.getString(R.string.screen_cast_web_reverse_step_one),
                        context.getString(R.string.screen_cast_web_reverse_step_two),
                        context.getString(R.string.screen_cast_web_reverse_step_three),
                        context.getString(R.string.screen_cast_web_reverse_step_four),
                        context.getString(R.string.screen_cast_web_reverse_step_five),
                    ),
                )
            }
        }
        if (reverseMode) {
            SectionCard(title = context.getString(R.string.screen_cast_settings)) {
                Text(context.getString(R.string.screen_cast_audio_output), color = palette.subtext, fontSize = 13.sp)
                ChoiceRow(
                    options = listOf(
                        context.getString(R.string.screen_cast_audio_output_receiver),
                        context.getString(R.string.screen_cast_audio_output_sender),
                        context.getString(R.string.screen_cast_audio_output_both),
                    ),
                    selectedIndex = when (audioOutput) {
                        CastAudioOutput.RECEIVER -> 0
                        CastAudioOutput.SENDER_ONLY -> 1
                        CastAudioOutput.BOTH -> 2
                    },
                    onSelected = { index ->
                        onAudioOutputChange(
                            when (index) {
                                0 -> CastAudioOutput.RECEIVER
                                1 -> CastAudioOutput.SENDER_ONLY
                                else -> CastAudioOutput.BOTH
                            },
                        )
                    },
                )
                if (audioOutput.capturesAudio) {
                    Text(context.getString(R.string.screen_cast_audio_source), color = palette.subtext, fontSize = 13.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ChoiceChip(
                            selected = audioSource == CastAudioSource.SYSTEM,
                            label = context.getString(R.string.screen_cast_system_audio),
                            onClick = { onAudioSourceChange(CastAudioSource.SYSTEM) },
                            modifier = Modifier.weight(1f),
                        )
                        ChoiceChip(
                            selected = audioSource == CastAudioSource.MICROPHONE,
                            label = context.getString(R.string.screen_cast_microphone),
                            onClick = { onAudioSourceChange(CastAudioSource.MICROPHONE) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                Text(
                    context.getString(R.string.screen_cast_audio_output_hint),
                    color = palette.muted,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                )
                Text(context.getString(R.string.screen_cast_quality), color = palette.subtext, fontSize = 13.sp)
                ChoiceRow(
                    options = listOf(
                        context.getString(R.string.screen_cast_quality_fluent),
                        context.getString(R.string.screen_cast_quality_standard),
                        context.getString(R.string.screen_cast_quality_high),
                        context.getString(R.string.screen_cast_quality_original),
                    ),
                    selectedIndex = quality,
                    onSelected = onQualityChange,
                )
                Text(context.getString(R.string.screen_cast_frame_rate), color = palette.subtext, fontSize = 13.sp)
                ChoiceRow(
                    options = listOf("15", "30", "60"),
                    selectedIndex = frameRate,
                    onSelected = onFrameRateChange,
                    suffix = " fps",
                )
            }
        }
    }
}

@Composable
private fun MobileCastPage(
    isSender: Boolean,
    onSenderChange: (Boolean) -> Unit,
    address: String,
    onAddressChange: (String) -> Unit,
    port: String,
    onPortChange: (String) -> Unit,
    audioOutput: CastAudioOutput,
    onAudioOutputChange: (CastAudioOutput) -> Unit,
    audioSource: CastAudioSource,
    onAudioSourceChange: (CastAudioSource) -> Unit,
    receiverAudioEnabled: Boolean,
    onReceiverAudioChange: (Boolean) -> Unit,
    quality: Int,
    onQualityChange: (Int) -> Unit,
    frameRate: Int,
    onFrameRateChange: (Int) -> Unit,
    connected: Boolean,
    receiverConnecting: Boolean,
    receiverConnected: Boolean,
    senderListening: Boolean,
    dimEnabled: Boolean,
    onDimChange: (Boolean) -> Unit,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onStartCasting: () -> Unit,
    projectionActive: Boolean,
    onCopy: (String) -> Unit,
) {
    val context = LocalContext.current
    val palette = LocalCastPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (isSender) {
            SectionCard(title = context.getString(R.string.screen_cast_sender_address_title)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChoiceChip(
                        selected = true,
                        label = context.getString(R.string.screen_cast_sender),
                        onClick = { onSenderChange(true) },
                        modifier = Modifier.weight(1f),
                    )
                    ChoiceChip(
                        selected = false,
                        label = context.getString(R.string.screen_cast_receiver),
                        onClick = { onSenderChange(false) },
                        modifier = Modifier.weight(1f),
                    )
                }
                val localAddress = localIpv4Address()
                Text(
                    localAddress,
                    color = palette.text,
                    fontWeight = FontWeight.Bold,
                    fontSize = 24.sp,
                )
                Text(
                    "${context.getString(R.string.screen_cast_port)} $DEFAULT_CAST_PORT",
                    color = palette.subtext,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                )
                Button(onClick = onStartCasting, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        context.getString(
                            if (projectionActive) R.string.screen_cast_stop_casting
                            else R.string.screen_cast_start_casting,
                        ),
                    )
                }
                OutlinedButton(
                    onClick = { onCopy("$localAddress:$DEFAULT_CAST_PORT") },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(context.getString(R.string.screen_cast_copy_address))
                }
                Text(
                    context.getString(R.string.screen_cast_sender_waiting_hint),
                    color = palette.warnText,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                )
                if (projectionActive) {
                    InlineSwitchRow(
                        title = context.getString(R.string.screen_cast_dim_screen),
                        subtitle = context.getString(R.string.screen_cast_dim_screen_help),
                        checked = dimEnabled,
                        onCheckedChange = onDimChange,
                    )
                }
            }
            SectionCard(title = context.getString(R.string.screen_cast_settings)) {
                Text(context.getString(R.string.screen_cast_audio_output), color = palette.subtext, fontSize = 13.sp)
                ChoiceRow(
                    options = listOf(
                        context.getString(R.string.screen_cast_audio_output_receiver),
                        context.getString(R.string.screen_cast_audio_output_sender),
                        context.getString(R.string.screen_cast_audio_output_both),
                    ),
                    selectedIndex = when (audioOutput) {
                        CastAudioOutput.RECEIVER -> 0
                        CastAudioOutput.SENDER_ONLY -> 1
                        CastAudioOutput.BOTH -> 2
                    },
                    onSelected = { index ->
                        onAudioOutputChange(
                            when (index) {
                                0 -> CastAudioOutput.RECEIVER
                                1 -> CastAudioOutput.SENDER_ONLY
                                else -> CastAudioOutput.BOTH
                            },
                        )
                    },
                )
                if (audioOutput.capturesAudio) {
                    Text(context.getString(R.string.screen_cast_audio_source), color = palette.subtext, fontSize = 13.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ChoiceChip(
                            selected = audioSource == CastAudioSource.SYSTEM,
                            label = context.getString(R.string.screen_cast_system_audio),
                            onClick = { onAudioSourceChange(CastAudioSource.SYSTEM) },
                            modifier = Modifier.weight(1f),
                        )
                        ChoiceChip(
                            selected = audioSource == CastAudioSource.MICROPHONE,
                            label = context.getString(R.string.screen_cast_microphone),
                            onClick = { onAudioSourceChange(CastAudioSource.MICROPHONE) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                Text(
                    context.getString(R.string.screen_cast_audio_output_hint),
                    color = palette.muted,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                )
                Text(context.getString(R.string.screen_cast_quality), color = palette.subtext, fontSize = 13.sp)
                ChoiceRow(
                    options = listOf(
                        context.getString(R.string.screen_cast_quality_fluent),
                        context.getString(R.string.screen_cast_quality_standard),
                        context.getString(R.string.screen_cast_quality_high),
                        context.getString(R.string.screen_cast_quality_original),
                    ),
                    selectedIndex = quality,
                    onSelected = onQualityChange,
                )
                Text(context.getString(R.string.screen_cast_frame_rate), color = palette.subtext, fontSize = 13.sp)
                ChoiceRow(
                    options = listOf("15", "30", "60"),
                    selectedIndex = frameRate,
                    onSelected = onFrameRateChange,
                    suffix = " fps",
                )
            }
        } else {
            SectionCard(title = context.getString(R.string.screen_cast_receiver_device)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChoiceChip(
                        selected = false,
                        label = context.getString(R.string.screen_cast_sender),
                        onClick = { onSenderChange(true) },
                        modifier = Modifier.weight(1f),
                    )
                    ChoiceChip(
                        selected = true,
                        label = context.getString(R.string.screen_cast_receiver),
                        onClick = { onSenderChange(false) },
                        modifier = Modifier.weight(1f),
                    )
                }
                Text(
                    context.getString(R.string.screen_cast_receiver_pick_hint),
                    color = palette.subtext,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                )
                EndpointFields(address, onAddressChange, port, onPortChange)
                Button(
                    onClick = if (connected) onDisconnect else onConnect,
                    enabled = !receiverConnecting || connected,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(context.getString(if (connected) R.string.ui_disconnect else R.string.ui_connect))
                }
                if (receiverConnecting) {
                    Text(
                        context.getString(R.string.screen_cast_receiver_connecting, address, port),
                        color = palette.subtext,
                        fontSize = 12.sp,
                    )
                } else if (receiverConnected) {
                    Text(
                        context.getString(R.string.screen_cast_receiver_connected),
                        color = palette.okText,
                        fontSize = 12.sp,
                    )
                }
                InlineSwitchRow(
                    title = context.getString(R.string.screen_cast_receiver_audio),
                    subtitle = context.getString(R.string.screen_cast_receiver_audio_help),
                    checked = receiverAudioEnabled,
                    onCheckedChange = onReceiverAudioChange,
                )
                Text(
                    context.getString(R.string.screen_cast_receiver_view_hint),
                    color = palette.muted,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                )
            }
        }
    }
}

@Composable
private fun EndpointFields(
    address: String,
    onAddressChange: (String) -> Unit,
    port: String,
    onPortChange: (String) -> Unit,
) {
    val context = LocalContext.current
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = address,
            onValueChange = onAddressChange,
            label = { Text(context.getString(R.string.screen_cast_ip)) },
            singleLine = true,
            modifier = Modifier.weight(1f),
        )
        OutlinedTextField(
            value = port,
            onValueChange = { onPortChange(it.filter(Char::isDigit).take(5)) },
            label = { Text(context.getString(R.string.screen_cast_port)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            modifier = Modifier.width(112.dp),
        )
    }
}

@Composable
private fun SectionCard(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    CastCard {
        Text(
            text = title,
            color = LocalCastPalette.current.text,
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp,
        )
        content()
    }
}

@Composable
private fun StepsList(steps: List<String>) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        steps.forEachIndexed { index, text ->
            Text(
                text = "${index + 1}. $text",
                color = LocalCastPalette.current.muted,
                fontSize = 12.sp,
                lineHeight = 17.sp,
            )
        }
    }
}

@Composable
private fun ChoiceChip(
    selected: Boolean,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalCastPalette.current
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, maxLines = 1) },
        modifier = modifier,
        colors = FilterChipDefaults.filterChipColors(
            containerColor = palette.chipBg,
            labelColor = palette.text,
            selectedContainerColor = palette.accent,
            selectedLabelColor = palette.onAccent,
        ),
    )
}

@Composable
private fun ChoiceRow(
    options: List<String>,
    selectedIndex: Int,
    onSelected: (Int) -> Unit,
    suffix: String = "",
) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        options.forEachIndexed { index, option ->
            ChoiceChip(
                selected = selectedIndex == index,
                label = "$option$suffix",
                onClick = { onSelected(index) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    InlineSwitchRow(
        title = title,
        subtitle = subtitle,
        checked = checked,
        onCheckedChange = onCheckedChange,
    )
}

@Composable
private fun ErrorBanner(message: String) {
    Surface(color = LocalCastPalette.current.errorBg, shape = RoundedCornerShape(12.dp)) {
        Text(
            message,
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            color = LocalCastPalette.current.errorText,
            fontSize = 13.sp,
            lineHeight = 18.sp,
        )
    }
}

private fun requestProjectionStop(context: Context) {
    try {
        context.startService(
            Intent(context, ScreenCastForegroundService::class.java).apply {
                action = ScreenCastForegroundService.ACTION_STOP_PROJECTION
            },
        )
    } catch (error: Exception) {
        Log.w("ScreenCastView", "Unable to stop screen projection", error)
    }
}

private fun requestProjectionConfigUpdate(
    context: Context,
    quality: Int,
    frameRate: Int,
    portrait: Boolean,
    audioOutput: CastAudioOutput,
    useMicrophone: Boolean,
) {
    try {
        context.startService(
            Intent(context, ScreenCastForegroundService::class.java).apply {
                action = ScreenCastForegroundService.ACTION_UPDATE_PROJECTION_CONFIG
                putExtra(ScreenCastForegroundService.EXTRA_QUALITY, quality)
                putExtra(ScreenCastForegroundService.EXTRA_FRAME_RATE, frameRate)
                putExtra(ScreenCastForegroundService.EXTRA_PORTRAIT, portrait)
                putExtra(ScreenCastForegroundService.EXTRA_AUDIO_ENABLED, audioOutput.capturesAudio)
                putExtra(ScreenCastForegroundService.EXTRA_AUDIO_OUTPUT, audioOutput.key)
                putExtra(ScreenCastForegroundService.EXTRA_USE_MICROPHONE, useMicrophone)
                putExtra(ScreenCastForegroundService.EXTRA_PORT, DEFAULT_CAST_PORT)
            },
        )
    } catch (error: Exception) {
        Log.w("ScreenCastView", "Unable to update screen projection settings", error)
    }
}

private fun requestOverlay(
    context: Context,
    show: Boolean,
    host: String? = null,
    port: Int = DEFAULT_CAST_PORT,
    portrait: Boolean = true,
    audioEnabled: Boolean = true,
    webCast: Boolean = false,
    pcCast: Boolean = false,
    quality: Int = 1,
    frameRate: Int = 1,
    controlJson: String? = null,
) {
    val intent = Intent(context, ScreenCastForegroundService::class.java).apply {
        action = if (show) ScreenCastForegroundService.ACTION_SHOW_OVERLAY
        else ScreenCastForegroundService.ACTION_HIDE_OVERLAY
        if (show) {
            if (!host.isNullOrBlank()) {
                putExtra(ScreenCastForegroundService.EXTRA_OVERLAY_HOST, host)
                putExtra(ScreenCastForegroundService.EXTRA_OVERLAY_PORT, port)
            }
            putExtra(ScreenCastForegroundService.EXTRA_OVERLAY_PORTRAIT, portrait)
            putExtra(ScreenCastForegroundService.EXTRA_OVERLAY_AUDIO_ENABLED, audioEnabled)
            putExtra(ScreenCastForegroundService.EXTRA_OVERLAY_WEB, webCast)
            putExtra(ScreenCastForegroundService.EXTRA_OVERLAY_PC, pcCast)
            putExtra(ScreenCastForegroundService.EXTRA_QUALITY, quality)
            putExtra(ScreenCastForegroundService.EXTRA_FRAME_RATE, frameRate)
            if (!controlJson.isNullOrBlank()) {
                putExtra(ScreenCastForegroundService.EXTRA_OVERLAY_CONTROL_JSON, controlJson)
            }
        }
    }
    try {
        if (show) {
            ContextCompat.startForegroundService(context, intent)
        } else {
            context.startService(intent)
        }
    } catch (error: Exception) {
        Log.w("ScreenCastView", "Unable to update floating overlay", error)
        Toast.makeText(context, R.string.screen_cast_service_permission_error, Toast.LENGTH_SHORT).show()
    }
}

private fun requestWebStart(
    context: Context,
    audioEnabled: Boolean,
    quality: Int,
    frameRate: Int,
    portrait: Boolean,
) {
    try {
        ContextCompat.startForegroundService(
            context,
            Intent(context, ScreenCastForegroundService::class.java).apply {
                action = ScreenCastForegroundService.ACTION_START_WEB
                putExtra(ScreenCastForegroundService.EXTRA_AUDIO_ENABLED, audioEnabled)
                putExtra(ScreenCastForegroundService.EXTRA_QUALITY, quality)
                putExtra(ScreenCastForegroundService.EXTRA_FRAME_RATE, frameRate)
                putExtra(ScreenCastForegroundService.EXTRA_PORTRAIT, portrait)
                putExtra(ScreenCastForegroundService.EXTRA_PORT, DEFAULT_WEB_CAST_PORT)
            },
        )
    } catch (error: Exception) {
        Log.w("ScreenCastView", "Unable to start web cast service", error)
        Toast.makeText(context, R.string.screen_cast_service_permission_error, Toast.LENGTH_SHORT).show()
    }
}

private fun requestWebStop(context: Context) {
    try {
        context.startService(
            Intent(context, ScreenCastForegroundService::class.java).apply {
                action = ScreenCastForegroundService.ACTION_STOP_WEB
            },
        )
    } catch (error: Exception) {
        Log.w("ScreenCastView", "Unable to stop web cast service", error)
    }
}

private fun requestBrowserCastStop(context: Context) {
    try {
        context.startService(
            Intent(context, ScreenCastForegroundService::class.java).apply {
                action = ScreenCastForegroundService.ACTION_STOP_BROWSER_CAST
            },
        )
    } catch (error: Exception) {
        Log.w("ScreenCastView", "Unable to stop browser cast service", error)
    }
}

private fun requestBrowserConfigUpdate(
    context: Context,
    audioOutput: CastAudioOutput,
    quality: Int,
    frameRate: Int,
    useMicrophone: Boolean,
    lightTheme: Boolean,
) {
    try {
        context.startService(
            Intent(context, ScreenCastForegroundService::class.java).apply {
                action = ScreenCastForegroundService.ACTION_UPDATE_BROWSER_CONFIG
                putExtra(ScreenCastForegroundService.EXTRA_AUDIO_ENABLED, audioOutput.capturesAudio)
                putExtra(ScreenCastForegroundService.EXTRA_AUDIO_OUTPUT, audioOutput.key)
                putExtra(ScreenCastForegroundService.EXTRA_QUALITY, quality)
                putExtra(ScreenCastForegroundService.EXTRA_FRAME_RATE, frameRate)
                putExtra(ScreenCastForegroundService.EXTRA_USE_MICROPHONE, useMicrophone)
                putExtra(ScreenCastForegroundService.EXTRA_LIGHT_THEME, lightTheme)
            },
        )
    } catch (error: Exception) {
        Log.w("ScreenCastView", "Unable to update browser cast config", error)
    }
}

private fun sendCastConfig(
    context: Context,
    audioEnabled: Boolean,
    quality: Int,
    frameRate: Int,
    portrait: Boolean,
    controlJson: String? = null,
) {
    try {
        context.startService(
            Intent(context, ScreenCastForegroundService::class.java).apply {
                action = ScreenCastForegroundService.ACTION_UPDATE_WEB_CONFIG
                putExtra(ScreenCastForegroundService.EXTRA_AUDIO_ENABLED, audioEnabled)
                putExtra(ScreenCastForegroundService.EXTRA_QUALITY, quality)
                putExtra(ScreenCastForegroundService.EXTRA_FRAME_RATE, frameRate)
                putExtra(ScreenCastForegroundService.EXTRA_PORTRAIT, portrait)
                if (!controlJson.isNullOrBlank()) {
                    putExtra(ScreenCastForegroundService.EXTRA_OVERLAY_CONTROL_JSON, controlJson)
                }
            },
        )
    } catch (error: Exception) {
        Log.w("ScreenCastView", "Unable to update cast config", error)
    }
}

private fun pcControlJson(quality: Int, frameRate: Int, portrait: Boolean, audioEnabled: Boolean): String =
    "{\"type\":\"config\",\"quality\":$quality,\"fps\":$frameRate,\"portrait\":$portrait,\"audioEnabled\":$audioEnabled}"

private fun sendAudioUpdate(context: Context, output: CastAudioOutput, useMicrophone: Boolean) {
    try {
        context.startService(
            Intent(context, ScreenCastForegroundService::class.java).apply {
                action = ScreenCastForegroundService.ACTION_UPDATE_AUDIO
                putExtra(ScreenCastForegroundService.EXTRA_AUDIO_ENABLED, output.capturesAudio)
                putExtra(ScreenCastForegroundService.EXTRA_AUDIO_OUTPUT, output.key)
                putExtra(ScreenCastForegroundService.EXTRA_USE_MICROPHONE, useMicrophone)
            },
        )
    } catch (error: Exception) {
        Log.w("ScreenCastView", "Unable to update casting audio", error)
    }
}

private fun requestReceiverAudio(context: Context, enabled: Boolean) {
    try {
        context.startService(
            Intent(context, ScreenCastForegroundService::class.java).apply {
                action = ScreenCastForegroundService.ACTION_UPDATE_RECEIVER_AUDIO
                putExtra(ScreenCastForegroundService.EXTRA_AUDIO_ENABLED, enabled)
            },
        )
    } catch (error: Exception) {
        Log.w("ScreenCastView", "Unable to update receiver audio", error)
    }
}

private fun requestDim(context: Context, enabled: Boolean) {
    try {
        context.startService(
            Intent(context, ScreenCastForegroundService::class.java).apply {
                action = ScreenCastForegroundService.ACTION_SET_DIM
                putExtra(ScreenCastForegroundService.EXTRA_DIM_ENABLED, enabled)
            },
        )
    } catch (error: Exception) {
        Log.w("ScreenCastView", "Unable to update dim screen state", error)
    }
}

private fun openWriteSettings(context: Context) {
    try {
        context.startActivity(
            Intent(
                Settings.ACTION_MANAGE_WRITE_SETTINGS,
                Uri.parse("package:${context.packageName}"),
            ),
        )
    } catch (_: ActivityNotFoundException) {
        try {
            context.startActivity(Intent(Settings.ACTION_SETTINGS))
        } catch (error: Exception) {
            Log.w("ScreenCastView", "Unable to open write-settings screen", error)
        }
    } catch (error: Exception) {
        Log.w("ScreenCastView", "Unable to open write-settings screen", error)
    }
}

private fun openOverlaySettings(context: Context) {
    try {
        context.startActivity(
            Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:${context.packageName}"),
            ),
        )
    } catch (_: ActivityNotFoundException) {
        try {
            context.startActivity(Intent(Settings.ACTION_SETTINGS))
        } catch (error: Exception) {
            Log.w("ScreenCastView", "Unable to open overlay settings", error)
        }
    } catch (error: Exception) {
        Log.w("ScreenCastView", "Unable to open overlay settings", error)
    }
}

private fun copyToClipboard(context: Context, value: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    if (clipboard == null) {
        Toast.makeText(context, R.string.screen_cast_clipboard_unavailable, Toast.LENGTH_SHORT).show()
        return
    }
    clipboard.setPrimaryClip(ClipData.newPlainText(context.getString(R.string.screen_cast_server_address), value))
    Toast.makeText(context, R.string.screen_cast_address_copied, Toast.LENGTH_SHORT).show()
}

private fun isValidEndpoint(address: String, port: String): Boolean {
    val portNumber = port.toIntOrNull() ?: return false
    return address.isNotBlank() && portNumber in 1..65535
}

private fun hasLocalNetwork(context: Context): Boolean {
    val manager = context.getSystemService(ConnectivityManager::class.java) ?: return true
    val network = manager.activeNetwork ?: return false
    val capabilities = manager.getNetworkCapabilities(network) ?: return false
    if (
        capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
        capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ||
        capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
    ) return true
    // Hotspots without internet access may have an active local IPv4 address but no transport capability.
    return localIpv4Address() != "—"
}

private fun shouldRequestNotificationPermission(context: Context, sharedPrefs: android.content.SharedPreferences): Boolean {
    return Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
        !CastPrefs.getBoolean(sharedPrefs, SCREEN_CAST_NOTIFICATION_PROMPTED_KEY, false)
}

private fun localIpv4Address(): String {
    return try {
        val networkInterfaces = NetworkInterface.getNetworkInterfaces()
        if (networkInterfaces == null) {
            "—"
        } else {
            Collections.list(networkInterfaces)
                .asSequence()
                .filter { it.isUp && !it.isLoopback }
                .sortedBy { if (it.name.startsWith("wlan") || it.name.startsWith("eth")) 0 else 1 }
                .flatMap { Collections.list(it.inetAddresses).asSequence() }
                .filterIsInstance<Inet4Address>()
                .firstOrNull { !it.isLoopbackAddress }
                ?.hostAddress
                ?: "—"
        }
    } catch (error: SocketException) {
        Log.w("ScreenCastView", "Unable to determine local network address", error)
        "—"
    }
}

private fun inputModeLabel(context: Context, mode: InputMode): String = when (mode) {
    InputMode.KEYBOARD -> context.getString(R.string.ui_keyboard_mode)
    InputMode.TOUCHPAD -> context.getString(R.string.ui_touchpad_mode)
    InputMode.MEDIA_PRESENTATION -> context.getString(R.string.ui_multimedia)
    InputMode.PHONE_KEYBOARD -> context.getString(R.string.ui_phone_keyboard)
    InputMode.SCREEN_CAST -> context.getString(R.string.screen_cast_mode)
    InputMode.MULTIFUNCTION_MOUSE -> context.getString(R.string.mf_title)
}

private fun inputModeIcon(mode: InputMode): androidx.compose.ui.graphics.vector.ImageVector = when (mode) {
    InputMode.KEYBOARD -> Icons.Default.Keyboard
    InputMode.TOUCHPAD -> Icons.Default.Mouse
    InputMode.MEDIA_PRESENTATION -> Icons.Default.SmartDisplay
    InputMode.PHONE_KEYBOARD -> Icons.Default.PhoneAndroid
    InputMode.SCREEN_CAST -> Icons.Default.Cast
    InputMode.MULTIFUNCTION_MOUSE -> Icons.Default.Mouse
}

private fun receiverErrorMessage(context: Context, error: CastReceiverError): String? = when (error) {
    CastReceiverError.CONNECT_TIMEOUT -> context.getString(R.string.screen_cast_connect_timeout)
    CastReceiverError.CONNECT_FAILED -> context.getString(R.string.screen_cast_connect_failed)
    CastReceiverError.STREAM_TIMEOUT -> context.getString(R.string.screen_cast_stream_timeout)
    CastReceiverError.DISCONNECTED -> context.getString(R.string.screen_cast_stream_ended)
    CastReceiverError.DECODER_ERROR -> context.getString(R.string.screen_cast_decoder_error)
    CastReceiverError.INVALID_STREAM -> context.getString(R.string.screen_cast_invalid_stream)
}

private const val DEFAULT_CAST_PORT = ScreenCastProtocol.DEFAULT_PORT
private const val DEFAULT_WEB_CAST_PORT = WebCastProtocol.DEFAULT_HTTPS_PORT
private const val MAX_PC_RECONNECT = 2
private const val PC_SERVER_DOC_URL = "https://github.com/HenryNotlandlord/Bluke/tree/main/pc-server"
private const val SCREEN_CAST_AUDIO_ENABLED_KEY = "screen_cast_audio_enabled"
private const val SCREEN_CAST_LIGHT_THEME_KEY = "screen_cast_light_theme"
private const val SCREEN_CAST_AUDIO_SOURCE_KEY = "screen_cast_audio_source"
private const val SCREEN_CAST_NOTIFICATION_PROMPTED_KEY = "screen_cast_notification_prompted"
private const val AUDIO_SOURCE_SYSTEM = "system"
private const val AUDIO_SOURCE_MICROPHONE = "microphone"
private const val PROJECT_URL = "https://github.com/HenryNotlandlord/Bluke/releases"
