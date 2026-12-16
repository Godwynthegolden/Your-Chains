package com.example.service

import android.accessibilityservice.AccessibilityService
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
import androidx.core.content.ContextCompat
import com.example.CadenceApplication
import com.example.MainActivity
import com.example.data.local.EmergencyPassEntity
import com.example.data.preferences.AppThemeMode
import com.example.domain.EmergencyPassState
import com.example.domain.ImpulseAnalyticsEngine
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

class AppBlockerAccessibilityService : AccessibilityService() {

    companion object {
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
    internal var watchdogIntervalMs: Long = 1_200L
    internal var postUnlockRecheckDelaysMs: List<Long> = listOf(250L, 600L)
    internal var usageStatsFallbackOverrideForTest: (() -> String?)? = null

    private val mainHandler = Handler(Looper.getMainLooper())
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val stateMutex = Mutex()

    private var usageEventsTracker: UsageEventsForegroundTracker? = null
    private var armedCountMirrorJob: Job? = null
    private var watchdogJob: Job? = null
    private var screenOnRecheckJob: Job? = null
    private var isScreenReceiverRegistered: Boolean = false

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

    private val coordinator: UsageEnforcementCoordinator?
        get() = (application as? CadenceApplication)?.enforcementCoordinator

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    isScreenInteractive = false
                    screenOnRecheckJob?.cancel()
                    screenOnRecheckJob = null
                    watchdogJob?.cancel()
                    watchdogJob = null
                    cancelPendingEviction()
                    if (::lockOverlayController.isInitialized) {
                        lockOverlayController.dismiss()
                    }
                    _isOverlayShowing.value = false
                    serviceScope.launch {
                        stateMutex.withLock {
                            stopActiveTrackingLocked(flushSession = true)
                        }
                    }
                }

                Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT -> {
                    isScreenInteractive = true
                    startWatchdogIfNeeded()
                    triggerPostUnlockVerification()
                }
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        if (!::lockOverlayController.isInitialized) {
            lockOverlayController = AccessibilityLockOverlayController(this) { clock() }
        }
        if (usageEventsTracker == null) {
            usageEventsTracker = UsageEventsForegroundTracker(this)
        }
        _isServiceConnected.value = true

        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        isScreenInteractive = pm?.isInteractive ?: true

