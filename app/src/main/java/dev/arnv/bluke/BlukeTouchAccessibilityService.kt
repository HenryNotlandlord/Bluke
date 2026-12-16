package dev.arnv.bluke

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import dev.arnv.bluke.screencast.ReverseTouchController

/**
 * Accessibility service that lets a browser receiver page inject taps, drags and swipes
 * back into this Android device. It does not send or alter Bluetooth HID input.
 */
class BlukeTouchAccessibilityService : AccessibilityService() {
    override fun onServiceConnected() {
        super.onServiceConnected()
        ReverseTouchController.attach(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        ReverseTouchController.detach(this)
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        ReverseTouchController.detach(this)
        super.onDestroy()
    }
}
