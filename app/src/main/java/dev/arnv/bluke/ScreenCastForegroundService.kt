package dev.arnv.bluke

import android.app.Activity
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import dev.arnv.bluke.screencast.CastReceiverError
import dev.arnv.bluke.screencast.PcCastFrameBus
import dev.arnv.bluke.screencast.ScreenCastProtocol
import dev.arnv.bluke.screencast.ScreenCastReceiver
import dev.arnv.bluke.screencast.ScreenCastSender
import dev.arnv.bluke.screencast.WebCastConfig
import dev.arnv.bluke.screencast.WebCastFrameBus
import dev.arnv.bluke.screencast.WebCastProtocol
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
    val isSenderListening: Boolean = false,
    val hasCastClient: Boolean = false,
    val isWebServiceRunning: Boolean = false,
    val hasWebClient: Boolean = false,
    val isWebCasting: Boolean = false,
    val errorMessage: String? = null,
)

object ScreenCastRuntime {
    private val mutableState = MutableStateFlow(ScreenCastRuntimeState())
    val state = mutableState.asStateFlow()

    internal fun update(transform: (ScreenCastRuntimeState) -> ScreenCastRuntimeState) {
        mutableState.value = transform(mutableState.value)
    }
}

/** Owns the authorized projection token and the optional placeholder overlay window. */
class ScreenCastForegroundService : Service() {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var projection: MediaProjection? = null
    private var projectionCallback: MediaProjection.Callback? = null
    private var overlayView: FrameLayout? = null
    private var overlaySurfaceView: SurfaceView? = null
    private var overlayStatus: TextView? = null
    private var overlaySurfaceCallbacks: SurfaceHolder.Callback? = null
    private var overlayReceiver: ScreenCastReceiver? = null
    private var overlayReceiverToken: Any? = null
    private var overlayHost: String? = null
    private var overlayPort: Int = ScreenCastProtocol.DEFAULT_PORT
    @Volatile
    private var overlayAudioEnabled: Boolean = true
    private var overlayBaseWidthPx: Int = 0
    private var overlayBaseHeightPx: Int = 0
    private var overlayWebMode = false
    private var overlayPcMode = false
    private var overlayPortrait = true
    private var overlayWebImageView: ImageView? = null
    private var overlayWebScope: CoroutineScope? = null
    private var overlayWebFrameId: Long = 0
    private var sender: ScreenCastSender? = null
    private var webServer: WebCastServer? = null

