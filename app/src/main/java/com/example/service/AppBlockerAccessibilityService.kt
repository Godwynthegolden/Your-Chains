package com.example.service

import android.accessibilityservice.AccessibilityService
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo
import android.view.inputmethod.InputMethodManager
import com.example.CadenceApplication
import com.example.MainActivity
import com.example.data.local.AppLimitRuleEntity
import com.example.data.preferences.AppThemeMode
import com.example.data.preferences.UserSettings
import com.example.domain.QuotaEvaluationEngine
import com.example.domain.QuotaStatus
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap

class AppBlockerAccessibilityService : AccessibilityService() {

    companion object {
        private val TRANSIENT_SYSTEM_PACKAGES = setOf(
            "com.android.systemui",
            "android",
            "com.android.permissioncontroller",
            "com.google.android.permissioncontroller",
            "com.android.packageinstaller",
            "com.google.android.packageinstaller"
        )

        private val _isServiceConnected = MutableStateFlow(false)
        val isServiceConnected: StateFlow<Boolean> = _isServiceConnected.asStateFlow()

        private val _activeForegroundPackage = MutableStateFlow<String?>(null)
        val activeForegroundPackage: StateFlow<String?> = _activeForegroundPackage.asStateFlow()

        private val _lastDetectedPackage = MutableStateFlow<String?>(null)
        val lastDetectedPackage: StateFlow<String?> = _lastDetectedPackage.asStateFlow()

        private val _armedRuleCount = MutableStateFlow(0)
        val armedRuleCount: StateFlow<Int> = _armedRuleCount.asStateFlow()

        private val _isOverlayShowing = MutableStateFlow(false)
        val isOverlayShowing: StateFlow<Boolean> = _isOverlayShowing.asStateFlow()
    }

    internal var clock: () -> Long = { System.currentTimeMillis() }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val stateMutex = Mutex()

    private val rulesByPackage = ConcurrentHashMap<String, AppLimitRuleEntity>()

    @Volatile
    private var cachedSettings: UserSettings = UserSettings()

    @Volatile
    private var isScreenInteractive: Boolean = true

    internal lateinit var lockOverlayController: AccessibilityLockOverlayController
        private set

    private var tickerJob: Job? = null
    private var trackedPackage: String? = null
    private var trackedAppName: String? = null
    private var sessionStartEpochMs: Long = 0L
    private var sessionAccumulatedSeconds: Long = 0L

    private var lastContentCheckPkg: String? = null
    private var lastContentCheckAtMs: Long = 0L

