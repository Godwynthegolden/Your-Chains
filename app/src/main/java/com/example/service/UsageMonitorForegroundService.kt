package com.example.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.CadenceApplication

class UsageMonitorForegroundService : Service() {

    companion object {
        private const val ACTION_UPDATE = "com.example.service.ACTION_UPDATE_MONITOR"
        private const val ACTION_STOP = "com.example.service.ACTION_STOP_MONITOR"
        private const val EXTRA_APP_NAME = "extra_app_name"
        private const val EXTRA_REMAINING_SEC = "extra_remaining_sec"
        private const val EXTRA_WINDOW_HOURS = "extra_window_hours"
        private const val EXTRA_IS_EMERGENCY = "extra_is_emergency"
        private const val EXTRA_BUNDLE_NAME = "extra_bundle_name"

        fun startOrUpdate(
            context: Context,
            appName: String,
            remainingSeconds: Long,
            windowHours: Int,
            isEmergencyPass: Boolean = false,
            bundleName: String? = null
        ) {
            val intent = Intent(context, UsageMonitorForegroundService::class.java).apply {
                action = ACTION_UPDATE
                putExtra(EXTRA_APP_NAME, appName)
                putExtra(EXTRA_REMAINING_SEC, remainingSeconds)
                putExtra(EXTRA_WINDOW_HOURS, windowHours)
                putExtra(EXTRA_IS_EMERGENCY, isEmergencyPass)
                putExtra(EXTRA_BUNDLE_NAME, bundleName)
            }
            runCatching {
                ContextCompat.startForegroundService(context, intent)
            }
        }

        fun stopMonitoring(context: Context) {
            val intent = Intent(context, UsageMonitorForegroundService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching {
                context.stopService(intent)
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        if (action == ACTION_STOP) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        val appName = intent?.getStringExtra(EXTRA_APP_NAME)
        val remaining = if (intent?.hasExtra(EXTRA_REMAINING_SEC) == true) {
            intent.getLongExtra(EXTRA_REMAINING_SEC, 0L)
        } else {
            null
        }
        val windowHours = if (intent?.hasExtra(EXTRA_WINDOW_HOURS) == true) {
            intent.getIntExtra(EXTRA_WINDOW_HOURS, 1)
        } else {
            null
        }
        val isEmergency = intent?.getBooleanExtra(EXTRA_IS_EMERGENCY, false) ?: false
        val bundleName = intent?.getStringExtra(EXTRA_BUNDLE_NAME)

        val notificationManager = (application as CadenceApplication).notificationManager
        val notification = notificationManager.buildMonitoringNotification(
            activeAppName = appName,
            remainingSeconds = remaining,
            windowHours = windowHours,
            isEmergencyPass = isEmergency,
            bundleName = bundleName
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceCompat.startForeground(
                this,
                CadenceNotificationManager.FOREGROUND_NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(
                CadenceNotificationManager.FOREGROUND_NOTIFICATION_ID,
                notification
            )
        }

        return START_NOT_STICKY
    }
}
