package dev.arnv.bluke.screencast

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ComponentName
import android.content.Context
import android.graphics.Path
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.WindowManager
import dev.arnv.bluke.BlukeTouchAccessibilityService
import kotlin.math.hypot

/**
 * Maps normalized touch coordinates from the browser receiver page to screen pixels and
 * injects taps, drags and swipes with AccessibilityService.dispatchGesture.
 * It never touches Bluetooth HID reports or keyboard/mouse input paths.
 */
object ReverseTouchController {
    private const val TAG = "ReverseTouchController"
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var service: BlukeTouchAccessibilityService? = null

    // Gesture session state. Only touched on the main thread.
    private var sessionActive = false
    private var gestureInFlight = false
    private var continuation: GestureDescription.StrokeDescription? = null
    private var lastX = 0f
    private var lastY = 0f
    private var pendingPoint: Pair<Float, Float>? = null
    private var pendingUp = false
    private var upPoint: Pair<Float, Float>? = null

    internal fun attach(active: BlukeTouchAccessibilityService) {
        service = active
        mainHandler.post { resetSession() }
    }

    internal fun detach(active: BlukeTouchAccessibilityService) {
        if (service === active) {
            service = null
            mainHandler.post { resetSession() }
        }
    }

    fun isServiceConnected(): Boolean = service != null

    fun isEnabled(context: Context): Boolean {
        if (service != null) return true
        val expected = ComponentName(context, BlukeTouchAccessibilityService::class.java)
        val enabled = try {
            Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            )
        } catch (_: Exception) {
            null
        } ?: return false
        return enabled.split(':').any { ComponentName.unflattenFromString(it) == expected }
    }

    /** Handles a touch event from the browser page. Coordinates are in the range 0..1. */
    fun handleTouch(action: String, x: Float, y: Float) {
        val active = service ?: return
        if (Looper.myLooper() == Looper.getMainLooper()) {
            handleTouchOnMain(active, action, x, y)
        } else {
            mainHandler.post { handleTouchOnMain(active, action, x, y) }
        }
    }

    private fun handleTouchOnMain(active: BlukeTouchAccessibilityService, action: String, x: Float, y: Float) {
        if (active !== service) return
        val size = screenSize(active)
        val width = size.first.coerceAtLeast(2)
        val height = size.second.coerceAtLeast(2)
        val px = x.coerceIn(0f, 1f) * (width - 1)
        val py = y.coerceIn(0f, 1f) * (height - 1)
        when (action) {
            "down" -> startStroke(active, px, py)
            "move" -> {
                if (!sessionActive) {
                    startStroke(active, px, py)
                } else {
                    pendingPoint = px to py
                    drain(active)
                }
            }
            "up" -> {
                if (!sessionActive) {
                    tap(active, px, py)
                } else {
                    upPoint = px to py
                    pendingUp = true
                    drain(active)
                }
            }
        }
    }

    private fun screenSize(active: AccessibilityService): Pair<Int, Int> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                val manager = active.getSystemService(WindowManager::class.java)
                val bounds = manager?.currentWindowMetrics?.bounds
                if (bounds != null && bounds.width() > 0 && bounds.height() > 0) {
                    return bounds.width() to bounds.height()
                }
            } catch (_: Exception) {
            }
        }
        val metrics = active.resources.displayMetrics
        return metrics.widthPixels to metrics.heightPixels
    }

    private fun resetSession() {
        sessionActive = false
        gestureInFlight = false
        continuation = null
        pendingPoint = null
        pendingUp = false
        upPoint = null
    }

    private fun startStroke(active: AccessibilityService, px: Float, py: Float) {
        resetSession()
        sessionActive = true
        lastX = px
        lastY = py
        val path = Path().apply { moveTo(px, py) }
        val stroke = try {
            GestureDescription.StrokeDescription(path, 0L, 30L, true)
        } catch (_: Exception) {
            sessionActive = false
            return
        }
        val description = GestureDescription.Builder().addStroke(stroke).build()
        gestureInFlight = true
        val accepted = try {
            active.dispatchGesture(
                description,
                object : AccessibilityService.GestureResultCallback() {
                    override fun onCompleted(completed: GestureDescription?) {
                        gestureInFlight = false
                        if (active !== service) {
                            resetSession()
                            return
                        }
                        if (stroke.willContinue()) {
                            continuation = stroke
                            drain(active)
                        } else {
                            resetSession()
                        }
                    }

                    override fun onCancelled(cancelled: GestureDescription?) {
                        gestureInFlight = false
                        resetSession()
                    }
                },
                null,
            )
        } catch (error: Exception) {
            Log.w(TAG, "Unable to start touch gesture", error)
            false
        }
        if (!accepted) {
            gestureInFlight = false
            resetSession()
            tap(active, px, py)
        }
    }

    private fun drain(active: AccessibilityService) {
        if (gestureInFlight || !sessionActive) return
        val continuing = continuation ?: return
        val finish = pendingUp
        val target = if (finish) upPoint else pendingPoint
        if (target == null) return
        val tx = target.first
        val ty = target.second
        val path = Path().apply {
            moveTo(lastX, lastY)
            if (tx != lastX || ty != lastY) lineTo(tx, ty) else lineTo(tx + 0.01f, ty)
        }
        val distance = hypot((tx - lastX).toDouble(), (ty - lastY).toDouble()).toFloat()
        val duration = (distance / 2.0f).toLong().coerceIn(16L, 60L)
        val next = try {
            continuing.continueStroke(path, 0L, duration, !finish)
        } catch (error: Exception) {
            Log.w(TAG, "Unable to continue touch gesture", error)
            resetSession()
            return
        }
        continuation = null
        lastX = tx
        lastY = ty
        if (finish) {
            sessionActive = false
            pendingUp = false
            upPoint = null
            pendingPoint = null
        } else {
            pendingPoint = null
        }
        gestureInFlight = true
        val description = GestureDescription.Builder().addStroke(next).build()
        val accepted = try {
            active.dispatchGesture(
                description,
                object : AccessibilityService.GestureResultCallback() {
                    override fun onCompleted(completed: GestureDescription?) {
                        gestureInFlight = false
                        if (active !== service) {
                            resetSession()
                            return
                        }
                        if (next.willContinue()) {
                            continuation = next
                            drain(active)
                        } else {
                            resetSession()
                        }
                    }

                    override fun onCancelled(cancelled: GestureDescription?) {
                        gestureInFlight = false
                        resetSession()
                    }
                },
                null,
            )
        } catch (error: Exception) {
            Log.w(TAG, "Unable to dispatch touch segment", error)
            false
        }
        if (!accepted) {
            gestureInFlight = false
            resetSession()
        }
    }

    private fun tap(active: AccessibilityService, px: Float, py: Float) {
        val path = Path().apply { moveTo(px, py) }
        val stroke = try {
            GestureDescription.StrokeDescription(path, 0L, 45L)
        } catch (_: Exception) {
            return
        }
        try {
            active.dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
        } catch (error: Exception) {
            Log.w(TAG, "Unable to dispatch tap", error)
        }
    }
}
