package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.CadenceApplication
import com.example.data.local.AppLimitRuleEntity
import com.example.data.local.BlockAttemptEntity
import com.example.data.local.UsageSessionEntity
import com.example.data.preferences.AppThemeMode
import com.example.data.preferences.UserSettings
import com.example.data.repository.InstalledAppInfo
import com.example.domain.AlertThresholds
import com.example.domain.QuotaEvaluation
import com.example.domain.QuotaEvaluationEngine
import com.example.domain.QuotaStatus
import com.example.service.AppBlockerAccessibilityService
import com.example.service.PermissionHealthChecker
import com.example.service.ProtectionHealth
import com.example.ui.components.DailyAllowancePoint
import com.example.ui.components.DayBarPoint
import com.example.ui.components.WeeklyTrendSummary
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class MonitoredAppCardModel(
    val rule: AppLimitRuleEntity,
    val evaluation: QuotaEvaluation,
    val isLiveInForeground: Boolean
)

data class DashboardUiState(
    val health: ProtectionHealth = ProtectionHealth(false, false, false),
    val settings: UserSettings = UserSettings(),
    val monitoredApps: List<MonitoredAppCardModel> = emptyList(),
    val todayUsageSeconds: Long = 0L,
    val todayBlockCount: Int = 0,
    val lockedCount: Int = 0,
    val activeWindowCount: Int = 0,
    val dailyAllowanceSeconds: Long = 0L,
    val weeklyTrend: WeeklyTrendSummary = WeeklyTrendSummary()
)

enum class HistoryRange(val label: String, val days: Int) {
    TODAY("Today", 1),
    WEEK("7 Days", 7),
    MONTH("30 Days", 30)
}

data class AppHistoryBreakdownItem(
    val packageName: String,
    val appName: String,
    val totalSeconds: Long,
    val blockCount: Int,
    val shareFraction: Float
)

data class HistoryUiState(
    val selectedRange: HistoryRange = HistoryRange.WEEK,
    val weeklyBars: List<DayBarPoint> = emptyList(),
    val weeklyTrend: WeeklyTrendSummary = WeeklyTrendSummary(),
    val totalUsageSeconds: Long = 0L,
    val totalBlockCount: Int = 0,
    val averageDailySeconds: Long = 0L,
    val appBreakdown: List<AppHistoryBreakdownItem> = emptyList(),
    val recentSessions: List<UsageSessionEntity> = emptyList(),
    val recentBlocks: List<BlockAttemptEntity> = emptyList()
)

sealed interface PinModalRequest {
    data object CreateInitialPin : PinModalRequest
    data class VerifyToProceed(val subtitle: String) : PinModalRequest
    data object ChangeExistingPin : PinModalRequest
}

class CadenceViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as CadenceApplication
    private val repository = app.repository

    private val _permissionHealth = MutableStateFlow(PermissionHealthChecker.checkHealth(application))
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

    private val clockTicker = flow {
        while (true) {
            emit(System.currentTimeMillis())
            delay(1_000L)
        }
    }

    val userSettings: StateFlow<UserSettings> = repository.userSettings.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = UserSettings()
    )

    private val sevenDaysAgoMs: Long
        get() = startOfDaysAgo(6)

    val dashboardState: StateFlow<DashboardUiState> = combine(
        _permissionHealth,
        repository.userSettings,
        repository.allRules,
        repository.observeTodayUsageSeconds(),
        repository.observeTodayBlockCount(),
        AppBlockerAccessibilityService.activeForegroundPackage,
        repository.observeDailyTotalsSince(sevenDaysAgoMs),
        clockTicker
    ) { values ->
        val health = values[0] as ProtectionHealth
        val settings = values[1] as UserSettings
        @Suppress("UNCHECKED_CAST")
        val rules = values[2] as List<AppLimitRuleEntity>
        val todayUsage = values[3] as Long
        val todayBlocks = values[4] as Int
        val activePkg = values[5] as String?
        @Suppress("UNCHECKED_CAST")
        val dailyTotals = values[6] as List<com.example.data.local.DailyUsageAggregate>
        val nowMs = values[7] as Long

        val cards = rules.map { rule ->
            val evaluation = QuotaEvaluationEngine.evaluate(
                rule = rule.toSnapshot(),
                nowEpochMs = nowMs,
                globalAlerts = settings.globalAlerts
            )
            MonitoredAppCardModel(
                rule = rule,
                evaluation = evaluation,
                isLiveInForeground = activePkg == rule.packageName && evaluation.status != QuotaStatus.LOCKED
            )
        }.sortedWith(
            compareBy<MonitoredAppCardModel> {
                when (it.evaluation.status) {
                    QuotaStatus.LOCKED -> 0
                    QuotaStatus.WARNING -> 1
                    QuotaStatus.ACTIVE -> 2
                    QuotaStatus.READY -> 3
                    QuotaStatus.PAUSED -> 4
                }
            }.thenBy { it.rule.appName.lowercase() }
        )

        val dailyAllowanceSec = computeDailyIntervalAllowanceSeconds(rules)
        val weeklyTrend = buildWeeklyTrendSummary(
            dailyTotals = dailyTotals,
            dailyAllowanceSeconds = dailyAllowanceSec,
            nowEpochMs = nowMs
        )

        DashboardUiState(
            health = health,
            settings = settings,
            monitoredApps = cards,
            todayUsageSeconds = todayUsage,
            todayBlockCount = todayBlocks,
            lockedCount = cards.count { it.evaluation.status == QuotaStatus.LOCKED },
            activeWindowCount = cards.count {
                it.evaluation.status == QuotaStatus.ACTIVE || it.evaluation.status == QuotaStatus.WARNING
            },
            dailyAllowanceSeconds = dailyAllowanceSec,
            weeklyTrend = weeklyTrend
        )
    }.stateIn(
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

    val historyState: StateFlow<HistoryUiState> = combine(
        _selectedHistoryRange,
        repository.observeSessionsSince(thirtyDaysAgoMs),
        repository.observeDailyTotalsSince(thirtyDaysAgoMs),
        repository.observeRecentBlockAttempts(thirtyDaysAgoMs),
        repository.allRules
    ) { range, allSessions, dailyTotals, allBlocks, rules ->
        val nowMs = System.currentTimeMillis()
        val startOfRangeMs = startOfDaysAgo(range.days - 1)

        val rangeSessions = allSessions.filter { it.endEpochMs >= startOfRangeMs }
        val rangeBlocks = allBlocks.filter { it.timestampEpochMs >= startOfRangeMs }

        val dailyMap = dailyTotals.associate { it.dateKey to it.totalSeconds }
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

        val dailyAllowanceSec = computeDailyIntervalAllowanceSeconds(rules)
        val weeklyTrend = buildWeeklyTrendSummary(
            dailyTotals = dailyTotals,
            dailyAllowanceSeconds = dailyAllowanceSec,
            nowEpochMs = nowMs
        )

        val totalUsage = rangeSessions.sumOf { it.durationSeconds }
        val totalBlocks = rangeBlocks.size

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
            selectedRange = range,
            weeklyBars = weeklyBars,
            weeklyTrend = weeklyTrend,
            totalUsageSeconds = totalUsage,
            totalBlockCount = totalBlocks,
            averageDailySeconds = totalUsage / range.days.coerceAtLeast(1),
            appBreakdown = breakdown,
            recentSessions = rangeSessions.take(40),
            recentBlocks = rangeBlocks.take(25)
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = HistoryUiState()
    )

    init {
        refreshInstalledApps()
        viewModelScope.launch {
            AppBlockerAccessibilityService.isServiceConnected.collect {
                refreshPermissionHealth()
            }
        }
    }

    fun refreshPermissionHealth() {
        _permissionHealth.value = PermissionHealthChecker.checkHealth(getApplication())
    }

    fun refreshInstalledApps() {
        viewModelScope.launch {
            _isLoadingApps.value = true
            _installedApps.value = repository.loadLaunchableInstalledApps()
            _isLoadingApps.value = false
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
        existingRule: AppLimitRuleEntity? = null
    ) {
        viewModelScope.launch {
            val safeHours = windowHours.coerceIn(1, 24)
            val maxAllowedMinutes = (safeHours * 60 - 1).coerceAtLeast(1)
            val safeLimit = limitMinutes.coerceIn(1, maxAllowedMinutes)

            val entity = if (existingRule != null) {
                existingRule.copy(
                    limitMinutes = safeLimit,
                    windowHours = safeHours,
                    customAlertsEnabled = customAlertsEnabled,
                    customAlert1Minutes = customAlert1Minutes.coerceIn(0, 180),
                    customAlert2Minutes = customAlert2Minutes.coerceIn(0, 180),
                    customAlert3Minutes = customAlert3Minutes.coerceIn(0, 180)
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
                    customAlert3Minutes = customAlert3Minutes.coerceIn(0, 180)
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

            // If this is their first rule and no Guardian PIN is configured yet, invite them to set one!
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

    private fun computeDailyIntervalAllowanceSeconds(rules: List<AppLimitRuleEntity>): Long {
        return rules
            .filter { it.isEnabled }
            .sumOf { rule ->
                val cyclesPerDay = 24.0 / rule.windowHours.coerceIn(1, 24).toDouble()
                (rule.limitMinutes.coerceAtLeast(1) * 60.0 * cyclesPerDay).toLong()
            }
    }

    private fun buildWeeklyTrendSummary(
        dailyTotals: List<com.example.data.local.DailyUsageAggregate>,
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
