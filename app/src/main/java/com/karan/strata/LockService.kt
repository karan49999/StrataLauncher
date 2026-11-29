package com.karan.strata

import android.accessibilityservice.AccessibilityService
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent

/**
 * Accessibility service used for ONE thing: locking the screen on double-tap.
 * It reads nothing on screen. Locking this way keeps fingerprint/face unlock working
 * (unlike the old device-admin lock).
 */
class LockService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

    companion object {
        @Volatile
        var instance: LockService? = null
            private set

        fun isEnabled(context: Context): Boolean {
            val enabled = Settings.Secure.getString(
                context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            return enabled.split(':').any { it.startsWith(context.packageName + "/") }
        }

        /** Locks the phone, or explains how to switch the permission on. */
        fun lock(activity: Activity) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
                activity.toast("Screen lock needs Android 9 or newer")
                return
            }
            val service = instance
            if (service != null && service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN)) return
            AlertDialog.Builder(activity, R.style.Theme_Strata_Dialog)
                .setTitle("Turn on double-tap to lock")
                .setMessage(
                    "Strata needs the Accessibility permission to lock your screen.\n\n" +
                        "Open Accessibility → Installed apps (or Downloaded apps) → Strata → turn it On.\n\n" +
                        "Strata only uses it to lock the screen; it doesn't read anything."
                )
                .setPositiveButton("Open settings") { _, _ ->
                    try {
                        activity.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                    } catch (_: Exception) {
                    }
                }
                .setNegativeButton("Not now", null)
                .show()
        }
    }
}