    override fun onCreate() {
        super.onCreate()
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, getString(R.string.screen_cast_channel), NotificationManager.IMPORTANCE_LOW),
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START_PROJECTION -> startProjection(intent)
            ACTION_STOP_PROJECTION -> {
                stopProjection()
                if (overlayView == null && webServer == null) stopSelf(startId)
            }
            ACTION_START_WEB -> startWebServer(intent)
            ACTION_STOP_WEB -> {
                stopWebServer()
                if (projection == null && overlayView == null) stopSelf(startId)
            }
            ACTION_UPDATE_WEB_CONFIG -> updateWebConfig(intent)
            ACTION_UPDATE_AUDIO -> updateAudio(intent)
            ACTION_SHOW_OVERLAY -> showOverlay(intent)
            ACTION_HIDE_OVERLAY -> {
                removeOverlay()
                if (projection == null && webServer == null) stopSelf(startId)
            }
            else -> stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        stopProjection()
        stopWebServer()
        removeOverlay()
        super.onDestroy()
    }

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
            stopSelf()
            return
        }

        val useMicrophone = intent.getBooleanExtra(EXTRA_USE_MICROPHONE, false)
        val audioEnabled = intent.getBooleanExtra(EXTRA_AUDIO_ENABLED, false)
        try {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                buildNotification(),
                foregroundTypes(includeMicrophone = useMicrophone || audioEnabled),
            )
        } catch (error: SecurityException) {
            Log.e(TAG, "Unable to start the screen-casting foreground service", error)
            ScreenCastRuntime.update {
                it.copy(errorMessage = getString(R.string.screen_cast_service_permission_error))
            }
            stopSelf()
            return
        }

        val manager = getSystemService(MediaProjectionManager::class.java)
        if (manager == null) {
            ScreenCastRuntime.update { it.copy(errorMessage = getString(R.string.screen_cast_projection_unavailable)) }
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return
        }
        try {
            val activeProjection = manager.getMediaProjection(resultCode, resultData)
            if (activeProjection == null) {
                ScreenCastRuntime.update {
                    it.copy(errorMessage = getString(R.string.screen_cast_projection_unavailable))
                }
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return
            }
            val callback = object : MediaProjection.Callback() {
                override fun onStop() {
                    val activeSender = sender
                    sender = null
                    activeSender?.stop()
                    projection = null
                    projectionCallback = null
                    ScreenCastRuntime.update {
                        it.copy(
                            isProjectionActive = false,
                            isSenderListening = false,
                            hasCastClient = false,
                        )
                    }
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    if (overlayView == null && webServer == null) stopSelf()
                }
            }
            activeProjection.registerCallback(callback, mainHandler)
            projection = activeProjection
            projectionCallback = callback
            ScreenCastRuntime.update {
                it.copy(
                    isProjectionActive = true,
                    isSenderListening = false,
                    hasCastClient = false,
                    errorMessage = null,
                )
            }
            startSender(activeProjection, intent)
        } catch (error: SecurityException) {
            Log.e(TAG, "MediaProjection authorization was rejected", error)
            ScreenCastRuntime.update {
                it.copy(errorMessage = getString(R.string.screen_cast_projection_unavailable))
            }
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun startSender(activeProjection: MediaProjection, intent: Intent) {
        val quality = intent.getIntExtra(EXTRA_QUALITY, 1)
        val frameRate = intent.getIntExtra(EXTRA_FRAME_RATE, 1)
        val portrait = intent.getBooleanExtra(EXTRA_PORTRAIT, true)
        val audioEnabled = intent.getBooleanExtra(EXTRA_AUDIO_ENABLED, false)
        val useMicrophone = intent.getBooleanExtra(EXTRA_USE_MICROPHONE, false)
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
                        if (sender == null) return@post
                        ScreenCastRuntime.update {
                            it.copy(isSenderListening = true, errorMessage = null)
                        }
                    }
                }

                override fun onClientConnected(connected: Boolean) {
                    mainHandler.post {
                        if (sender == null) return@post
                        ScreenCastRuntime.update { it.copy(hasCastClient = connected) }
                    }
                }

                override fun onError(message: String) {
                    mainHandler.post {
                        if (sender == null) return@post
                        ScreenCastRuntime.update {
                            it.copy(
                                errorMessage = message,
                                isSenderListening = false,
                                hasCastClient = false,
                            )
                        }
                        stopProjection()
                    }
                }

                override fun onAudioError(message: String) {
                    mainHandler.post {
                        if (sender == null) return@post
                        ScreenCastRuntime.update { it.copy(errorMessage = message) }
                    }
                }
            },
        )
        sender = activeSender
        activeSender.start()
    }

    private fun updateAudio(intent: Intent) {
        val enabled = intent.getBooleanExtra(EXTRA_AUDIO_ENABLED, false)
        val useMicrophone = intent.getBooleanExtra(EXTRA_USE_MICROPHONE, false)
        overlayAudioEnabled = enabled
        overlayReceiver?.setAudioEnabled(enabled)
        if (sender == null) return
        if (enabled) {
            try {
                ServiceCompat.startForeground(
                    this,
                    NOTIFICATION_ID,
                    buildNotification(),
                    foregroundTypes(includeMicrophone = true),
                )
            } catch (error: SecurityException) {
                Log.w(TAG, "Unable to update foreground service type for audio", error)
            }
        }
        sender?.updateAudio(enabled, useMicrophone)
    }

    private fun foregroundTypes(includeMicrophone: Boolean): Int {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return 0
        var types = ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
        if (includeMicrophone && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            types = types or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        }
        return types
    }

    private fun stopProjection() {
        val activeSender = sender
        sender = null
        activeSender?.stop()
        val activeProjection = projection ?: return
        val callback = projectionCallback
        projection = null
        projectionCallback = null
        if (callback != null) activeProjection.unregisterCallback(callback)
        activeProjection.stop()
        ScreenCastRuntime.update {
            it.copy(
                isProjectionActive = false,
                isSenderListening = false,
                hasCastClient = false,
            )
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
    }

    private fun startWebServer(intent: Intent) {
        if (webServer != null) return
        val config = WebCastConfig(
            audioEnabled = intent.getBooleanExtra(EXTRA_AUDIO_ENABLED, false),
            qualityIndex = intent.getIntExtra(EXTRA_QUALITY, 1),
            frameRateIndex = intent.getIntExtra(EXTRA_FRAME_RATE, 1),
            portrait = intent.getBooleanExtra(EXTRA_PORTRAIT, true),
        )
        val requestedPort = intent.getIntExtra(EXTRA_PORT, WebCastProtocol.DEFAULT_HTTPS_PORT)
        val port = requestedPort.takeIf { it in 1..65535 } ?: WebCastProtocol.DEFAULT_HTTPS_PORT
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
                        if (projection == null && overlayView == null) stopSelf()
                    }
                }
            },
        )
        webServer = server
        server.start()
    }

    private fun updateWebConfig(intent: Intent) {
        val portrait = intent.getBooleanExtra(EXTRA_PORTRAIT, overlayPortrait)
        val config = WebCastConfig(
            audioEnabled = intent.getBooleanExtra(EXTRA_AUDIO_ENABLED, false),
            qualityIndex = intent.getIntExtra(EXTRA_QUALITY, 1),
            frameRateIndex = intent.getIntExtra(EXTRA_FRAME_RATE, 1),
            portrait = portrait,
        )
        webServer?.updateConfig(config)
        if (overlayWebMode && overlayPortrait != portrait) {
            overlayPortrait = portrait
            overlayBaseWidthPx = dpToPx(if (portrait) 170 else 280)
            overlayBaseHeightPx = dpToPx(if (portrait) 290 else 166)
            val container = overlayView
            if (container != null) {
                val windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
                try {
                    windowManager.updateViewLayout(
                        container,
                        buildOverlayLayoutParams(overlayBaseWidthPx, overlayBaseHeightPx),
                    )
                } catch (error: Exception) {
                    Log.w(TAG, "Unable to resize web overlay", error)
                }
            }
        }
    }

    private fun stopWebServer() {
        val server = webServer
        webServer = null
        server?.stop()
        if (overlayWebMode) removeOverlay()
        ScreenCastRuntime.update {
            it.copy(isWebServiceRunning = false, hasWebClient = false, isWebCasting = false)
        }
    }

    private fun refreshWebOverlayStatus() {
        if (!overlayWebMode || overlayPcMode) return
        val state = ScreenCastRuntime.state.value
        val text = when {
            state.isWebCasting -> getString(R.string.screen_cast_overlay_connected)
            state.hasWebClient -> getString(R.string.screen_cast_overlay_connecting)
            else -> getString(R.string.screen_cast_web_waiting)
        }
        updateOverlayStatus(text)
    }

    private fun startImageOverlayCollector() {
        overlayWebScope?.cancel()
        overlayWebFrameId = 0
        val bus = if (overlayPcMode) PcCastFrameBus else WebCastFrameBus
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        overlayWebScope = scope
        scope.launch {
            bus.frame.collect { frame ->
                if ((!overlayWebMode && !overlayPcMode) || overlayView == null) return@collect
                if (frame == null) {
                    if (overlayWebFrameId != 0L) {
                        overlayWebFrameId = 0
                        overlayWebImageView?.setImageBitmap(null)
                        updateOverlayStatus(getString(R.string.screen_cast_overlay_disconnected))
                    }
                    return@collect
                }
                if (frame.id != overlayWebFrameId) {
                    overlayWebFrameId = frame.id
                    overlayWebImageView?.setImageBitmap(frame.bitmap)
                    updateOverlayStatus(getString(R.string.screen_cast_overlay_connected))
                }
            }
        }
    }

    private fun showOverlay(intent: Intent?) {
        if (overlayView != null) return
        if (!Settings.canDrawOverlays(this)) {
            ScreenCastRuntime.update {
                it.copy(errorMessage = getString(R.string.screen_cast_overlay_permission_required))
            }
            stopSelf()
            return
        }

        val host = intent?.getStringExtra(EXTRA_OVERLAY_HOST)?.trim().orEmpty()
        overlayHost = host.ifBlank { null }
        val requestedPort = intent?.getIntExtra(EXTRA_OVERLAY_PORT, ScreenCastProtocol.DEFAULT_PORT)
            ?: ScreenCastProtocol.DEFAULT_PORT
        overlayPort = requestedPort.takeIf { it in 1..65535 } ?: ScreenCastProtocol.DEFAULT_PORT
        overlayAudioEnabled = intent?.getBooleanExtra(EXTRA_OVERLAY_AUDIO_ENABLED, true) ?: true
        val startPortrait = intent?.getBooleanExtra(EXTRA_OVERLAY_PORTRAIT, true) ?: true
        val webMode = intent?.getBooleanExtra(EXTRA_OVERLAY_WEB, false) ?: false
        val pcMode = intent?.getBooleanExtra(EXTRA_OVERLAY_PC, false) ?: false
        overlayWebMode = webMode
        overlayPcMode = pcMode
        overlayPortrait = startPortrait

        val windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val container = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                setColor(android.graphics.Color.rgb(8, 9, 12))
                cornerRadius = 28f
                setStroke(1, android.graphics.Color.rgb(90, 95, 110))
            }
            clipToOutline = true
        }
        if (webMode || pcMode) {
            val image = ImageView(this).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                setBackgroundColor(android.graphics.Color.BLACK)
            }
            container.addView(
                image,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT,
                ),
            )
            overlayWebImageView = image
            overlaySurfaceView = null
            overlaySurfaceCallbacks = null
        } else {
            val view = SurfaceView(this)
            container.addView(
                view,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT,
                ),
            )
            val callbacks = object : SurfaceHolder.Callback {
                override fun surfaceCreated(holder: SurfaceHolder) {
                    if (overlayHost != null) {
                        startOverlayReceiver(holder.surface)
                    } else {
                        updateOverlayStatus(getString(R.string.screen_cast_overlay_waiting))
                    }
                }

                override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = Unit

                override fun surfaceDestroyed(holder: SurfaceHolder) {
                    stopOverlayReceiver()
                }
            }
            view.holder.addCallback(callbacks)
            overlaySurfaceView = view
            overlaySurfaceCallbacks = callbacks
        }
        val status = TextView(this).apply {
            setTextColor(android.graphics.Color.WHITE)
            textSize = 12f
            gravity = Gravity.CENTER
            setPadding(20, 8, 20, 8)
            background = GradientDrawable().apply {
                setColor(android.graphics.Color.argb(190, 20, 22, 28))
                cornerRadius = 20f
            }
            setOnClickListener { removeOverlay() }
        }
        container.addView(
            status,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL,
            ).apply { bottomMargin = dpToPx(8) },
        )

        overlayBaseWidthPx = dpToPx(if (startPortrait) 170 else 280)
        overlayBaseHeightPx = dpToPx(if (startPortrait) 290 else 166)

        val layoutParams = buildOverlayLayoutParams(overlayBaseWidthPx, overlayBaseHeightPx)
        try {
            windowManager.addView(container, layoutParams)
            overlayView = container
            overlayStatus = status
            if (webMode || pcMode) {
                if (webMode) {
                    refreshWebOverlayStatus()
                } else {
                    updateOverlayStatus(getString(R.string.screen_cast_status_connecting))
                }
                startImageOverlayCollector()
            } else if (overlayHost == null) {
                updateOverlayStatus(getString(R.string.screen_cast_overlay_waiting))
            }
            ScreenCastRuntime.update { it.copy(isOverlayVisible = true, errorMessage = null) }
        } catch (error: SecurityException) {
            Log.e(TAG, "Unable to display the screen-casting overlay", error)
            val callbacks = overlaySurfaceCallbacks
            val surface = overlaySurfaceView
            if (surface != null && callbacks != null) surface.holder.removeCallback(callbacks)
            overlaySurfaceView = null
            overlaySurfaceCallbacks = null
            overlayWebImageView = null
            overlayWebMode = false
            overlayPcMode = false
            ScreenCastRuntime.update {
                it.copy(errorMessage = getString(R.string.screen_cast_overlay_permission_required))
            }
            stopSelf()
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
                    updateOverlayStatus(getString(R.string.screen_cast_overlay_connected))
                    resizeOverlayToAspect(width, height)
                }

                override fun onStopped(error: CastReceiverError?) {
                    if (overlayReceiverToken !== token) return
                    overlayReceiver = null
                    overlayReceiverToken = null
                    updateOverlayStatus(getString(R.string.screen_cast_overlay_disconnected))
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

    private fun updateOverlayStatus(text: String) {
        overlayStatus?.text = text
    }

    private fun resizeOverlayToAspect(width: Int, height: Int) {
        if (width <= 0 || height <= 0) return
        if (height >= width) {
            overlayBaseHeightPx = dpToPx(300)
            overlayBaseWidthPx = (overlayBaseHeightPx.toFloat() * width / height).toInt().coerceAtLeast(dpToPx(120))
        } else {
            overlayBaseWidthPx = dpToPx(300)
            overlayBaseHeightPx = (overlayBaseWidthPx.toFloat() * height / width).toInt().coerceAtLeast(dpToPx(120))
        }
        val container = overlayView ?: return
        val windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        try {
            windowManager.updateViewLayout(container, buildOverlayLayoutParams(overlayBaseWidthPx, overlayBaseHeightPx))
        } catch (error: Exception) {
            Log.w(TAG, "Unable to resize overlay", error)
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val preview = overlayView ?: return
        val windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        try {
            windowManager.updateViewLayout(preview, buildOverlayLayoutParams(overlayBaseWidthPx, overlayBaseHeightPx))
        } catch (error: Exception) {
            Log.w(TAG, "Unable to update overlay position", error)
        }
    }

    /** Places the floating preview below the status bar and notch, and inside side cutouts. */
    private fun buildOverlayLayoutParams(width: Int, height: Int): WindowManager.LayoutParams {
        val windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val density = resources.displayMetrics.density
        val margin = (16f * density).toInt().coerceAtLeast(1)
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
        return WindowManager.LayoutParams(
            width,
            height,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = rightInset + margin
            y = topInset + margin
        }
    }

    private fun dpToPx(dp: Int): Int =
        (dp * resources.displayMetrics.density).toInt().coerceAtLeast(1)

    private fun removeOverlay() {
        stopOverlayReceiver()
        overlayWebScope?.cancel()
        overlayWebScope = null
        overlayWebFrameId = 0
        val preview = overlayView
        overlayWebImageView = null
        overlayWebMode = false
        overlayPcMode = false
        if (preview == null) return
        overlayView = null
        overlayStatus = null
        val surfaceView = overlaySurfaceView
        overlaySurfaceView = null
        val callbacks = overlaySurfaceCallbacks
        overlaySurfaceCallbacks = null
        if (surfaceView != null && callbacks != null) {
            surfaceView.holder.removeCallback(callbacks)
        }
        overlayHost = null
        val windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        try {
            windowManager.removeView(preview)
        } catch (error: Exception) {
            Log.w(TAG, "Unable to remove overlay", error)
        }
        ScreenCastRuntime.update { it.copy(isOverlayVisible = false) }
    }

    private fun buildNotification() = NotificationCompat.Builder(this, CHANNEL_ID)
        .setSmallIcon(android.R.drawable.ic_menu_view)
        .setContentTitle(getString(R.string.screen_cast_title))
        .setContentText(getString(R.string.screen_cast_notification))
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

    companion object {
        const val ACTION_START_PROJECTION = "dev.arnv.bluke.action.START_SCREEN_PROJECTION"
        const val ACTION_STOP_PROJECTION = "dev.arnv.bluke.action.STOP_SCREEN_PROJECTION"
        const val ACTION_START_WEB = "dev.arnv.bluke.action.START_WEB_CAST"
        const val ACTION_STOP_WEB = "dev.arnv.bluke.action.STOP_WEB_CAST"
        const val ACTION_UPDATE_WEB_CONFIG = "dev.arnv.bluke.action.UPDATE_WEB_CAST_CONFIG"
        const val ACTION_UPDATE_AUDIO = "dev.arnv.bluke.action.UPDATE_SCREEN_AUDIO"
        const val ACTION_SHOW_OVERLAY = "dev.arnv.bluke.action.SHOW_SCREEN_OVERLAY"
        const val ACTION_HIDE_OVERLAY = "dev.arnv.bluke.action.HIDE_SCREEN_OVERLAY"
        const val EXTRA_RESULT_CODE = "projection_result_code"
        const val EXTRA_RESULT_DATA = "projection_result_data"
        const val EXTRA_USE_MICROPHONE = "projection_use_microphone"
        const val EXTRA_QUALITY = "projection_quality"
        const val EXTRA_FRAME_RATE = "projection_frame_rate"
        const val EXTRA_PORTRAIT = "projection_portrait"
        const val EXTRA_AUDIO_ENABLED = "projection_audio_enabled"
        const val EXTRA_PORT = "projection_port"
        const val EXTRA_OVERLAY_HOST = "overlay_host"
        const val EXTRA_OVERLAY_PORT = "overlay_port"
        const val EXTRA_OVERLAY_PORTRAIT = "overlay_portrait"
        const val EXTRA_OVERLAY_AUDIO_ENABLED = "overlay_audio_enabled"
        const val EXTRA_OVERLAY_WEB = "overlay_web"
        const val EXTRA_OVERLAY_PC = "overlay_pc"

        private const val CHANNEL_ID = "screen_cast"
        private const val NOTIFICATION_ID = 42
        private const val TAG = "ScreenCastService"
    }
}
