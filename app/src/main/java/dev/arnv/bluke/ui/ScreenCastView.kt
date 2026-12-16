package dev.arnv.bluke.ui

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Mouse
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.ScreenShare
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import dev.arnv.bluke.QuickCycleActivity
import dev.arnv.bluke.R
import dev.arnv.bluke.ScreenCastForegroundService
import dev.arnv.bluke.ScreenCastRuntime
import dev.arnv.bluke.screencast.ScreenCastProtocol
import dev.arnv.bluke.screencast.CastReceiverError
import dev.arnv.bluke.screencast.ScreenCastReceiver
import dev.arnv.bluke.screencast.ImageCastFrame
import dev.arnv.bluke.screencast.PcCastFrameBus
import dev.arnv.bluke.screencast.WebCastFrameBus
import dev.arnv.bluke.screencast.WebCastProtocol
import androidx.compose.foundation.layout.ColumnScope
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.SocketException
import java.util.Collections

private enum class CastTab { COMPUTER, WEB, MOBILE }
private enum class ProjectionPermissionStep { IDLE, CHECK_MICROPHONE, CHECK_NOTIFICATIONS, WAIT_NOTIFICATIONS, LAUNCH_PROJECTION }
private enum class CastAudioSource { SYSTEM, MICROPHONE }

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
    var audioEnabled by rememberSaveable {
        mutableStateOf(sharedPrefs.getBoolean(SCREEN_CAST_AUDIO_ENABLED_KEY, false))
    }
    var portraitPhone by rememberSaveable { mutableStateOf(true) }
    var audioSource by rememberSaveable {
        mutableStateOf(
            if (sharedPrefs.getString(SCREEN_CAST_AUDIO_SOURCE_KEY, AUDIO_SOURCE_SYSTEM) == AUDIO_SOURCE_MICROPHONE) {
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
    var dimScreen by rememberSaveable { mutableStateOf(false) }
    var projectionForWebReverse by remember { mutableStateOf(false) }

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
                    audioEnabled && audioSource == CastAudioSource.MICROPHONE,
                )
                putExtra(ScreenCastForegroundService.EXTRA_AUDIO_ENABLED, audioEnabled)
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
                    audioEnabled && audioSource == CastAudioSource.MICROPHONE,
                )
                putExtra(ScreenCastForegroundService.EXTRA_AUDIO_ENABLED, audioEnabled)
                putExtra(ScreenCastForegroundService.EXTRA_QUALITY, quality)
                putExtra(ScreenCastForegroundService.EXTRA_FRAME_RATE, frameRate)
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
            audioEnabled = false
            sharedPrefs.edit().putBoolean(SCREEN_CAST_AUDIO_ENABLED_KEY, false).apply()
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
                sendAudioUpdate(context, enabled = true, useMicrophone = audioSource == CastAudioSource.MICROPHONE)
            }
        } else {
            audioEnabled = false
            sharedPrefs.edit().putBoolean(SCREEN_CAST_AUDIO_ENABLED_KEY, false).apply()
            localError = context.getString(R.string.screen_cast_microphone_permission_required)
            if (runtime.isProjectionActive || runtime.isOverlayVisible || runtime.isWebBrowserRunning) {
                sendAudioUpdate(context, enabled = false, useMicrophone = audioSource == CastAudioSource.MICROPHONE)
            }
        }
    }

    LaunchedEffect(permissionStep) {
        when (permissionStep) {
            ProjectionPermissionStep.IDLE,
            ProjectionPermissionStep.WAIT_NOTIFICATIONS -> Unit
            ProjectionPermissionStep.CHECK_MICROPHONE -> {
                if (!audioEnabled ||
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
    val dimActive = dimScreen && reverseCastingActive

    DisposableEffect(reverseCastingActive) {
        view.keepScreenOn = reverseCastingActive
        onDispose { view.keepScreenOn = false }
    }

    DisposableEffect(dimActive) {
        val window = (context as? Activity)?.window
        val previousBrightness = window?.attributes?.screenBrightness ?: -1f
        if (window != null) {
            val params = window.attributes
            params.screenBrightness = if (dimActive) 0.01f else -1f
            window.attributes = params
        }
        onDispose {
            if (window != null) {
                val params = window.attributes
                params.screenBrightness = previousBrightness
                window.attributes = params
            }
        }
    }

    // This page always uses a dark background, so keep system bar icons light while it is visible.
    DisposableEffect(context, view) {
        val window = (context as? Activity)?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        val previousLightStatusBars = controller?.isAppearanceLightStatusBars
        val previousLightNavigationBars = controller?.isAppearanceLightNavigationBars
        if (controller != null) {
            controller.isAppearanceLightStatusBars = false
            controller.isAppearanceLightNavigationBars = false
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
                audioEnabled = audioEnabled,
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
                audioEnabled = audioEnabled,
                imageFrameBus = PcCastFrameBus,
                initialControlJson = pcControlJson(quality, frameRate, portraitPhone, audioEnabled),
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

    LaunchedEffect(audioEnabled) {
        receiverInstance?.setAudioEnabled(audioEnabled)
        pcReceiverInstance?.setAudioEnabled(audioEnabled)
    }

    var projectionSettingsReady by remember { mutableStateOf(false) }
    LaunchedEffect(quality, frameRate, portraitPhone) {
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
                audioEnabled = audioEnabled,
                useMicrophone = audioSource == CastAudioSource.MICROPHONE,
            )
        }
    }

    LaunchedEffect(quality, frameRate, portraitPhone, audioEnabled) {
        pcReceiverInstance?.sendControl(pcControlJson(quality, frameRate, portraitPhone, audioEnabled))
    }

    LaunchedEffect(audioEnabled, quality, frameRate, portraitPhone) {
        val state = ScreenCastRuntime.state.value
        if (state.isWebServiceRunning || state.isOverlayVisible) {
            sendCastConfig(
                context = context,
                audioEnabled = audioEnabled,
                quality = quality,
                frameRate = frameRate,
                portrait = portraitPhone,
                controlJson = pcControlJson(quality, frameRate, portraitPhone, audioEnabled),
            )
        }
    }

    LaunchedEffect(quality, frameRate, audioEnabled, audioSource) {
        val state = ScreenCastRuntime.state.value
        if (state.isWebBrowserRunning) {
            requestBrowserConfigUpdate(
                context = context,
                audioEnabled = audioEnabled,
                quality = quality,
                frameRate = frameRate,
                useMicrophone = audioSource == CastAudioSource.MICROPHONE,
            )
        }
    }

    LaunchedEffect(
        pendingOverlayShow,
        activeTab,
        audioEnabled,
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
                audioEnabled = audioEnabled,
                webCast = targetTab == CastTab.WEB,
                pcCast = targetTab == CastTab.COMPUTER,
                quality = quality,
                frameRate = frameRate,
                controlJson = pcControlJson(quality, frameRate, portraitPhone, audioEnabled),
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

    val pageBackground = Color(0xFF101116)
    val enabledModes = sharedPrefs.enabledInputModes().let { enabled ->
        if (enabled.any { it.id == launchMode }) enabled else InputMode.entries.filter { it.id == launchMode || it in enabled }
    }
    Box(modifier = Modifier.fillMaxSize().background(pageBackground)) {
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
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, context.getString(R.string.ui_back), tint = Color.White)
                }
                Box {
                    Row(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color.White.copy(alpha = 0.15f))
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
                            tint = Color.White,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    DropdownMenu(
                        expanded = modeMenuExpanded,
                        onDismissRequest = { modeMenuExpanded = false },
                        containerColor = Color(0xFF20232B),
                    ) {
                        enabledModes.forEach { mode ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = inputModeLabel(context, mode),
                                        color = Color.White,
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = inputModeIcon(mode),
                                        contentDescription = null,
                                        tint = Color(0xFFB7C7FF),
                                    )
                                },
                                trailingIcon = if (mode.id == launchMode) {
                                    {
                                        Icon(
                                            Icons.Default.Check,
                                            contentDescription = context.getString(R.string.ui_selected),
                                            tint = Color(0xFFB7C7FF),
                                        )
                                    }
                                } else {
                                    null
                                },
                                onClick = {
                                    modeMenuExpanded = false
                                    if (mode.id != launchMode) {
                                        if (sharedPrefs.getBoolean("haptics_enabled", true)) {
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
                        .background(Color.White.copy(alpha = 0.15f))
                        .clickable {
                            keyboardTouchpadModeTarget(launchMode)?.let(onModeChange)
                        }
                        .padding(horizontal = 10.dp)
                        .testTag("screen_cast_mode_display_btn"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.Cast,
                        contentDescription = context.getString(R.string.ui_switch_mode_action),
                        tint = Color.White,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = context.getString(R.string.screen_cast_title),
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Surface(
                    color = Color(0xFF292C35),
                    shape = RoundedCornerShape(50),
                ) {
                    Text(
                        context.getString(R.string.screen_cast_preview_badge),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        color = Color(0xFFB7C7FF),
                        fontSize = 10.sp,
                    )
                }
            }
        },
        bottomBar = {
            NavigationBar(
                containerColor = Color(0xFF191B22),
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
            verticalArrangement = Arrangement.spacedBy(14.dp),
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
                portraitMode = portraitPhone,
                showVideo = activeTab == CastTab.MOBILE && !isSender && connected,
                showImage = (activeTab == CastTab.WEB && !webReverseMode) || activeTab == CastTab.COMPUTER,
                imageFrame = when (activeTab) {
                    CastTab.WEB -> if (webReverseMode) null else webFrame
                    CastTab.COMPUTER -> pcFrame
                    else -> null
                },
                videoWidth = receiverVideoWidth,
                videoHeight = receiverVideoHeight,
                onSurfaceAvailable = { receiverSurface = it },
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ToggleCard(
                    title = context.getString(R.string.screen_cast_audio_enabled),
                    icon = Icons.Default.Mic,
                    checked = audioEnabled,
                    modifier = Modifier.weight(1f),
                    onCheckedChange = { enabled ->
                        audioEnabled = enabled
                        sharedPrefs.edit().putBoolean(SCREEN_CAST_AUDIO_ENABLED_KEY, enabled).apply()
                        localError = null
                        val useMicrophone = audioSource == CastAudioSource.MICROPHONE
                        if (enabled && ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                            audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        } else if (runtime.isProjectionActive || runtime.isOverlayVisible || runtime.isWebBrowserRunning) {
                            sendAudioUpdate(context, enabled, useMicrophone)
                        }
                    },
                )
                if (!(activeTab == CastTab.WEB && webReverseMode)) {
                ToggleCard(
                    title = context.getString(R.string.screen_cast_floating_mode),
                    icon = Icons.Default.ScreenShare,
                    checked = runtime.isOverlayVisible,
                    modifier = Modifier.weight(1f),
                    onCheckedChange = { enabled ->
                        if (!enabled) {
                            requestOverlay(context, show = false)
                        } else if (!Settings.canDrawOverlays(context)) {
                            try {
                                val intent = Intent(
                                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    Uri.parse("package:${context.packageName}"),
                                )
                                overlayPermissionLauncher.launch(intent)
                            } catch (error: Exception) {
                                Log.w("ScreenCastView", "Unable to open overlay permission settings", error)
                                localError = context.getString(R.string.screen_cast_overlay_permission_required)
                            }
                        } else {
                            pendingOverlayShow = true
                        }
                    },
                )
                }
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
                                requestWebStart(context, audioEnabled, quality, frameRate, portraitPhone)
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
                            dimScreen = false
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
                        dimScreen = false
                    },
                    quality = quality,
                    onQualityChange = { quality = it },
                    frameRate = frameRate,
                    onFrameRateChange = { frameRate = it },
                    dimScreen = dimScreen,
                    onDimScreenChange = { dimScreen = it },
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
                    portraitPhone = portraitPhone,
                    onPortraitChange = { portraitPhone = it },
                    address = mobileAddress,
                    onAddressChange = { mobileAddress = it },
                    port = mobilePort,
                    onPortChange = { mobilePort = it },
                    audioSource = audioSource,
                    onAudioSourceChange = { source ->
                        audioSource = source
                        sharedPrefs.edit().putString(
                            SCREEN_CAST_AUDIO_SOURCE_KEY,
                            if (source == CastAudioSource.MICROPHONE) AUDIO_SOURCE_MICROPHONE else AUDIO_SOURCE_SYSTEM,
                        ).apply()
                        if (audioEnabled) {
                            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                                audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            } else if (runtime.isProjectionActive || runtime.isOverlayVisible || runtime.isWebBrowserRunning) {
                                sendAudioUpdate(context, enabled = true, useMicrophone = source == CastAudioSource.MICROPHONE)
                            }
                        }
                    },
                    quality = quality,
                    onQualityChange = { quality = it },
                    frameRate = frameRate,
                    onFrameRateChange = { frameRate = it },
                    connected = if (isSender) runtime.hasCastClient else connected,
                    receiverConnecting = receiverConnecting,
                    receiverConnected = receiverConnected,
                    senderListening = runtime.isSenderListening,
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
            InformationBanner(context.getString(R.string.screen_cast_placeholder_notice))
            Spacer(Modifier.height(8.dp))
        }
    }
    if (dimActive) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .clickable { dimScreen = false }
                .testTag("screen_cast_dim_overlay"),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                context.getString(R.string.screen_cast_dim_screen_tap_restore),
                color = Color(0xFF3A3A3A),
                fontSize = 13.sp,
            )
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
    onSurfaceAvailable: (Surface?) -> Unit = {},
) {
    val context = LocalContext.current
    val currentOnSurfaceAvailable = rememberUpdatedState(onSurfaceAvailable)
    val statusLabel = context.getString(
        when {
            connecting -> R.string.screen_cast_status_connecting
            connected -> R.string.screen_cast_status_connected
            disconnected -> R.string.screen_cast_status_disconnected
            else -> R.string.screen_cast_status_no_signal
        },
    )
    Card(
        modifier = Modifier.fillMaxWidth().height(190.dp).testTag("screen_cast_preview"),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF050609)),
        shape = RoundedCornerShape(22.dp),
    ) {
        Box(Modifier.fillMaxSize()) {
            if (showVideo) {
                val ratio = if (videoWidth > 0 && videoHeight > 0) {
                    videoWidth.toFloat() / videoHeight.toFloat()
                } else {
                    if (portraitMode) 9f / 16f else 16f / 9f
                }
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    AndroidView(
                        modifier = if (ratio >= 1f) {
                            Modifier.fillMaxWidth().aspectRatio(ratio)
                        } else {
                            Modifier.fillMaxHeight().aspectRatio(ratio)
                        },
                        factory = { viewContext ->
                            SurfaceView(viewContext).apply {
                                holder.addCallback(object : SurfaceHolder.Callback {
                                    override fun surfaceCreated(holder: SurfaceHolder) {
                                        currentOnSurfaceAvailable.value(holder.surface)
                                    }

                                    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
                                        currentOnSurfaceAvailable.value(holder.surface)
                                    }

                                    override fun surfaceDestroyed(holder: SurfaceHolder) {
                                        currentOnSurfaceAvailable.value(null)
                                    }
                                })
                            }
                        },
                    )
                }
            } else if (showImage && imageFrame != null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Image(
                        bitmap = imageFrame.bitmap.asImageBitmap(),
                        contentDescription = context.getString(R.string.screen_cast_preview),
                        contentScale = ContentScale.Fit,
                        modifier = (
                            if (portraitMode) {
                                Modifier.fillMaxHeight().aspectRatio(9f / 16f)
                            } else {
                                Modifier.fillMaxWidth().aspectRatio(16f / 9f)
                            }
                        ).padding(4.dp),
                    )
                }
            } else {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .width(if (portraitMode) 100.dp else 250.dp)
                        .height(if (portraitMode) 145.dp else 105.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFF151820)),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Spacer(Modifier.weight(1f))
                    Icon(Icons.Default.Cast, null, tint = Color(0xFF646978), modifier = Modifier.size(30.dp))
                    Text(
                        statusLabel,
                        color = Color(0xFF9297A5),
                        fontSize = 14.sp,
                    )
                    Spacer(Modifier.weight(1f))
                }
            }
            Surface(
                modifier = Modifier.align(Alignment.BottomEnd).padding(10.dp),
                color = if (connected) Color(0xFF155D3A) else Color(0xFF3C3E46),
                shape = RoundedCornerShape(50),
            ) {
                Text(
                    text = statusLabel,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}

@Composable
private fun ToggleCard(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    checked: Boolean,
    modifier: Modifier = Modifier,
    onCheckedChange: (Boolean) -> Unit,
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = Color(0xFF20232B)),
        shape = RoundedCornerShape(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Icon(icon, null, tint = Color(0xFFB7C7FF), modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(7.dp))
                Text(title, color = Color.White, fontSize = 12.sp, maxLines = 1)
            }
            Switch(checked = checked, onCheckedChange = onCheckedChange)
        }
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
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
) {
    val context = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionCard(title = context.getString(R.string.screen_cast_computer_download), icon = Icons.Default.Computer) {
            Text(
                context.getString(R.string.screen_cast_computer_download_description),
                color = Color(0xFFB7BAC5),
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                PC_SERVER_DOC_URL,
                color = Color(0xFF8AB4FF),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.clickable { copyToClipboard(context, PC_SERVER_DOC_URL) },
            )
            Text(
                context.getString(R.string.screen_cast_computer_script_hint),
                color = Color(0xFFB7BAC5),
                style = MaterialTheme.typography.bodySmall,
            )
            OutlinedButton(
                onClick = { copyToClipboard(context, PC_SERVER_DOC_URL) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Default.ContentCopy, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text(context.getString(R.string.screen_cast_copy_pc_server_link))
            }
        }
        SectionCard(title = context.getString(R.string.screen_cast_connection), icon = Icons.Default.Devices) {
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
                statusText,
                color = if (casting) Color(0xFF8BE0B0) else Color(0xFFB7BAC5),
                style = MaterialTheme.typography.bodyMedium,
            )
            Button(
                onClick = if (connected) onDisconnect else onConnect,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(context.getString(if (connected) R.string.ui_disconnect else R.string.ui_connect))
            }
            Text(
                context.getString(R.string.screen_cast_connection_placeholder),
                color = Color(0xFFB7BAC5),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        SectionCard(title = context.getString(R.string.screen_cast_settings), icon = Icons.Default.Cast) {
            Text(context.getString(R.string.screen_cast_quality), color = Color(0xFFB7BAC5))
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
            Text(context.getString(R.string.screen_cast_frame_rate), color = Color(0xFFB7BAC5))
            ChoiceRow(
                options = listOf("15", "30", "60"),
                selectedIndex = frameRate,
                onSelected = onFrameRateChange,
                suffix = " fps",
            )
            SwitchRow(
                title = context.getString(R.string.screen_cast_portrait_phone),
                subtitle = context.getString(R.string.screen_cast_portrait_help),
                checked = portraitPhone,
                onCheckedChange = onPortraitChange,
            )
        }
        QuickStartCard(
            title = context.getString(R.string.screen_cast_quick_start),
            steps = listOf(
                context.getString(R.string.screen_cast_pc_step_one),
                context.getString(R.string.screen_cast_pc_step_two),
                context.getString(R.string.screen_cast_pc_step_three),
                context.getString(R.string.screen_cast_pc_step_four),
            ),
        )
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
    dimScreen: Boolean,
    onDimScreenChange: (Boolean) -> Unit,
    onCopy: (String) -> Unit,
) {
    val context = LocalContext.current
    val displayAddress = if (address.isBlank() || address == "—") "127.0.0.1" else address
    val serviceAddress = "https://$displayAddress:$port"
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionCard(title = context.getString(R.string.screen_cast_role), icon = Icons.Default.Devices) {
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
                color = Color(0xFF9CA1AE),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        if (!reverseMode) {
            Card(
                modifier = Modifier.border(1.dp, Color(0xFFB94D5C), RoundedCornerShape(16.dp)),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF421F28)),
                shape = RoundedCornerShape(16.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Icon(Icons.Default.Info, null, tint = Color(0xFFFF8B8B))
                    Text(
                        context.getString(R.string.screen_cast_web_warning),
                        color = Color(0xFFFFD6D6),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            SectionCard(title = context.getString(R.string.screen_cast_server_address), icon = Icons.Default.Language) {
                Text(
                    serviceAddress,
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clickable { onCopy(serviceAddress) },
                )
                OutlinedButton(onClick = { onCopy(serviceAddress) }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.ContentCopy, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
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
                    color = Color(0xFFFFC46B),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            QuickStartCard(
                title = context.getString(R.string.screen_cast_quick_start),
                steps = listOf(
                    context.getString(R.string.screen_cast_web_step_one),
                    context.getString(R.string.screen_cast_web_step_two),
                    context.getString(R.string.screen_cast_web_step_three),
                    context.getString(R.string.screen_cast_web_step_four),
                    context.getString(R.string.screen_cast_web_step_five),
                    context.getString(R.string.screen_cast_web_step_six),
                ),
            )
        } else {
            SectionCard(title = context.getString(R.string.screen_cast_web_reverse_address), icon = Icons.Default.Language) {
                Text(
                    serviceAddress,
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clickable { onCopy(serviceAddress) },
                )
                OutlinedButton(onClick = { onCopy(serviceAddress) }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.ContentCopy, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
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
                    color = if (reverseRunning && reverseClientConnected) Color(0xFF8BE0B0) else Color(0xFFFFC46B),
                    style = MaterialTheme.typography.bodySmall,
                )
                if (reverseRunning) {
                    SwitchRow(
                        title = context.getString(R.string.screen_cast_dim_screen),
                        subtitle = context.getString(R.string.screen_cast_dim_screen_help),
                        checked = dimScreen,
                        onCheckedChange = onDimScreenChange,
                    )
                }
            }
            SectionCard(title = context.getString(R.string.screen_cast_settings), icon = Icons.Default.Cast) {
                Text(context.getString(R.string.screen_cast_quality), color = Color(0xFFB7BAC5))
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
                Text(context.getString(R.string.screen_cast_frame_rate), color = Color(0xFFB7BAC5))
                ChoiceRow(
                    options = listOf("15", "30", "60"),
                    selectedIndex = frameRate,
                    onSelected = onFrameRateChange,
                    suffix = " fps",
                )
                Text(
                    context.getString(R.string.screen_cast_web_reverse_audio_hint),
                    color = Color(0xFF9CA1AE),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            QuickStartCard(
                title = context.getString(R.string.screen_cast_quick_start),
                steps = listOf(
                    context.getString(R.string.screen_cast_web_reverse_step_one),
                    context.getString(R.string.screen_cast_web_reverse_step_two),
                    context.getString(R.string.screen_cast_web_reverse_step_three),
                    context.getString(R.string.screen_cast_web_reverse_step_four),
                    context.getString(R.string.screen_cast_web_reverse_step_five),
                ),
            )
        }
    }
}

@Composable
private fun MobileCastPage(
    isSender: Boolean,
    onSenderChange: (Boolean) -> Unit,
    portraitPhone: Boolean,
    onPortraitChange: (Boolean) -> Unit,
    address: String,
    onAddressChange: (String) -> Unit,
    port: String,
    onPortChange: (String) -> Unit,
    audioSource: CastAudioSource,
    onAudioSourceChange: (CastAudioSource) -> Unit,
    quality: Int,
    onQualityChange: (Int) -> Unit,
    frameRate: Int,
    onFrameRateChange: (Int) -> Unit,
    connected: Boolean,
    receiverConnecting: Boolean,
    receiverConnected: Boolean,
    senderListening: Boolean,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onStartCasting: () -> Unit,
    projectionActive: Boolean,
    onCopy: (String) -> Unit,
) {
    val context = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionCard(title = context.getString(R.string.screen_cast_role), icon = Icons.Default.Devices) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ChoiceChip(
                    selected = isSender,
                    label = context.getString(R.string.screen_cast_sender),
                    onClick = { onSenderChange(true) },
                    modifier = Modifier.weight(1f),
                )
                ChoiceChip(
                    selected = !isSender,
                    label = context.getString(R.string.screen_cast_receiver),
                    onClick = { onSenderChange(false) },
                    modifier = Modifier.weight(1f),
                )
            }
            SwitchRow(
                title = context.getString(R.string.screen_cast_portrait_phone),
                subtitle = context.getString(R.string.screen_cast_portrait_help),
                checked = portraitPhone,
                onCheckedChange = onPortraitChange,
            )
            val localAddress = "${localIpv4Address()}:$DEFAULT_CAST_PORT"
            Text(context.getString(R.string.screen_cast_local_address), color = Color(0xFFB7BAC5))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(localAddress, color = Color.White, fontWeight = FontWeight.SemiBold)
                IconButton(onClick = { onCopy(localAddress) }) {
                    Icon(Icons.Default.ContentCopy, context.getString(R.string.screen_cast_copy_address), tint = Color(0xFFB7C7FF))
                }
            }
        }
        SectionCard(title = context.getString(R.string.screen_cast_settings), icon = Icons.Default.Cast) {
            Text(context.getString(R.string.screen_cast_audio_source), color = Color(0xFFB7BAC5))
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
            Text(
                context.getString(R.string.screen_cast_audio_capture_hint),
                color = Color(0xFF9CA1AE),
                style = MaterialTheme.typography.bodySmall,
            )
            Text(context.getString(R.string.screen_cast_quality), color = Color(0xFFB7BAC5))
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
            Text(context.getString(R.string.screen_cast_frame_rate), color = Color(0xFFB7BAC5))
            ChoiceRow(
                options = listOf("15", "30", "60"),
                selectedIndex = frameRate,
                onSelected = onFrameRateChange,
                suffix = " fps",
            )
        }
        SectionCard(title = context.getString(R.string.screen_cast_connection), icon = Icons.Default.Devices) {
            if (isSender) {
                val statusText = when {
                    projectionActive && connected -> context.getString(R.string.screen_cast_sender_connected)
                    projectionActive && senderListening -> context.getString(R.string.screen_cast_sender_waiting, DEFAULT_CAST_PORT)
                    projectionActive -> context.getString(R.string.screen_cast_sender_starting)
                    else -> context.getString(R.string.screen_cast_sender_not_casting)
                }
                Text(
                    statusText,
                    color = if (connected) Color(0xFF8BE0B0) else Color(0xFFB7BAC5),
                    style = MaterialTheme.typography.bodyMedium,
                )
                OutlinedButton(onClick = onStartCasting, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        context.getString(
                            if (projectionActive) R.string.screen_cast_stop_casting
                            else R.string.screen_cast_start_casting,
                        ),
                    )
                }
            } else {
                Text(
                    context.getString(R.string.screen_cast_receiver_instructions),
                    color = Color(0xFFB7BAC5),
                    style = MaterialTheme.typography.bodyMedium,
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
                        color = Color(0xFFB7BAC5),
                        style = MaterialTheme.typography.bodySmall,
                    )
                } else if (receiverConnected) {
                    Text(
                        context.getString(R.string.screen_cast_receiver_connected),
                        color = Color(0xFF8BE0B0),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            Text(
                context.getString(R.string.screen_cast_connection_placeholder),
                color = Color(0xFFB7BAC5),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        QuickStartCard(
            title = context.getString(R.string.screen_cast_quick_start),
            steps = listOf(
                context.getString(R.string.screen_cast_mobile_step_one),
                context.getString(R.string.screen_cast_mobile_step_two),
                context.getString(R.string.screen_cast_mobile_step_three),
            ),
        )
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
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = Color(0xFF20232B)),
        shape = RoundedCornerShape(18.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, tint = Color(0xFFB7C7FF), modifier = Modifier.size(19.dp))
                Spacer(Modifier.width(9.dp))
                Text(title, color = Color.White, fontWeight = FontWeight.Bold)
            }
            content()
        }
    }
}

@Composable
private fun QuickStartCard(title: String, steps: List<String>) {
    SectionCard(title = title, icon = Icons.Default.Info) {
        steps.forEachIndexed { index, text ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
                Surface(color = Color(0xFF38415A), shape = CircleShape) {
                    Text(
                        "${index + 1}",
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Text(text, color = Color(0xFFCFD1D8), style = MaterialTheme.typography.bodyMedium)
            }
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
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, maxLines = 1) },
        modifier = modifier,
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
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = Color.White)
            Text(subtitle, color = Color(0xFF9CA1AE), style = MaterialTheme.typography.bodySmall)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun InformationBanner(message: String) {
    Surface(color = Color(0xFF20232B), shape = RoundedCornerShape(12.dp)) {
        Text(
            message,
            modifier = Modifier.padding(12.dp),
            color = Color(0xFFAFB4C0),
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun ErrorBanner(message: String) {
    Surface(color = Color(0xFF421F28), shape = RoundedCornerShape(12.dp)) {
        Text(
            message,
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            color = Color(0xFFFFD6D6),
            style = MaterialTheme.typography.bodySmall,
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
    audioEnabled: Boolean,
    useMicrophone: Boolean,
) {
    try {
        context.startService(
            Intent(context, ScreenCastForegroundService::class.java).apply {
                action = ScreenCastForegroundService.ACTION_UPDATE_PROJECTION_CONFIG
                putExtra(ScreenCastForegroundService.EXTRA_QUALITY, quality)
                putExtra(ScreenCastForegroundService.EXTRA_FRAME_RATE, frameRate)
                putExtra(ScreenCastForegroundService.EXTRA_PORTRAIT, portrait)
                putExtra(ScreenCastForegroundService.EXTRA_AUDIO_ENABLED, audioEnabled)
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
    audioEnabled: Boolean,
    quality: Int,
    frameRate: Int,
    useMicrophone: Boolean,
) {
    try {
        context.startService(
            Intent(context, ScreenCastForegroundService::class.java).apply {
                action = ScreenCastForegroundService.ACTION_UPDATE_BROWSER_CONFIG
                putExtra(ScreenCastForegroundService.EXTRA_AUDIO_ENABLED, audioEnabled)
                putExtra(ScreenCastForegroundService.EXTRA_QUALITY, quality)
                putExtra(ScreenCastForegroundService.EXTRA_FRAME_RATE, frameRate)
                putExtra(ScreenCastForegroundService.EXTRA_USE_MICROPHONE, useMicrophone)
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

private fun sendAudioUpdate(context: Context, enabled: Boolean, useMicrophone: Boolean) {
    try {
        context.startService(
            Intent(context, ScreenCastForegroundService::class.java).apply {
                action = ScreenCastForegroundService.ACTION_UPDATE_AUDIO
                putExtra(ScreenCastForegroundService.EXTRA_AUDIO_ENABLED, enabled)
                putExtra(ScreenCastForegroundService.EXTRA_USE_MICROPHONE, useMicrophone)
            },
        )
    } catch (error: Exception) {
        Log.w("ScreenCastView", "Unable to update casting audio", error)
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
        !sharedPrefs.getBoolean(SCREEN_CAST_NOTIFICATION_PROMPTED_KEY, false)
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
}

private fun inputModeIcon(mode: InputMode): androidx.compose.ui.graphics.vector.ImageVector = when (mode) {
    InputMode.KEYBOARD -> Icons.Default.Keyboard
    InputMode.TOUCHPAD -> Icons.Default.Mouse
    InputMode.MEDIA_PRESENTATION -> Icons.Default.SmartDisplay
    InputMode.PHONE_KEYBOARD -> Icons.Default.PhoneAndroid
    InputMode.SCREEN_CAST -> Icons.Default.Cast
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
private const val SCREEN_CAST_AUDIO_SOURCE_KEY = "screen_cast_audio_source"
private const val SCREEN_CAST_NOTIFICATION_PROMPTED_KEY = "screen_cast_notification_prompted"
private const val AUDIO_SOURCE_SYSTEM = "system"
private const val AUDIO_SOURCE_MICROPHONE = "microphone"
private const val PROJECT_URL = "https://github.com/HenryNotlandlord/Bluke/releases"
