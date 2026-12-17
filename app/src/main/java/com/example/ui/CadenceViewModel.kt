package com.example.ui

import android.app.Application
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.CadenceApplication
import com.example.data.local.AppLimitRuleEntity
import com.example.data.local.BlockAttemptEntity
import com.example.data.local.CadenceDatabase
import com.example.data.local.ChainBundleEntity
import com.example.data.local.ChainBundleWithMembers
import com.example.data.local.DailyUsageAggregate
import com.example.data.local.DatabaseHealthStatus
import com.example.data.local.DisciplineOverrideEntity
import com.example.data.local.EmergencyPassEntity
import com.example.data.local.UsageSessionEntity
import com.example.data.preferences.AppThemeMode
import com.example.data.preferences.UserSettings
import com.example.data.repository.InstalledAppInfo
import com.example.domain.AlertThresholds
import com.example.domain.DisciplineStreakSummary
import com.example.domain.EmergencyPassState
import com.example.domain.ImpulseAnalyticsEngine
import com.example.domain.ImpulseHeatmapSummary
import com.example.domain.QuotaEvaluation
import com.example.domain.QuotaEvaluationEngine
import com.example.domain.QuotaStatus
import com.example.service.AppBlockerAccessibilityService
import com.example.service.PermissionHealthChecker
import com.example.service.ProtectionHealth
import com.example.service.UsageMonitorForegroundService
import com.example.ui.components.AppIconCache
import com.example.ui.components.DailyAllowancePoint
import com.example.ui.components.DayBarPoint
import com.example.ui.components.WeeklyTrendSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@Immutable
data class MonitoredAppCardModel(
    val rule: AppLimitRuleEntity,
    val evaluation: QuotaEvaluation,
    val isLiveInForeground: Boolean,
    val emergencyPassState: EmergencyPassState = EmergencyPassState.Disabled
)

@Immutable
data class MonitoredBundleCardModel(
    val bundleWithMembers: ChainBundleWithMembers,
    val evaluation: QuotaEvaluation,
    val activeMemberAppName: String?,
    val activeEmergencyMemberName: String?,
    val activeEmergencyRemainingSec: Long?
)

@Immutable
sealed interface ActiveChainLedgerItem {
    val stableKey: String
    val evaluation: QuotaEvaluation
    val sortName: String

    @Immutable
    data class Standalone(val model: MonitoredAppCardModel) : ActiveChainLedgerItem {
        override val stableKey: String get() = "app_${model.rule.packageName}"
        override val evaluation: QuotaEvaluation get() = model.evaluation
        override val sortName: String get() = model.rule.appName.lowercase()
    }

    @Immutable
    data class Bundled(val model: MonitoredBundleCardModel) : ActiveChainLedgerItem {
        override val stableKey: String get() = "bundle_${model.bundleWithMembers.bundle.id}"
        override val evaluation: QuotaEvaluation get() = model.evaluation
        override val sortName: String get() = model.bundleWithMembers.bundle.name.lowercase()
    }
}

@Immutable
data class DashboardUiState(
    val health: ProtectionHealth = ProtectionHealth(false, false, false),
    val settings: UserSettings = UserSettings(),
    val monitoredApps: List<MonitoredAppCardModel> = emptyList(),
    val monitoredBundles: List<MonitoredBundleCardModel> = emptyList(),
    val activeChains: List<ActiveChainLedgerItem> = emptyList(),
    val todayUsageSeconds: Long = 0L,
    val todayBlockCount: Int = 0,
    val lockedCount: Int = 0,
    val activeWindowCount: Int = 0,
    val dailyAllowanceSeconds: Long = 0L,
    val weeklyTrend: WeeklyTrendSummary = WeeklyTrendSummary(),
    val disciplineStreak: DisciplineStreakSummary = DisciplineStreakSummary()
)

enum class HistoryRange(val label: String, val days: Int) {
    TODAY("Today", 1),
    WEEK("7 Days", 7),
    MONTH("30 Days", 30)
}

@Immutable
data class AppHistoryBreakdownItem(
    val packageName: String,
    val appName: String,
    val totalSeconds: Long,
    val blockCount: Int,
    val shareFraction: Float
)

@Immutable
data class HistoryUiState(
    val selectedRange: HistoryRange = HistoryRange.WEEK,
    val weeklyBars: List<DayBarPoint> = emptyList(),
    val weeklyTrend: WeeklyTrendSummary = WeeklyTrendSummary(),
    val totalUsageSeconds: Long = 0L,
    val totalBlockCount: Int = 0,
    val averageDailySeconds: Long = 0L,
    val reclaimedSeconds: Long = 0L,
    val reclaimedMinutesPerBlock: Int = 12,
    val heatmap: ImpulseHeatmapSummary = ImpulseHeatmapSummary(),
    val disciplineStreak: DisciplineStreakSummary = DisciplineStreakSummary(),
    val recentOverrides: List<DisciplineOverrideEntity> = emptyList(),
    val appBreakdown: List<AppHistoryBreakdownItem> = emptyList(),
    val recentSessions: List<UsageSessionEntity> = emptyList(),
    val recentBlocks: List<BlockAttemptEntity> = emptyList()
)

