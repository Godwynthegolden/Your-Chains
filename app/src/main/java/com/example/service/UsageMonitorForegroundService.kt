package com.example.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.CadenceApplication
import com.example.ui.blocked.BlockedAppActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Dual-mode Foreground Service:
 * 1. Primary Notification Mode (ACTION_UPDATE): renders the live remaining-time notification
 *    while AppBlockerAccessibilityService is live-connected and driving enforcement.
 * 2. Automatic Standby Fallback Mode (ACTION_START_FALLBACK): kicks in automatically after
 *    an APK update, reboot, or HyperOS/MIUI Accessibility zombie disconnect so foreground usage
 *    tracking, X/Y/Z warning alerts, and hard locking continue uninterrupted via UsageStatsManager.
 *    Immediately yields and shuts down fallback polling the moment Accessibility reconnects.
 */
class UsageMonitorForegroundService : Service() {

    companion object {
        private const val ACTION_UPDATE = "com.example.service.ACTION_UPDATE_MONITOR"
        private const val ACTION_STOP = "com.example.service.ACTION_STOP_MONITOR"
        private const val ACTION_START_FALLBACK = "com.example.service.ACTION_START_FALLBACK_MONITOR"
        private const val ACTION_STOP_FALLBACK = "com.example.service.ACTION_STOP_FALLBACK_MONITOR"
        private const val EXTRA_APP_NAME = "extra_app_name"
        private const val EXTRA_REMAINING_SEC = "extra_remaining_sec"
        private const val EXTRA_WINDOW_HOURS = "extra_window_hours"
        private const val EXTRA_IS_EMERGENCY = "extra_is_emergency"
        private const val EXTRA_BUNDLE_NAME = "extra_bundle_name"

        private val _isFallbackMonitorRunning = MutableStateFlow(false)
        val isFallbackMonitorRunning: StateFlow<Boolean> = _isFallbackMonitorRunning.asStateFlow()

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

        fun startFallbackMonitoring(context: Context): Boolean {
            if (AppBlockerAccessibilityService.isServiceConnected.value) return false
            if (!PermissionHealthChecker.isUsageAccessGranted(context)) return false
            val intent = Intent(context, UsageMonitorForegroundService::class.java).apply {
                action = ACTION_START_FALLBACK
            }
            return runCatching {
                ContextCompat.startForegroundService(context, intent)
                true
            }.getOrDefault(false)
        }

        fun stopFallbackMonitoring(context: Context) {
            if (!_isFallbackMonitorRunning.value) return
            val intent = Intent(context, UsageMonitorForegroundService::class.java).apply {
                action = ACTION_STOP_FALLBACK
            }
            runCatching {
                context.startService(intent)
            }.onFailure {
                runCatching { context.stopService(intent) }
            }
        }

        fun stopMonitoring(context: Context) {
            if (_isFallbackMonitorRunning.value) return
            val intent = Intent(context, UsageMonitorForegroundService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching {
                context.stopService(intent)
            }
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var fallbackPollJob: Job? = null
    private var accessibilityWatchJob: Job? = null
    private lateinit var usageEventsTracker: UsageEventsForegroundTracker

    private var lastFallbackNotificationSignature: String? = null
    private var lastBlockedActivityLaunchPkg: String? = null
    private var lastBlockedActivityLaunchMs: Long = 0L

    override fun onCreate() {
        super.onCreate()
        usageEventsTracker = UsageEventsForegroundTracker(this)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action

        // If Android restarted a sticky service with null intent after process death, resume fallback if appropriate
        if (action == null) {
            val app = application as? CadenceApplication
            val shouldResumeFallback = app != null &&
                !AppBlockerAccessibilityService.isServiceConnected.value &&
                PermissionHealthChecker.isUsageAccessGranted(this)
            if (shouldResumeFallback) {
                return enterFallbackMode()
            }
            stopSelfSafely()
            return START_NOT_STICKY
        }

        when (action) {
            ACTION_STOP -> {
                if (_isFallbackMonitorRunning.value) {
                    // Do not tear down active fallback mode when Accessibility sends a routine stop
                    return START_STICKY
                }
                stopSelfSafely()
                return START_NOT_STICKY
            }

            ACTION_STOP_FALLBACK -> {
                exitFallbackMode()
                stopSelfSafely()
                return START_NOT_STICKY
            }

            ACTION_START_FALLBACK -> {
                if (AppBlockerAccessibilityService.isServiceConnected.value ||
                    !PermissionHealthChecker.isUsageAccessGranted(this)
                ) {
                    exitFallbackMode()
                    stopSelfSafely()
                    return START_NOT_STICKY
                }
                return enterFallbackMode()
            }

            else -> {
                // ACTION_UPDATE: AccessibilityService is driving live tracking
                exitFallbackMode()
                val appName = intent.getStringExtra(EXTRA_APP_NAME)
                val remaining = if (intent.hasExtra(EXTRA_REMAINING_SEC)) {
                    intent.getLongExtra(EXTRA_REMAINING_SEC, 0L)
                } else {
                    null
                }
                val windowHours = if (intent.hasExtra(EXTRA_WINDOW_HOURS)) {
                    intent.getIntExtra(EXTRA_WINDOW_HOURS, 1)
                } else {
                    null
                }
                val isEmergency = intent.getBooleanExtra(EXTRA_IS_EMERGENCY, false)
                val bundleName = intent.getStringExtra(EXTRA_BUNDLE_NAME)

                promoteForeground(
                    appName = appName,
                    remainingSeconds = remaining,
                    windowHours = windowHours,
                    isEmergencyPass = isEmergency,
                    bundleName = bundleName,
                    isFallbackStandby = false
                )
                return START_NOT_STICKY
            }
        }
    }

    private fun enterFallbackMode(): Int {
        promoteForeground(
            appName = null,
            remainingSeconds = null,
            windowHours = null,
            isEmergencyPass = false,
            bundleName = null,
            isFallbackStandby = true
        )
        _isFallbackMonitorRunning.value = true
        startAccessibilityReconnectWatcher()
        startFallbackPollingLoop()
        return START_STICKY
    }

    private fun exitFallbackMode() {
        fallbackPollJob?.cancel()
        fallbackPollJob = null
        accessibilityWatchJob?.cancel()
        accessibilityWatchJob = null
        _isFallbackMonitorRunning.value = false
        lastFallbackNotificationSignature = null
    }

    private fun startAccessibilityReconnectWatcher() {
        if (accessibilityWatchJob?.isActive == true) return
        accessibilityWatchJob = serviceScope.launch {
            AppBlockerAccessibilityService.isServiceConnected.collect { connected ->
                if (connected && _isFallbackMonitorRunning.value) {
                    val app = application as? CadenceApplication
                    app?.enforcementCoordinator?.stopFallbackTracking(flushSession = true)
                    exitFallbackMode()
                    stopSelfSafely()
                }
            }
        }
    }

    private fun startFallbackPollingLoop() {
        if (fallbackPollJob?.isActive == true) return
        val app = application as? CadenceApplication ?: return
        val coordinator = app.enforcementCoordinator

        fallbackPollJob = serviceScope.launch {
            coordinator.ensureSyncStarted()
            coordinator.primeCachesNow()
            usageEventsTracker.reset()

            while (isActive) {
                if (AppBlockerAccessibilityService.isServiceConnected.value) {
                    coordinator.stopFallbackTracking(flushSession = true)
                    exitFallbackMode()
                    stopSelfSafely()
                    break
                }

                if (!PermissionHealthChecker.isUsageAccessGranted(this@UsageMonitorForegroundService)) {
                    coordinator.stopFallbackTracking(flushSession = true)
                    exitFallbackMode()
                    stopSelfSafely()
                    break
                }

                if (coordinator.currentCache.armedCount == 0) {
                    // Re-check once from DB before yielding in case caches were still warming
                    coordinator.primeCachesNow()
                    if (coordinator.currentCache.armedCount == 0) {
                        coordinator.stopFallbackTracking(flushSession = true)
                        exitFallbackMode()
                        stopSelfSafely()
                        break
                    }
                }

                val now = System.currentTimeMillis()
                val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
                val interactive = pm?.isInteractive ?: true
                val foregroundPkg = if (interactive) {
                    usageEventsTracker.pollCurrentForegroundPackage(now)
                } else {
                    null
                }

                coordinator.processFallbackPoll(
                    foregroundPackage = foregroundPkg,
                    isScreenInteractive = interactive,
                    nowEpochMs = now,
                    onUpdateNotification = { appName, remainingSec, windowHrs, isEmergency, bundleName ->
                        val sig = "$appName|$remainingSec|$windowHrs|$isEmergency|$bundleName"
                        if (sig != lastFallbackNotificationSignature) {
                            lastFallbackNotificationSignature = sig
                            updateNotificationInPlace(
                                appName = appName,
                                remainingSeconds = remainingSec,
                                windowHours = windowHrs,
                                isEmergencyPass = isEmergency,
                                bundleName = bundleName,
                                isFallbackStandby = appName == null
                            )
                        }
                    },
                    onHardBlock = { target, windowEndEpochMs, usedSeconds, blockNowMs ->
                        launchFallbackHardLockShield(
                            target = target,
                            windowEndEpochMs = windowEndEpochMs,
                            usedSeconds = usedSeconds,
                            nowEpochMs = blockNowMs
                        )
                    }
                )

                delay(1_000L)
            }
        }
    }

    private fun launchFallbackHardLockShield(
        target: EnforcementTarget,
        windowEndEpochMs: Long,
        usedSeconds: Long,
        nowEpochMs: Long
    ) {
        if (lastBlockedActivityLaunchPkg == target.packageName &&
            (nowEpochMs - lastBlockedActivityLaunchMs) < 1_500L
        ) {
            return
        }
        lastBlockedActivityLaunchPkg = target.packageName
        lastBlockedActivityLaunchMs = nowEpochMs

        val lockIntent = BlockedAppActivity.createIntent(
            context = this,
            packageName = target.packageName,
            appName = target.appName,
            bundleName = target.bundleName,
            whyNote = target.whyNote,
            limitMinutes = target.limitMinutes,
            windowHours = target.windowHours,
            usedSeconds = usedSeconds,
            unlockAtEpochMs = windowEndEpochMs,
            isPreview = false
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        }

        val launched = runCatching {
            startActivity(lockIntent)
            true
        }.getOrDefault(false)

        if (!launched) {
            (application as? CadenceApplication)?.notificationManager?.postFallbackLockAlert(
                packageName = target.packageName,
                appName = target.appName,
                windowEndEpochMs = windowEndEpochMs,
                lockActivityIntent = lockIntent
            )
        }
    }

    private fun promoteForeground(
        appName: String?,
        remainingSeconds: Long?,
        windowHours: Int?,
        isEmergencyPass: Boolean,
        bundleName: String?,
        isFallbackStandby: Boolean
    ) {
        val notificationManager = (application as CadenceApplication).notificationManager
        val notification = notificationManager.buildMonitoringNotification(
            activeAppName = appName,
            remainingSeconds = remainingSeconds,
            windowHours = windowHours,
            isEmergencyPass = isEmergencyPass,
            bundleName = bundleName,
            isFallbackStandby = isFallbackStandby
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
    }

    private fun updateNotificationInPlace(
        appName: String?,
        remainingSeconds: Long?,
        windowHours: Int?,
        isEmergencyPass: Boolean,
        bundleName: String?,
        isFallbackStandby: Boolean
    ) {
        val notificationManager = (application as? CadenceApplication)?.notificationManager ?: return
        val notification = notificationManager.buildMonitoringNotification(
            activeAppName = appName,
            remainingSeconds = remainingSeconds,
            windowHours = windowHours,
            isEmergencyPass = isEmergencyPass,
            bundleName = bundleName,
            isFallbackStandby = isFallbackStandby
        )
        runCatching {
            NotificationManagerCompat.from(this)
                .notify(CadenceNotificationManager.FOREGROUND_NOTIFICATION_ID, notification)
        }
    }

    private fun stopSelfSafely() {
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        stopSelf()
    }

    override fun onDestroy() {
        val app = application as? CadenceApplication
        if (_isFallbackMonitorRunning.value) {
            app?.enforcementCoordinator?.let { coordinator ->
                CoroutineScope(Dispatchers.IO).launch {
                    coordinator.stopFallbackTracking(flushSession = true)
                }
            }
        }
        exitFallbackMode()
        serviceScope.cancel()
        super.onDestroy()
    }
}
