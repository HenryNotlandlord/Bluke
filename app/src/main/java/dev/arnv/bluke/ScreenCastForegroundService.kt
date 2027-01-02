package dev.arnv.bluke

import android.Manifest
import android.app.Activity
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.SurfaceTexture
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import dev.arnv.bluke.screencast.CastAudioOutput
import dev.arnv.bluke.screencast.CastDimPolicy
import dev.arnv.bluke.screencast.CastGestureMath
import dev.arnv.bluke.screencast.CastPreferenceKeys
import dev.arnv.bluke.screencast.CastPrefs
import dev.arnv.bluke.screencast.CastReceiverError
import dev.arnv.bluke.screencast.CastRecovery
import dev.arnv.bluke.screencast.CastViewState
import dev.arnv.bluke.screencast.CastViewport
import dev.arnv.bluke.screencast.PcCastFrameBus
import dev.arnv.bluke.screencast.ReverseTouchController
import dev.arnv.bluke.screencast.ScreenCastProtocol
import dev.arnv.bluke.screencast.ScreenCastReceiver
import dev.arnv.bluke.screencast.ScreenCastSender
import dev.arnv.bluke.screencast.WebCastBrowserSender
import dev.arnv.bluke.screencast.WebCastBrowserServer
import dev.arnv.bluke.screencast.WebCastConfig
import dev.arnv.bluke.screencast.WebCastFrameBus
import dev.arnv.bluke.screencast.WebCastProtocol
import dev.arnv.bluke.screencast.WebCastSenderConfig
import dev.arnv.bluke.screencast.WebCastServer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

data class ScreenCastRuntimeState(
    val isProjectionActive: Boolean = false,
    val isOverlayVisible: Boolean = false,
    val overlayMode: String? = null,
    val isSenderListening: Boolean = false,
    val hasCastClient: Boolean = false,
    val isWebServiceRunning: Boolean = false,
    val hasWebClient: Boolean = false,
    val isWebCasting: Boolean = false,
    val isWebBrowserRunning: Boolean = false,
    val hasWebBrowserClient: Boolean = false,
    val isWebBrowserCasting: Boolean = false,
    val isDimEnabled: Boolean = false,
    val errorMessage: String? = null,
)

object ScreenCastRuntime {
    private val mutableState = MutableStateFlow(ScreenCastRuntimeState())
    val state = mutableState.asStateFlow()

    internal fun update(transform: (ScreenCastRuntimeState) -> ScreenCastRuntimeState) {
        mutableState.value = transform(mutableState.value)
    }
}

/**
 * Owns the authorized projection token, the web server and the floating overlay window.
 * When the floating overlay is visible the service stays in the foreground so casting and audio
 * continue while the activity is in the background.
 */
class ScreenCastForegroundService : Service() {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var projection: MediaProjection? = null
    private var projectionCallback: MediaProjection.Callback? = null
    private var projectionStopping = false
    private var sender: ScreenCastSender? = null
    private var webServer: WebCastServer? = null
    private var browserServer: WebCastBrowserServer? = null
    private var browserSender: WebCastBrowserSender? = null
    @Volatile
    private var browserCastConfig: WebCastSenderConfig? = null
    private var browserAudioMicRequested = false
    private var browserStopInProgress = false
    private var browserWakeLock: PowerManager.WakeLock? = null
    private var audioMicRequested = false

    private var overlayView: FrameLayout? = null
    private var overlayLayoutParams: WindowManager.LayoutParams? = null
    private var overlayTextureView: TextureView? = null
    private var overlayTextureListener: TextureView.SurfaceTextureListener? = null
    private var overlaySurface: Surface? = null
    private var overlayStatus: TextView? = null
    private var overlayImageView: ImageView? = null
    private var overlayMode: String? = null
    private var overlayHost: String? = null
    private var overlayPort: Int = ScreenCastProtocol.DEFAULT_PORT
    @Volatile
    private var overlayAudioEnabled: Boolean = true
    private var overlayPreferredPortrait = true
    private var overlayAspectRatio = 0f
    private var overlayControlJson: String? = null
    private var overlayBaseWidthPx: Int = 0
    private var overlayBaseHeightPx: Int = 0
    private var overlayImageScope: CoroutineScope? = null
    private var overlayImageFrameId: Long = 0
    private var overlayReceiver: ScreenCastReceiver? = null
    private var overlayReceiverToken: Any? = null
    private var overlayReceiverRetries = 0
    private var overlayPcReceiver: ScreenCastReceiver? = null
    private var overlayPcReceiverToken: Any? = null
    private var overlayPcReceiverRetries = 0
    private var overlayVideoWidth = 0
    private var overlayVideoHeight = 0
    private var overlayImageWidth = 0
    private var overlayImageHeight = 0
    private var overlayViewState: CastViewState = CastViewState()
    private var overlayContentTouchActive = false

    @Volatile
    private var castAudioOutput: CastAudioOutput = CastAudioOutput.RECEIVER
    @Volatile
    private var microphoneSource: Boolean = false
    @Volatile
    private var localMediaMuted: Boolean = false
    private var foregroundStarted = false

    private var dimEnabled = false
    private var dimSession: CastDimPolicy.Session? = null
    private var dimRestoreView: View? = null
    private var dimRestoreParams: WindowManager.LayoutParams? = null
    private var appVisibilityListener: ((Boolean) -> Unit)? = null