@Immutable
sealed interface PinModalRequest {
    data object CreateInitialPin : PinModalRequest
    data class VerifyToProceed(val subtitle: String) : PinModalRequest
    data object ChangeExistingPin : PinModalRequest
}

@Immutable
sealed interface VoluntaryLockTarget {
    val displayName: String
    val limitMinutes: Int
    val windowHours: Int
    val unlockAtEpochMs: Long
    val isReadyState: Boolean

    @Immutable
    data class Standalone(
        val rule: AppLimitRuleEntity,
        override val unlockAtEpochMs: Long,
        override val isReadyState: Boolean
    ) : VoluntaryLockTarget {
        override val displayName: String get() = rule.appName
        override val limitMinutes: Int get() = rule.limitMinutes
        override val windowHours: Int get() = rule.windowHours
    }

    @Immutable
    data class Bundled(
        val bundleWithMembers: ChainBundleWithMembers,
        override val unlockAtEpochMs: Long,
        override val isReadyState: Boolean
    ) : VoluntaryLockTarget {
        override val displayName: String get() = bundleWithMembers.bundle.name
        override val limitMinutes: Int get() = bundleWithMembers.bundle.limitMinutes
        override val windowHours: Int get() = bundleWithMembers.bundle.windowHours
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class CadenceViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as CadenceApplication
    private val repository = app.repository

    private val _permissionHealth = MutableStateFlow(PermissionHealthChecker.checkHealth(application))
    val permissionHealth: StateFlow<ProtectionHealth> = _permissionHealth.asStateFlow()

    val armedRuleCount: StateFlow<Int> = app.enforcementCoordinator.armedRuleCount
    val lastDetectedPackage: StateFlow<String?> = app.enforcementCoordinator.lastDetectedPackage
    val isFallbackMonitorRunning: StateFlow<Boolean> = UsageMonitorForegroundService.isFallbackMonitorRunning
    val databaseHealthStatus: StateFlow<DatabaseHealthStatus> = CadenceDatabase.healthStatus

    private val _installedApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
    val installedApps: StateFlow<List<InstalledAppInfo>> = _installedApps.asStateFlow()

    private val _isLoadingApps = MutableStateFlow(false)
    val isLoadingApps: StateFlow<Boolean> = _isLoadingApps.asStateFlow()

    private val _selectedHistoryRange = MutableStateFlow(HistoryRange.WEEK)

    private val _pinModalRequest = MutableStateFlow<PinModalRequest?>(null)
    val pinModalRequest: StateFlow<PinModalRequest?> = _pinModalRequest.asStateFlow()

    private var pendingUnlockedAction: (() -> Unit)? = null

    private val _snackbarMessages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val snackbarMessages: SharedFlow<String> = _snackbarMessages.asSharedFlow()

    val userSettings: StateFlow<UserSettings> = repository.userSettings.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = UserSettings()
    )

