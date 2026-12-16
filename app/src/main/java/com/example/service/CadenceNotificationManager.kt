package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.MainActivity
import com.example.R
import com.example.domain.QuotaEvaluationEngine

class CadenceNotificationManager(private val context: Context) {

    companion object {
        const val CHANNEL_MONITORING = "cadence_active_monitoring"
        const val CHANNEL_WARNINGS = "cadence_heads_up_warnings"
        const val FOREGROUND_NOTIFICATION_ID = 1001
        private const val WARNING_NOTIFICATION_BASE_ID = 2000
    }

    fun ensureChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return

        val monitoringChannel = NotificationChannel(
            CHANNEL_MONITORING,
            context.getString(R.string.notif_channel_monitoring_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = context.getString(R.string.notif_channel_monitoring_desc)
            setShowBadge(false)
            enableVibration(false)
        }

        val warningsChannel = NotificationChannel(
            CHANNEL_WARNINGS,
            context.getString(R.string.notif_channel_warnings_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.notif_channel_warnings_desc)
            enableVibration(true)
            vibrationPattern = longArrayOf(0L, 180L, 90L, 180L)
        }

        manager.createNotificationChannel(monitoringChannel)
        manager.createNotificationChannel(warningsChannel)
    }

    fun buildMonitoringNotification(
        activeAppName: String?,
        remainingSeconds: Long?,
        windowHours: Int?,
        isEmergencyPass: Boolean = false,
        bundleName: String? = null,
        isFallbackStandby: Boolean = false
    ): Notification {
        ensureChannels()
        val openDashboardIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            0,
            openDashboardIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = when {
            activeAppName != null && remainingSeconds != null && isEmergencyPass ->
                "Emergency · $activeAppName · ${QuotaEvaluationEngine.formatDurationClock(remainingSeconds)} left"

            activeAppName != null && remainingSeconds != null && !bundleName.isNullOrBlank() ->
                "$bundleName ($activeAppName) · ${QuotaEvaluationEngine.formatDurationClock(remainingSeconds)} left"

            activeAppName != null && remainingSeconds != null ->
                "$activeAppName · ${QuotaEvaluationEngine.formatDurationClock(remainingSeconds)} left"

            isFallbackStandby -> "Your Chains · Standby Guard Active"

            else -> "Your Chains protection active"
        }

        val content = when {
            activeAppName != null && isEmergencyPass ->
                "Emergency pass active. $activeAppName will re-lock automatically at 00:00."

            activeAppName != null && windowHours != null && !bundleName.isNullOrBlank() ->
                "Shared ${windowHours}h bundle pool. All apps in $bundleName lock at 00:00."

            activeAppName != null && windowHours != null ->
                "Active in your ${windowHours}h cycle. App will lock automatically at 00:00."

            isFallbackStandby ->
                "Monitoring your chains via Usage Access. Tap to reconnect instant shield."

            else -> "True freedom is choosing your own chains."
        }

        return NotificationCompat.Builder(context, CHANNEL_MONITORING)
            .setSmallIcon(R.drawable.ic_notif_hourglass)
            .setContentTitle(title)
            .setContentText(content)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(pendingIntent)
            .build()
    }

    fun postFallbackLockAlert(
        packageName: String,
        appName: String,
        windowEndEpochMs: Long,
        lockActivityIntent: Intent
    ) {
        if (!PermissionHealthChecker.isNotificationsGranted(context)) return
        ensureChannels()

        val pendingIntent = PendingIntent.getActivity(
            context,
            packageName.hashCode() xor 0x5A5A,
            lockActivityIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val unlockAt = QuotaEvaluationEngine.formatTimeOfDay(windowEndEpochMs)
        val notification = NotificationCompat.Builder(context, CHANNEL_WARNINGS)
            .setSmallIcon(R.drawable.ic_notif_hourglass)
            .setContentTitle("$appName is locked until $unlockAt")
            .setContentText("Your cycle limit has ended. Step back or tap to view lock shield.")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        val notificationId = WARNING_NOTIFICATION_BASE_ID + 500 + ((packageName.hashCode() and 0x7FFF) % 500)
        runCatching {
            NotificationManagerCompat.from(context).notify(notificationId, notification)
        }
    }

    fun postWarningAlert(
        packageName: String,
        appName: String,
        thresholdMinutes: Int,
        remainingSeconds: Long,
        windowEndEpochMs: Long?
    ) {
        if (!PermissionHealthChecker.isNotificationsGranted(context)) return
        ensureChannels()

        val openDashboardIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            packageName.hashCode(),
            openDashboardIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val timeLeftText = if (thresholdMinutes == 1) "1 minute" else "$thresholdMinutes minutes"
        val resetHint = windowEndEpochMs?.let {
            " Locks until ${QuotaEvaluationEngine.formatTimeOfDay(it)} when time runs out."
        } ?: " Wrap up before the lock kicks in."

        val notification = NotificationCompat.Builder(context, CHANNEL_WARNINGS)
            .setSmallIcon(R.drawable.ic_notif_hourglass)
            .setContentTitle("$appName: $timeLeftText remaining")
            .setContentText("Exact left: ${QuotaEvaluationEngine.formatDurationClock(remainingSeconds)}.$resetHint")
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    "You have ${QuotaEvaluationEngine.formatDurationClock(remainingSeconds)} left in this cycle for $appName.$resetHint"
                )
            )
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        val notificationId = WARNING_NOTIFICATION_BASE_ID + ((packageName.hashCode() and 0x7FFF) % 500)
        runCatching {
            NotificationManagerCompat.from(context).notify(notificationId, notification)
        }
    }
}
