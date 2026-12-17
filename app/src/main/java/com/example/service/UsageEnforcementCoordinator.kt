package com.example.service

import android.content.Context
import android.os.PowerManager
import com.example.data.local.AppLimitRuleEntity
import com.example.data.local.CadenceDatabase
import com.example.data.local.ChainBundleWithMembers
import com.example.data.local.DisciplineOverrideEntity
import com.example.data.local.EmergencyPassEntity
import com.example.data.local.RulesBackupSnapshotStore
import com.example.data.preferences.UserSettings
import com.example.data.repository.InstalledAppInfo
import com.example.data.repository.ScreenTimeRepository
import com.example.domain.EmergencyPassState
import com.example.domain.ImpulseAnalyticsEngine
import com.example.domain.QuotaEvaluationEngine
import com.example.domain.QuotaRuleSnapshot
import com.example.domain.QuotaStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

internal sealed interface EnforcementTarget {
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

internal data class EnforcementCacheSnapshot(
    val enabledRulesByPackage: Map<String, AppLimitRuleEntity> = emptyMap(),
    val enabledBundlesById: Map<Long, ChainBundleWithMembers> = emptyMap(),
    val packageToBundleId: Map<String, Long> = emptyMap(),
    val emergencyPassesByPackage: Map<String, EmergencyPassEntity> = emptyMap(),
    val overrides: List<DisciplineOverrideEntity> = emptyList(),
    val redirectApps: List<InstalledAppInfo> = emptyList(),
    val settings: UserSettings = UserSettings(),
    val earliestChainEpochMs: Long? = null
) {
    val armedCount: Int
        get() = enabledRulesByPackage.size + enabledBundlesById.size

    fun isPackageArmed(packageName: String): Boolean =
        enabledRulesByPackage.containsKey(packageName) || packageToBundleId.containsKey(packageName)

    fun resolveTarget(packageName: String): EnforcementTarget? {
        val bundleId = packageToBundleId[packageName]
        if (bundleId != null) {
            val bwm = enabledBundlesById[bundleId]
            if (bwm != null && bwm.bundle.isEnabled) {
                val memberName = bwm.members.firstOrNull { it.packageName == packageName }?.appName ?: packageName
                return EnforcementTarget.Bundled(
                    bundleWithMembers = bwm,
                    packageName = packageName,
                    appName = memberName
                )
            }
        }
        val rule = enabledRulesByPackage[packageName]
        if (rule != null && rule.isEnabled) {
            return EnforcementTarget.Standalone(rule)
        }
        return null
    }
}

data class SelfHealReport(
    val databaseRebuilt: Boolean,
    val restoredFromSnapshot: Boolean,
    val armedRulesCount: Int,
    val fallbackMonitorStarted: Boolean,
    val accessibilityConnected: Boolean
)

/**
 * Shared singleton enforcement & cache coordinator owned by CadenceApplication.
 *
 * Eliminates the single-point-of-failure where a post-update zombie AccessibilityService
 * killed both time tracking and blocking:
 * - Holds an atomic immutable cache updated by resilient retry-on-error Flow collectors.
 * - Continuously writes an atomic JSON snapshot whenever rules/bundles structurally change.
 * - Drives the Standby Fallback Engine (UsageMonitorForegroundService + UsageStatsManager)
 *   whenever Accessibility is unbound after an APK update or OEM kill, and immediately yields
 *   the moment Accessibility reconnects so there is never double-counting.
 */
class UsageEnforcementCoordinator(
    private val context: Context,
    private val repository: ScreenTimeRepository,
    private val notificationManager: CadenceNotificationManager,
    private val snapshotStore: RulesBackupSnapshotStore
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val syncStarted = AtomicBoolean(false)
    private val syncJobs = mutableListOf<Job>()
    private val cacheUpdateLock = Any()

    private val cacheRef = AtomicReference(EnforcementCacheSnapshot())

    internal val currentCache: EnforcementCacheSnapshot
        get() = cacheRef.get()

    private val _armedRuleCount = MutableStateFlow(0)
    val armedRuleCount: StateFlow<Int> = _armedRuleCount.asStateFlow()

    private val _activeForegroundPackage = MutableStateFlow<String?>(null)
    val activeForegroundPackage: StateFlow<String?> = _activeForegroundPackage.asStateFlow()

    private val _lastDetectedPackage = MutableStateFlow<String?>(null)
    val lastDetectedPackage: StateFlow<String?> = _lastDetectedPackage.asStateFlow()

    // Listeners invoked whenever armed rules/bundles change (e.g. Accessibility dismisses overlay if rule disabled)
    @Volatile
    internal var onRulesUpdatedListener: (() -> Unit)? = null

    // ── Fallback Engine State (only active when AccessibilityService is NOT connected) ──
    private val fallbackMutex = Mutex()
    private var fallbackTrackedPackage: String? = null
    private var fallbackTrackedAppName: String? = null
    private var fallbackTrackedIsEmergency: Boolean = false
    private var fallbackSessionStartMs: Long = 0L
    private var fallbackSessionAccumulatedSec: Long = 0L
    private var lastFallbackBlockLogPkg: String? = null
    private var lastFallbackBlockLogMs: Long = 0L

    private var lastStructuralBackupSignature: String? = null

    internal var clock: () -> Long = { System.currentTimeMillis() }

    /**
     * Starts resilient background Flow collectors once per process lifecycle.
     * Any transient SQLite or DataStore error automatically retries with exponential backoff
     * rather than silently killing rule synchronization.
     */
    fun ensureSyncStarted() {
        if (!syncStarted.compareAndSet(false, true)) return
        launchResilientCollectors()
    }

    private fun launchResilientCollectors() {
        synchronized(syncJobs) {
            syncJobs.forEach { it.cancel() }
            syncJobs.clear()

            syncJobs += scope.launch {
                repository.allRules
                    .retryWhen { _, attempt ->
                        delay((500L * (attempt + 1)).coerceAtMost(5_000L))
                        true
                    }
                    .collect { rules ->
                        updateCache { current ->
                            val enabledMap = rules.filter { it.isEnabled }.associateBy { it.packageName }
                            current.copy(
                                enabledRulesByPackage = enabledMap,
                                earliestChainEpochMs = computeEarliestEpoch(enabledMap.values, current.enabledBundlesById.values)
                            )
                        }
                        onRulesUpdatedListener?.invoke()
                        reconcileFallbackServiceIfNeeded()
                    }
            }

            syncJobs += scope.launch {
                repository.allBundles
                    .retryWhen { _, attempt ->
                        delay((500L * (attempt + 1)).coerceAtMost(5_000L))
                        true
                    }
                    .collect { bundles ->
                        updateCache { current ->
                            val enabledBundles = bundles.filter { it.bundle.isEnabled }
                            val bundlesMap = enabledBundles.associateBy { it.bundle.id }
                            val pkgToBundle = buildMap {
                                enabledBundles.forEach { bwm ->
                                    bwm.members.forEach { member ->
                                        put(member.packageName, bwm.bundle.id)
                                    }
                                }
                            }
                            current.copy(
                                enabledBundlesById = bundlesMap,
                                packageToBundleId = pkgToBundle,
                                earliestChainEpochMs = computeEarliestEpoch(current.enabledRulesByPackage.values, bundlesMap.values)
                            )
                        }
                        onRulesUpdatedListener?.invoke()
                        reconcileFallbackServiceIfNeeded()
                    }
            }

            syncJobs += scope.launch {
                repository.allEmergencyPasses
                    .retryWhen { _, attempt ->
                        delay((500L * (attempt + 1)).coerceAtMost(5_000L))
                        true
                    }
                    .collect { passes ->
                        updateCache { current ->
                            current.copy(emergencyPassesByPackage = passes.associateBy { it.packageName })
                        }
                    }
            }

            syncJobs += scope.launch {
                repository.allDisciplineOverrides
                    .retryWhen { _, attempt ->
                        delay((500L * (attempt + 1)).coerceAtMost(5_000L))
                        true
                    }
                    .collect { overrides ->
                        updateCache { current ->
                            current.copy(overrides = overrides)
                        }
                    }
            }

            syncJobs += scope.launch {
                repository.userSettings
                    .retryWhen { _, attempt ->
                        delay((500L * (attempt + 1)).coerceAtMost(5_000L))
                        true
                    }
                    .collect { settings ->
                        val redirects = runCatching {
                            repository.resolveHealthyRedirectApps(settings = settings)
                        }.getOrDefault(emptyList())
                        updateCache { current ->
                            current.copy(settings = settings, redirectApps = redirects)
                        }
                    }
            }

            // Persist atomic JSON backup whenever structural rule/bundle definitions change
            // (deliberately excludes per-second usedSecondsInWindow ticks to avoid excess disk writes)
            syncJobs += scope.launch(Dispatchers.IO) {
                combine(repository.allRules, repository.allBundles) { rules, bundles ->
                    rules to bundles
                }
                    .retryWhen { _, attempt ->
                        delay((1_000L * (attempt + 1)).coerceAtMost(10_000L))
                        true
                    }
                    .distinctUntilChanged { old, new ->
                        structuralSignature(old.first, old.second) == structuralSignature(new.first, new.second)
                    }
                    .collect { (rules, bundles) ->
                        val sig = structuralSignature(rules, bundles)
                        if (rules.isNotEmpty() || bundles.isNotEmpty()) {
                            if (sig != lastStructuralBackupSignature) {
                                lastStructuralBackupSignature = sig
                                snapshotStore.saveSnapshot(rules = rules, bundles = bundles)
                            }
                        }
                    }
            }
        }
    }

    private fun structuralSignature(
        rules: List<AppLimitRuleEntity>,
        bundles: List<ChainBundleWithMembers>
    ): String {
        val rulesSig = rules.joinToString("|") { r ->
            "${r.packageName}:${r.limitMinutes}:${r.windowHours}:${r.isEnabled}:${r.whyNote}:${r.customAlertsEnabled}:${r.customAlert1Minutes}:${r.customAlert2Minutes}:${r.customAlert3Minutes}"
        }
        val bundlesSig = bundles.joinToString("|") { bwm ->
            val b = bwm.bundle
            val members = bwm.members.map { it.packageName }.sorted().joinToString(",")
            "${b.id}:${b.name}:${b.limitMinutes}:${b.windowHours}:${b.isEnabled}:${b.whyNote}:$members"
        }
        return "$rulesSig##$bundlesSig"
    }

    private fun computeEarliestEpoch(
        rules: Collection<AppLimitRuleEntity>,
        bundles: Collection<ChainBundleWithMembers>
    ): Long? {
        val minRule = rules.minOfOrNull { it.createdAtEpochMs }
        val minBundle = bundles.minOfOrNull { it.bundle.createdAtEpochMs }
        return listOfNotNull(minRule, minBundle).minOrNull()
    }

    internal fun updateCache(transform: (EnforcementCacheSnapshot) -> EnforcementCacheSnapshot) {
        synchronized(cacheUpdateLock) {
            val next = transform(cacheRef.get())
            cacheRef.set(next)
            _armedRuleCount.value = next.armedCount
        }
    }

    internal fun updateRuleInCache(updatedRule: AppLimitRuleEntity) {
        updateCache { current ->
            val nextRules = current.enabledRulesByPackage.toMutableMap()
            if (updatedRule.isEnabled) {
                nextRules[updatedRule.packageName] = updatedRule
            } else {
                nextRules.remove(updatedRule.packageName)
            }
            current.copy(
                enabledRulesByPackage = nextRules,
                earliestChainEpochMs = computeEarliestEpoch(nextRules.values, current.enabledBundlesById.values)
            )
        }
    }

    internal fun updateBundleInCache(updatedBundle: ChainBundleWithMembers) {
        updateCache { current ->
            val nextBundles = current.enabledBundlesById.toMutableMap()
            val nextPkgMap = current.packageToBundleId.toMutableMap()
            if (updatedBundle.bundle.isEnabled) {
                nextBundles[updatedBundle.bundle.id] = updatedBundle
                updatedBundle.members.forEach { member ->
                    nextPkgMap[member.packageName] = updatedBundle.bundle.id
                }
            } else {
                nextBundles.remove(updatedBundle.bundle.id)
                updatedBundle.members.forEach { member ->
                    if (nextPkgMap[member.packageName] == updatedBundle.bundle.id) {
                        nextPkgMap.remove(member.packageName)
                    }
                }
            }
            current.copy(
                enabledBundlesById = nextBundles,
                packageToBundleId = nextPkgMap,
                earliestChainEpochMs = computeEarliestEpoch(current.enabledRulesByPackage.values, nextBundles.values)
            )
        }
    }

    internal fun putEmergencyPassInCache(pass: EmergencyPassEntity) {
        updateCache { current ->
            current.copy(
                emergencyPassesByPackage = current.emergencyPassesByPackage + (pass.packageName to pass)
            )
        }
    }

    internal fun applyVoluntaryRuleLock(
        updatedRule: AppLimitRuleEntity,
        expiredEmergencyPass: EmergencyPassEntity?
    ) {
        updateRuleInCache(updatedRule)
        if (expiredEmergencyPass != null) {
            putEmergencyPassInCache(expiredEmergencyPass)
        }
        onRulesUpdatedListener?.invoke()
    }

    internal fun applyVoluntaryBundleLock(
        updatedBundleWithMembers: ChainBundleWithMembers,
        expiredEmergencyPasses: List<EmergencyPassEntity>
    ) {
        updateBundleInCache(updatedBundleWithMembers)
        expiredEmergencyPasses.forEach { putEmergencyPassInCache(it) }
        onRulesUpdatedListener?.invoke()
    }

    internal fun reportDetectedPackage(packageName: String) {
        _lastDetectedPackage.value = packageName
    }

    internal fun reportActiveForegroundPackage(packageName: String?) {
        _activeForegroundPackage.value = packageName
    }

    internal fun resolveCachedTarget(packageName: String): EnforcementTarget? =
        cacheRef.get().resolveTarget(packageName)

    internal suspend fun resolveTargetFromCacheOrDb(packageName: String): EnforcementTarget? {
        resolveCachedTarget(packageName)?.let { return it }

        val bwm = runCatching { repository.getBundleByPackage(packageName) }.getOrNull()
        if (bwm != null && bwm.bundle.isEnabled) {
            updateBundleInCache(bwm)
            val memberName = bwm.members.firstOrNull { it.packageName == packageName }?.appName ?: packageName
            return EnforcementTarget.Bundled(
                bundleWithMembers = bwm,
                packageName = packageName,
                appName = memberName
            )
        }

        val rule = runCatching { repository.getRuleByPackage(packageName) }.getOrNull()
        if (rule != null && rule.isEnabled) {
            updateRuleInCache(rule)
            return EnforcementTarget.Standalone(rule)
        }
        return null
    }

    /**
     * Directly primes all in-memory caches from Room + DataStore so enforcement is armed
     * immediately after an update or restart without waiting for asynchronous Flow emissions.
     */
    suspend fun primeCachesNow() {
        runCatching {
            val rules = repository.getAllRulesOnce()
            val bundles = repository.getAllBundlesOnce()
            val passes = repository.getAllEmergencyPassesOnce()
            val overrides = repository.getAllDisciplineOverridesOnce()
            val settings = repository.getCurrentSettings()
            val redirects = runCatching {
                repository.resolveHealthyRedirectApps(settings = settings)
            }.getOrDefault(emptyList())

            val enabledRules = rules.filter { it.isEnabled }.associateBy { it.packageName }
            val enabledBundlesList = bundles.filter { it.bundle.isEnabled }
            val enabledBundlesMap = enabledBundlesList.associateBy { it.bundle.id }
            val pkgToBundle = buildMap {
                enabledBundlesList.forEach { bwm ->
                    bwm.members.forEach { member ->
                        put(member.packageName, bwm.bundle.id)
                    }
                }
            }

            updateCache {
                EnforcementCacheSnapshot(
                    enabledRulesByPackage = enabledRules,
                    enabledBundlesById = enabledBundlesMap,
                    packageToBundleId = pkgToBundle,
                    emergencyPassesByPackage = passes.associateBy { it.packageName },
                    overrides = overrides,
                    redirectApps = redirects,
                    settings = settings,
                    earliestChainEpochMs = computeEarliestEpoch(enabledRules.values, enabledBundlesMap.values)
                )
            }
        }
    }

    /**
     * Full post-update / startup / manual self-heal routine:
     * 1. Verifies Room DB integrity and rebuilds cleanly if corrupted.
     * 2. Automatically restores saved rules & bundles from JSON snapshot if DB was rebuilt empty.
     * 3. Ensures notification channels exist and primes all in-memory enforcement caches.
     * 4. Restarts resilient sync collectors if needed.
     * 5. Activates the UsageStats Fallback Engine automatically if Accessibility is disconnected
     *    (e.g., HyperOS post-update zombie state) and Usage Access is granted.
     */
    suspend fun performSelfHeal(
        allowStartForegroundService: Boolean = true
    ): SelfHealReport {
        notificationManager.ensureChannels()
        val rebuilt = CadenceDatabase.verifyOrSelfHeal(context)
        val restored = if (rebuilt) {
            runCatching {
                repository.restoreFromSnapshotIfEmpty(snapshotStore)
            }.getOrDefault(false)
        } else {
            false
        }

        ensureSyncStarted()
        primeCachesNow()

        val a11yConnected = AppBlockerAccessibilityService.isServiceConnected.value
        val armedCount = cacheRef.get().armedCount
        var fallbackStarted = false

        if (a11yConnected) {
            stopFallbackTracking(flushSession = true)
            UsageMonitorForegroundService.stopFallbackMonitoring(context)
        } else if (allowStartForegroundService && shouldRunFallbackMonitor()) {
            fallbackStarted = UsageMonitorForegroundService.startFallbackMonitoring(context)
        } else if (armedCount == 0) {
            stopFallbackTracking(flushSession = true)
            UsageMonitorForegroundService.stopFallbackMonitoring(context)
        }

        return SelfHealReport(
            databaseRebuilt = rebuilt,
            restoredFromSnapshot = restored,
            armedRulesCount = armedCount,
            fallbackMonitorStarted = fallbackStarted,
            accessibilityConnected = a11yConnected
        )
    }

    fun shouldRunFallbackMonitor(): Boolean {
        if (AppBlockerAccessibilityService.isServiceConnected.value) return false
        if (!PermissionHealthChecker.isUsageAccessGranted(context)) return false
        return cacheRef.get().armedCount > 0
    }

    fun reconcileFallbackServiceIfNeeded() {
        val a11yConnected = AppBlockerAccessibilityService.isServiceConnected.value
        if (a11yConnected) {
            if (UsageMonitorForegroundService.isFallbackMonitorRunning.value) {
                scope.launch { stopFallbackTracking(flushSession = true) }
                UsageMonitorForegroundService.stopFallbackMonitoring(context)
            }
            return
        }

        if (shouldRunFallbackMonitor()) {
            if (!UsageMonitorForegroundService.isFallbackMonitorRunning.value) {
                UsageMonitorForegroundService.startFallbackMonitoring(context)
            }
        } else if (UsageMonitorForegroundService.isFallbackMonitorRunning.value) {
            scope.launch { stopFallbackTracking(flushSession = true) }
            UsageMonitorForegroundService.stopFallbackMonitoring(context)
        }
    }

    fun onAccessibilityConnected() {
        scope.launch {
            stopFallbackTracking(flushSession = true)
        }
        UsageMonitorForegroundService.stopFallbackMonitoring(context)
    }

    fun onAccessibilityDisconnected() {
        scope.launch {
            primeCachesNow()
            if (shouldRunFallbackMonitor()) {
                UsageMonitorForegroundService.startFallbackMonitoring(context)
            }
        }
    }

    /**
     * Evaluates a 1-second poll tick from the Standby Fallback Engine (UsageMonitorForegroundService).
     * Guarantees zero double-counting by immediately aborting if AccessibilityService is live-connected.
     */
    internal suspend fun processFallbackPoll(
        foregroundPackage: String?,
        isScreenInteractive: Boolean,
        nowEpochMs: Long = clock(),
        onUpdateNotification: (
            appName: String?,
            remainingSeconds: Long?,
            windowHours: Int?,
            isEmergencyPass: Boolean,
            bundleName: String?
        ) -> Unit,
        onHardBlock: (
            target: EnforcementTarget,
            windowEndEpochMs: Long,
            usedSeconds: Long,
            nowEpochMs: Long
        ) -> Unit
    ) {
        fallbackMutex.withLock {
            // Double-counting firewall: immediately yield if AccessibilityService is connected
            if (AppBlockerAccessibilityService.isServiceConnected.value) {
                stopFallbackTrackingLocked(flushSession = true)
                return
            }

            if (!isScreenInteractive) {
                if (fallbackTrackedPackage != null) {
                    stopFallbackTrackingLocked(flushSession = true)
                    onUpdateNotification(null, null, null, false, null)
                }
                return
            }

            if (foregroundPackage.isNullOrBlank()) {
                if (fallbackTrackedPackage != null) {
                    stopFallbackTrackingLocked(flushSession = true)
                    onUpdateNotification(null, null, null, false, null)
                }
                return
            }

            reportDetectedPackage(foregroundPackage)

            if (foregroundPackage == context.packageName) {
                if (fallbackTrackedPackage != null) {
                    stopFallbackTrackingLocked(flushSession = true)
                    onUpdateNotification(null, null, null, false, null)
                }
                return
            }

            if (fallbackTrackedPackage != null && fallbackTrackedPackage != foregroundPackage) {
                stopFallbackTrackingLocked(flushSession = true)
            }

            val target = resolveTargetFromCacheOrDb(foregroundPackage)
            if (target == null || !target.isEnabled) {
                if (fallbackTrackedPackage != null) {
                    stopFallbackTrackingLocked(flushSession = true)
                }
                reportActiveForegroundPackage(null)
                onUpdateNotification(null, null, null, false, null)
                return
            }

            val settings = currentCache.settings
            val pass = currentCache.emergencyPassesByPackage[foregroundPackage]
                ?: runCatching { repository.getEmergencyPass(foregroundPackage) }.getOrNull()?.also {
                    putEmergencyPassInCache(it)
                }
            val emergencyState = ImpulseAnalyticsEngine.evaluateEmergencyPass(
                pass = pass,
                enabled = settings.emergencyPassEnabled,
                nowEpochMs = nowEpochMs
            )

            val currentEval = QuotaEvaluationEngine.evaluate(
                rule = target.toSnapshot(),
                nowEpochMs = nowEpochMs,
                globalAlerts = settings.globalAlerts
            )

            if (currentEval.status == QuotaStatus.LOCKED) {
                if (emergencyState is EmergencyPassState.Active) {
                    if (fallbackTrackedPackage != foregroundPackage || !fallbackTrackedIsEmergency) {
                        fallbackTrackedPackage = target.packageName
                        fallbackTrackedAppName = target.appName
                        fallbackTrackedIsEmergency = true
                        fallbackSessionStartMs = nowEpochMs
                        fallbackSessionAccumulatedSec = 0L
                    }
                    reportActiveForegroundPackage(target.packageName)
                    fallbackSessionAccumulatedSec += 1L
                    if (fallbackSessionAccumulatedSec >= 60L) {
                        repository.recordUsageSession(
                            packageName = target.packageName,
                            appName = target.appName,
                            startEpochMs = fallbackSessionStartMs,
                            endEpochMs = nowEpochMs,
                            durationSeconds = fallbackSessionAccumulatedSec
                        )
                        fallbackSessionStartMs = nowEpochMs
                        fallbackSessionAccumulatedSec = 0L
                    }
                    onUpdateNotification(
                        target.appName,
                        emergencyState.remainingSeconds,
                        target.windowHours,
                        true,
                        target.bundleName
                    )
                    return
                }

                // Locked & no emergency pass: flush tracking, record block attempt (debounced), and hard-block!
                stopFallbackTrackingLocked(flushSession = true)
                val shouldLog = lastFallbackBlockLogPkg != target.packageName ||
                    (nowEpochMs - lastFallbackBlockLogMs) > 2_000L
                if (shouldLog) {
                    lastFallbackBlockLogPkg = target.packageName
                    lastFallbackBlockLogMs = nowEpochMs
                    runCatching {
                        repository.recordBlockAttempt(
                            packageName = target.packageName,
                            appName = target.appName,
                            timestampEpochMs = nowEpochMs
                        )
                    }
                }
                onUpdateNotification(null, null, null, false, null)
                onHardBlock(
                    target,
                    currentEval.windowEndEpochMs
                        ?: (nowEpochMs + target.windowHours * QuotaEvaluationEngine.MILLIS_PER_HOUR),
                    currentEval.usedSeconds,
                    nowEpochMs
                )
                return
            }

            // Active or Ready: initialize tracking session if newly entered
            if (fallbackTrackedPackage != foregroundPackage || fallbackTrackedIsEmergency) {
                fallbackTrackedPackage = target.packageName
                fallbackTrackedAppName = target.appName
                fallbackTrackedIsEmergency = false
                fallbackSessionStartMs = nowEpochMs
                fallbackSessionAccumulatedSec = 0L
            }
            reportActiveForegroundPackage(target.packageName)

            val tick = QuotaEvaluationEngine.advanceActiveUsage(
                rule = target.toSnapshot(),
                deltaSeconds = 1L,
                nowEpochMs = nowEpochMs,
                globalAlerts = settings.globalAlerts
            )

            fallbackSessionAccumulatedSec += 1L

            val updatedTarget: EnforcementTarget = when (target) {
                is EnforcementTarget.Standalone -> {
                    val updatedRule = target.rule.copy(
                        windowStartEpochMs = tick.newWindowStartEpochMs,
                        usedSecondsInWindow = tick.newUsedSeconds,
                        firedAlertsMask = tick.newFiredAlertsMask
                    )
                    updateRuleInCache(updatedRule)
                    repository.updateWindowProgress(
                        packageName = updatedRule.packageName,
                        windowStartEpochMs = tick.newWindowStartEpochMs,
                        usedSecondsInWindow = tick.newUsedSeconds,
                        firedAlertsMask = tick.newFiredAlertsMask
                    )
                    EnforcementTarget.Standalone(updatedRule)
                }

                is EnforcementTarget.Bundled -> {
                    val updatedBundle = target.bundleWithMembers.bundle.copy(
                        windowStartEpochMs = tick.newWindowStartEpochMs,
                        usedSecondsInWindow = tick.newUsedSeconds,
                        firedAlertsMask = tick.newFiredAlertsMask
                    )
                    val updatedWithMembers = target.bundleWithMembers.copy(bundle = updatedBundle)
                    updateBundleInCache(updatedWithMembers)
                    repository.updateBundleWindowProgress(
                        bundleId = updatedBundle.id,
                        windowStartEpochMs = tick.newWindowStartEpochMs,
                        usedSecondsInWindow = tick.newUsedSeconds,
                        firedAlertsMask = tick.newFiredAlertsMask
                    )
                    target.copy(bundleWithMembers = updatedWithMembers)
                }
            }

            if (fallbackSessionAccumulatedSec >= 60L) {
                repository.recordUsageSession(
                    packageName = target.packageName,
                    appName = target.appName,
                    startEpochMs = fallbackSessionStartMs,
                    endEpochMs = nowEpochMs,
                    durationSeconds = fallbackSessionAccumulatedSec
                )
                fallbackSessionStartMs = nowEpochMs
                fallbackSessionAccumulatedSec = 0L
            }

            val alertDisplayName = if (!target.bundleName.isNullOrBlank()) {
                "${target.bundleName} (${target.appName})"
            } else {
                target.appName
            }
            for (alert in tick.triggeredAlerts) {
                notificationManager.postWarningAlert(
                    packageName = target.packageName,
                    appName = alertDisplayName,
                    thresholdMinutes = alert.thresholdMinutes,
                    remainingSeconds = alert.remainingSeconds,
                    windowEndEpochMs = tick.evaluation.windowEndEpochMs
                )
            }

            if (tick.evaluation.status == QuotaStatus.LOCKED) {
                stopFallbackTrackingLocked(flushSession = true)
                lastFallbackBlockLogPkg = updatedTarget.packageName
                lastFallbackBlockLogMs = nowEpochMs
                runCatching {
                    repository.recordBlockAttempt(
                        packageName = updatedTarget.packageName,
                        appName = updatedTarget.appName,
                        timestampEpochMs = nowEpochMs
                    )
                }
                onUpdateNotification(null, null, null, false, null)
                onHardBlock(
                    updatedTarget,
                    tick.evaluation.windowEndEpochMs
                        ?: (nowEpochMs + updatedTarget.windowHours * QuotaEvaluationEngine.MILLIS_PER_HOUR),
                    tick.evaluation.usedSeconds,
                    nowEpochMs
                )
            } else {
                onUpdateNotification(
                    updatedTarget.appName,
                    tick.evaluation.remainingSeconds,
                    updatedTarget.windowHours,
                    false,
                    updatedTarget.bundleName
                )
            }
        }
    }

    suspend fun stopFallbackTracking(flushSession: Boolean) {
        fallbackMutex.withLock {
            stopFallbackTrackingLocked(flushSession)
        }
    }

    private suspend fun stopFallbackTrackingLocked(flushSession: Boolean) {
        val pkg = fallbackTrackedPackage
        val name = fallbackTrackedAppName
        val elapsed = fallbackSessionAccumulatedSec
        val startMs = fallbackSessionStartMs

        fallbackTrackedPackage = null
        fallbackTrackedAppName = null
        fallbackTrackedIsEmergency = false
        fallbackSessionAccumulatedSec = 0L

        if (!AppBlockerAccessibilityService.isServiceConnected.value) {
            reportActiveForegroundPackage(null)
        }

        if (flushSession && pkg != null && name != null && elapsed > 0L) {
            runCatching {
                repository.recordUsageSession(
                    packageName = pkg,
                    appName = name,
                    startEpochMs = startMs,
                    endEpochMs = clock(),
                    durationSeconds = elapsed
                )
            }
        }
    }
}
