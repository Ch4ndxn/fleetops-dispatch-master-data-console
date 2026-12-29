package com.example.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.data.security.SecureSessionStore

/**
 * Automatically recovers background shift GPS tracking after device reboot or app update,
 * ONLY when an authorized working shift was already active.
 */
class ShiftBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            val sessionStore = SecureSessionStore(context)
            if (sessionStore.isShiftActive() && sessionStore.loadSession() != null) {
                runCatching { GpsTrackingService.start(context) }
            }
        }
    }
}
