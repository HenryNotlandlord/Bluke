package dev.arnv.bluke

import android.app.Application
import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import dev.arnv.bluke.bluetooth.BluetoothKeyboardManager
import dev.arnv.bluke.screencast.CastRecovery
import dev.arnv.bluke.utils.DeveloperLogManager
import java.util.concurrent.CopyOnWriteArraySet

/** Whole-app visibility with a short grace period before reporting "all activities stopped". */
object AppVisibility {
    @Volatile
    var isForeground: Boolean = true
        private set

    private val listeners = CopyOnWriteArraySet<(Boolean) -> Unit>()

    fun addListener(listener: (Boolean) -> Unit) {
        listeners.add(listener)
    }

    fun removeListener(listener: (Boolean) -> Unit) {
        listeners.remove(listener)
    }

    internal fun dispatch(foreground: Boolean) {
        if (isForeground == foreground) return
        isForeground = foreground
        listeners.forEach { listener ->
            try {
                listener(foreground)
            } catch (_: Exception) {
            }
        }
    }
}

class BlukeApplication : Application() {
    private val bluetoothKeyboardManagerDelegate = lazy {
        BluetoothKeyboardManager(applicationContext)
    }
    val bluetoothKeyboardManager: BluetoothKeyboardManager by bluetoothKeyboardManagerDelegate
    private val mainHandler = Handler(Looper.getMainLooper())
    private var pendingBackgroundNotice: Runnable? = null

    override fun onCreate() {
        super.onCreate()
        // Finish restoring settings left behind by a killed cast process before anything else runs.
        CastRecovery.restoreDimIfPending(applicationContext)
        CastRecovery.restoreMusicMuteIfPending(applicationContext)
        DeveloperLogManager.init(applicationContext)
        // Visibility belongs to the whole app, not just MainActivity (settings are activities too).
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            private var startedActivities = 0
            override fun onActivityStarted(activity: Activity) {
                startedActivities++
                pendingBackgroundNotice?.let { mainHandler.removeCallbacks(it) }
                pendingBackgroundNotice = null
                AppVisibility.dispatch(true)
                if (bluetoothKeyboardManagerDelegate.isInitialized()) bluetoothKeyboardManager.setAppInForeground(true)
            }
            override fun onActivityStopped(activity: Activity) {
                startedActivities = (startedActivities - 1).coerceAtLeast(0)
                if (startedActivities == 0 && bluetoothKeyboardManagerDelegate.isInitialized()) {
                    bluetoothKeyboardManager.setAppInForeground(false)
                }
                if (startedActivities == 0) {
                    val notice = Runnable {
                        pendingBackgroundNotice = null
                        if (startedActivities == 0) AppVisibility.dispatch(false)
                    }
                    pendingBackgroundNotice = notice
                    mainHandler.postDelayed(notice, BACKGROUND_NOTICE_DELAY_MS)
                }
            }
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
            override fun onActivityResumed(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })
    }

    override fun onTerminate() {
        pendingBackgroundNotice?.let { mainHandler.removeCallbacks(it) }
        pendingBackgroundNotice = null
        if (bluetoothKeyboardManagerDelegate.isInitialized()) {
            bluetoothKeyboardManager.close()
        }
        super.onTerminate()
    }

    private companion object {
        const val BACKGROUND_NOTICE_DELAY_MS = 500L
    }
}
