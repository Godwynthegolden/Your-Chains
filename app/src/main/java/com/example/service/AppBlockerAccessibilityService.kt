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
import androidx.core.content.ContextCompat
import com.example.CadenceApplication
import com.example.MainActivity
import com.example.data.local.AppLimitRuleEntity
import com.example.data.local.ChainBundleWithMembers
import com.example.data.local.DisciplineOverrideEntity
import com.example.data.local.EmergencyPassEntity
import com.example.data.preferences.AppThemeMode
import com.example.data.preferences.UserSettings
import com.example.data.repository.InstalledAppInfo
import com.example.domain.EmergencyPassState
import com.example.domain.ImpulseAnalyticsEngine
import com.example.domain.QuotaEvaluationEngine
import com.example.domain.QuotaRuleSnapshot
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
import java.util.concurrent.atomic.AtomicReference

private sealed interface EnforcementTarget {
    val packageName: String
    val appName: String
    val bundleName: String?
    val bundleId: Long?
    val limitMinutes: Int
    val windowHours: Int
    val whyNote: String
    val isEnabled: Boolean
    fun toSnapshot(): QuotaRuleSnapshot

    data class Standalone(
        val rule: AppLimitRuleEntity
    ) : EnforcementTarget {
        override val packageName: String get() = rule.packageName
        override val appName: String get() = rule.appName
        override val bundleName: String? get() = null
        override val bundleId: Long? get() = null
        override val limitMinutes: Int get() = rule.limitMinutes
        override val windowHours: Int get() = rule.windowHours
        override val whyNote: String get() = rule.whyNote
        override val isEnabled: Boolean get() = rule.isEnabled
        override fun toSnapshot(): QuotaRuleSnapshot = rule.toSnapshot()
    }

    data class Bundled(
        val bundleWithMembers: ChainBundleWithMembers,
        override val packageName: String,
        override val appName: String
    ) : EnforcementTarget {
        override val bundleName: String get() = bundleWithMembers.bundle.name
        override val bundleId: Long get() = bundleWithMembers.bundle.id
        override val limitMinutes: Int get() = bundleWithMembers.bundle.limitMinutes
        override val windowHours: Int get() = bundleWithMembers.bundle.windowHours
        override val whyNote: String get() = bundleWithMembers.bundle.whyNote
        override val isEnabled: Boolean get() = bundleWithMembers.bundle.isEnabled
        override fun toSnapshot(): QuotaRuleSnapshot = bundleWithMembers.bundle.toSnapshot()
    }
}

class AppBlockerAccessibilityService : AccessibilityService() {

    companion object {
        private val TRANSIENT_SYSTEM_PACKAGES = setOf(
            "com.android.systemui",
            "android",
            "com.android.permissioncontroller",
            "com.google.android.permissioncontroller",
            "com.android.packageinstaller",
            "com.google.android.packageinstaller",
            "com.lbe.security.miui",
            "com.miui.packageinstaller"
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
    private val bundlesById = ConcurrentHashMap<Long, ChainBundleWithMembers>()
    private val packageToBundleId = ConcurrentHashMap<String, Long>()
    private val emergencyPassesByPackage = ConcurrentHashMap<String, EmergencyPassEntity>()
    private val overridesCache = AtomicReference<List<DisciplineOverrideEntity>>(emptyList())
    private val redirectAppsCache = AtomicReference<List<InstalledAppInfo>>(emptyList())

    @Volatile
    private var earliestChainEpochMs: Long? = null

    @Volatile
    private var cachedSettings: UserSettings = UserSettings()

    @Volatile
    private var isScreenInteractive: Boolean = true

    internal lateinit var lockOverlayController: AccessibilityLockOverlayController
        private set

    private var tickerJob: Job? = null
    private var trackedPackage: String? = null
    private var trackedAppName: String? = null
    private var trackedIsEmergency: Boolean = false
    private var sessionStartEpochMs: Long = 0L
    private var sessionAccumulatedSeconds: Long = 0L

    private var pendingEvictHomeRunnable: Runnable? = null

    private var lastContentCheckPkg: String? = null
    private var lastContentCheckAtMs: Long = 0L

    private var lastBlockLoggedPackage: String? = null
    private var lastBlockLoggedAtMs: Long = 0L

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    isScreenInteractive = false
                    cancelPendingEviction()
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
        ContextCompat.registerReceiver(
            this,
            screenReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )

        startReactiveRuleSync()
    }

    internal fun connectForTest() {
        onServiceConnected()
    }

    private fun recomputeArmedCountAndEarliest() {
        val enabledStandalone = rulesByPackage.size
        val enabledBundles = bundlesById.values.count { it.bundle.isEnabled }
        _armedRuleCount.value = enabledStandalone + enabledBundles

        val minRule = rulesByPackage.values.minOfOrNull { it.createdAtEpochMs }
        val minBundle = bundlesById.values.minOfOrNull { it.bundle.createdAtEpochMs }
        earliestChainEpochMs = listOfNotNull(minRule, minBundle).minOrNull()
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
                recomputeArmedCountAndEarliest()
                dismissOverlayIfUnarmed()
            }
        }

