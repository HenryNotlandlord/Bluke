package dev.arnv.bluke

import android.app.Activity
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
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
import android.view.WindowManager
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import dev.arnv.bluke.screencast.CastProtocol
import dev.arnv.bluke.screencast.ScreenCastSender
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ScreenCastRuntimeState(
    val isProjectionActive: Boolean = false,
    val isOverlayVisible: Boolean = false,
    val isSenderListening: Boolean = false,
    val hasCastClient: Boolean = false,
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
    private var overlayView: TextView? = null
    private var sender: ScreenCastSender? = null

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
                if (overlayView == null) stopSelf(startId)
            }
            ACTION_SHOW_OVERLAY -> showOverlay()
            ACTION_HIDE_OVERLAY -> {
                removeOverlay()
                if (projection == null) stopSelf(startId)
            }
            else -> stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        stopProjection()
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
        val foregroundTypes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION or
                if (useMicrophone && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                } else {
                    0
                }
        } else {
            0
        }
        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(), foregroundTypes)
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
                    if (overlayView == null) stopSelf()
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
        val requestedPort = intent.getIntExtra(EXTRA_PORT, CastProtocol.DEFAULT_PORT)
        val port = requestedPort.takeIf { it in 1..65535 } ?: CastProtocol.DEFAULT_PORT
        val activeSender = ScreenCastSender(
            context = applicationContext,
            projection = activeProjection,
            qualityIndex = quality,
            frameRateIndex = frameRate,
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
            },
        )
        sender = activeSender
        activeSender.start()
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

    private fun showOverlay() {
        if (overlayView != null) return
        if (!Settings.canDrawOverlays(this)) {
            ScreenCastRuntime.update {
                it.copy(errorMessage = getString(R.string.screen_cast_overlay_permission_required))
            }
            stopSelf()
            return
        }

        val windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val preview = TextView(this).apply {
            text = getString(R.string.screen_cast_overlay_preview)
            setTextColor(android.graphics.Color.WHITE)
            textSize = 13f
            gravity = Gravity.CENTER
            setPadding(20, 14, 20, 14)
            background = GradientDrawable().apply {
                setColor(android.graphics.Color.rgb(35, 38, 48))
                cornerRadius = 24f
                setStroke(1, android.graphics.Color.rgb(90, 95, 110))
            }
            setOnClickListener { removeOverlay() }
        }
        val layoutParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = 16
            y = 120
        }
        try {
            windowManager.addView(preview, layoutParams)
            overlayView = preview
            ScreenCastRuntime.update { it.copy(isOverlayVisible = true, errorMessage = null) }
        } catch (error: SecurityException) {
            Log.e(TAG, "Unable to display the screen-casting overlay", error)
            ScreenCastRuntime.update {
                it.copy(errorMessage = getString(R.string.screen_cast_overlay_permission_required))
            }
            stopSelf()
        }
    }

    private fun removeOverlay() {
        val preview = overlayView ?: return
        overlayView = null
        val windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        windowManager.removeView(preview)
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
        const val ACTION_SHOW_OVERLAY = "dev.arnv.bluke.action.SHOW_SCREEN_OVERLAY"
        const val ACTION_HIDE_OVERLAY = "dev.arnv.bluke.action.HIDE_SCREEN_OVERLAY"
        const val EXTRA_RESULT_CODE = "projection_result_code"
        const val EXTRA_RESULT_DATA = "projection_result_data"
        const val EXTRA_USE_MICROPHONE = "projection_use_microphone"
        const val EXTRA_QUALITY = "projection_quality"
        const val EXTRA_FRAME_RATE = "projection_frame_rate"
        const val EXTRA_PORT = "projection_port"

        private const val CHANNEL_ID = "screen_cast"
        private const val NOTIFICATION_ID = 42
        private const val TAG = "ScreenCastService"
    }
}
