package com.example.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.CadenceApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Handles device reboots AND in-place APK updates (ACTION_MY_PACKAGE_REPLACED).
 *
 * After an APK update on Android / Xiaomi HyperOS, the OS terminates the previous process and
 * often leaves AccessibilityService in an unbound zombie state. This receiver immediately:
 * 1. Re-ensures notification channels.
 * 2. Verifies/self-heals Room DB & restores any rule snapshot if needed.
 * 3. Primes enforcement caches and gives Android a brief grace window to rebind Accessibility.
 * 4. Automatically starts the UsageStats Fallback Engine if Accessibility did not reconnect,
 *    so time monitoring and app blocking keep working without ever requiring Clear All Data.
 */
class BootCompletedReceiver : BroadcastReceiver() {

    companion object {
        private const val ACTION_QUICKBOOT_POWERON = "android.intent.action.QUICKBOOT_POWERON"
        internal var postUpdateGraceDelayMs: Long = 1_500L
    }

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val isSupportedAction = action == Intent.ACTION_MY_PACKAGE_REPLACED ||
            action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_LOCKED_BOOT_COMPLETED ||
            action == ACTION_QUICKBOOT_POWERON
        if (!isSupportedAction) return

        val app = context.applicationContext as? CadenceApplication ?: return
        app.notificationManager.ensureChannels()

        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                if (action == Intent.ACTION_MY_PACKAGE_REPLACED && postUpdateGraceDelayMs > 0L) {
                    // Brief grace window to let Android rebind AccessibilityService first if it intends to
                    delay(postUpdateGraceDelayMs)
                }
                app.enforcementCoordinator.performSelfHeal(allowStartForegroundService = true)
            } finally {
                runCatching { pendingResult.finish() }
            }
        }
    }
}