        serviceScope.launch {
            repo.allBundles.collect { bundles ->
                bundlesById.clear()
                packageToBundleId.clear()
                bundles.filter { it.bundle.isEnabled }.forEach { bundleWithMembers ->
                    bundlesById[bundleWithMembers.bundle.id] = bundleWithMembers
                    bundleWithMembers.members.forEach { member ->
                        packageToBundleId[member.packageName] = bundleWithMembers.bundle.id
                    }
                }
                recomputeArmedCountAndEarliest()
                dismissOverlayIfUnarmed()
            }
        }

        serviceScope.launch {
            repo.allEmergencyPasses.collect { passes ->
                emergencyPassesByPackage.clear()
                passes.forEach { pass ->
                    emergencyPassesByPackage[pass.packageName] = pass
                }
            }
        }

        serviceScope.launch {
            repo.allDisciplineOverrides.collect { overrides ->
                overridesCache.set(overrides)
            }
        }

        serviceScope.launch {
            repo.userSettings.collect { settings ->
                cachedSettings = settings
                val redirects = runCatching {
                    repo.resolveHealthyRedirectApps(settings = settings)
                }.getOrDefault(emptyList())
                redirectAppsCache.set(redirects)
            }
        }
    }

    private fun dismissOverlayIfUnarmed() {
        if (!::lockOverlayController.isInitialized) return
        val blockedPkg = lockOverlayController.currentBlockedPackage ?: return
        val stillArmed = rulesByPackage.containsKey(blockedPkg) || packageToBundleId.containsKey(blockedPkg)
        if (!stillArmed) {
            cancelPendingEviction()
            lockOverlayController.dismiss()
            _isOverlayShowing.value = false
        }
    }

    private fun resolveCachedTarget(packageName: String): EnforcementTarget? {
        val bundleId = packageToBundleId[packageName]
        if (bundleId != null) {
            val bundleWithMembers = bundlesById[bundleId]
            if (bundleWithMembers != null && bundleWithMembers.bundle.isEnabled) {
                val memberName = bundleWithMembers.members
                    .firstOrNull { it.packageName == packageName }
                    ?.appName ?: packageName
                return EnforcementTarget.Bundled(
                    bundleWithMembers = bundleWithMembers,
                    packageName = packageName,
                    appName = memberName
                )
            }
        }
        val rule = rulesByPackage[packageName]
        if (rule != null && rule.isEnabled) {
            return EnforcementTarget.Standalone(rule)
        }
        return null
    }

    private suspend fun resolveTargetFromCacheOrDb(packageName: String): EnforcementTarget? {
        resolveCachedTarget(packageName)?.let { return it }
        val app = application as? CadenceApplication ?: return null
        val repo = app.repository

        val bundleWithMembers = repo.getBundleByPackage(packageName)
        if (bundleWithMembers != null && bundleWithMembers.bundle.isEnabled) {
            bundlesById[bundleWithMembers.bundle.id] = bundleWithMembers
            bundleWithMembers.members.forEach { m ->
                packageToBundleId[m.packageName] = bundleWithMembers.bundle.id
            }
            val memberName = bundleWithMembers.members
                .firstOrNull { it.packageName == packageName }
                ?.appName ?: packageName
            return EnforcementTarget.Bundled(
                bundleWithMembers = bundleWithMembers,
                packageName = packageName,
                appName = memberName
            )
        }

        val rule = repo.getRuleByPackage(packageName)
        if (rule != null && rule.isEnabled) {
            rulesByPackage[rule.packageName] = rule
            return EnforcementTarget.Standalone(rule)
        }
        return null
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

        val cachedTarget = resolveCachedTarget(resolvedPkg)
        val emergencyState = ImpulseAnalyticsEngine.evaluateEmergencyPass(
            pass = emergencyPassesByPackage[resolvedPkg],
            enabled = cachedSettings.emergencyPassEnabled,
            nowEpochMs = now
        )
        val hasActiveEmergency = emergencyState is EmergencyPassState.Active

        // Throttle high-frequency content events unless the package is currently armed & locked (and not on emergency pass)
        if (type == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) {
            val isLockedNow = cachedTarget != null && !hasActiveEmergency &&
                QuotaEvaluationEngine.evaluate(
                    rule = cachedTarget.toSnapshot(),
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

        // Fast-path synchronous <1ms interception when an armed chain/bundle is LOCKED and no emergency pass is active
        if (cachedTarget != null && cachedTarget.isEnabled && !hasActiveEmergency) {
            val quickEval = QuotaEvaluationEngine.evaluate(
                rule = cachedTarget.toSnapshot(),
                nowEpochMs = now,
                globalAlerts = cachedSettings.globalAlerts
            )
            if (quickEval.status == QuotaStatus.LOCKED) {
                showHardLockShieldImmediately(
                    target = cachedTarget,
                    windowEndEpochMs = quickEval.windowEndEpochMs
                        ?: (now + cachedTarget.windowHours * QuotaEvaluationEngine.MILLIS_PER_HOUR),
                    usedSeconds = quickEval.usedSeconds,
                    nowEpochMs = now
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
        cancelPendingEviction()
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

    internal fun resolveActiveFullScreenPackage(event: AccessibilityEvent?): String? {
        val displayMetrics = resources.displayMetrics
        val minFullWidth = (displayMetrics.widthPixels * 0.85f).toInt()
        val minFullHeight = (displayMetrics.heightPixels * 0.70f).toInt()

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

        val rootNode = runCatching { rootInActiveWindow }.getOrNull()
        val rootPkg = rootNode?.packageName?.toString()
        if (!rootPkg.isNullOrBlank() && !isIgnoredTransientPackage(rootPkg)) {
            if (event != null &&
                event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
                !event.isFullScreen &&
                event.packageName?.toString() == rootPkg
            ) {
                return null
            }
            return rootPkg
        }

        val eventPkg = event?.packageName?.toString()?.takeIf { it.isNotBlank() }
        if (eventPkg != null) {
            if (isIgnoredTransientPackage(eventPkg)) return null
            if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && !event.isFullScreen) {
                return null
            }
            return eventPkg
        }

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

            val target = resolveTargetFromCacheOrDb(packageName)
            if (target == null || !target.isEnabled) {
                _activeForegroundPackage.value = null
                return
            }

            val settings = cachedSettings
            val evaluation = QuotaEvaluationEngine.evaluate(
                rule = target.toSnapshot(),
                nowEpochMs = nowEpochMs,
                globalAlerts = settings.globalAlerts
            )

            // Check per-app Emergency Pass state (single-app scope even inside bundles)
            val pass = emergencyPassesByPackage[packageName] ?: repo.getEmergencyPass(packageName)?.also {
                emergencyPassesByPackage[packageName] = it
            }
            val emergencyState = ImpulseAnalyticsEngine.evaluateEmergencyPass(
                pass = pass,
                enabled = settings.emergencyPassEnabled,
                nowEpochMs = nowEpochMs
            )

            if (evaluation.status == QuotaStatus.LOCKED) {
                if (emergencyState is EmergencyPassState.Active) {
                    if (trackedPackage != packageName || !trackedIsEmergency || tickerJob?.isActive != true) {
                        startActiveTrackingLocked(
                            target = target,
                            initialRemainingSeconds = emergencyState.remainingSeconds,
                            isEmergencyMode = true,
                            nowEpochMs = nowEpochMs
                        )
                    }
                    return
                }

                enforceHardBlockLocked(
                    target = target,
                    windowEndEpochMs = evaluation.windowEndEpochMs
                        ?: (nowEpochMs + target.windowHours * QuotaEvaluationEngine.MILLIS_PER_HOUR),
                    usedSeconds = evaluation.usedSeconds,
                    nowEpochMs = nowEpochMs
                )
                return
            }

            // If READY (first open or previous fixed Y-hour window expired), anchor the new cycle now
            if (evaluation.status == QuotaStatus.READY) {
                when (target) {
                    is EnforcementTarget.Standalone -> {
                        val updated = target.rule.copy(
                            windowStartEpochMs = nowEpochMs,
                            usedSecondsInWindow = 0L,
                            firedAlertsMask = 0
                        )
                        rulesByPackage[updated.packageName] = updated
                        repo.updateWindowProgress(
                            packageName = updated.packageName,
                            windowStartEpochMs = nowEpochMs,
                            usedSecondsInWindow = 0L,
                            firedAlertsMask = 0
                        )
                    }

                    is EnforcementTarget.Bundled -> {
                        val updatedBundle = target.bundleWithMembers.bundle.copy(
                            windowStartEpochMs = nowEpochMs,
                            usedSecondsInWindow = 0L,
                            firedAlertsMask = 0
                        )
                        bundlesById[updatedBundle.id] = target.bundleWithMembers.copy(bundle = updatedBundle)
                        repo.updateBundleWindowProgress(
                            bundleId = updatedBundle.id,
                            windowStartEpochMs = nowEpochMs,
                            usedSecondsInWindow = 0L,
                            firedAlertsMask = 0
                        )
                    }
                }
            }

            if (trackedPackage != packageName || trackedIsEmergency || tickerJob?.isActive != true) {
                startActiveTrackingLocked(
                    target = target,
                    initialRemainingSeconds = evaluation.remainingSeconds,
                    isEmergencyMode = false,
                    nowEpochMs = nowEpochMs
                )
            }
        }
    }

    private fun startActiveTrackingLocked(
        target: EnforcementTarget,
        initialRemainingSeconds: Long,
        isEmergencyMode: Boolean,
        nowEpochMs: Long
    ) {
        trackedPackage = target.packageName
        trackedAppName = target.appName
        trackedIsEmergency = isEmergencyMode
        sessionStartEpochMs = nowEpochMs
        sessionAccumulatedSeconds = 0L
        _activeForegroundPackage.value = target.packageName

        UsageMonitorForegroundService.startOrUpdate(
            context = this,
            appName = target.appName,
            remainingSeconds = initialRemainingSeconds,
            windowHours = target.windowHours,
            isEmergencyPass = isEmergencyMode,
            bundleName = target.bundleName
        )

        tickerJob?.cancel()
        tickerJob = serviceScope.launch {
            while (isActive) {
                delay(1_000L)
                tickTrackedApp(target.packageName, clock())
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

            val livePkg = resolveActiveFullScreenPackage(event = null)
            if (!livePkg.isNullOrBlank() && livePkg != expectedPackage) {
                stopActiveTrackingLocked(flushSession = true)
                return
            }

            val latestTarget = resolveTargetFromCacheOrDb(expectedPackage)
            if (latestTarget == null || !latestTarget.isEnabled) {
                stopActiveTrackingLocked(flushSession = true)
                return
            }

            val settings = cachedSettings

            // ── Emergency Pass Countdown Branch ─────────────────────────────
            if (trackedIsEmergency) {
                val pass = emergencyPassesByPackage[expectedPackage] ?: repo.getEmergencyPass(expectedPackage)
                val emergencyState = ImpulseAnalyticsEngine.evaluateEmergencyPass(
                    pass = pass,
                    enabled = settings.emergencyPassEnabled,
                    nowEpochMs = nowEpochMs
                )

                sessionAccumulatedSeconds += 1L
                if (sessionAccumulatedSeconds >= 60L) {
                    repo.recordUsageSession(
                        packageName = latestTarget.packageName,
                        appName = latestTarget.appName,
                        startEpochMs = sessionStartEpochMs,
                        endEpochMs = nowEpochMs,
                        durationSeconds = sessionAccumulatedSeconds
                    )
                    sessionStartEpochMs = nowEpochMs
                    sessionAccumulatedSeconds = 0L
                }

                if (emergencyState is EmergencyPassState.Active) {
                    UsageMonitorForegroundService.startOrUpdate(
                        context = this,
                        appName = latestTarget.appName,
                        remainingSeconds = emergencyState.remainingSeconds,
                        windowHours = latestTarget.windowHours,
                        isEmergencyPass = true,
                        bundleName = latestTarget.bundleName
                    )
                } else {
                    // Emergency pass expired — re-evaluate main quota and re-lock if still locked!
                    stopActiveTrackingLocked(flushSession = true)
                    val eval = QuotaEvaluationEngine.evaluate(
                        rule = latestTarget.toSnapshot(),
                        nowEpochMs = nowEpochMs,
                        globalAlerts = settings.globalAlerts
                    )
                    if (eval.status == QuotaStatus.LOCKED) {
                        enforceHardBlockLocked(
                            target = latestTarget,
                            windowEndEpochMs = eval.windowEndEpochMs
                                ?: (nowEpochMs + latestTarget.windowHours * QuotaEvaluationEngine.MILLIS_PER_HOUR),
                            usedSeconds = eval.usedSeconds,
                            nowEpochMs = nowEpochMs
                        )
                    }
                }
                return
            }

            // ── Standard Standalone / Bundled Shared-Pool Countdown Branch ──
            val tick = QuotaEvaluationEngine.advanceActiveUsage(
                rule = latestTarget.toSnapshot(),
                deltaSeconds = 1L,
                nowEpochMs = nowEpochMs,
                globalAlerts = settings.globalAlerts
            )

            sessionAccumulatedSeconds += 1L

            val updatedTarget: EnforcementTarget = when (latestTarget) {
                is EnforcementTarget.Standalone -> {
                    val updatedRule = latestTarget.rule.copy(
                        windowStartEpochMs = tick.newWindowStartEpochMs,
                        usedSecondsInWindow = tick.newUsedSeconds,
                        firedAlertsMask = tick.newFiredAlertsMask
                    )
                    rulesByPackage[expectedPackage] = updatedRule
                    repo.updateWindowProgress(
                        packageName = updatedRule.packageName,
                        windowStartEpochMs = tick.newWindowStartEpochMs,
                        usedSecondsInWindow = tick.newUsedSeconds,
                        firedAlertsMask = tick.newFiredAlertsMask
                    )
                    EnforcementTarget.Standalone(updatedRule)
                }

                is EnforcementTarget.Bundled -> {
                    val updatedBundle = latestTarget.bundleWithMembers.bundle.copy(
                        windowStartEpochMs = tick.newWindowStartEpochMs,
                        usedSecondsInWindow = tick.newUsedSeconds,
                        firedAlertsMask = tick.newFiredAlertsMask
                    )
                    val updatedWithMembers = latestTarget.bundleWithMembers.copy(bundle = updatedBundle)
                    bundlesById[updatedBundle.id] = updatedWithMembers
                    repo.updateBundleWindowProgress(
                        bundleId = updatedBundle.id,
                        windowStartEpochMs = tick.newWindowStartEpochMs,
                        usedSecondsInWindow = tick.newUsedSeconds,
                        firedAlertsMask = tick.newFiredAlertsMask
                    )
                    latestTarget.copy(bundleWithMembers = updatedWithMembers)
                }
            }

            if (sessionAccumulatedSeconds >= 60L) {
                repo.recordUsageSession(
                    packageName = latestTarget.packageName,
                    appName = latestTarget.appName,
                    startEpochMs = sessionStartEpochMs,
                    endEpochMs = nowEpochMs,
                    durationSeconds = sessionAccumulatedSeconds
                )
                sessionStartEpochMs = nowEpochMs
                sessionAccumulatedSeconds = 0L
            }

            val alertDisplayName = if (!latestTarget.bundleName.isNullOrBlank()) {
                "${latestTarget.bundleName} (${latestTarget.appName})"
            } else {
                latestTarget.appName
            }
            for (alert in tick.triggeredAlerts) {
                app.notificationManager.postWarningAlert(
                    packageName = latestTarget.packageName,
                    appName = alertDisplayName,
                    thresholdMinutes = alert.thresholdMinutes,
                    remainingSeconds = alert.remainingSeconds,
                    windowEndEpochMs = tick.evaluation.windowEndEpochMs
                )
            }

            if (tick.evaluation.status == QuotaStatus.LOCKED) {
                stopActiveTrackingLocked(flushSession = true)
                enforceHardBlockLocked(
                    target = updatedTarget,
                    windowEndEpochMs = tick.evaluation.windowEndEpochMs
                        ?: (nowEpochMs + latestTarget.windowHours * QuotaEvaluationEngine.MILLIS_PER_HOUR),
                    usedSeconds = tick.evaluation.usedSeconds,
                    nowEpochMs = nowEpochMs
                )
            } else {
                UsageMonitorForegroundService.startOrUpdate(
                    context = this,
                    appName = latestTarget.appName,
                    remainingSeconds = tick.evaluation.remainingSeconds,
                    windowHours = latestTarget.windowHours,
                    isEmergencyPass = false,
                    bundleName = latestTarget.bundleName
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

    private fun buildLockShieldPayload(
        target: EnforcementTarget,
        windowEndEpochMs: Long,
        usedSeconds: Long,
        nowEpochMs: Long
    ): LockShieldPayload {
        val settings = cachedSettings
        val pass = emergencyPassesByPackage[target.packageName]
        val emergencyState = ImpulseAnalyticsEngine.evaluateEmergencyPass(
            pass = pass,
            enabled = settings.emergencyPassEnabled,
            nowEpochMs = nowEpochMs
        )
        val streak = ImpulseAnalyticsEngine.computeDisciplineStreak(
            earliestChainEpochMs = earliestChainEpochMs,
            overrides = overridesCache.get(),
            nowEpochMs = nowEpochMs
        )
        val redirects = redirectAppsCache.get()
            .filter { it.packageName != target.packageName }

        return LockShieldPayload(
            packageName = target.packageName,
            appName = target.appName,
            bundleName = target.bundleName,
            whyNote = target.whyNote,
            limitMinutes = target.limitMinutes,
            windowHours = target.windowHours,
            usedSeconds = usedSeconds,
            unlockAtEpochMs = windowEndEpochMs,
            redirectApps = redirects,
            emergencyPassState = emergencyState,
            emergencyDurationMinutes = settings.emergencyDurationMinutes,
            emergencyCooldownHours = settings.emergencyCooldownHours,
            currentDisciplineStreakDays = streak.currentStreakDays
        )
    }

    private fun cancelPendingEviction() {
        pendingEvictHomeRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingEvictHomeRunnable = null
    }

    private fun launchExternalPackage(targetPackage: String) {
        val launchIntent = packageManager.getLaunchIntentForPackage(targetPackage)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        }
        if (launchIntent != null) {
            runCatching { startActivity(launchIntent) }
        }
    }

    private fun showHardLockShieldImmediately(
        target: EnforcementTarget,
        windowEndEpochMs: Long,
        usedSeconds: Long,
        nowEpochMs: Long
    ): Boolean {
        if (!::lockOverlayController.isInitialized) {
            lockOverlayController = AccessibilityLockOverlayController(this) { clock() }
        }
        val payload = buildLockShieldPayload(
            target = target,
            windowEndEpochMs = windowEndEpochMs,
            usedSeconds = usedSeconds,
            nowEpochMs = nowEpochMs
        )
        val shown = lockOverlayController.show(
            payload = payload,
            isDarkTheme = resolveOverlayDarkTheme(),
            onReturnHome = {
                cancelPendingEviction()
                _isOverlayShowing.value = false
                performGlobalAction(GLOBAL_ACTION_HOME)
            },
            onOpenDashboard = {
                cancelPendingEviction()
                _isOverlayShowing.value = false
                val dashboardIntent = Intent(this, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                }
                runCatching { startActivity(dashboardIntent) }
            },
            onLaunchRedirectApp = { redirectPkg ->
                cancelPendingEviction()
                _isOverlayShowing.value = false
                launchExternalPackage(redirectPkg)
            },
            onGrantEmergencyPass = {
                cancelPendingEviction()
                _isOverlayShowing.value = false
                activateEmergencyPassFromShield(target)
            }
        )
        _isOverlayShowing.value = shown
        return shown
    }

    private fun activateEmergencyPassFromShield(target: EnforcementTarget) {
        val app = application as? CadenceApplication ?: return
        val settings = cachedSettings
        val now = clock()
        val durationMin = settings.emergencyDurationMinutes.coerceIn(1, 15)
        val cooldownHrs = settings.emergencyCooldownHours.coerceIn(1, 24)

        // Synchronously update in-memory cache first so the relaunched app is never re-blocked
        val provisionalPass = EmergencyPassEntity(
            packageName = target.packageName,
            activeUntilEpochMs = now + (durationMin * 60_000L),
            cooldownUntilEpochMs = now + (cooldownHrs * QuotaEvaluationEngine.MILLIS_PER_HOUR),
            lastGrantedEpochMs = now,
            lastDurationMinutes = durationMin
        )
        emergencyPassesByPackage[target.packageName] = provisionalPass

        serviceScope.launch {
            app.repository.grantEmergencyPass(
                packageName = target.packageName,
                appName = target.appName,
                bundleName = target.bundleName,
                durationMinutes = durationMin,
                cooldownHours = cooldownHrs,
                nowEpochMs = now
            )
            handleFullScreenPackage(target.packageName, now)
        }

        launchExternalPackage(target.packageName)
    }

    private suspend fun enforceHardBlockLocked(
        target: EnforcementTarget,
        windowEndEpochMs: Long,
        usedSeconds: Long,
        nowEpochMs: Long
    ) {
        val app = application as? CadenceApplication ?: return
        val shouldLog = lastBlockLoggedPackage != target.packageName ||
            (nowEpochMs - lastBlockLoggedAtMs) > 1_500L

        if (shouldLog) {
            lastBlockLoggedPackage = target.packageName
            lastBlockLoggedAtMs = nowEpochMs
            app.repository.recordBlockAttempt(
                packageName = target.packageName,
                appName = target.appName,
                timestampEpochMs = nowEpochMs
            )
        }

        // Step 1 (0ms): Immediately cover the blocked app with our opaque TYPE_ACCESSIBILITY_OVERLAY
        val overlayShown = showHardLockShieldImmediately(
            target = target,
            windowEndEpochMs = windowEndEpochMs,
            usedSeconds = usedSeconds,
            nowEpochMs = nowEpochMs
        )

        // Step 2 (120ms): Evict the blocked app underneath via GLOBAL_ACTION_HOME so it leaves foreground
        if (overlayShown) {
            cancelPendingEviction()
            val evict = Runnable {
                if (lockOverlayController.isShowing) {
                    performGlobalAction(GLOBAL_ACTION_HOME)
                }
            }
            pendingEvictHomeRunnable = evict
            mainHandler.postDelayed(evict, 120L)
        } else {
            performGlobalAction(GLOBAL_ACTION_HOME)
            mainHandler.postDelayed({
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
        trackedIsEmergency = false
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