        if (!isScreenReceiverRegistered) {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_USER_PRESENT)
            }
            runCatching {
                ContextCompat.registerReceiver(
                    this,
                    screenReceiver,
                    filter,
                    ContextCompat.RECEIVER_NOT_EXPORTED
                )
                isScreenReceiverRegistered = true
            }
        }

        // Hand off cleanly from any active UsageStats fallback engine so there is zero double-counting
        coordinator?.let { coord ->
            coord.onAccessibilityConnected()
            coord.ensureSyncStarted()
            coord.onRulesUpdatedListener = { dismissOverlayIfUnarmed() }
            armedCountMirrorJob?.cancel()
            armedCountMirrorJob = serviceScope.launch {
                coord.armedRuleCount.collect { count ->
                    _armedRuleCount.value = count
                }
            }
            serviceScope.launch {
                coord.primeCachesNow()
                val currentPkg = resolveActiveFullScreenPackage(event = null)
                if (currentPkg != null) {
                    handleFullScreenPackage(currentPkg, clock())
                }
            }
        }
        startWatchdogIfNeeded()
    }

    internal fun connectForTest() {
        onServiceConnected()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        _isServiceConnected.value = false
        _activeForegroundPackage.value = null
        _isOverlayShowing.value = false
        watchdogJob?.cancel()
        watchdogJob = null
        screenOnRecheckJob?.cancel()
        screenOnRecheckJob = null
        cancelPendingEviction()
        if (::lockOverlayController.isInitialized) {
            lockOverlayController.dismiss()
        }
        coordinator?.let { coord ->
            coord.onRulesUpdatedListener = null
            coord.reportActiveForegroundPackage(null)
            // Flush active tracking synchronously on background scope and spin up fallback monitor
            serviceScope.launch {
                stateMutex.withLock {
                    stopActiveTrackingLocked(flushSession = true)
                }
            }
            coord.onAccessibilityDisconnected()
        }
        return super.onUnbind(intent)
    }

    private fun dismissOverlayIfUnarmed() {
        if (!::lockOverlayController.isInitialized) return
        val blockedPkg = lockOverlayController.currentBlockedPackage ?: return
        val stillArmed = coordinator?.currentCache?.isPackageArmed(blockedPkg) == true
        if (!stillArmed) {
            cancelPendingEviction()
            lockOverlayController.dismiss()
            _isOverlayShowing.value = false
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
        val cache = coordinator?.currentCache ?: EnforcementCacheSnapshot()

        val cachedTarget = cache.resolveTarget(resolvedPkg)
        val emergencyState = ImpulseAnalyticsEngine.evaluateEmergencyPass(
            pass = cache.emergencyPassesByPackage[resolvedPkg],
            enabled = cache.settings.emergencyPassEnabled,
            nowEpochMs = now
        )
        val hasActiveEmergency = emergencyState is EmergencyPassState.Active

        // Throttle high-frequency content events unless the package is currently armed & locked (and not on emergency pass)
        if (type == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) {
            val isLockedNow = cachedTarget != null && !hasActiveEmergency &&
                QuotaEvaluationEngine.evaluate(
                    rule = cachedTarget.toSnapshot(),
                    nowEpochMs = now,
                    globalAlerts = cache.settings.globalAlerts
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
                globalAlerts = cache.settings.globalAlerts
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
        val wasConnected = _isServiceConnected.value
        _isServiceConnected.value = false
        _activeForegroundPackage.value = null
        _isOverlayShowing.value = false
        watchdogJob?.cancel()
        watchdogJob = null
        screenOnRecheckJob?.cancel()
        screenOnRecheckJob = null
        cancelPendingEviction()
        if (::lockOverlayController.isInitialized) {
            lockOverlayController.dismiss()
        }
        if (isScreenReceiverRegistered) {
            runCatching { unregisterReceiver(screenReceiver) }
            isScreenReceiverRegistered = false
        }
        coordinator?.let { coord ->
            coord.onRulesUpdatedListener = null
            coord.reportActiveForegroundPackage(null)
            if (wasConnected) {
                coord.onAccessibilityDisconnected()
            }
        }
        UsageMonitorForegroundService.stopMonitoring(this)
        serviceScope.cancel()
        super.onDestroy()
    }

    internal fun triggerPostUnlockVerification() {
        screenOnRecheckJob?.cancel()
        screenOnRecheckJob = serviceScope.launch {
            verifyForegroundAndEnforceOnce()
            for (delayMs in postUnlockRecheckDelaysMs) {
                if (delayMs > 0L) delay(delayMs)
                if (!isActive || !isScreenInteractive || !_isServiceConnected.value) break
                verifyForegroundAndEnforceOnce()
            }
        }
    }

    private fun startWatchdogIfNeeded() {
        if (watchdogJob?.isActive == true) return
        watchdogJob = serviceScope.launch {
            while (isActive) {
                delay(watchdogIntervalMs)
                if (!_isServiceConnected.value) break
                val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
                val interactive = pm?.isInteractive ?: isScreenInteractive
                isScreenInteractive = interactive
                if (!interactive) continue
                val armed = coordinator?.currentCache?.armedCount ?: 0
                if (armed <= 0 && trackedPackage == null) continue
                verifyForegroundAndEnforceOnce()
            }
        }
    }

    internal suspend fun verifyForegroundAndEnforceOnce() {
        val pkg = resolveActiveFullScreenPackage(event = null) ?: return
        val coord = coordinator ?: return
        val now = clock()

        if (pkg == this.packageName) {
            if (trackedPackage != null) {
                handleFullScreenPackage(pkg, now)
            }
            return
        }

        val target = coord.resolveTargetFromCacheOrDb(pkg)
        if (target == null || !target.isEnabled) {
            if (trackedPackage != null && trackedPackage != pkg) {
                handleFullScreenPackage(pkg, now)
            }
            return
        }

        val cache = coord.currentCache
        val eval = QuotaEvaluationEngine.evaluate(
            rule = target.toSnapshot(),
            nowEpochMs = now,
            globalAlerts = cache.settings.globalAlerts
        )
        val pass = cache.emergencyPassesByPackage[pkg]
        val hasActiveEmergency = ImpulseAnalyticsEngine.evaluateEmergencyPass(
            pass = pass,
            enabled = cache.settings.emergencyPassEnabled,
            nowEpochMs = now
        ) is EmergencyPassState.Active

        val isLockedMissingShield = eval.status == QuotaStatus.LOCKED &&
            !hasActiveEmergency &&
            (!::lockOverlayController.isInitialized ||
                !lockOverlayController.isShowing ||
                lockOverlayController.currentBlockedPackage != pkg)

        if (trackedPackage != pkg || isLockedMissingShield) {
            handleFullScreenPackage(pkg, now)
        }
    }

    internal fun isIgnoredTransientPackage(packageName: String): Boolean {
        val tracker = usageEventsTracker ?: UsageEventsForegroundTracker(this).also {
            usageEventsTracker = it
        }
        return tracker.isIgnoredTransientPackage(packageName, clock())
    }

    internal fun resolveActiveFullScreenPackage(event: AccessibilityEvent?): String? {
        val displayMetrics = resources.displayMetrics
        val minSubstantialWidth = (displayMetrics.widthPixels * 0.50f).toInt()
        val minSubstantialHeight = (displayMetrics.heightPixels * 0.40f).toInt()

        val interactiveWindows = runCatching { windows }.getOrNull().orEmpty()
        var sawOnlySmallPipWindowForEventPkg = false

        if (interactiveWindows.isNotEmpty()) {
            data class WindowCandidate(
                val pkg: String,
                val isSubstantial: Boolean,
                val isFocusedOrActive: Boolean,
                val area: Long
            )

            val candidateWindows = interactiveWindows
                .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
                .mapNotNull { window ->
                    val pkg = runCatching { window.root?.packageName?.toString() }.getOrNull()
                    if (pkg.isNullOrBlank() || isIgnoredTransientPackage(pkg)) {
                        null
                    } else {
                        val rect = Rect()
                        window.getBoundsInScreen(rect)
                        val width = rect.width().coerceAtLeast(0)
                        val height = rect.height().coerceAtLeast(0)
                        val isSubstantial = width >= minSubstantialWidth && height >= minSubstantialHeight
                        WindowCandidate(
                            pkg = pkg,
                            isSubstantial = isSubstantial,
                            isFocusedOrActive = window.isFocused || window.isActive,
                            area = width.toLong() * height.toLong()
                        )
                    }
                }

            val bestSubstantial = candidateWindows
                .filter { it.isSubstantial }
                .sortedWith(
                    compareByDescending<WindowCandidate> { it.isFocusedOrActive }
                        .thenByDescending { it.area }
                )
                .firstOrNull()

            if (bestSubstantial != null) {
                return bestSubstantial.pkg
            }

            val eventPkgName = event?.packageName?.toString()
            if (!eventPkgName.isNullOrBlank()) {
                sawOnlySmallPipWindowForEventPkg = candidateWindows.any {
                    it.pkg == eventPkgName && !it.isSubstantial
                }
            }
        }

        val rootNode = runCatching { rootInActiveWindow }.getOrNull()
        val rootPkg = rootNode?.packageName?.toString()
        if (!rootPkg.isNullOrBlank() && !isIgnoredTransientPackage(rootPkg)) {
            val isSmallPipForRoot = sawOnlySmallPipWindowForEventPkg &&
                event?.packageName?.toString() == rootPkg
            if (!isSmallPipForRoot) {
                return rootPkg
            }
        }

        val eventPkg = event?.packageName?.toString()?.takeIf { it.isNotBlank() }
        if (eventPkg != null && !isIgnoredTransientPackage(eventPkg)) {
            val isNonFullscreenStateChange =
                event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && !event.isFullScreen
            if (!isNonFullscreenStateChange) {
                return eventPkg
            }
        }

        return queryForegroundFromUsageStats()
    }

    private fun queryForegroundFromUsageStats(): String? {
        usageStatsFallbackOverrideForTest?.let { override ->
            return override.invoke()?.takeUnless { isIgnoredTransientPackage(it) }
        }
        val tracker = usageEventsTracker ?: UsageEventsForegroundTracker(this).also {
            usageEventsTracker = it
        }
        return tracker.pollCurrentForegroundPackage(clock())
    }

    internal suspend fun handleFullScreenPackage(packageName: String, nowEpochMs: Long = clock()) {
        if (isIgnoredTransientPackage(packageName)) return
        val app = application as? CadenceApplication ?: return
        val repo = app.repository
        val coord = app.enforcementCoordinator

        _lastDetectedPackage.value = packageName
        coord.reportDetectedPackage(packageName)

        stateMutex.withLock {
            if (packageName == this.packageName) {
                stopActiveTrackingLocked(flushSession = true)
                return
            }

            if (trackedPackage != null && trackedPackage != packageName) {
                stopActiveTrackingLocked(flushSession = true)
            }

            val target = coord.resolveTargetFromCacheOrDb(packageName)
            if (target == null || !target.isEnabled) {
                _activeForegroundPackage.value = null
                coord.reportActiveForegroundPackage(null)
                return
            }

            val cache = coord.currentCache
            val settings = cache.settings
            val evaluation = QuotaEvaluationEngine.evaluate(
                rule = target.toSnapshot(),
                nowEpochMs = nowEpochMs,
                globalAlerts = settings.globalAlerts
            )

            // Check per-app Emergency Pass state (single-app scope even inside bundles)
            val pass = cache.emergencyPassesByPackage[packageName] ?: repo.getEmergencyPass(packageName)?.also {
                coord.putEmergencyPassInCache(it)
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
                        coord.updateRuleInCache(updated)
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
                        coord.updateBundleInCache(target.bundleWithMembers.copy(bundle = updatedBundle))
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
        coordinator?.reportActiveForegroundPackage(target.packageName)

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
        val coord = app.enforcementCoordinator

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

            val latestTarget = coord.resolveTargetFromCacheOrDb(expectedPackage)
            if (latestTarget == null || !latestTarget.isEnabled) {
                stopActiveTrackingLocked(flushSession = true)
                return
            }

            val cache = coord.currentCache
            val settings = cache.settings

            // ── Emergency Pass Countdown Branch ─────────────────────────────
            if (trackedIsEmergency) {
                val pass = cache.emergencyPassesByPackage[expectedPackage] ?: repo.getEmergencyPass(expectedPackage)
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
                    coord.updateRuleInCache(updatedRule)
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
                    coord.updateBundleInCache(updatedWithMembers)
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
        val mode = coordinator?.currentCache?.settings?.themeMode ?: AppThemeMode.SYSTEM
        return when (mode) {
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
        val cache = coordinator?.currentCache ?: EnforcementCacheSnapshot()
        val settings = cache.settings
        val pass = cache.emergencyPassesByPackage[target.packageName]
        val emergencyState = ImpulseAnalyticsEngine.evaluateEmergencyPass(
            pass = pass,
            enabled = settings.emergencyPassEnabled,
            nowEpochMs = nowEpochMs
        )
        val streak = ImpulseAnalyticsEngine.computeDisciplineStreak(
            earliestChainEpochMs = cache.earliestChainEpochMs,
            overrides = cache.overrides,
            nowEpochMs = nowEpochMs
        )
        val redirects = cache.redirectApps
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
        nowEpochMs: Long,
        onAttachmentResult: ((Boolean) -> Unit)? = null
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
        return lockOverlayController.show(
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
            },
            onResult = { attached ->
                _isOverlayShowing.value = attached
                onAttachmentResult?.invoke(attached)
            }
        )
    }

    private fun activateEmergencyPassFromShield(target: EnforcementTarget) {
        val app = application as? CadenceApplication ?: return
        val coord = app.enforcementCoordinator
        val settings = coord.currentCache.settings
        val now = clock()
        val durationMin = settings.emergencyDurationMinutes.coerceIn(1, 15)
        val cooldownHrs = settings.emergencyCooldownHours.coerceIn(1, 24)

        val provisionalPass = EmergencyPassEntity(
            packageName = target.packageName,
            activeUntilEpochMs = now + (durationMin * 60_000L),
            cooldownUntilEpochMs = now + (cooldownHrs * QuotaEvaluationEngine.MILLIS_PER_HOUR),
            lastGrantedEpochMs = now,
            lastDurationMinutes = durationMin
        )
        coord.putEmergencyPassInCache(provisionalPass)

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

    private fun launchBlockedActivityFallback(
        target: EnforcementTarget,
        windowEndEpochMs: Long,
        usedSeconds: Long
    ) {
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

    private suspend fun enforceHardBlockLocked(
        target: EnforcementTarget,
        windowEndEpochMs: Long,
        usedSeconds: Long,
        nowEpochMs: Long
    ) {
        val app = application as? CadenceApplication ?: return

        // Step 1 (0ms): Immediately cover the blocked app with our TYPE_ACCESSIBILITY_OVERLAY
        // and verify actual main-thread WindowManager attachment via callback
        showHardLockShieldImmediately(
            target = target,
            windowEndEpochMs = windowEndEpochMs,
            usedSeconds = usedSeconds,
            nowEpochMs = nowEpochMs
        ) { attached ->
            if (attached) {
                // Step 2a (120ms): Evict the blocked app underneath via GLOBAL_ACTION_HOME
                // Do not cancel & reschedule an already-pending eviction if rapid events arrive
                if (pendingEvictHomeRunnable == null) {
                    val evict = Runnable {
                        pendingEvictHomeRunnable = null
                        if (lockOverlayController.isShowing) {
                            performGlobalAction(GLOBAL_ACTION_HOME)
                        }
                    }
                    pendingEvictHomeRunnable = evict
                    mainHandler.postDelayed(evict, 120L)
                }
            } else {
                // Step 2b: Overlay failed to attach (e.g. HyperOS/OEM block) -> immediate Home eviction + Activity fallback
                cancelPendingEviction()
                performGlobalAction(GLOBAL_ACTION_HOME)
                val fallbackLaunch = Runnable {
                    pendingEvictHomeRunnable = null
                    launchBlockedActivityFallback(
                        target = target,
                        windowEndEpochMs = windowEndEpochMs,
                        usedSeconds = usedSeconds
                    )
                }
                pendingEvictHomeRunnable = fallbackLaunch
                mainHandler.postDelayed(fallbackLaunch, 140L)
            }
        }

        // Step 3: Persist block attempt after scheduling the shield so DB I/O never delays locking
        val shouldLog = lastBlockLoggedPackage != target.packageName ||
            (nowEpochMs - lastBlockLoggedAtMs) > 1_500L
        if (shouldLog) {
            lastBlockLoggedPackage = target.packageName
            lastBlockLoggedAtMs = nowEpochMs
            runCatching {
                app.repository.recordBlockAttempt(
                    packageName = target.packageName,
                    appName = target.appName,
                    timestampEpochMs = nowEpochMs
                )
            }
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
        coordinator?.reportActiveForegroundPackage(null)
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