    private var lastBlockLoggedPackage: String? = null
    private var lastBlockLoggedAtMs: Long = 0L

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    isScreenInteractive = false
                    lockOverlayController.dismiss()
                    _isOverlayShowing.value = false
                    serviceScope.launch {
                        stateMutex.withLock {
                            stopActiveTrackingLocked(flushSession = true)
                        }
                    }
                }

                Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT -> {
                    isScreenInteractive = true
                    serviceScope.launch {
                        val pkg = resolveActiveFullScreenPackage(event = null)
                        if (pkg != null) {
                            handleFullScreenPackage(pkg, clock())
                        }
                    }
                }
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        lockOverlayController = AccessibilityLockOverlayController(this) { clock() }
        _isServiceConnected.value = true

        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        isScreenInteractive = pm?.isInteractive ?: true

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        registerReceiver(screenReceiver, filter)

        startReactiveRuleSync()
    }

    internal fun connectForTest() {
        onServiceConnected()
    }

    private fun startReactiveRuleSync() {
        val app = application as? CadenceApplication ?: return
        val repo = app.repository

        serviceScope.launch {
            repo.allRules.collect { rules ->
                val enabledRules = rules.filter { it.isEnabled }
                rulesByPackage.clear()
                enabledRules.forEach { rule ->
                    rulesByPackage[rule.packageName] = rule
                }
                _armedRuleCount.value = enabledRules.size
                if (::lockOverlayController.isInitialized) {
                    val blockedPkg = lockOverlayController.currentBlockedPackage
                    if (blockedPkg != null && !rulesByPackage.containsKey(blockedPkg)) {
                        lockOverlayController.dismiss()
                        _isOverlayShowing.value = false
                    }
                }
            }
        }

        serviceScope.launch {
            repo.userSettings.collect { settings ->
                cachedSettings = settings
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val type = event.eventType
        if (type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            type != AccessibilityEvent.TYPE_WINDOWS_CHANGED &&
            type != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
        ) {
            return
        }

        val now = clock()
        val resolvedPkg = resolveActiveFullScreenPackage(event) ?: return

        // Throttle high-frequency content events unless the package is currently armed & locked
        if (type == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) {
            val cachedRule = rulesByPackage[resolvedPkg]
            val isLockedNow = cachedRule != null && QuotaEvaluationEngine.evaluate(
                rule = cachedRule.toSnapshot(),
                nowEpochMs = now,
                globalAlerts = cachedSettings.globalAlerts
            ).status == QuotaStatus.LOCKED

            if (!isLockedNow &&
                resolvedPkg == lastContentCheckPkg &&
                (now - lastContentCheckAtMs) < 350L
            ) {
                return
            }
            lastContentCheckPkg = resolvedPkg
            lastContentCheckAtMs = now
        }

        // Fast-path synchronous <1ms interception when an armed rule is already LOCKED!
        val cachedRule = rulesByPackage[resolvedPkg]
        if (cachedRule != null && cachedRule.isEnabled) {
            val quickEval = QuotaEvaluationEngine.evaluate(
                rule = cachedRule.toSnapshot(),
                nowEpochMs = now,
                globalAlerts = cachedSettings.globalAlerts
            )
            if (quickEval.status == QuotaStatus.LOCKED) {
                showHardLockShieldImmediately(
                    rule = cachedRule,
                    windowEndEpochMs = quickEval.windowEndEpochMs
                        ?: (now + cachedRule.windowHours * QuotaEvaluationEngine.MILLIS_PER_HOUR),
                    usedSeconds = quickEval.usedSeconds
                )
            }
        }

        serviceScope.launch {
            handleFullScreenPackage(resolvedPkg, now)
        }
    }

    override fun onInterrupt() {
        serviceScope.launch {
            stateMutex.withLock {
                stopActiveTrackingLocked(flushSession = true)
            }
        }
    }

    override fun onDestroy() {
        _isServiceConnected.value = false
        _activeForegroundPackage.value = null
        _isOverlayShowing.value = false
        if (::lockOverlayController.isInitialized) {
            lockOverlayController.dismiss()
        }
        runCatching { unregisterReceiver(screenReceiver) }
        UsageMonitorForegroundService.stopMonitoring(this)
        serviceScope.cancel()
        super.onDestroy()
    }

    internal fun isIgnoredTransientPackage(packageName: String): Boolean {
        if (packageName in TRANSIENT_SYSTEM_PACKAGES) return true
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        val imePackages = runCatching {
            imm?.enabledInputMethodList?.map { it.packageName }.orEmpty()
        }.getOrDefault(emptyList())
        return packageName in imePackages
    }

    /**
     * Resolves ONLY the active full-screen foreground application package.
     * Ignores IME keyboards, SystemUI, overlays, and non-fullscreen PiP/split secondary panes.
     */
    internal fun resolveActiveFullScreenPackage(event: AccessibilityEvent?): String? {
        val displayMetrics = resources.displayMetrics
        val minFullWidth = (displayMetrics.widthPixels * 0.85f).toInt()
        val minFullHeight = (displayMetrics.heightPixels * 0.70f).toInt()

        // 1. Inspect interactive windows if available (most accurate source on Android 10-16)
        val interactiveWindows = runCatching { windows }.getOrNull().orEmpty()
        if (interactiveWindows.isNotEmpty()) {
            val activeAppWindow = interactiveWindows
                .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
                .firstOrNull { window ->
                    val rect = Rect()
                    window.getBoundsInScreen(rect)
                    val isFullScreenBounds = rect.width() >= minFullWidth && rect.height() >= minFullHeight
                    (window.isActive || window.isFocused) && isFullScreenBounds
                }

            val windowPkg = activeAppWindow?.root?.packageName?.toString()
            if (!windowPkg.isNullOrBlank()) {
                return windowPkg.takeUnless { isIgnoredTransientPackage(it) }
            }
        }

        // 2. Check rootInActiveWindow (requires canRetrieveWindowContent="true")
        val rootNode = runCatching { rootInActiveWindow }.getOrNull()
        val rootPkg = rootNode?.packageName?.toString()
        if (!rootPkg.isNullOrBlank() && !isIgnoredTransientPackage(rootPkg)) {
            if (event != null &&
                event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
                !event.isFullScreen &&
                event.packageName?.toString() == rootPkg
            ) {
                // Non-fullscreen popup/dialog/PiP window — ignore per full-screen-only policy
                return null
            }
            return rootPkg
        }

        // 3. Fall back to the AccessibilityEvent package when full-screen or content-changed
        val eventPkg = event?.packageName?.toString()?.takeIf { it.isNotBlank() }
        if (eventPkg != null) {
            if (isIgnoredTransientPackage(eventPkg)) return null
            if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && !event.isFullScreen) {
                // Non-fullscreen dialog / floating / PiP window
                return null
            }
            return eventPkg
        }

        // 4. Final fallback: UsageStatsManager when Usage Access is granted
        return queryForegroundFromUsageStats()
    }

    private fun queryForegroundFromUsageStats(): String? {
        if (!PermissionHealthChecker.isUsageAccessGranted(this)) return null
        val usm = getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return null
        val now = clock()
        val events = usm.queryEvents(now - 10_000L, now)
        val usageEvent = UsageEvents.Event()
        var latestPkg: String? = null
        while (events.hasNextEvent()) {
            events.getNextEvent(usageEvent)
            if (usageEvent.eventType == UsageEvents.Event.ACTIVITY_RESUMED) {
                latestPkg = usageEvent.packageName
            }
        }
        return latestPkg?.takeUnless { isIgnoredTransientPackage(it) }
    }

    internal suspend fun handleFullScreenPackage(packageName: String, nowEpochMs: Long = clock()) {
        if (isIgnoredTransientPackage(packageName)) return
        val app = application as? CadenceApplication ?: return
        val repo = app.repository

        _lastDetectedPackage.value = packageName

        stateMutex.withLock {
            if (packageName == this.packageName) {
                stopActiveTrackingLocked(flushSession = true)
                return
            }

            if (trackedPackage != null && trackedPackage != packageName) {
                stopActiveTrackingLocked(flushSession = true)
            }

            // Read live cache first, falling back to Room to guarantee freshness
            val rule = rulesByPackage[packageName] ?: repo.getRuleByPackage(packageName)?.also {
                if (it.isEnabled) rulesByPackage[packageName] = it
            }

            if (rule == null || !rule.isEnabled) {
                _activeForegroundPackage.value = null
                return
            }

            val settings = cachedSettings
            val evaluation = QuotaEvaluationEngine.evaluate(
                rule = rule.toSnapshot(),
                nowEpochMs = nowEpochMs,
                globalAlerts = settings.globalAlerts
            )

            if (evaluation.status == QuotaStatus.LOCKED) {
                enforceHardBlockLocked(
                    rule = rule,
                    windowEndEpochMs = evaluation.windowEndEpochMs
                        ?: (nowEpochMs + rule.windowHours * QuotaEvaluationEngine.MILLIS_PER_HOUR),
                    usedSeconds = evaluation.usedSeconds,
                    nowEpochMs = nowEpochMs
                )
                return
            }

            // If READY (first open or previous fixed Y-hour window expired), anchor the new cycle now
            if (evaluation.status == QuotaStatus.READY) {
                val updated = rule.copy(
                    windowStartEpochMs = nowEpochMs,
                    usedSecondsInWindow = 0L,
                    firedAlertsMask = 0
                )
                rulesByPackage[rule.packageName] = updated
                repo.updateWindowProgress(
                    packageName = rule.packageName,
                    windowStartEpochMs = nowEpochMs,
                    usedSecondsInWindow = 0L,
                    firedAlertsMask = 0
                )
            }

            if (trackedPackage != rule.packageName || tickerJob?.isActive != true) {
                startActiveTrackingLocked(rule, evaluation.remainingSeconds, nowEpochMs)
            }
        }
    }

    private fun startActiveTrackingLocked(
        rule: AppLimitRuleEntity,
        initialRemainingSeconds: Long,
        nowEpochMs: Long
    ) {
        trackedPackage = rule.packageName
        trackedAppName = rule.appName
        sessionStartEpochMs = nowEpochMs
        sessionAccumulatedSeconds = 0L
        _activeForegroundPackage.value = rule.packageName

        UsageMonitorForegroundService.startOrUpdate(
            context = this,
            appName = rule.appName,
            remainingSeconds = initialRemainingSeconds,
            windowHours = rule.windowHours
        )

        tickerJob?.cancel()
        tickerJob = serviceScope.launch {
            while (isActive) {
                delay(1_000L)
                tickTrackedApp(rule.packageName, clock())
            }
        }
    }

    internal suspend fun tickTrackedApp(expectedPackage: String, nowEpochMs: Long = clock()) {
        val app = application as? CadenceApplication ?: return
        val repo = app.repository

        stateMutex.withLock {
            if (trackedPackage != expectedPackage) return

            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
            val interactive = pm?.isInteractive ?: isScreenInteractive
            if (!interactive) {
                stopActiveTrackingLocked(flushSession = true)
                return
            }

            // Cross-verify foreground app without falsely cancelling on keyboards/system dialogs
            val livePkg = resolveActiveFullScreenPackage(event = null)
            if (!livePkg.isNullOrBlank() && livePkg != expectedPackage) {
                stopActiveTrackingLocked(flushSession = true)
                return
            }

            val latestRule = rulesByPackage[expectedPackage] ?: repo.getRuleByPackage(expectedPackage)
            if (latestRule == null || !latestRule.isEnabled) {
                stopActiveTrackingLocked(flushSession = true)
                return
            }

            val settings = cachedSettings
            val tick = QuotaEvaluationEngine.advanceActiveUsage(
                rule = latestRule.toSnapshot(),
                deltaSeconds = 1L,
                nowEpochMs = nowEpochMs,
                globalAlerts = settings.globalAlerts
            )

            sessionAccumulatedSeconds += 1L

            val updatedRule = latestRule.copy(
                windowStartEpochMs = tick.newWindowStartEpochMs,
                usedSecondsInWindow = tick.newUsedSeconds,
                firedAlertsMask = tick.newFiredAlertsMask
            )
            rulesByPackage[expectedPackage] = updatedRule

            repo.updateWindowProgress(
                packageName = latestRule.packageName,
                windowStartEpochMs = tick.newWindowStartEpochMs,
                usedSecondsInWindow = tick.newUsedSeconds,
                firedAlertsMask = tick.newFiredAlertsMask
            )

            if (sessionAccumulatedSeconds >= 60L) {
                repo.recordUsageSession(
                    packageName = latestRule.packageName,
                    appName = latestRule.appName,
                    startEpochMs = sessionStartEpochMs,
                    endEpochMs = nowEpochMs,
                    durationSeconds = sessionAccumulatedSeconds
                )
                sessionStartEpochMs = nowEpochMs
                sessionAccumulatedSeconds = 0L
            }

            for (alert in tick.triggeredAlerts) {
                app.notificationManager.postWarningAlert(
                    packageName = latestRule.packageName,
                    appName = latestRule.appName,
                    thresholdMinutes = alert.thresholdMinutes,
                    remainingSeconds = alert.remainingSeconds,
                    windowEndEpochMs = tick.evaluation.windowEndEpochMs
                )
            }

            if (tick.evaluation.status == QuotaStatus.LOCKED) {
                stopActiveTrackingLocked(flushSession = true)
                enforceHardBlockLocked(
                    rule = updatedRule,
                    windowEndEpochMs = tick.evaluation.windowEndEpochMs
                        ?: (nowEpochMs + latestRule.windowHours * QuotaEvaluationEngine.MILLIS_PER_HOUR),
                    usedSeconds = tick.evaluation.usedSeconds,
                    nowEpochMs = nowEpochMs
                )
            } else {
                UsageMonitorForegroundService.startOrUpdate(
                    context = this,
                    appName = latestRule.appName,
                    remainingSeconds = tick.evaluation.remainingSeconds,
                    windowHours = latestRule.windowHours
                )
            }
        }
    }

    private fun resolveOverlayDarkTheme(): Boolean {
        return when (cachedSettings.themeMode) {
            AppThemeMode.DAYLIGHT -> false
            AppThemeMode.OBSIDIAN -> true
            AppThemeMode.SYSTEM -> {
                val nightMask = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
                nightMask == Configuration.UI_MODE_NIGHT_YES
            }
        }
    }

    private fun showHardLockShieldImmediately(
        rule: AppLimitRuleEntity,
        windowEndEpochMs: Long,
        usedSeconds: Long
    ): Boolean {
        if (!::lockOverlayController.isInitialized) {
            lockOverlayController = AccessibilityLockOverlayController(this) { clock() }
        }
        val shown = lockOverlayController.show(
            packageName = rule.packageName,
            appName = rule.appName,
            limitMinutes = rule.limitMinutes,
            windowHours = rule.windowHours,
            usedSeconds = usedSeconds,
            unlockAtEpochMs = windowEndEpochMs,
            isDarkTheme = resolveOverlayDarkTheme(),
            onReturnHome = {
                _isOverlayShowing.value = false
                performGlobalAction(GLOBAL_ACTION_HOME)
            },
            onOpenDashboard = {
                _isOverlayShowing.value = false
                val dashboardIntent = Intent(this, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                }
                runCatching { startActivity(dashboardIntent) }
            }
        )
        _isOverlayShowing.value = shown
        return shown
    }

    private suspend fun enforceHardBlockLocked(
        rule: AppLimitRuleEntity,
        windowEndEpochMs: Long,
        usedSeconds: Long,
        nowEpochMs: Long
    ) {
        val app = application as? CadenceApplication ?: return
        val shouldLog = lastBlockLoggedPackage != rule.packageName ||
            (nowEpochMs - lastBlockLoggedAtMs) > 1_500L

        if (shouldLog) {
            lastBlockLoggedPackage = rule.packageName
            lastBlockLoggedAtMs = nowEpochMs
            app.repository.recordBlockAttempt(
                packageName = rule.packageName,
                appName = rule.appName,
                timestampEpochMs = nowEpochMs
            )
        }

        // Step 1 (0ms): Immediately cover the blocked app with our opaque TYPE_ACCESSIBILITY_OVERLAY
        val overlayShown = showHardLockShieldImmediately(
            rule = rule,
            windowEndEpochMs = windowEndEpochMs,
            usedSeconds = usedSeconds
        )

        // Step 2 (120ms): Evict the blocked app underneath via GLOBAL_ACTION_HOME so it leaves foreground
        if (overlayShown) {
            mainHandler.postDelayed({
                performGlobalAction(GLOBAL_ACTION_HOME)
            }, 120L)
        } else {
            // Fallback path if WindowManager ever rejects overlay attachment
            performGlobalAction(GLOBAL_ACTION_HOME)
            mainHandler.postDelayed({
                val lockIntent = BlockedAppActivity.createIntent(
                    context = this,
                    packageName = rule.packageName,
                    appName = rule.appName,
                    limitMinutes = rule.limitMinutes,
                    windowHours = rule.windowHours,
                    usedSeconds = usedSeconds,
                    unlockAtEpochMs = windowEndEpochMs,
                    isPreview = false
                )
                runCatching { startActivity(lockIntent) }
            }, 220L)
        }
    }

    private suspend fun stopActiveTrackingLocked(flushSession: Boolean) {
        tickerJob?.cancel()
        tickerJob = null
        val pkg = trackedPackage
        val name = trackedAppName
        val elapsed = sessionAccumulatedSeconds
        val startMs = sessionStartEpochMs

        trackedPackage = null
        trackedAppName = null
        sessionAccumulatedSeconds = 0L
        _activeForegroundPackage.value = null
        UsageMonitorForegroundService.stopMonitoring(this)

        if (flushSession && pkg != null && name != null && elapsed > 0L) {
            val app = application as? CadenceApplication ?: return
            app.repository.recordUsageSession(
                packageName = pkg,
                appName = name,
                startEpochMs = startMs,
                endEpochMs = clock(),
                durationSeconds = elapsed
            )
        }
    }
}