    override fun onCreate() {
        super.onCreate()
        CastRecovery.restoreDimIfPending(applicationContext)
        CastRecovery.restoreMusicMuteIfPending(applicationContext)
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, getString(R.string.screen_cast_channel), NotificationManager.IMPORTANCE_LOW),
        )
        val listener: (Boolean) -> Unit = { foreground ->
            mainHandler.post { updateDimRestoreOverlay(foreground) }
        }
        appVisibilityListener = listener
        AppVisibility.addListener(listener)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START_PROJECTION -> startProjection(intent)
            ACTION_STOP_PROJECTION -> {
                val waitingOverlay = overlayMode == OVERLAY_MODE_MOBILE && overlayHost == null
                stopProjection()
                if (waitingOverlay) removeOverlay()
                cleanupIfIdle()
            }
            ACTION_START_WEB -> startWebServerFromIntent(intent)
            ACTION_STOP_WEB -> stopWebServer()
            ACTION_UPDATE_WEB_CONFIG -> updateWebConfig(intent)
            ACTION_START_BROWSER_CAST -> startBrowserProjection(intent)
            ACTION_STOP_BROWSER_CAST -> stopBrowserCast()
            ACTION_UPDATE_BROWSER_CONFIG -> updateBrowserConfig(intent)
            ACTION_UPDATE_AUDIO -> updateAudio(intent)
            ACTION_UPDATE_PROJECTION_CONFIG -> updateProjectionConfig(intent)
            ACTION_SHOW_OVERLAY -> showOverlay(intent)
            ACTION_HIDE_OVERLAY -> closeOverlayAndStopAll()
            ACTION_SET_DIM -> setDimEnabled(intent.getBooleanExtra(EXTRA_DIM_ENABLED, false))
            ACTION_UPDATE_RECEIVER_AUDIO -> updateReceiverAudio(intent)
            else -> {
                if (projection == null && webServer == null && browserServer == null && overlayView == null) stopSelf(startId)
            }
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        restoreDimForStop()
        restoreLocalMediaMute()
        stopBrowserCast(cleanup = false, stopProjectionToken = false)
        stopProjection(cleanup = false)
        stopWebServer(removeWebOverlay = false, cleanup = false)
        removeOverlay()
        appVisibilityListener?.let { AppVisibility.removeListener(it) }
        appVisibilityListener = null
        foregroundStarted = false
        ScreenCastRuntime.update {
            it.copy(
                isProjectionActive = false,
                isSenderListening = false,
                hasCastClient = false,
                isWebServiceRunning = false,
                hasWebClient = false,
                isWebCasting = false,
                isWebBrowserRunning = false,
                hasWebBrowserClient = false,
                isWebBrowserCasting = false,
                isOverlayVisible = false,
                overlayMode = null,
                isDimEnabled = false,
            )
        }
        super.onDestroy()
    }

    // ---------------------------------------------------------------------------------------------
    // Foreground service and permissions
    // ---------------------------------------------------------------------------------------------

    private fun foregroundTypes(
        includeProjection: Boolean,
        includeMicrophone: Boolean,
        forceDataSync: Boolean = false,
    ): Int {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return 0
        var types = if (includeProjection) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
        } else if (forceDataSync) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE or ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        }
        if (
            includeProjection &&
            includeMicrophone &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            types = types or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        }
        return types
    }

    private fun ensureForeground(
        includeProjection: Boolean = projection != null,
        includeMicrophone: Boolean = audioMicRequested,
    ): Boolean {
        val notification = buildNotification()
        return try {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                foregroundTypes(includeProjection, includeMicrophone),
            )
            foregroundStarted = true
            true
        } catch (firstError: RuntimeException) {
            if (includeMicrophone) {
                // Some OEM/Android builds reject the microphone FGS type even with RECORD_AUDIO
                // granted. System-audio casting only needs mediaProjection, so retry without it.
                try {
                    ServiceCompat.startForeground(
                        this,
                        NOTIFICATION_ID,
                        notification,
                        foregroundTypes(includeProjection = includeProjection, includeMicrophone = false),
                    )
                    foregroundStarted = true
                    return true
                } catch (micTypeError: RuntimeException) {
                    Log.w(TAG, "Unable to start microphone-typed foreground service", micTypeError)
                }
            }
            if (!includeProjection) {
                try {
                    ServiceCompat.startForeground(
                        this,
                        NOTIFICATION_ID,
                        notification,
                        foregroundTypes(includeProjection = false, includeMicrophone = false, forceDataSync = true),
                    )
                    foregroundStarted = true
                    return true
                } catch (secondError: RuntimeException) {
                    Log.e(TAG, "Unable to start data-sync foreground service", secondError)
                }
            }
            Log.e(TAG, "Unable to start screen-casting foreground service", firstError)
            ScreenCastRuntime.update {
                it.copy(errorMessage = getString(R.string.screen_cast_service_permission_error))
            }
            false
        }
    }

    private fun cleanupIfIdle() {
        if (projection == null && webServer == null && browserServer == null && overlayView == null) {
            restoreDimForStop()
            restoreLocalMediaMute()
            foregroundStarted = false
            try {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } catch (_: Exception) {
            }
            stopSelf()
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Phone/tablet sender (MediaProjection)
    // ---------------------------------------------------------------------------------------------

    private fun startProjection(intent: Intent) {
        if (projection != null) return
        val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, 0)
        val resultData = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(EXTRA_RESULT_DATA)
        }
        if (resultCode != Activity.RESULT_OK || resultData == null) {
            ScreenCastRuntime.update { it.copy(errorMessage = getString(R.string.screen_cast_capture_denied)) }
            cleanupIfIdle()
            if (projection == null && webServer == null && browserServer == null && overlayView == null) stopSelf()
            return
        }

        castAudioOutput = CastAudioOutput.fromKey(intent.getStringExtra(EXTRA_AUDIO_OUTPUT))
        microphoneSource = intent.getBooleanExtra(EXTRA_USE_MICROPHONE, false)
        // System-audio playback capture runs with the mediaProjection FGS type. Do not request
        // the microphone FGS type unless the user actually selected microphone capture.
        audioMicRequested = microphoneSource
        if (!ensureForeground(includeProjection = true, includeMicrophone = audioMicRequested)) {
            stopSelf()
            return
        }

        val manager = getSystemService(MediaProjectionManager::class.java)
        if (manager == null) {
            failProjectionStart(getString(R.string.screen_cast_projection_unavailable))
            return
        }
        val activeProjection = try {
            manager.getMediaProjection(resultCode, resultData)
        } catch (error: RuntimeException) {
            Log.e(TAG, "MediaProjection authorization was rejected", error)
            null
        }
        if (activeProjection == null) {
            failProjectionStart(getString(R.string.screen_cast_projection_unavailable))
            return
        }
        val callback = object : MediaProjection.Callback() {
            override fun onStop() {
                if (projection !== activeProjection) return
                val activeSender = sender
                sender = null
                activeSender?.stop()
                projection = null
                projectionCallback = null
                val projectedStoppedByUs = projectionStopping
                projectionStopping = false
                audioMicRequested = false
                ScreenCastRuntime.update {
                    it.copy(
                        isProjectionActive = false,
                        isSenderListening = false,
                        hasCastClient = false,
                        errorMessage = if (projectedStoppedByUs) it.errorMessage
                        else getString(R.string.screen_cast_projection_stopped),
                    )
                }
                if (!projectedStoppedByUs && overlayMode == OVERLAY_MODE_MOBILE && overlayHost == null) {
                    removeOverlay()
                }
                cleanupIfIdle()
            }
        }
        try {
            activeProjection.registerCallback(callback, mainHandler)
        } catch (error: RuntimeException) {
            Log.e(TAG, "Unable to register MediaProjection callback", error)
            try {
                activeProjection.stop()
            } catch (_: Exception) {
            }
            failProjectionStart(getString(R.string.screen_cast_projection_unavailable))
            return
        }
        projection = activeProjection
        projectionCallback = callback
        projectionStopping = false
        ScreenCastRuntime.update {
            it.copy(
                isProjectionActive = true,
                isSenderListening = false,
                hasCastClient = false,
                errorMessage = null,
            )
        }
        startSender(activeProjection, intent)
    }

    private fun failProjectionStart(message: String) {
        audioMicRequested = false
        ScreenCastRuntime.update {
            it.copy(
                isProjectionActive = false,
                isSenderListening = false,
                hasCastClient = false,
                errorMessage = message,
            )
        }
        cleanupIfIdle()
        if (projection == null && webServer == null && browserServer == null && overlayView == null) stopSelf()
    }

    private fun startSender(activeProjection: MediaProjection, intent: Intent) {
        val quality = intent.getIntExtra(EXTRA_QUALITY, 1)
        val frameRate = intent.getIntExtra(EXTRA_FRAME_RATE, 1)
        val portrait = intent.getBooleanExtra(EXTRA_PORTRAIT, true)
        val audioEnabled = castAudioOutput.capturesAudio
        val useMicrophone = microphoneSource
        val requestedPort = intent.getIntExtra(EXTRA_PORT, ScreenCastProtocol.DEFAULT_PORT)
        val port = requestedPort.takeIf { it in 1..65535 } ?: ScreenCastProtocol.DEFAULT_PORT
        val activeSender = ScreenCastSender(
            context = applicationContext,
            projection = activeProjection,
            qualityIndex = quality,
            frameRateIndex = frameRate,
            portrait = portrait,
            audioEnabled = audioEnabled,
            useMicrophone = useMicrophone,
            port = port,
            listener = object : ScreenCastSender.Listener {
                override fun onListening() {
                    mainHandler.post {
                        if (sender === null || projection !== activeProjection) return@post
                        ScreenCastRuntime.update {
                            it.copy(isSenderListening = true, errorMessage = null)
                        }
                        if (overlayMode == OVERLAY_MODE_MOBILE && overlayHost == null) {
                            updateOverlayStatus(getString(R.string.screen_cast_overlay_waiting))
                        }
                    }
                }

                override fun onClientConnected(connected: Boolean) {
                    mainHandler.post {
                        if (sender === null || projection !== activeProjection) return@post
                        ScreenCastRuntime.update { it.copy(hasCastClient = connected) }
                        if (overlayMode == OVERLAY_MODE_MOBILE && overlayHost == null) {
                            updateOverlayStatus(
                                getString(
                                    if (connected) R.string.screen_cast_overlay_connected
                                    else R.string.screen_cast_overlay_waiting,
                                ),
                            )
                        }
                    }
                }

                override fun onError(message: String) {
                    mainHandler.post {
                        if (sender === null || projection !== activeProjection) return@post
                        ScreenCastRuntime.update {
                            it.copy(
                                errorMessage = message,
                                isSenderListening = false,
                                hasCastClient = false,
                            )
                        }
                        stopProjection()
                        if (overlayMode == OVERLAY_MODE_MOBILE && overlayHost == null) removeOverlay()
                        cleanupIfIdle()
                    }
                }

                override fun onAudioError(message: String) {
                    mainHandler.post {
                        if (sender === null || projection !== activeProjection) return@post
                        ScreenCastRuntime.update { it.copy(errorMessage = message) }
                    }
                }
            },
        )
        sender = activeSender
        activeSender.start()
        syncLocalMediaMute()
    }

    private fun updateProjectionConfig(intent: Intent) {
        val activeProjection = projection ?: return
        if (intent.hasExtra(EXTRA_AUDIO_OUTPUT)) {
            castAudioOutput = CastAudioOutput.fromKey(intent.getStringExtra(EXTRA_AUDIO_OUTPUT))
        }
        if (intent.hasExtra(EXTRA_USE_MICROPHONE)) {
            microphoneSource = intent.getBooleanExtra(EXTRA_USE_MICROPHONE, false)
        }
        val activeSender = sender
        sender = null
        activeSender?.stop()
        ScreenCastRuntime.update { it.copy(isSenderListening = false, hasCastClient = false) }
        startSender(activeProjection, intent)
    }

    private fun updateAudio(intent: Intent) {
        if (intent.hasExtra(EXTRA_AUDIO_OUTPUT)) {
            castAudioOutput = CastAudioOutput.fromKey(intent.getStringExtra(EXTRA_AUDIO_OUTPUT))
        } else if (intent.hasExtra(EXTRA_AUDIO_ENABLED)) {
            castAudioOutput = if (intent.getBooleanExtra(EXTRA_AUDIO_ENABLED, true)) {
                CastAudioOutput.RECEIVER
            } else {
                CastAudioOutput.SENDER_ONLY
            }
        }
        if (intent.hasExtra(EXTRA_USE_MICROPHONE)) {
            microphoneSource = intent.getBooleanExtra(EXTRA_USE_MICROPHONE, false)
        }
        val enabled = castAudioOutput.capturesAudio
        val useMicrophone = microphoneSource
        overlayAudioEnabled = enabled
        overlayReceiver?.setAudioEnabled(enabled)
        overlayPcReceiver?.setAudioEnabled(enabled)
        val activeBrowserSender = browserSender
        if (activeBrowserSender != null) {
            browserAudioMicRequested = enabled && useMicrophone
            if (enabled) {
                ensureForeground(
                    includeProjection = true,
                    includeMicrophone = browserAudioMicRequested,
                )
            }
            val current = browserCastConfig ?: WebCastSenderConfig()
            val newConfig = current.copy(audioEnabled = enabled)
            browserCastConfig = newConfig
            browserServer?.updateConfig(newConfig)
            activeBrowserSender.updateConfig(newConfig, useMicrophone)
        }
        if (sender != null) {
            audioMicRequested = enabled && useMicrophone
            if (enabled) {
                ensureForeground(
                    includeProjection = true,
                    includeMicrophone = audioMicRequested,
                )
            }
            sender?.updateAudio(enabled, useMicrophone)
        }
        syncLocalMediaMute()
    }

    private fun stopProjection(cleanup: Boolean = true) {
        restoreDimForStop()
        restoreLocalMediaMute()
        val activeSender = sender
        sender = null
        activeSender?.stop()
        val activeProjection = projection
        val callback = projectionCallback
        projection = null
        projectionCallback = null
        if (activeProjection != null) {
            projectionStopping = true
            try {
                if (callback != null) activeProjection.unregisterCallback(callback)
                activeProjection.stop()
            } catch (error: RuntimeException) {
                Log.w(TAG, "Unable to stop MediaProjection", error)
            } finally {
                projectionStopping = false
            }
        }
        audioMicRequested = false
        ScreenCastRuntime.update {
            it.copy(
                isProjectionActive = false,
                isSenderListening = false,
                hasCastClient = false,
            )
        }
        if (cleanup) cleanupIfIdle()
    }

    // ---------------------------------------------------------------------------------------------
    // Web casting service
    // ---------------------------------------------------------------------------------------------

    private fun startWebServerFromIntent(intent: Intent) {
        if (browserServer != null) stopBrowserCast(cleanup = false)
        val config = WebCastConfig(
            audioEnabled = intent.getBooleanExtra(EXTRA_AUDIO_ENABLED, false),
            qualityIndex = intent.getIntExtra(EXTRA_QUALITY, 1),
            frameRateIndex = intent.getIntExtra(EXTRA_FRAME_RATE, 1),
            portrait = intent.getBooleanExtra(EXTRA_PORTRAIT, true),
        )
        val requestedPort = intent.getIntExtra(EXTRA_PORT, WebCastProtocol.DEFAULT_HTTPS_PORT)
        val port = requestedPort.takeIf { it in 1..65535 } ?: WebCastProtocol.DEFAULT_HTTPS_PORT
        startWebServer(config, port)
    }

    private fun startWebServer(config: WebCastConfig, port: Int): Boolean {
        if (webServer != null) return true
        if (!ensureForeground(includeProjection = projection != null, includeMicrophone = audioMicRequested)) {
            if (overlayView == null) stopSelf()
            return false
        }
        val server = WebCastServer(
            context = applicationContext,
            port = port,
            initialConfig = config,
            listener = object : WebCastServer.Listener {
                override fun onListening() {
                    mainHandler.post {
                        if (webServer == null) return@post
                        ScreenCastRuntime.update {
                            it.copy(
                                isWebServiceRunning = true,
                                hasWebClient = false,
                                isWebCasting = false,
                                errorMessage = null,
                            )
                        }
                    }
                }

                override fun onClientConnected(connected: Boolean) {
                    mainHandler.post {
                        if (webServer == null) return@post
                        ScreenCastRuntime.update {
                            it.copy(
                                hasWebClient = connected,
                                isWebCasting = if (connected) it.isWebCasting else false,
                            )
                        }
                        refreshWebOverlayStatus()
                    }
                }

                override fun onCastingChanged(casting: Boolean) {
                    mainHandler.post {
                        if (webServer == null) return@post
                        ScreenCastRuntime.update { it.copy(isWebCasting = casting) }
                        refreshWebOverlayStatus()
                    }
                }

                override fun onError(message: String) {
                    mainHandler.post {
                        if (webServer == null) return@post
                        ScreenCastRuntime.update {
                            it.copy(
                                isWebServiceRunning = false,
                                hasWebClient = false,
                                isWebCasting = false,
                                errorMessage = message,
                            )
                        }
                        stopWebServer()
                        cleanupIfIdle()
                    }
                }
            },
        )
        webServer = server
        server.start()
        return true
    }

    private fun updateWebConfig(intent: Intent) {
        val portrait = intent.getBooleanExtra(EXTRA_PORTRAIT, overlayPreferredPortrait)
        val audioEnabled = intent.getBooleanExtra(EXTRA_AUDIO_ENABLED, false)
        val config = WebCastConfig(
            audioEnabled = audioEnabled,
            qualityIndex = intent.getIntExtra(EXTRA_QUALITY, 1),
            frameRateIndex = intent.getIntExtra(EXTRA_FRAME_RATE, 1),
            portrait = portrait,
        )
        webServer?.updateConfig(config)
        if (intent.hasExtra(EXTRA_AUDIO_ENABLED)) {
            overlayAudioEnabled = audioEnabled
            overlayReceiver?.setAudioEnabled(audioEnabled)
            overlayPcReceiver?.setAudioEnabled(audioEnabled)
        }
        val controlJson = intent.getStringExtra(EXTRA_OVERLAY_CONTROL_JSON)
        if (!controlJson.isNullOrBlank()) {
            overlayControlJson = controlJson
            overlayPcReceiver?.sendControl(controlJson)
        }
        if (overlayMode != null && overlayPreferredPortrait != portrait) {
            overlayPreferredPortrait = portrait
            if (overlayMode == OVERLAY_MODE_WEB || overlayMode == OVERLAY_MODE_PC) {
                overlayAspectRatio = 0f
                applyOverlayPreferredSize(portrait)
            }
        }
    }

    private fun stopWebServer(removeWebOverlay: Boolean = true, cleanup: Boolean = true) {
        val server = webServer
        webServer = null
        server?.stop()
        if (removeWebOverlay && overlayMode == OVERLAY_MODE_WEB) removeOverlay()
        ScreenCastRuntime.update {
            it.copy(isWebServiceRunning = false, hasWebClient = false, isWebCasting = false)
        }
        if (cleanup) cleanupIfIdle()
    }

    // ---------------------------------------------------------------------------------------------
    // Browser receiver casting (Android device sends to an iPad or computer browser page)
    // ---------------------------------------------------------------------------------------------

    private fun startBrowserProjection(intent: Intent) {
        if (browserServer != null) return
        if (projection != null) stopProjection(cleanup = false)
        if (webServer != null) stopWebServer(removeWebOverlay = false, cleanup = false)
        val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, 0)
        val resultData = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(EXTRA_RESULT_DATA)
        }
        if (resultCode != Activity.RESULT_OK || resultData == null) {
            ScreenCastRuntime.update { it.copy(errorMessage = getString(R.string.screen_cast_capture_denied)) }
            cleanupIfIdle()
            if (projection == null && webServer == null && browserServer == null && overlayView == null) stopSelf()
            return
        }
        castAudioOutput = CastAudioOutput.fromKey(intent.getStringExtra(EXTRA_AUDIO_OUTPUT))
        microphoneSource = intent.getBooleanExtra(EXTRA_USE_MICROPHONE, false)
        val config = WebCastSenderConfig(
            audioEnabled = castAudioOutput.capturesAudio,
            qualityIndex = intent.getIntExtra(EXTRA_QUALITY, 1),
            frameRateIndex = intent.getIntExtra(EXTRA_FRAME_RATE, 1),
            lightTheme = intent.getBooleanExtra(EXTRA_LIGHT_THEME, false),
        )
        val useMicrophone = microphoneSource
        // Only microphone capture needs the microphone FGS type; system audio does not.
        browserAudioMicRequested = useMicrophone
        if (!ensureForeground(includeProjection = true, includeMicrophone = browserAudioMicRequested)) {
            stopSelf()
            return
        }
        val manager = getSystemService(MediaProjectionManager::class.java)
        val activeProjection = try {
            manager?.getMediaProjection(resultCode, resultData)
        } catch (error: RuntimeException) {
            Log.e(TAG, "MediaProjection authorization was rejected", error)
            null
        }
        if (activeProjection == null) {
            failBrowserStart(getString(R.string.screen_cast_projection_unavailable))
            return
        }
        val server = WebCastBrowserServer(
            context = applicationContext,
            port = WebCastProtocol.DEFAULT_HTTPS_PORT,
            initialConfig = config,
            listener = object : WebCastBrowserServer.Listener {
                override fun onListening() {
                    mainHandler.post {
                        if (browserServer == null) return@post
                        ScreenCastRuntime.update {
                            it.copy(
                                isWebBrowserRunning = true,
                                hasWebBrowserClient = false,
                                isWebBrowserCasting = false,
                                errorMessage = null,
                            )
                        }
                    }
                }

                override fun onClientConnected(connected: Boolean) {
                    mainHandler.post {
                        if (browserServer == null) return@post
                        ScreenCastRuntime.update {
                            it.copy(
                                hasWebBrowserClient = connected,
                                isWebBrowserCasting = if (connected) it.isWebBrowserCasting else false,
                            )
                        }
                    }
                }

                override fun onError(message: String) {
                    mainHandler.post {
                        if (browserServer == null) return@post
                        ScreenCastRuntime.update { it.copy(errorMessage = message) }
                        stopBrowserCast(cleanup = false)
                        cleanupIfIdle()
                    }
                }

                override fun onTouch(action: String, x: Float, y: Float) {
                    if (!ReverseTouchController.isEnabled(applicationContext)) return
                    ReverseTouchController.handleTouch(action, x, y)
                }

                override fun isTouchEnabled(): Boolean =
                    ReverseTouchController.isEnabled(applicationContext)
            },
        )
        browserServer = server
        server.start()
        val callback = object : MediaProjection.Callback() {
            override fun onStop() {
                if (projection !== activeProjection) return
                val stoppedByUs = browserProjectionStopping()
                projection = null
                projectionCallback = null
                stopBrowserCast(cleanup = false, stopProjectionToken = false)
                ScreenCastRuntime.update {
                    it.copy(
                        errorMessage = if (stoppedByUs) it.errorMessage
                        else getString(R.string.screen_cast_projection_stopped),
                    )
                }
                cleanupIfIdle()
            }
        }
        try {
            activeProjection.registerCallback(callback, mainHandler)
        } catch (error: RuntimeException) {
            Log.e(TAG, "Unable to register MediaProjection callback", error)
            try {
                activeProjection.stop()
            } catch (_: Exception) {
            }
            server.stop()
            browserServer = null
            failBrowserStart(getString(R.string.screen_cast_projection_unavailable))
            return
        }
        projection = activeProjection
        projectionCallback = callback
        browserStopInProgress = false
        browserCastConfig = config
        val activeSender = WebCastBrowserSender(
            context = applicationContext,
            projection = activeProjection,
            config = config,
            useMicrophone = useMicrophone,
            server = server,
            listener = object : WebCastBrowserSender.Listener {
                override fun onCastingChanged(casting: Boolean) {
                    mainHandler.post {
                        if (browserSender == null) return@post
                        ScreenCastRuntime.update { it.copy(isWebBrowserCasting = casting) }
                    }
                }

                override fun onError(message: String) {
                    mainHandler.post {
                        if (browserSender == null) return@post
                        ScreenCastRuntime.update { it.copy(errorMessage = message) }
                        stopBrowserCast(cleanup = false)
                        cleanupIfIdle()
                    }
                }

                override fun onAudioError(message: String) {
                    mainHandler.post {
                        if (browserSender == null) return@post
                        ScreenCastRuntime.update { it.copy(errorMessage = message) }
                    }
                }
            },
        )
        browserSender = activeSender
        acquireBrowserWakeLock()
        ScreenCastRuntime.update {
            it.copy(
                isProjectionActive = true,
                isWebBrowserRunning = true,
                hasWebBrowserClient = false,
                isWebBrowserCasting = false,
                errorMessage = null,
            )
        }
        activeSender.start()
        syncLocalMediaMute()
    }

    private fun browserProjectionStopping(): Boolean = browserStopInProgress

    private fun failBrowserStart(message: String) {
        browserAudioMicRequested = false
        browserCastConfig = null
        ScreenCastRuntime.update {
            it.copy(
                isProjectionActive = false,
                isWebBrowserRunning = false,
                hasWebBrowserClient = false,
                isWebBrowserCasting = false,
                errorMessage = message,
            )
        }
        cleanupIfIdle()
        if (projection == null && webServer == null && browserServer == null && overlayView == null) stopSelf()
    }

    private fun updateBrowserConfig(intent: Intent) {
        if (intent.hasExtra(EXTRA_AUDIO_OUTPUT)) {
            castAudioOutput = CastAudioOutput.fromKey(intent.getStringExtra(EXTRA_AUDIO_OUTPUT))
        }
        if (intent.hasExtra(EXTRA_USE_MICROPHONE)) {
            microphoneSource = intent.getBooleanExtra(EXTRA_USE_MICROPHONE, false)
        }
        val current = browserCastConfig ?: WebCastSenderConfig()
        val config = current.copy(
            audioEnabled = castAudioOutput.capturesAudio,
            qualityIndex = intent.getIntExtra(EXTRA_QUALITY, current.qualityIndex),
            frameRateIndex = intent.getIntExtra(EXTRA_FRAME_RATE, current.frameRateIndex),
            lightTheme = if (intent.hasExtra(EXTRA_LIGHT_THEME)) {
                intent.getBooleanExtra(EXTRA_LIGHT_THEME, false)
            } else {
                current.lightTheme
            },
        )
        val useMicrophone = microphoneSource
        browserCastConfig = config
        browserAudioMicRequested = useMicrophone
        if (config.audioEnabled && projection != null) {
            ensureForeground(
                includeProjection = true,
                includeMicrophone = browserAudioMicRequested,
            )
        }
        browserServer?.updateConfig(config)
        browserSender?.updateConfig(config, useMicrophone)
        syncLocalMediaMute()
    }

    private fun stopBrowserCast(cleanup: Boolean = true, stopProjectionToken: Boolean = true) {
        restoreDimForStop()
        restoreLocalMediaMute()
        val activeSender = browserSender
        browserSender = null
        activeSender?.stop()
        releaseBrowserWakeLock()
        val server = browserServer
        browserServer = null
        server?.stop()
        browserAudioMicRequested = false
        browserCastConfig = null
        if (stopProjectionToken) {
            val activeProjection = projection
            val callback = projectionCallback
            projection = null
            projectionCallback = null
            if (activeProjection != null) {
                browserStopInProgress = true
                try {
                    if (callback != null) activeProjection.unregisterCallback(callback)
                    activeProjection.stop()
                } catch (error: RuntimeException) {
                    Log.w(TAG, "Unable to stop MediaProjection", error)
                } finally {
                    browserStopInProgress = false
                }
            }
        }
        ScreenCastRuntime.update {
            it.copy(
                isProjectionActive = if (projection != null) it.isProjectionActive else false,
                isWebBrowserRunning = false,
                hasWebBrowserClient = false,
                isWebBrowserCasting = false,
            )
        }
        if (cleanup) cleanupIfIdle()
    }

    private fun acquireBrowserWakeLock() {
        val existing = browserWakeLock
        if (existing?.isHeld == true) return
        val manager = getSystemService(PowerManager::class.java) ?: return
        try {
            val lock = manager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Bluke:WebCastSender")
            lock.setReferenceCounted(false)
            lock.acquire(6 * 60 * 60 * 1000L)
            browserWakeLock = lock
        } catch (error: Exception) {
            Log.w(TAG, "Unable to acquire web cast wake lock", error)
        }
    }

    private fun releaseBrowserWakeLock() {
        val lock = browserWakeLock
        browserWakeLock = null
        if (lock != null) {
            try {
                if (lock.isHeld) lock.release()
            } catch (_: Exception) {
            }
        }
    }

    private fun refreshWebOverlayStatus() {
        if (overlayMode != OVERLAY_MODE_WEB) return
        val state = ScreenCastRuntime.state.value
        val text = when {
            state.isWebCasting -> getString(R.string.screen_cast_overlay_connected)
            state.hasWebClient -> getString(R.string.screen_cast_overlay_connecting)
            else -> getString(R.string.screen_cast_web_waiting)
        }
        updateOverlayStatus(text)
    }

    // ---------------------------------------------------------------------------------------------
    // Floating overlay
    // ---------------------------------------------------------------------------------------------

    private fun showOverlay(intent: Intent?) {
        if (overlayView != null) return
        if (!Settings.canDrawOverlays(this)) {
            ScreenCastRuntime.update {
                it.copy(errorMessage = getString(R.string.screen_cast_overlay_permission_required))
            }
            cleanupIfIdle()
            if (projection == null && webServer == null && browserServer == null) stopSelf()
            return
        }

        val host = intent?.getStringExtra(EXTRA_OVERLAY_HOST)?.trim().orEmpty()
        overlayHost = host.ifBlank { null }
        val requestedPort = intent?.getIntExtra(EXTRA_OVERLAY_PORT, ScreenCastProtocol.DEFAULT_PORT)
            ?: ScreenCastProtocol.DEFAULT_PORT
        overlayPort = requestedPort.takeIf { it in 1..65535 } ?: ScreenCastProtocol.DEFAULT_PORT
        overlayAudioEnabled = intent?.getBooleanExtra(EXTRA_OVERLAY_AUDIO_ENABLED, true) ?: true
        overlayPreferredPortrait = intent?.getBooleanExtra(EXTRA_OVERLAY_PORTRAIT, true) ?: true
        overlayControlJson = intent?.getStringExtra(EXTRA_OVERLAY_CONTROL_JSON)
        val webMode = intent?.getBooleanExtra(EXTRA_OVERLAY_WEB, false) ?: false
        val pcMode = intent?.getBooleanExtra(EXTRA_OVERLAY_PC, false) ?: false
        overlayMode = when {
            webMode -> OVERLAY_MODE_WEB
            pcMode -> OVERLAY_MODE_PC
            else -> OVERLAY_MODE_MOBILE
        }
        overlayAspectRatio = 0f
        overlayReceiverRetries = 0
        overlayPcReceiverRetries = 0
        overlayVideoWidth = 0
        overlayVideoHeight = 0
        overlayImageWidth = 0
        overlayImageHeight = 0
        overlayViewState = CastViewState()
        overlayContentTouchActive = false

        if (webMode && webServer == null) {
            val config = WebCastConfig(
                audioEnabled = overlayAudioEnabled,
                qualityIndex = intent?.getIntExtra(EXTRA_QUALITY, 1) ?: 1,
                frameRateIndex = intent?.getIntExtra(EXTRA_FRAME_RATE, 1) ?: 1,
                portrait = overlayPreferredPortrait,
            )
            if (!startWebServer(config, WebCastProtocol.DEFAULT_HTTPS_PORT)) {
                overlayMode = null
                return
            }
        }
        if (!ensureForeground(
                includeProjection = projection != null,
                includeMicrophone = projection != null && audioMicRequested,
            )
        ) {
            overlayMode = null
            if (webMode) stopWebServer(removeWebOverlay = false, cleanup = false)
            cleanupIfIdle()
            if (projection == null && webServer == null && browserServer == null) stopSelf()
            return
        }

        val container = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                setColor(Color.rgb(8, 9, 12))
                cornerRadius = 28f
                setStroke(1, Color.rgb(90, 95, 110))
            }
            clipToOutline = true
        }
        if (webMode || pcMode) {
            val image = ImageView(this).apply {
                scaleType = ImageView.ScaleType.MATRIX
                setBackgroundColor(Color.BLACK)
                addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> applyOverlayContentTransform() }
            }
            container.addView(
                image,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT,
                ),
            )
            overlayImageView = image
            overlayTextureView = null
            overlayTextureListener = null
            overlaySurface = null
        } else {
            // TextureView is required so local rotation/zoom can use a proper transform matrix.
            val texture = TextureView(this).apply {
                isOpaque = false
                addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> applyOverlayContentTransform() }
            }
            val listener = object : TextureView.SurfaceTextureListener {
                override fun onSurfaceTextureAvailable(surfaceTexture: SurfaceTexture, width: Int, height: Int) {
                    val surface = Surface(surfaceTexture)
                    overlaySurface?.release()
                    overlaySurface = surface
                    if (overlayHost != null) {
                        overlayReceiverRetries = 0
                        startOverlayReceiver(surface)
                    } else {
                        updateOverlayStatus(getString(R.string.screen_cast_overlay_waiting))
                    }
                    applyOverlayContentTransform()
                }

                override fun onSurfaceTextureSizeChanged(surfaceTexture: SurfaceTexture, width: Int, height: Int) {
                    applyOverlayContentTransform()
                }

                override fun onSurfaceTextureDestroyed(surfaceTexture: SurfaceTexture): Boolean {
                    stopOverlayReceiver()
                    overlaySurface?.release()
                    overlaySurface = null
                    return true
                }

                override fun onSurfaceTextureUpdated(surfaceTexture: SurfaceTexture) = Unit
            }
            texture.surfaceTextureListener = listener
            container.addView(
                texture,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT,
                ),
            )
            overlayTextureView = texture
            overlayTextureListener = listener
            overlaySurface = null
            overlayImageView = null
        }

        val controls = FrameLayout(this)
        container.addView(
            controls,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP,
            ),
        )
        val backButton = createOverlayButton(getString(R.string.screen_cast_overlay_back)) {
            bringAppToFront()
        }
        controls.addView(
            backButton,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.START,
            ).apply {
                topMargin = dpToPx(6)
                leftMargin = dpToPx(6)
            },
        )
        val closeButton = createOverlayButton(getString(R.string.screen_cast_overlay_close)) {
            closeOverlayAndStopAll()
        }
        controls.addView(
            closeButton,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.END,
            ).apply {
                topMargin = dpToPx(6)
                rightMargin = dpToPx(6)
            },
        )

        if (overlayHost != null || webMode || pcMode) {
            val rotateButton = createOverlayButton(getString(R.string.screen_cast_view_rotate)) {
                rotateOverlayContent()
            }
            controls.addView(
                rotateButton,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    Gravity.TOP or Gravity.START,
                ).apply {
                    topMargin = dpToPx(44)
                    leftMargin = dpToPx(6)
                },
            )
            val resetButton = createOverlayButton(getString(R.string.screen_cast_view_reset)) {
                resetOverlayContent()
            }
            controls.addView(
                resetButton,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    Gravity.TOP or Gravity.START,
                ).apply {
                    topMargin = dpToPx(82)
                    leftMargin = dpToPx(6)
                },
            )
        }

        val status = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 12f
            gravity = Gravity.CENTER
            setPadding(20, 8, 20, 8)
            background = GradientDrawable().apply {
                setColor(Color.argb(190, 20, 22, 28))
                cornerRadius = 20f
            }
        }
        container.addView(
            status,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.START,
            ).apply {
                bottomMargin = dpToPx(8)
                leftMargin = dpToPx(8)
            },
        )

        val resizeHandle = TextView(this).apply {
            text = "⤡"
            contentDescription = getString(R.string.screen_cast_overlay_resize)
            setTextColor(Color.WHITE)
            textSize = 16f
            gravity = Gravity.CENTER
            setPadding(dpToPx(8), dpToPx(4), dpToPx(8), dpToPx(4))
            background = GradientDrawable().apply {
                setColor(Color.argb(170, 20, 22, 28))
                cornerRadius = 14f
            }
            setOnTouchListener(createOverlayResizeListener())
        }
        container.addView(
            resizeHandle,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.END,
            ).apply {
                bottomMargin = dpToPx(6)
                rightMargin = dpToPx(6)
            },
        )

        container.setOnTouchListener(createOverlayDragListener())

        overlayBaseWidthPx = if (overlayPreferredPortrait) dpToPx(162) else dpToPx(280)
        overlayBaseHeightPx = if (overlayPreferredPortrait) dpToPx(288) else dpToPx(158)
        fitOverlaySizeToScreen()
        val layoutParams = buildInitialOverlayLayoutParams(overlayBaseWidthPx, overlayBaseHeightPx)
        val windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        try {
            windowManager.addView(container, layoutParams)
            overlayView = container
            overlayLayoutParams = layoutParams
            overlayStatus = status
            if (webMode || pcMode) {
                if (webMode) {
                    refreshWebOverlayStatus()
                } else if (overlayHost != null) {
                    updateOverlayStatus(getString(R.string.screen_cast_overlay_connecting))
                    startOverlayPcReceiver()
                } else {
                    updateOverlayStatus(getString(R.string.screen_cast_overlay_waiting))
                }
                startImageOverlayCollector()
            } else if (overlayHost != null) {
                updateOverlayStatus(getString(R.string.screen_cast_overlay_connecting))
            } else {
                updateOverlayStatus(getString(R.string.screen_cast_overlay_waiting))
            }
            ScreenCastRuntime.update {
                it.copy(isOverlayVisible = true, overlayMode = overlayMode, errorMessage = null)
            }
        } catch (error: RuntimeException) {
            Log.e(TAG, "Unable to display the screen-casting overlay", error)
            cleanupOverlayViews()
            overlayMode = null
            if (webMode) stopWebServer(removeWebOverlay = false, cleanup = false)
            ScreenCastRuntime.update {
                it.copy(
                    isOverlayVisible = false,
                    overlayMode = null,
                    errorMessage = getString(R.string.screen_cast_overlay_permission_required),
                )
            }
            cleanupIfIdle()
            if (projection == null && webServer == null && browserServer == null) stopSelf()
        }
    }

    private fun createOverlayButton(label: String, onClick: () -> Unit): TextView =
        TextView(this).apply {
            text = label
            setTextColor(Color.WHITE)
            textSize = 11f
            gravity = Gravity.CENTER
            setPadding(dpToPx(10), dpToPx(6), dpToPx(10), dpToPx(6))
            background = GradientDrawable().apply {
                setColor(Color.argb(190, 20, 22, 28))
                cornerRadius = 16f
            }
            isClickable = true
            isFocusable = false
            setOnClickListener { onClick() }
        }

    private fun overlayContentDimensions(): Pair<Float, Float> {
        if (overlayMode == OVERLAY_MODE_MOBILE) {
            if (overlayVideoWidth > 0 && overlayVideoHeight > 0) {
                return overlayVideoWidth.toFloat() to overlayVideoHeight.toFloat()
            }
            return 0f to 0f
        }
        if (overlayImageWidth > 0 && overlayImageHeight > 0) {
            return overlayImageWidth.toFloat() to overlayImageHeight.toFloat()
        }
        return 0f to 0f
    }

    private fun resolveOverlayViewState(next: CastViewState): CastViewState {
        val (contentW, contentH) = overlayContentDimensions()
        val view = overlayTextureView ?: overlayImageView ?: return next.normalized()
        return CastViewport.clamp(
            next,
            view.width.toFloat(),
            view.height.toFloat(),
            contentW,
            contentH,
        )
    }

    private fun applyOverlayViewState(next: CastViewState) {
        overlayViewState = resolveOverlayViewState(next)
        applyOverlayContentTransform()
    }

    private fun rotateOverlayContent() {
        applyOverlayViewState(overlayViewState.rotatedClockwise())
    }

    private fun resetOverlayContent() {
        overlayViewState = CastViewState()
        applyOverlayContentTransform()
    }

    private fun applyOverlayContentTransform() {
        val (contentW, contentH) = overlayContentDimensions()
        if (contentW <= 0f || contentH <= 0f) {
            overlayTextureView?.let { texture ->
                try {
                    texture.setTransform(Matrix())
                } catch (_: Exception) {
                }
            }
            overlayImageView?.let { image ->
                image.scaleType = ImageView.ScaleType.MATRIX
                image.imageMatrix = Matrix()
            }
            return
        }
        val state = resolveOverlayViewState(overlayViewState)
        overlayViewState = state
        if (overlayMode == OVERLAY_MODE_MOBILE) {
            val texture = overlayTextureView ?: return
            if (texture.width <= 0 || texture.height <= 0) return
            val matrix = CastViewport.textureMatrix(
                state,
                texture.width.toFloat(),
                texture.height.toFloat(),
                contentW,
                contentH,
            )
            try {
                texture.setTransform(Matrix().apply { setValues(matrix.toAndroidMatrixValues()) })
            } catch (error: Exception) {
                Log.w(TAG, "Unable to transform overlay TextureView", error)
            }
        } else {
            val image = overlayImageView ?: return
            if (image.width <= 0 || image.height <= 0) return
            val matrix = CastViewport.imageMatrix(
                state,
                image.width.toFloat(),
                image.height.toFloat(),
                contentW,
                contentH,
            )
            image.scaleType = ImageView.ScaleType.MATRIX
            image.imageMatrix = Matrix().apply { setValues(matrix.toAndroidMatrixValues()) }
        }
    }

    private fun createOverlayDragListener(): View.OnTouchListener {
        var startRawX = 0f
        var startRawY = 0f
        var startX = 0
        var startY = 0
        var dragging = false
        var pinching = false
        var pinchStartSpan = 1f
        var pinchBaseState = CastViewState()
        var pinchStartMidX = 0f
        var pinchStartMidY = 0f
        return View.OnTouchListener { _, event ->
            val params = overlayLayoutParams
            if (params == null || overlayView == null) {
                return@OnTouchListener false
            }
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startRawX = event.rawX
                    startRawY = event.rawY
                    startX = params.x
                    startY = params.y
                    dragging = true
                    pinching = false
                    true
                }
                MotionEvent.ACTION_POINTER_DOWN -> {
                    if (event.pointerCount >= 2 && overlayContentDimensions().first > 0f) {
                        val x0 = event.getX(0)
                        val y0 = event.getY(0)
                        val x1 = event.getX(1)
                        val y1 = event.getY(1)
                        pinchStartSpan = Math.hypot((x1 - x0).toDouble(), (y1 - y0).toDouble()).toFloat().coerceAtLeast(1f)
                        pinchStartMidX = (x0 + x1) / 2f
                        pinchStartMidY = (y0 + y1) / 2f
                        pinchBaseState = overlayViewState
                        pinching = true
                        dragging = false
                        true
                    } else {
                        false
                    }
                }
                MotionEvent.ACTION_MOVE -> {
                    if (pinching && event.pointerCount >= 2) {
                        val x0 = event.getX(0)
                        val y0 = event.getY(0)
                        val x1 = event.getX(1)
                        val y1 = event.getY(1)
                        val span = Math.hypot((x1 - x0).toDouble(), (y1 - y0).toDouble()).toFloat().coerceAtLeast(1f)
                        val midX = (x0 + x1) / 2f
                        val midY = (y0 + y1) / 2f
                        val view = overlayTextureView ?: overlayImageView
                        val (contentW, contentH) = overlayContentDimensions()
                        if (view != null && contentW > 0f && contentH > 0f) {
                            val next = CastGestureMath.applyGesture(
                                state = pinchBaseState,
                                zoomFactor = span / pinchStartSpan,
                                panDxPx = midX - pinchStartMidX,
                                panDyPx = midY - pinchStartMidY,
                                viewW = view.width.toFloat(),
                                viewH = view.height.toFloat(),
                                contentW = contentW,
                                contentH = contentH,
                            )
                            overlayViewState = next
                            applyOverlayContentTransform()
                        }
                        true
                    } else if (dragging) {
                        updateOverlayPosition(
                            startX + (event.rawX - startRawX).toInt(),
                            startY + (event.rawY - startRawY).toInt(),
                        )
                        true
                    } else {
                        false
                    }
                }
                MotionEvent.ACTION_POINTER_UP -> {
                    if (pinching && event.pointerCount <= 2) {
                        pinching = false
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    dragging = false
                    pinching = false
                    true
                }
                else -> false
            }
        }
    }

    private fun createOverlayResizeListener(): View.OnTouchListener {
        var startRawX = 0f
        var startRawY = 0f
        var startWidth = 0
        var startHeight = 0
        var resizing = false
        return View.OnTouchListener { _, event ->
            if (overlayView == null) return@OnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startRawX = event.rawX
                    startRawY = event.rawY
                    startWidth = overlayBaseWidthPx
                    startHeight = overlayBaseHeightPx
                    resizing = true
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (resizing) {
                        val delta = ((event.rawX - startRawX) + (event.rawY - startRawY)) / 2f
                        val ratio = if (overlayAspectRatio > 0f) {
                            overlayAspectRatio
                        } else {
                            startWidth.toFloat() / startHeight.coerceAtLeast(1)
                        }
                        val minWidth = dpToPx(96)
                        var newWidth = (startWidth + delta).toInt().coerceAtLeast(minWidth)
                        var newHeight = (newWidth / ratio).toInt().coerceAtLeast(dpToPx(80))
                        val bounds = screenBounds()
                        val margin = dpToPx(8)
                        val maxWidth = (bounds.width() - margin * 2).coerceAtLeast(minWidth)
                        val maxHeight = (bounds.height() - margin * 2).coerceAtLeast(dpToPx(80))
                        if (newWidth > maxWidth) {
                            newWidth = maxWidth
                            newHeight = (newWidth / ratio).toInt().coerceAtLeast(dpToPx(80))
                        }
                        if (newHeight > maxHeight) {
                            newHeight = maxHeight
                            newWidth = (newHeight * ratio).toInt().coerceAtLeast(minWidth)
                        }
                        overlayAspectRatio = ratio
                        overlayBaseWidthPx = newWidth
                        overlayBaseHeightPx = newHeight
                        updateOverlayLayout()
                    }
                    resizing
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    resizing = false
                    true
                }
                else -> false
            }
        }
    }

    private fun bringAppToFront() {
        try {
            startActivity(
                Intent(this, MainActivity::class.java).addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP,
                ),
            )
        } catch (error: Exception) {
            Log.w(TAG, "Unable to bring the app to the front", error)
        }
    }

    private fun closeOverlayAndStopAll() {
        stopOverlayReceiver()
        stopOverlayPcReceiver()
        val wasPcOverlay = overlayMode == OVERLAY_MODE_PC
        removeOverlay()
        if (wasPcOverlay) PcCastFrameBus.clear()
        stopProjection(cleanup = false)
        stopWebServer(removeWebOverlay = false, cleanup = false)
        cleanupIfIdle()
        if (projection == null && webServer == null && browserServer == null && overlayView == null) stopSelf()
    }

    private fun startImageOverlayCollector() {
        overlayImageScope?.cancel()
        overlayImageFrameId = 0
        val bus = if (overlayMode == OVERLAY_MODE_PC) PcCastFrameBus else WebCastFrameBus
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        overlayImageScope = scope
        scope.launch {
            bus.frame.collect { frame ->
                if (overlayMode != OVERLAY_MODE_WEB && overlayMode != OVERLAY_MODE_PC) return@collect
                if (overlayView == null) return@collect
                if (frame == null) {
                    if (overlayImageFrameId != 0L) {
                        overlayImageFrameId = 0
                        overlayImageWidth = 0
                        overlayImageHeight = 0
                        overlayViewState = CastViewState()
                        overlayImageView?.setImageBitmap(null)
                        updateOverlayStatus(getString(R.string.screen_cast_overlay_disconnected))
                    }
                    return@collect
                }
                if (frame.id != overlayImageFrameId) {
                    overlayImageFrameId = frame.id
                    overlayImageWidth = frame.bitmap.width
                    overlayImageHeight = frame.bitmap.height
                    overlayImageView?.let { image ->
                        image.scaleType = ImageView.ScaleType.MATRIX
                        image.setImageBitmap(frame.bitmap)
                        image.post { applyOverlayContentTransform() }
                    }
                    updateOverlayStatus(getString(R.string.screen_cast_overlay_connected))
                }
            }
        }
    }

    private fun startOverlayReceiver(surface: Surface) {
        val host = overlayHost ?: return
        stopOverlayReceiver()
        val token = Any()
        overlayReceiverToken = token
        updateOverlayStatus(getString(R.string.screen_cast_overlay_connecting))
        val receiver = ScreenCastReceiver(
            host = host,
            port = overlayPort,
            surface = surface,
            audioEnabled = overlayAudioEnabled,
            listener = object : ScreenCastReceiver.Listener {
                override fun onConnecting() {
                    if (overlayReceiverToken !== token) return
                    updateOverlayStatus(getString(R.string.screen_cast_overlay_connecting))
                }

                override fun onStreamStarted(width: Int, height: Int, orientation: Int) {
                    if (overlayReceiverToken !== token) return
                    overlayReceiverRetries = 0
                    overlayVideoWidth = width
                    overlayVideoHeight = height
                    overlayViewState = CastViewState()
                    updateOverlayStatus(getString(R.string.screen_cast_overlay_connected))
                    resizeOverlayToVideoAspect(width, height)
                    applyOverlayContentTransform()
                }

                override fun onStopped(error: CastReceiverError?) {
                    if (overlayReceiverToken !== token) return
                    overlayReceiver = null
                    overlayReceiverToken = null
                    overlayVideoWidth = 0
                    overlayVideoHeight = 0
                    overlayViewState = CastViewState()
                    applyOverlayContentTransform()
                    updateOverlayStatus(getString(R.string.screen_cast_overlay_disconnected))
                    if (
                        (error == CastReceiverError.STREAM_TIMEOUT || error == CastReceiverError.DISCONNECTED) &&
                        overlayReceiverRetries < MAX_OVERLAY_RECONNECT &&
                        overlayMode == OVERLAY_MODE_MOBILE &&
                        overlayView != null
                    ) {
                        overlayReceiverRetries += 1
                        val retryToken = Any()
                        overlayReceiverToken = retryToken
                        mainHandler.postDelayed({
                            if (
                                overlayReceiverToken !== retryToken ||
                                overlayMode != OVERLAY_MODE_MOBILE ||
                                overlayView == null
                            ) return@postDelayed
                            overlayReceiverToken = null
                            val retrySurface = overlaySurface
                            if (retrySurface != null && retrySurface.isValid) {
                                startOverlayReceiver(retrySurface)
                            } else {
                                updateOverlayStatus(getString(R.string.screen_cast_overlay_disconnected))
                            }
                        }, OVERLAY_RECONNECT_DELAY_MS)
                    }
                }
            },
        )
        overlayReceiver = receiver
        receiver.start()
    }

    private fun stopOverlayReceiver() {
        overlayReceiverToken = null
        val receiver = overlayReceiver
        overlayReceiver = null
        receiver?.stop()
    }

    private fun startOverlayPcReceiver() {
        val host = overlayHost ?: return
        stopOverlayPcReceiver()
        val token = Any()
        overlayPcReceiverToken = token
        updateOverlayStatus(getString(R.string.screen_cast_overlay_connecting))
        val receiver = ScreenCastReceiver(
            host = host,
            port = overlayPort,
            surface = null,
            audioEnabled = overlayAudioEnabled,
            imageFrameBus = PcCastFrameBus,
            initialControlJson = overlayControlJson,
            listener = object : ScreenCastReceiver.Listener {
                override fun onConnecting() {
                    if (overlayPcReceiverToken !== token) return
                    updateOverlayStatus(getString(R.string.screen_cast_overlay_connecting))
                }

                override fun onStreamStarted(width: Int, height: Int, orientation: Int) {
                    if (overlayPcReceiverToken !== token) return
                    overlayPcReceiverRetries = 0
                    updateOverlayStatus(getString(R.string.screen_cast_overlay_connected))
                }

                override fun onStopped(error: CastReceiverError?) {
                    if (overlayPcReceiverToken !== token) return
                    overlayPcReceiver = null
                    overlayPcReceiverToken = null
                    PcCastFrameBus.clear()
                    updateOverlayStatus(getString(R.string.screen_cast_overlay_disconnected))
                    if (
                        (error == CastReceiverError.STREAM_TIMEOUT || error == CastReceiverError.DISCONNECTED) &&
                        overlayPcReceiverRetries < MAX_OVERLAY_RECONNECT &&
                        overlayMode == OVERLAY_MODE_PC &&
                        overlayView != null
                    ) {
                        overlayPcReceiverRetries += 1
                        val retryToken = Any()
                        overlayPcReceiverToken = retryToken
                        mainHandler.postDelayed({
                            if (
                                overlayPcReceiverToken !== retryToken ||
                                overlayMode != OVERLAY_MODE_PC ||
                                overlayView == null
                            ) return@postDelayed
                            overlayPcReceiverToken = null
                            startOverlayPcReceiver()
                        }, OVERLAY_RECONNECT_DELAY_MS)
                    }
                }
            },
        )
        overlayPcReceiver = receiver
        receiver.start()
    }

    private fun stopOverlayPcReceiver() {
        overlayPcReceiverToken = null
        val receiver = overlayPcReceiver
        overlayPcReceiver = null
        receiver?.stop()
    }

    private fun updateOverlayStatus(text: String) {
        overlayStatus?.text = text
    }

    private fun resizeOverlayToVideoAspect(width: Int, height: Int) {
        if (width <= 0 || height <= 0) return
        overlayAspectRatio = width.toFloat() / height.toFloat()
        val longEdge = dpToPx(300)
        val isPortrait = height >= width
        val targetWidth = if (isPortrait) (longEdge * width / height).toInt() else longEdge
        val targetHeight = if (isPortrait) longEdge else (longEdge * height / width).toInt()
        overlayBaseWidthPx = targetWidth.coerceAtLeast(dpToPx(96))
        overlayBaseHeightPx = targetHeight.coerceAtLeast(dpToPx(80))
        fitOverlaySizeToScreen()
        updateOverlayLayout()
        overlayTextureView?.post { applyOverlayContentTransform() }
        overlayImageView?.post { applyOverlayContentTransform() }
    }

    private fun applyOverlayPreferredSize(portrait: Boolean) {
        val longEdge = dpToPx(if (portrait) 288 else 280)
        val aspect = if (portrait) 9f / 16f else 16f / 9f
        val targetWidth = if (portrait) (longEdge * aspect).toInt() else longEdge
        val targetHeight = if (portrait) longEdge else (longEdge / aspect).toInt()
        overlayBaseWidthPx = targetWidth.coerceAtLeast(dpToPx(96))
        overlayBaseHeightPx = targetHeight.coerceAtLeast(dpToPx(80))
        fitOverlaySizeToScreen()
        updateOverlayLayout()
    }

    private fun fitOverlaySizeToScreen() {
        val bounds = screenBounds()
        val margin = dpToPx(8)
        val maxWidth = (bounds.width() - margin * 2).coerceAtLeast(dpToPx(96))
        val maxHeight = (bounds.height() - margin * 2).coerceAtLeast(dpToPx(80))
        if (overlayBaseWidthPx > maxWidth || overlayBaseHeightPx > maxHeight) {
            val scale = minOf(
                maxWidth.toFloat() / overlayBaseWidthPx.coerceAtLeast(1),
                maxHeight.toFloat() / overlayBaseHeightPx.coerceAtLeast(1),
            )
            overlayBaseWidthPx = (overlayBaseWidthPx * scale).toInt().coerceAtLeast(dpToPx(96))
            overlayBaseHeightPx = (overlayBaseHeightPx * scale).toInt().coerceAtLeast(dpToPx(80))
        }
    }

    private fun updateOverlayLayout() {
        val container = overlayView ?: return
        val params = overlayLayoutParams ?: return
        fitOverlaySizeToScreen()
        params.width = overlayBaseWidthPx
        params.height = overlayBaseHeightPx
        clampOverlayPosition(params)
        val windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        try {
            windowManager.updateViewLayout(container, params)
        } catch (error: Exception) {
            Log.w(TAG, "Unable to update overlay layout", error)
        }
    }

    private fun updateOverlayPosition(x: Int, y: Int) {
        val container = overlayView ?: return
        val params = overlayLayoutParams ?: return
        params.x = x
        params.y = y
        clampOverlayPosition(params)
        val windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        try {
            windowManager.updateViewLayout(container, params)
        } catch (error: Exception) {
            Log.w(TAG, "Unable to move overlay", error)
        }
    }

    private fun clampOverlayPosition(params: WindowManager.LayoutParams) {
        val bounds = screenBounds()
        val maxX = (bounds.width() - params.width).coerceAtLeast(0)
        val maxY = (bounds.height() - params.height).coerceAtLeast(0)
        params.x = params.x.coerceIn(0, maxX)
        params.y = params.y.coerceIn(0, maxY)
    }

    private fun screenBounds(): Rect {
        val windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            windowManager.currentWindowMetrics.bounds
        } else {
            val metrics = resources.displayMetrics
            Rect(0, 0, metrics.widthPixels, metrics.heightPixels)
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (overlayView == null) return
        if (overlayMode == OVERLAY_MODE_WEB || overlayMode == OVERLAY_MODE_PC) {
            overlayAspectRatio = 0f
            applyOverlayPreferredSize(overlayPreferredPortrait)
        } else {
            fitOverlaySizeToScreen()
            updateOverlayLayout()
        }
        overlayTextureView?.post { applyOverlayContentTransform() }
        overlayImageView?.post { applyOverlayContentTransform() }
    }

    /** Places the floating preview inside the safe screen bounds, below the status bar and notch. */
    private fun buildInitialOverlayLayoutParams(width: Int, height: Int): WindowManager.LayoutParams {
        val windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val density = resources.displayMetrics.density
        val margin = (12f * density).toInt().coerceAtLeast(1)
        var topInset = 0
        var rightInset = 0
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val windowInsets = windowManager.currentWindowMetrics.windowInsets
            val safeInsets = windowInsets.getInsetsIgnoringVisibility(
                android.view.WindowInsets.Type.systemBars() or
                    android.view.WindowInsets.Type.displayCutout(),
            )
            topInset = safeInsets.top
            rightInset = safeInsets.right
        } else {
            val statusBarResId = resources.getIdentifier("status_bar_height", "dimen", "android")
            topInset = if (statusBarResId > 0) {
                resources.getDimensionPixelSize(statusBarResId)
            } else {
                (24f * density).toInt()
            }
        }
        val bounds = screenBounds()
        val initialX = (bounds.width() - width - rightInset - margin).coerceAtLeast(0)
        return WindowManager.LayoutParams(
            width,
            height,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = initialX
            y = (topInset + margin).coerceAtLeast(0)
        }
    }

    private fun dpToPx(dp: Int): Int =
        (dp * resources.displayMetrics.density).toInt().coerceAtLeast(1)

    private fun cleanupOverlayViews() {
        val texture = overlayTextureView
        if (texture != null) {
            texture.surfaceTextureListener = null
        }
        overlayTextureView = null
        overlayTextureListener = null
        stopOverlayReceiver()
        overlaySurface?.let {
            try {
                it.release()
            } catch (_: Exception) {
            }
        }
        overlaySurface = null
        overlayImageView = null
        overlayVideoWidth = 0
        overlayVideoHeight = 0
        overlayImageWidth = 0
        overlayImageHeight = 0
        overlayViewState = CastViewState()
    }

    private fun removeOverlay() {
        val wasPcOverlay = overlayMode == OVERLAY_MODE_PC
        stopOverlayReceiver()
        stopOverlayPcReceiver()
        if (wasPcOverlay) PcCastFrameBus.clear()
        overlayImageScope?.cancel()
        overlayImageScope = null
        overlayImageFrameId = 0
        val preview = overlayView
        overlayView = null
        overlayStatus = null
        overlayLayoutParams = null
        overlayMode = null
        overlayAspectRatio = 0f
        overlayBaseWidthPx = 0
        overlayBaseHeightPx = 0
        cleanupOverlayViews()
        overlayHost = null
        overlayVideoWidth = 0
        overlayVideoHeight = 0
        overlayImageWidth = 0
        overlayImageHeight = 0
        overlayViewState = CastViewState()
        if (preview != null) {
            val windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
            try {
                windowManager.removeView(preview)
            } catch (error: Exception) {
                Log.w(TAG, "Unable to remove overlay", error)
            }
        }
        ScreenCastRuntime.update { it.copy(isOverlayVisible = false, overlayMode = null) }
    }

    private fun buildNotification() = NotificationCompat.Builder(this, CHANNEL_ID)
        .setSmallIcon(android.R.drawable.ic_menu_view)
        .setContentTitle(getString(R.string.screen_cast_title))
        .setContentText(
            getString(
                if (localMediaMuted) R.string.screen_cast_notification_muted
                else R.string.screen_cast_notification,
            ),
        )
        .setContentIntent(
            PendingIntent.getActivity(
                this,
                0,
                Intent(this, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            ),
        )
        .setOngoing(true)
        .setCategory(NotificationCompat.CATEGORY_SERVICE)
        .build()

    private fun refreshCastNotification() {
        if (!foregroundStarted) return
        try {
            val manager = getSystemService(NotificationManager::class.java)
            manager?.notify(NOTIFICATION_ID, buildNotification())
        } catch (error: Exception) {
            Log.w(TAG, "Unable to update cast notification", error)
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Cast audio output policy (local media mute only for receiver-only + system audio)
    // ---------------------------------------------------------------------------------------------

    private fun hasActiveSender(): Boolean = sender != null || browserSender != null

    private fun updateReceiverAudio(intent: Intent) {
        val enabled = intent.getBooleanExtra(EXTRA_AUDIO_ENABLED, true)
        overlayAudioEnabled = enabled
        overlayReceiver?.setAudioEnabled(enabled)
        overlayPcReceiver?.setAudioEnabled(enabled)
    }

    private fun syncLocalMediaMute() {
        val shouldMute = hasActiveSender() && castAudioOutput.mutesLocalMedia(microphoneSource)
        if (shouldMute) {
            muteLocalMedia()
        } else {
            restoreLocalMediaMute()
        }
    }

    private fun muteLocalMedia() {
        val prefs = CastPrefs.prefs(this)
        val pending = CastPrefs.getBoolean(prefs, CastPreferenceKeys.MUSIC_MUTE_PENDING, false)
        val audioManager = getSystemService(AudioManager::class.java)
        if (audioManager != null && !pending) {
            val current = try {
                audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
            } catch (_: Exception) {
                0
            }
            prefs.edit()
                .putInt(CastPreferenceKeys.MUSIC_SAVED_VOLUME, current)
                .putBoolean(CastPreferenceKeys.MUSIC_MUTE_PENDING, true)
                .commit()
        }
        if (audioManager != null) {
            try {
                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0)
            } catch (error: Exception) {
                Log.w(TAG, "Unable to mute local media stream", error)
            }
        }
        if (!localMediaMuted) {
            localMediaMuted = true
            refreshCastNotification()
        }
    }

    private fun restoreLocalMediaMute() {
        val prefs = CastPrefs.prefs(this)
        val pending = CastPrefs.getBoolean(prefs, CastPreferenceKeys.MUSIC_MUTE_PENDING, false)
        if (pending) {
            val saved = CastPrefs.getInt(prefs, CastPreferenceKeys.MUSIC_SAVED_VOLUME, -1)
            val audioManager = getSystemService(AudioManager::class.java)
            if (audioManager != null && saved >= 0) {
                try {
                    val current = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                    if (current == 0) {
                        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, saved.coerceIn(0, max), 0)
                    }
                } catch (error: Exception) {
                    Log.w(TAG, "Unable to restore local media volume", error)
                }
            }
            prefs.edit()
                .remove(CastPreferenceKeys.MUSIC_MUTE_PENDING)
                .remove(CastPreferenceKeys.MUSIC_SAVED_VOLUME)
                .apply()
        }
        if (localMediaMuted) {
            localMediaMuted = false
            refreshCastNotification()
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Dim screen (system brightness + manual mode; only owned by this service)
    // ---------------------------------------------------------------------------------------------

    private fun settingsInt(key: String, fallback: Int): Int = try {
        Settings.System.getInt(contentResolver, key, fallback)
    } catch (_: Exception) {
        fallback
    }

    private fun canEnableDim(): Boolean =
        Settings.System.canWrite(this) && Settings.canDrawOverlays(this)

    private fun setDimEnabled(enabled: Boolean) {
        if (!enabled) {
            restoreDimForStop()
            return
        }
        if (!hasActiveSender()) {
            ScreenCastRuntime.update {
                it.copy(errorMessage = getString(R.string.screen_cast_dim_sender_required))
            }
            return
        }
        if (!canEnableDim()) {
            ScreenCastRuntime.update {
                it.copy(errorMessage = getString(R.string.screen_cast_dim_permission_required))
            }
            return
        }
        val prefs = CastPrefs.prefs(this)
        if (CastPrefs.getBoolean(prefs, CastPreferenceKeys.DIM_PENDING, false) && dimSession == null) {
            CastRecovery.restoreDimIfPending(applicationContext)
        }
        val currentBrightness = settingsInt(Settings.System.SCREEN_BRIGHTNESS, 128)
        val currentMode = settingsInt(Settings.System.SCREEN_BRIGHTNESS_MODE, CastDimPolicy.MODE_MANUAL)
        val requested = CastPrefs.getInt(
            prefs,
            CastPreferenceKeys.DIM_LEVEL,
            CastDimPolicy.DEFAULT_BRIGHTNESS,
        )
        val pendingMarker = CastPrefs.getBoolean(prefs, CastPreferenceKeys.DIM_PENDING, false)
        val plan = CastDimPolicy.planEnable(
            existing = dimSession,
            currentBrightness = currentBrightness,
            currentMode = currentMode,
            requestedLevel = requested,
            pendingMarker = pendingMarker,
        )
        try {
            if (plan.saveOriginal) {
                prefs.edit()
                    .putInt(CastPreferenceKeys.DIM_ORIG_BRIGHTNESS, currentBrightness)
                    .putInt(CastPreferenceKeys.DIM_ORIG_MODE, currentMode)
                    .putInt(CastPreferenceKeys.DIM_WRITTEN_BRIGHTNESS, plan.writeBrightness)
                    .putBoolean(CastPreferenceKeys.DIM_PENDING, true)
                    .commit()
            } else {
                prefs.edit()
                    .putInt(CastPreferenceKeys.DIM_WRITTEN_BRIGHTNESS, plan.writeBrightness)
                    .putBoolean(CastPreferenceKeys.DIM_PENDING, true)
                    .apply()
            }
            Settings.System.putInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, plan.writeMode)
            Settings.System.putInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, plan.writeBrightness)
            dimSession = plan.session
            dimEnabled = true
            ScreenCastRuntime.update {
                it.copy(isDimEnabled = true, errorMessage = null)
            }
            updateDimRestoreOverlay(AppVisibility.isForeground)
        } catch (error: Exception) {
            Log.w(TAG, "Unable to enable dim screen", error)
            ScreenCastRuntime.update {
                it.copy(
                    isDimEnabled = dimEnabled,
                    errorMessage = getString(R.string.screen_cast_dim_permission_required),
                )
            }
        }
    }

    private fun restoreDimForStop() {
        val prefs = CastPrefs.prefs(this)
        val pending = CastPrefs.getBoolean(prefs, CastPreferenceKeys.DIM_PENDING, false)
        val wasEnabled = dimEnabled
        if (pending) {
            val written = CastPrefs.getInt(prefs, CastPreferenceKeys.DIM_WRITTEN_BRIGHTNESS, -1)
            val originalBrightness = CastPrefs.getInt(prefs, CastPreferenceKeys.DIM_ORIG_BRIGHTNESS, -1)
            val originalMode = CastPrefs.getInt(prefs, CastPreferenceKeys.DIM_ORIG_MODE, -1)
            val currentBrightness = settingsInt(Settings.System.SCREEN_BRIGHTNESS, -1)
            val currentMode = settingsInt(Settings.System.SCREEN_BRIGHTNESS_MODE, -1)
            val session = dimSession ?: CastDimPolicy.Session(
                enabled = true,
                originalBrightness = originalBrightness,
                originalMode = originalMode,
                writtenBrightness = written,
            )
            val plan = CastDimPolicy.planRestore(
                session = session,
                currentBrightness = currentBrightness,
                currentMode = currentMode,
                pendingMarker = true,
            )
            try {
                plan.brightness?.let {
                    Settings.System.putInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, it)
                }
                plan.mode?.let {
                    Settings.System.putInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, it)
                }
                CastRecovery.clearDimMarker(prefs)
            } catch (error: Exception) {
                Log.w(TAG, "Unable to restore dim screen settings", error)
            }
        }
        dimSession = null
        dimEnabled = false
        removeDimRestoreOverlay()
        if (wasEnabled || pending) {
            ScreenCastRuntime.update { it.copy(isDimEnabled = false) }
        }
    }

    private fun updateDimRestoreOverlay(foreground: Boolean) {
        if (foreground || !dimEnabled) {
            removeDimRestoreOverlay()
        } else {
            showDimRestoreOverlay()
        }
    }

    private fun showDimRestoreOverlay() {
        if (!dimEnabled || AppVisibility.isForeground || dimRestoreView != null) return
        if (!Settings.canDrawOverlays(this)) return
        val view = TextView(this).apply {
            text = getString(R.string.screen_cast_dim_restore_button)
            contentDescription = getString(R.string.screen_cast_dim_restore_button)
            setTextColor(Color.WHITE)
            textSize = 14f
            gravity = Gravity.CENTER
            setPadding(dpToPx(14), dpToPx(9), dpToPx(14), dpToPx(9))
            background = GradientDrawable().apply {
                setColor(Color.rgb(17, 19, 24))
                cornerRadius = dpToPx(20).toFloat()
                setStroke(dpToPx(2), Color.rgb(255, 214, 102))
            }
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 0
            y = 0
        }
        var startRawX = 0f
        var startRawY = 0f
        var startX = 0
        var startY = 0
        var moved = false
        view.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startRawX = event.rawX
                    startRawY = event.rawY
                    startX = params.x
                    startY = params.y
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - startRawX
                    val dy = event.rawY - startRawY
                    if (kotlin.math.abs(dx) > dpToPx(4) || kotlin.math.abs(dy) > dpToPx(4)) moved = true
                    params.x = (startX + dx).toInt()
                    params.y = (startY + dy).toInt()
                    clampOverlayViewPosition(params, view)
                    try {
                        (getSystemService(WINDOW_SERVICE) as? WindowManager)?.updateViewLayout(view, params)
                    } catch (_: Exception) {
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (event.actionMasked == MotionEvent.ACTION_UP && !moved) {
                        restoreDimForStop()
                    }
                    true
                }
                else -> false
            }
        }
        val windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        try {
            windowManager.addView(view, params)
            dimRestoreView = view
            dimRestoreParams = params
            view.post {
                if (dimRestoreView !== view) return@post
                val bounds = screenBounds()
                params.x = (bounds.width() - view.width - dpToPx(12)).coerceAtLeast(0)
                params.y = topInsetPx() + dpToPx(12)
                clampOverlayViewPosition(params, view)
                try {
                    windowManager.updateViewLayout(view, params)
                } catch (_: Exception) {
                }
            }
        } catch (error: Exception) {
            Log.w(TAG, "Unable to show restore-brightness overlay", error)
        }
    }

    private fun removeDimRestoreOverlay() {
        val view = dimRestoreView
        dimRestoreView = null
        dimRestoreParams = null
        if (view != null) {
            try {
                (getSystemService(WINDOW_SERVICE) as? WindowManager)?.removeView(view)
            } catch (_: Exception) {
            }
        }
    }

    private fun clampOverlayViewPosition(params: WindowManager.LayoutParams, view: View) {
        val bounds = screenBounds()
        val width = view.width.coerceAtLeast(1)
        val height = view.height.coerceAtLeast(1)
        params.x = params.x.coerceIn(0, (bounds.width() - width).coerceAtLeast(0))
        params.y = params.y.coerceIn(0, (bounds.height() - height).coerceAtLeast(0))
    }

    private fun topInsetPx(): Int {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val windowManager = getSystemService(WINDOW_SERVICE) as? WindowManager ?: return 0
            val insets = windowManager.currentWindowMetrics.windowInsets.getInsetsIgnoringVisibility(
                android.view.WindowInsets.Type.systemBars() or
                    android.view.WindowInsets.Type.displayCutout(),
            )
            return insets.top
        }
        val statusBarResId = resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (statusBarResId > 0) resources.getDimensionPixelSize(statusBarResId) else dpToPx(24)
    }

    companion object {
        const val ACTION_START_PROJECTION = "dev.arnv.bluke.action.START_SCREEN_PROJECTION"
        const val ACTION_STOP_PROJECTION = "dev.arnv.bluke.action.STOP_SCREEN_PROJECTION"
        const val ACTION_START_WEB = "dev.arnv.bluke.action.START_WEB_CAST"
        const val ACTION_STOP_WEB = "dev.arnv.bluke.action.STOP_WEB_CAST"
        const val ACTION_UPDATE_WEB_CONFIG = "dev.arnv.bluke.action.UPDATE_WEB_CAST_CONFIG"
        const val ACTION_START_BROWSER_CAST = "dev.arnv.bluke.action.START_BROWSER_CAST"
        const val ACTION_STOP_BROWSER_CAST = "dev.arnv.bluke.action.STOP_BROWSER_CAST"
        const val ACTION_UPDATE_BROWSER_CONFIG = "dev.arnv.bluke.action.UPDATE_BROWSER_CAST_CONFIG"
        const val ACTION_UPDATE_AUDIO = "dev.arnv.bluke.action.UPDATE_SCREEN_AUDIO"
        const val ACTION_UPDATE_PROJECTION_CONFIG = "dev.arnv.bluke.action.UPDATE_SCREEN_PROJECTION_CONFIG"
        const val ACTION_SHOW_OVERLAY = "dev.arnv.bluke.action.SHOW_SCREEN_OVERLAY"
        const val ACTION_HIDE_OVERLAY = "dev.arnv.bluke.action.HIDE_SCREEN_OVERLAY"
        const val ACTION_SET_DIM = "dev.arnv.bluke.action.SET_SCREEN_DIM"
        const val ACTION_UPDATE_RECEIVER_AUDIO = "dev.arnv.bluke.action.UPDATE_RECEIVER_AUDIO"
        const val EXTRA_RESULT_CODE = "projection_result_code"
        const val EXTRA_RESULT_DATA = "projection_result_data"
        const val EXTRA_USE_MICROPHONE = "projection_use_microphone"
        const val EXTRA_QUALITY = "projection_quality"
        const val EXTRA_FRAME_RATE = "projection_frame_rate"
        const val EXTRA_PORTRAIT = "projection_portrait"
        const val EXTRA_AUDIO_ENABLED = "projection_audio_enabled"
        const val EXTRA_PORT = "projection_port"
        const val EXTRA_LIGHT_THEME = "projection_light_theme"
        const val EXTRA_OVERLAY_HOST = "overlay_host"
        const val EXTRA_OVERLAY_PORT = "overlay_port"
        const val EXTRA_OVERLAY_PORTRAIT = "overlay_portrait"
        const val EXTRA_OVERLAY_AUDIO_ENABLED = "overlay_audio_enabled"
        const val EXTRA_OVERLAY_WEB = "overlay_web"
        const val EXTRA_OVERLAY_PC = "overlay_pc"
        const val EXTRA_OVERLAY_CONTROL_JSON = "overlay_control_json"
        const val EXTRA_AUDIO_OUTPUT = "projection_audio_output"
        const val EXTRA_DIM_ENABLED = "dim_enabled"

        const val OVERLAY_MODE_MOBILE = "mobile"
        const val OVERLAY_MODE_WEB = "web"
        const val OVERLAY_MODE_PC = "pc"

        private const val CHANNEL_ID = "screen_cast"
        private const val NOTIFICATION_ID = 42
        private const val TAG = "ScreenCastService"
        private const val MAX_OVERLAY_RECONNECT = 2
        private const val OVERLAY_RECONNECT_DELAY_MS = 1_000L
    }
}