    val resolvedRedirectApps: StateFlow<List<InstalledAppInfo>> = combine(
        repository.userSettings,
        _installedApps
    ) { settings, installed ->
        repository.resolveHealthyRedirectApps(
            settings = settings,
            installedApps = installed
        )
    }.flowOn(Dispatchers.Default).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = emptyList()
    )

    private val sevenDaysAgoMs: Long
        get() = startOfDaysAgo(6)

    private data class DashboardBaseInputs(
        val health: ProtectionHealth,
        val settings: UserSettings,
        val rules: List<AppLimitRuleEntity>,
        val bundles: List<ChainBundleWithMembers>,
        val emergencyPasses: List<EmergencyPassEntity>
    )

    private data class DashboardAnalyticsSnapshot(
        val dailyAllowanceSeconds: Long,
        val weeklyTrend: WeeklyTrendSummary,
        val disciplineStreak: DisciplineStreakSummary
    )

    private data class DashboardLiveCounters(
        val todayUsage: Long,
        val todayBlocks: Int,
        val activePkg: String?
    )

    private val dashboardBaseFlow = combine(
        _permissionHealth,
        repository.userSettings,
        repository.allRules,
        repository.allBundles,
        repository.allEmergencyPasses
    ) { health, settings, rules, bundles, passes ->
        DashboardBaseInputs(health, settings, rules, bundles, passes)
    }

    /**
     * Decoupled from the 1-second ticker so WeeklyTrendSummary and DisciplineStreakSummary
     * stay reference-identical during live countdown ticks and never allocate Calendar/SimpleDateFormat per second.
     */
    private val dashboardAnalyticsFlow = combine(
        repository.allRules,
        repository.allBundles,
        repository.observeDailyTotalsSince(sevenDaysAgoMs),
        repository.allDisciplineOverrides
    ) { rules, bundles, dailyTotals, overrides ->
        val nowMs = System.currentTimeMillis()
        val dailyAllowanceSec = computeDailyIntervalAllowanceSeconds(rules, bundles)
        val weeklyTrend = buildWeeklyTrendSummary(
            dailyTotals = dailyTotals,
            dailyAllowanceSeconds = dailyAllowanceSec,
            nowEpochMs = nowMs
        )
        val earliestChainMs = listOfNotNull(
            rules.minOfOrNull { it.createdAtEpochMs },
            bundles.minOfOrNull { it.bundle.createdAtEpochMs }
        ).minOrNull()
        val streak = ImpulseAnalyticsEngine.computeDisciplineStreak(
            earliestChainEpochMs = earliestChainMs,
            overrides = overrides,
            nowEpochMs = nowMs
        )
        DashboardAnalyticsSnapshot(
            dailyAllowanceSeconds = dailyAllowanceSec,
            weeklyTrend = weeklyTrend,
            disciplineStreak = streak
        )
    }.distinctUntilChanged().flowOn(Dispatchers.Default)

    private val dashboardLiveCountersFlow = combine(
        repository.observeTodayUsageSeconds(),
        repository.observeTodayBlockCount(),
        app.enforcementCoordinator.activeForegroundPackage
    ) { todayUsage, todayBlocks, activePkg ->
        DashboardLiveCounters(todayUsage, todayBlocks, activePkg)
    }.distinctUntilChanged()

    /**
     * Adaptive clock ticker: only ticks every 1s when at least one enabled rule, bundle, or emergency pass
     * actually has an active countdown/cooldown window. Eliminates idle 1-second recomposition storms!
     */
    private val smartClockTicker = combine(
        repository.allRules,
        repository.allBundles,
        repository.allEmergencyPasses
    ) { rules, bundles, passes ->
        val now = System.currentTimeMillis()
        val hasActiveRuleWindow = rules.any { it.isEnabled && it.windowStartEpochMs != null }
        val hasActiveBundleWindow = bundles.any { it.bundle.isEnabled && it.bundle.windowStartEpochMs != null }
        val hasActiveEmergency = passes.any { it.activeUntilEpochMs > now || it.cooldownUntilEpochMs > now }
        hasActiveRuleWindow || hasActiveBundleWindow || hasActiveEmergency
    }.distinctUntilChanged().flatMapLatest { needsLiveTick ->
        flow {
            val intervalMs = if (needsLiveTick) 1_000L else 30_000L
            while (true) {
                emit(System.currentTimeMillis())
                delay(intervalMs)
            }
        }
    }

    val dashboardState: StateFlow<DashboardUiState> = combine(
        dashboardBaseFlow,
        dashboardLiveCountersFlow,
        dashboardAnalyticsFlow,
        smartClockTicker
    ) { base, live, analytics, nowMs ->
        val passesByPkg = base.emergencyPasses.associateBy { it.packageName }

        val standaloneCards = base.rules.map { rule ->
            val evaluation = QuotaEvaluationEngine.evaluate(
                rule = rule.toSnapshot(),
                nowEpochMs = nowMs,
                globalAlerts = base.settings.globalAlerts
            )
            val emergencyState = ImpulseAnalyticsEngine.evaluateEmergencyPass(
                pass = passesByPkg[rule.packageName],
                enabled = base.settings.emergencyPassEnabled,
                nowEpochMs = nowMs
            )
            MonitoredAppCardModel(
                rule = rule,
                evaluation = evaluation,
                isLiveInForeground = live.activePkg == rule.packageName &&
                    (evaluation.status != QuotaStatus.LOCKED || emergencyState is EmergencyPassState.Active),
                emergencyPassState = emergencyState
            )
        }

        val bundleCards = base.bundles.map { bwm ->
            val evaluation = QuotaEvaluationEngine.evaluate(
                rule = bwm.bundle.toSnapshot(),
                nowEpochMs = nowMs,
                globalAlerts = base.settings.globalAlerts
            )
            val activeMember = bwm.members.firstOrNull { it.packageName == live.activePkg }
            val activeEmergencyPair = bwm.members.firstNotNullOfOrNull { member ->
                val state = ImpulseAnalyticsEngine.evaluateEmergencyPass(
                    pass = passesByPkg[member.packageName],
                    enabled = base.settings.emergencyPassEnabled,
                    nowEpochMs = nowMs
                )
                if (state is EmergencyPassState.Active) member to state else null
            }
            MonitoredBundleCardModel(
                bundleWithMembers = bwm,
                evaluation = evaluation,
                activeMemberAppName = if (evaluation.status != QuotaStatus.LOCKED || activeEmergencyPair != null) {
                    activeMember?.appName
                } else {
                    null
                },
                activeEmergencyMemberName = activeEmergencyPair?.first?.appName,
                activeEmergencyRemainingSec = activeEmergencyPair?.second?.remainingSeconds
            )
        }

        val unifiedChains: List<ActiveChainLedgerItem> = (
            standaloneCards.map { ActiveChainLedgerItem.Standalone(it) } +
                bundleCards.map { ActiveChainLedgerItem.Bundled(it) }
            ).sortedWith(
            compareBy<ActiveChainLedgerItem> {
                when (it.evaluation.status) {
                    QuotaStatus.LOCKED -> 0
                    QuotaStatus.WARNING -> 1
                    QuotaStatus.ACTIVE -> 2
                    QuotaStatus.READY -> 3
                    QuotaStatus.PAUSED -> 4
                }
            }.thenBy { it.sortName }
        )

        DashboardUiState(
            health = base.health,
            settings = base.settings,
            monitoredApps = standaloneCards,
            monitoredBundles = bundleCards,
            activeChains = unifiedChains,
            todayUsageSeconds = live.todayUsage,
            todayBlockCount = live.todayBlocks,
            lockedCount = unifiedChains.count { it.evaluation.status == QuotaStatus.LOCKED },
            activeWindowCount = unifiedChains.count {
                it.evaluation.status == QuotaStatus.ACTIVE || it.evaluation.status == QuotaStatus.WARNING
            },
            dailyAllowanceSeconds = analytics.dailyAllowanceSeconds,
            weeklyTrend = analytics.weeklyTrend,
            disciplineStreak = analytics.disciplineStreak
        )
    }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = DashboardUiState(health = _permissionHealth.value)
        )

    private val thirtyDaysAgoMs: Long
        get() = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.DAY_OF_YEAR, -29)
        }.timeInMillis

    private data class HistoryDataInputs(
        val range: HistoryRange,
        val allSessions: List<UsageSessionEntity>,
        val dailyTotals: List<DailyUsageAggregate>,
        val allBlocks: List<BlockAttemptEntity>,
        val overrides: List<DisciplineOverrideEntity>
    )

    private data class HistoryConfigInputs(
        val rules: List<AppLimitRuleEntity>,
        val bundles: List<ChainBundleWithMembers>,
        val settings: UserSettings
    )

    private val historyDataFlow = combine(
        _selectedHistoryRange,
        repository.observeSessionsSince(thirtyDaysAgoMs),
        repository.observeDailyTotalsSince(thirtyDaysAgoMs),
        repository.observeRecentBlockAttempts(thirtyDaysAgoMs),
        repository.allDisciplineOverrides
    ) { range, sessions, totals, blocks, overrides ->
        HistoryDataInputs(range, sessions, totals, blocks, overrides)
    }

    private val historyConfigFlow = combine(
        repository.allRules,
        repository.allBundles,
        repository.userSettings
    ) { rules, bundles, settings ->
        HistoryConfigInputs(rules, bundles, settings)
    }

    val historyState: StateFlow<HistoryUiState> = combine(
        historyDataFlow,
        historyConfigFlow
    ) { data, config ->
        val nowMs = System.currentTimeMillis()
        val startOfRangeMs = startOfDaysAgo(data.range.days - 1)

        val rangeSessions = data.allSessions.filter { it.endEpochMs >= startOfRangeMs }
        val rangeBlocks = data.allBlocks.filter { it.timestampEpochMs >= startOfRangeMs }

        val dailyMap = data.dailyTotals.associate { it.dateKey to it.totalSeconds }
        val dayFmt = SimpleDateFormat("EEE", Locale.getDefault())
        val todayKey = QuotaEvaluationEngine.dateKeyFor(nowMs)
        val weeklyBars = (6 downTo 0).map { offset ->
            val cal = Calendar.getInstance().apply {
                add(Calendar.DAY_OF_YEAR, -offset)
            }
            val key = QuotaEvaluationEngine.dateKeyFor(cal.timeInMillis)
            DayBarPoint(
                dateKey = key,
                dayShortLabel = dayFmt.format(Date(cal.timeInMillis)),
                totalSeconds = dailyMap[key] ?: 0L,
                isToday = key == todayKey
            )
        }

        val dailyAllowanceSec = computeDailyIntervalAllowanceSeconds(config.rules, config.bundles)
        val weeklyTrend = buildWeeklyTrendSummary(
            dailyTotals = data.dailyTotals,
            dailyAllowanceSeconds = dailyAllowanceSec,
            nowEpochMs = nowMs
        )

        val totalUsage = rangeSessions.sumOf { it.durationSeconds }
        val totalBlocks = rangeBlocks.size
        val reclaimedSec = ImpulseAnalyticsEngine.computeTimeReclaimedSeconds(
            blockCount = totalBlocks,
            reclaimedMinutesPerBlock = config.settings.reclaimedMinutesPerBlock
        )
        val heatmap = ImpulseAnalyticsEngine.buildHourlyHeatmap(rangeBlocks)

        val earliestChainMs = listOfNotNull(
            config.rules.minOfOrNull { it.createdAtEpochMs },
            config.bundles.minOfOrNull { it.bundle.createdAtEpochMs }
        ).minOrNull()
        val streak = ImpulseAnalyticsEngine.computeDisciplineStreak(
            earliestChainEpochMs = earliestChainMs,
            overrides = data.overrides,
            nowEpochMs = nowMs
        )

        val usageByApp = rangeSessions.groupBy { it.packageName }
        val blocksByApp = rangeBlocks.groupBy { it.packageName }
        val allPackages = (usageByApp.keys + blocksByApp.keys).distinct()
        val maxAppSec = allPackages.maxOfOrNull { pkg ->
            usageByApp[pkg]?.sumOf { it.durationSeconds } ?: 0L
        }?.coerceAtLeast(1L) ?: 1L

        val breakdown = allPackages.map { pkg ->
            val sessions = usageByApp[pkg].orEmpty()
            val blocks = blocksByApp[pkg].orEmpty()
            val sec = sessions.sumOf { it.durationSeconds }
            val name = sessions.firstOrNull()?.appName ?: blocks.firstOrNull()?.appName ?: pkg
            AppHistoryBreakdownItem(
                packageName = pkg,
                appName = name,
                totalSeconds = sec,
                blockCount = blocks.size,
                shareFraction = (sec.toFloat() / maxAppSec.toFloat()).coerceIn(0f, 1f)
            )
        }.sortedWith(
            compareByDescending<AppHistoryBreakdownItem> { it.totalSeconds }
                .thenByDescending { it.blockCount }
        )

        HistoryUiState(
            selectedRange = data.range,
            weeklyBars = weeklyBars,
            weeklyTrend = weeklyTrend,
            totalUsageSeconds = totalUsage,
            totalBlockCount = totalBlocks,
            averageDailySeconds = totalUsage / data.range.days.coerceAtLeast(1),
            reclaimedSeconds = reclaimedSec,
            reclaimedMinutesPerBlock = config.settings.reclaimedMinutesPerBlock,
            heatmap = heatmap,
            disciplineStreak = streak,
            recentOverrides = data.overrides.take(15),
            appBreakdown = breakdown,
            recentSessions = rangeSessions.take(40),
            recentBlocks = rangeBlocks.take(25)
        )
    }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = HistoryUiState()
        )

    init {
        refreshInstalledApps()
        viewModelScope.launch {
            combine(
                AppBlockerAccessibilityService.isServiceConnected,
                UsageMonitorForegroundService.isFallbackMonitorRunning
            ) { _, _ -> Unit }.collect {
                refreshPermissionHealth()
            }
        }
        // Background prefetch icons for active rules & bundles so Dashboard and History never stall
        viewModelScope.launch {
            combine(repository.allRules, repository.allBundles) { rules, bundles ->
                val rulePkgs = rules.map { it.packageName }
                val bundlePkgs = bundles.flatMap { b -> b.members.map { it.packageName } }
                (rulePkgs + bundlePkgs).distinct()
            }.distinctUntilChanged().collect { pkgs ->
                AppIconCache.prefetch(getApplication(), pkgs)
            }
        }
    }

    fun refreshPermissionHealth() {
        val next = PermissionHealthChecker.checkHealth(getApplication())
        if (_permissionHealth.value != next) {
            _permissionHealth.value = next
        }
    }

    fun ensureEnforcementSynced() {
        viewModelScope.launch {
            app.enforcementCoordinator.reconcileFallbackServiceIfNeeded()
            refreshPermissionHealth()
        }
    }

    fun runEngineSelfHeal(showSnackbar: Boolean = true) {
        viewModelScope.launch {
            val report = app.enforcementCoordinator.performSelfHeal(allowStartForegroundService = true)
            refreshPermissionHealth()
            if (showSnackbar) {
                val message = when {
                    report.restoredFromSnapshot ->
                        "Database auto-healed and restored ${report.armedRulesCount} chains."
                    report.accessibilityConnected ->
                        "Engine verified · ${report.armedRulesCount} chains armed via Accessibility."
                    report.fallbackMonitorStarted || UsageMonitorForegroundService.isFallbackMonitorRunning.value ->
                        "Standby Usage Guard active for ${report.armedRulesCount} chains. Toggle Accessibility for instant shield."
                    else ->
                        "Engine synced (${report.armedRulesCount} chains). Grant Usage Access or reconnect Accessibility."
                }
                _snackbarMessages.tryEmit(message)
            }
        }
    }

    fun refreshInstalledApps() {
        viewModelScope.launch {
            _isLoadingApps.value = true
            val loaded = repository.loadLaunchableInstalledApps()
            _installedApps.value = loaded
            _isLoadingApps.value = false
            // Warm the top 24 installed app icons in the background for instant App Picker scrolling
            AppIconCache.prefetch(getApplication(), loaded.take(24).map { it.packageName })
        }
    }

    fun selectHistoryRange(range: HistoryRange) {
        _selectedHistoryRange.value = range
    }

    fun saveRule(
        packageName: String,
        appName: String,
        limitMinutes: Int,
        windowHours: Int,
        customAlertsEnabled: Boolean,
        customAlert1Minutes: Int,
        customAlert2Minutes: Int,
        customAlert3Minutes: Int,
        whyNote: String = "",
        existingRule: AppLimitRuleEntity? = null
    ) {
        viewModelScope.launch {
            val safeHours = windowHours.coerceIn(1, 24)
            val maxAllowedMinutes = (safeHours * 60 - 1).coerceAtLeast(1)
            val safeLimit = limitMinutes.coerceIn(1, maxAllowedMinutes)
            val trimmedWhy = whyNote.trim()

            val entity = if (existingRule != null) {
                existingRule.copy(
                    limitMinutes = safeLimit,
                    windowHours = safeHours,
                    customAlertsEnabled = customAlertsEnabled,
                    customAlert1Minutes = customAlert1Minutes.coerceIn(0, 180),
                    customAlert2Minutes = customAlert2Minutes.coerceIn(0, 180),
                    customAlert3Minutes = customAlert3Minutes.coerceIn(0, 180),
                    whyNote = trimmedWhy
                )
            } else {
                AppLimitRuleEntity(
                    packageName = packageName,
                    appName = appName,
                    limitMinutes = safeLimit,
                    windowHours = safeHours,
                    isEnabled = true,
                    customAlertsEnabled = customAlertsEnabled,
                    customAlert1Minutes = customAlert1Minutes.coerceIn(0, 180),
                    customAlert2Minutes = customAlert2Minutes.coerceIn(0, 180),
                    customAlert3Minutes = customAlert3Minutes.coerceIn(0, 180),
                    whyNote = trimmedWhy
                )
            }

            repository.saveRule(entity)
            _snackbarMessages.tryEmit(
                if (existingRule == null) {
                    "Limited $appName to ${safeLimit}m per ${safeHours}h"
                } else {
                    "Updated limit for $appName"
                }
            )

            if (existingRule == null && !userSettings.value.isPinConfigured) {
                _pinModalRequest.value = PinModalRequest.CreateInitialPin
            }
        }
    }

    fun toggleRuleEnabled(rule: AppLimitRuleEntity, enabled: Boolean) {
        viewModelScope.launch {
            repository.setRuleEnabled(rule.packageName, enabled)
            _snackbarMessages.tryEmit(
                if (enabled) "Resumed protection for ${rule.appName}"
                else "Paused protection for ${rule.appName}"
            )
        }
    }

    fun deleteRule(rule: AppLimitRuleEntity) {
        viewModelScope.launch {
            repository.deleteRule(rule.packageName)
            _snackbarMessages.tryEmit("Removed limit for ${rule.appName}")
        }
    }

    fun saveBundle(
        name: String,
        members: List<InstalledAppInfo>,
        limitMinutes: Int,
        windowHours: Int,
        customAlertsEnabled: Boolean,
        customAlert1Minutes: Int,
        customAlert2Minutes: Int,
        customAlert3Minutes: Int,
        whyNote: String,
        existingBundle: ChainBundleWithMembers? = null
    ) {
        viewModelScope.launch {
            val cleanName = name.trim().ifEmpty { "Bundled Chain" }
            val safeHours = windowHours.coerceIn(1, 24)
            val maxAllowedMinutes = (safeHours * 60 - 1).coerceAtLeast(1)
            val safeLimit = limitMinutes.coerceIn(1, maxAllowedMinutes)
            val trimmedWhy = whyNote.trim()

            val bundleEntity = if (existingBundle != null) {
                existingBundle.bundle.copy(
                    name = cleanName,
                    limitMinutes = safeLimit,
                    windowHours = safeHours,
                    customAlertsEnabled = customAlertsEnabled,
                    customAlert1Minutes = customAlert1Minutes.coerceIn(0, 180),
                    customAlert2Minutes = customAlert2Minutes.coerceIn(0, 180),
                    customAlert3Minutes = customAlert3Minutes.coerceIn(0, 180),
                    whyNote = trimmedWhy
                )
            } else {
                ChainBundleEntity(
                    name = cleanName,
                    limitMinutes = safeLimit,
                    windowHours = safeHours,
                    isEnabled = true,
                    customAlertsEnabled = customAlertsEnabled,
                    customAlert1Minutes = customAlert1Minutes.coerceIn(0, 180),
                    customAlert2Minutes = customAlert2Minutes.coerceIn(0, 180),
                    customAlert3Minutes = customAlert3Minutes.coerceIn(0, 180),
                    whyNote = trimmedWhy
                )
            }

            repository.saveBundleWithMembers(
                bundle = bundleEntity,
                members = members.map { it.packageName to it.appName }
            )
            _snackbarMessages.tryEmit(
                if (existingBundle == null) {
                    "Forged $cleanName bundle (${members.size} apps · ${safeLimit}m / ${safeHours}h)"
                } else {
                    "Updated $cleanName bundle"
                }
            )

            if (existingBundle == null && !userSettings.value.isPinConfigured) {
                _pinModalRequest.value = PinModalRequest.CreateInitialPin
            }
        }
    }

    fun toggleBundleEnabled(bundle: ChainBundleEntity, enabled: Boolean) {
        viewModelScope.launch {
            repository.setBundleEnabled(bundle.id, enabled)
            _snackbarMessages.tryEmit(
                if (enabled) "Resumed ${bundle.name} bundle"
                else "Paused ${bundle.name} bundle"
            )
        }
    }

    fun deleteBundle(bundle: ChainBundleEntity) {
        viewModelScope.launch {
            repository.deleteBundle(bundle.id)
            _snackbarMessages.tryEmit("Removed ${bundle.name} bundle")
        }
    }

    fun buildVoluntaryLockTarget(
        rule: AppLimitRuleEntity,
        nowEpochMs: Long = System.currentTimeMillis()
    ): VoluntaryLockTarget.Standalone {
        val preview = QuotaEvaluationEngine.exhaustCurrentInterval(
            rule = rule.toSnapshot(),
            nowEpochMs = nowEpochMs,
            globalAlerts = userSettings.value.globalAlerts
        )
        val unlockAt = preview.evaluation.windowEndEpochMs
            ?: (nowEpochMs + rule.windowHours.coerceAtLeast(1) * QuotaEvaluationEngine.MILLIS_PER_HOUR)
        return VoluntaryLockTarget.Standalone(
            rule = rule,
            unlockAtEpochMs = unlockAt,
            isReadyState = preview.windowStartedFresh
        )
    }

    fun buildVoluntaryLockTarget(
        bundleWithMembers: ChainBundleWithMembers,
        nowEpochMs: Long = System.currentTimeMillis()
    ): VoluntaryLockTarget.Bundled {
        val preview = QuotaEvaluationEngine.exhaustCurrentInterval(
            rule = bundleWithMembers.bundle.toSnapshot(),
            nowEpochMs = nowEpochMs,
            globalAlerts = userSettings.value.globalAlerts
        )
        val unlockAt = preview.evaluation.windowEndEpochMs
            ?: (nowEpochMs + bundleWithMembers.bundle.windowHours.coerceAtLeast(1) * QuotaEvaluationEngine.MILLIS_PER_HOUR)
        return VoluntaryLockTarget.Bundled(
            bundleWithMembers = bundleWithMembers,
            unlockAtEpochMs = unlockAt,
            isReadyState = preview.windowStartedFresh
        )
    }

    fun confirmVoluntaryIntervalLock(target: VoluntaryLockTarget) {
        viewModelScope.launch {
            val nowMs = System.currentTimeMillis()
            val alerts = userSettings.value.globalAlerts
            when (target) {
                is VoluntaryLockTarget.Standalone -> {
                    val outcome = repository.exhaustRuleForCurrentInterval(
                        rule = target.rule,
                        globalAlerts = alerts,
                        nowEpochMs = nowMs
                    )
                    app.enforcementCoordinator.applyVoluntaryRuleLock(
                        updatedRule = outcome.updatedRule,
                        expiredEmergencyPass = outcome.expiredEmergencyPass
                    )
                    val unlockStr = QuotaEvaluationEngine.formatTimeOfDay(
                        outcome.tick.evaluation.windowEndEpochMs ?: target.unlockAtEpochMs
                    )
                    _snackbarMessages.tryEmit("${target.displayName} locked until $unlockStr")
                }

                is VoluntaryLockTarget.Bundled -> {
                    val outcome = repository.exhaustBundleForCurrentInterval(
                        bundleWithMembers = target.bundleWithMembers,
                        globalAlerts = alerts,
                        nowEpochMs = nowMs
                    )
                    app.enforcementCoordinator.applyVoluntaryBundleLock(
                        updatedBundleWithMembers = outcome.updatedBundleWithMembers,
                        expiredEmergencyPasses = outcome.expiredEmergencyPasses
                    )
                    val unlockStr = QuotaEvaluationEngine.formatTimeOfDay(
                        outcome.tick.evaluation.windowEndEpochMs ?: target.unlockAtEpochMs
                    )
                    _snackbarMessages.tryEmit("${target.displayName} bundle locked until $unlockStr")
                }
            }
        }
    }

    fun saveGlobalAlerts(alerts: AlertThresholds) {
        viewModelScope.launch {
            repository.updateGlobalAlerts(alerts)
            _snackbarMessages.tryEmit("Saved custom heads-up warning thresholds")
        }
    }

    fun updateThemeMode(mode: AppThemeMode) {
        viewModelScope.launch {
            repository.updateThemeMode(mode)
        }
    }

    fun saveEmergencyPassConfig(
        enabled: Boolean,
        durationMinutes: Int,
        cooldownHours: Int
    ) {
        viewModelScope.launch {
            repository.updateEmergencyPassConfig(enabled, durationMinutes, cooldownHours)
            _snackbarMessages.tryEmit(
                if (enabled) "Emergency pass set to ${durationMinutes}m per ${cooldownHours}h"
                else "Emergency pass disabled"
            )
        }
    }

    fun saveRedirectAppPackages(packages: List<String>) {
        viewModelScope.launch {
            repository.updateRedirectAppPackages(packages)
            _snackbarMessages.tryEmit("Updated 'Instead of This' healthy redirects")
        }
    }

    fun saveReclaimedMinutesPerBlock(minutes: Int) {
        viewModelScope.launch {
            repository.updateReclaimedMinutesPerBlock(minutes)
            _snackbarMessages.tryEmit("Time reclaimed calibrated to ${minutes}m per blocked impulse")
        }
    }

    fun requestPinProtectedAction(
        subtitle: String,
        action: () -> Unit
    ) {
        if (userSettings.value.isPinConfigured) {
            pendingUnlockedAction = action
            _pinModalRequest.value = PinModalRequest.VerifyToProceed(subtitle)
        } else {
            action()
        }
    }

    fun openCreatePinModal() {
        pendingUnlockedAction = null
        _pinModalRequest.value = PinModalRequest.CreateInitialPin
    }

    fun openChangePinModal() {
        pendingUnlockedAction = null
        _pinModalRequest.value = if (userSettings.value.isPinConfigured) {
            PinModalRequest.ChangeExistingPin
        } else {
            PinModalRequest.CreateInitialPin
        }
    }

    fun dismissPinModal() {
        pendingUnlockedAction = null
        _pinModalRequest.value = null
    }

    suspend fun verifyPin(pin: String): Boolean {
        return repository.verifyPin(pin)
    }

    fun completePinVerification() {
        val action = pendingUnlockedAction
        pendingUnlockedAction = null
        _pinModalRequest.value = null
        action?.invoke()
    }

    fun completePinCreation(newPin: String, isChange: Boolean) {
        viewModelScope.launch {
            repository.setPin(newPin)
            _pinModalRequest.value = null
            _snackbarMessages.tryEmit(
                if (isChange) "Guardian PIN updated" else "Guardian PIN enabled for all rules"
            )
        }
    }

    private fun computeDailyIntervalAllowanceSeconds(
        rules: List<AppLimitRuleEntity>,
        bundles: List<ChainBundleWithMembers>
    ): Long {
        val singleAllowance = rules
            .filter { it.isEnabled }
            .sumOf { rule ->
                val cyclesPerDay = 24.0 / rule.windowHours.coerceIn(1, 24).toDouble()
                (rule.limitMinutes.coerceAtLeast(1) * 60.0 * cyclesPerDay).toLong()
            }
        val bundleAllowance = bundles
            .filter { it.bundle.isEnabled }
            .sumOf { bwm ->
                val cyclesPerDay = 24.0 / bwm.bundle.windowHours.coerceIn(1, 24).toDouble()
                (bwm.bundle.limitMinutes.coerceAtLeast(1) * 60.0 * cyclesPerDay).toLong()
            }
        return singleAllowance + bundleAllowance
    }

    private fun buildWeeklyTrendSummary(
        dailyTotals: List<DailyUsageAggregate>,
        dailyAllowanceSeconds: Long,
        nowEpochMs: Long
    ): WeeklyTrendSummary {
        val dailyMap = dailyTotals.associate { it.dateKey to it.totalSeconds }
        val dayFmt = SimpleDateFormat("EEE", Locale.getDefault())
        val todayKey = QuotaEvaluationEngine.dateKeyFor(nowEpochMs)
        val days = (6 downTo 0).map { offset ->
            val cal = Calendar.getInstance().apply {
                timeInMillis = nowEpochMs
                add(Calendar.DAY_OF_YEAR, -offset)
            }
            val key = QuotaEvaluationEngine.dateKeyFor(cal.timeInMillis)
            DailyAllowancePoint(
                dateKey = key,
                dayShortLabel = dayFmt.format(Date(cal.timeInMillis)),
                usedSeconds = dailyMap[key] ?: 0L,
                allowanceSeconds = dailyAllowanceSeconds,
                isToday = key == todayKey
            )
        }
        val weeklyTotal = days.sumOf { it.usedSeconds }
        val avgPercent = if (dailyAllowanceSeconds <= 0L) 0 else {
            days.map { it.consumptionPercent }.average().toInt()
        }
        return WeeklyTrendSummary(
            days = days,
            dailyAllowanceSeconds = dailyAllowanceSeconds,
            weeklyTotalSeconds = weeklyTotal,
            averageAllowancePercent = avgPercent
        )
    }

    private fun startOfDaysAgo(daysAgo: Int): Long {
        return Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.DAY_OF_YEAR, -daysAgo.coerceAtLeast(0))
        }.timeInMillis
    }
}
