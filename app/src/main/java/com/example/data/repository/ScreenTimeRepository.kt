package com.example.data.repository

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import com.example.data.local.AppBlockCount
import com.example.data.local.AppLimitRuleEntity
import com.example.data.local.AppUsageAggregate
import com.example.data.local.BlockAttemptEntity
import com.example.data.local.CadenceDao
import com.example.data.local.DailyUsageAggregate
import com.example.data.local.UsageSessionEntity
import com.example.data.preferences.AppThemeMode
import com.example.data.preferences.UserSettings
import com.example.data.preferences.UserSettingsStore
import com.example.domain.AlertThresholds
import com.example.domain.QuotaEvaluationEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

data class InstalledAppInfo(
    val packageName: String,
    val appName: String
)

class ScreenTimeRepository(
    private val context: Context,
    private val dao: CadenceDao,
    private val settingsStore: UserSettingsStore
) {
    val allRules: Flow<List<AppLimitRuleEntity>> = dao.observeAllRules()
    val userSettings: Flow<UserSettings> = settingsStore.settingsFlow

    fun observeTodayUsageSeconds(nowEpochMs: Long = System.currentTimeMillis()): Flow<Long> {
        return dao.observeTotalUsageForDate(QuotaEvaluationEngine.dateKeyFor(nowEpochMs))
    }

    fun observeTodayBlockCount(nowEpochMs: Long = System.currentTimeMillis()): Flow<Int> {
        return dao.observeBlockCountForDate(QuotaEvaluationEngine.dateKeyFor(nowEpochMs))
    }

    fun observeSessionsSince(sinceEpochMs: Long): Flow<List<UsageSessionEntity>> =
        dao.observeSessionsSince(sinceEpochMs)

    fun observeDailyTotalsSince(sinceEpochMs: Long): Flow<List<DailyUsageAggregate>> =
        dao.observeDailyTotalsSince(sinceEpochMs)

    fun observeAppUsageSince(sinceEpochMs: Long): Flow<List<AppUsageAggregate>> =
        dao.observeAppUsageSince(sinceEpochMs)

    fun observeBlockCountsSince(sinceEpochMs: Long): Flow<List<AppBlockCount>> =
        dao.observeBlockCountsSince(sinceEpochMs)

    fun observeRecentBlockAttempts(sinceEpochMs: Long): Flow<List<BlockAttemptEntity>> =
        dao.observeRecentBlockAttempts(sinceEpochMs)

    suspend fun getRuleByPackage(packageName: String): AppLimitRuleEntity? =
        dao.getRuleByPackage(packageName)

    suspend fun getEnabledRules(): List<AppLimitRuleEntity> = dao.getEnabledRules()

    suspend fun saveRule(rule: AppLimitRuleEntity) {
        dao.upsertRule(rule)
    }

    suspend fun deleteRule(packageName: String) {
        dao.deleteRule(packageName)
    }

    suspend fun setRuleEnabled(packageName: String, enabled: Boolean) {
        dao.setRuleEnabled(packageName, enabled)
    }

    suspend fun updateWindowProgress(
        packageName: String,
        windowStartEpochMs: Long?,
        usedSecondsInWindow: Long,
        firedAlertsMask: Int
    ) {
        dao.updateWindowProgress(
            packageName = packageName,
            windowStartEpochMs = windowStartEpochMs,
            usedSecondsInWindow = usedSecondsInWindow,
            firedAlertsMask = firedAlertsMask
        )
    }

    suspend fun recordUsageSession(
        packageName: String,
        appName: String,
        startEpochMs: Long,
        endEpochMs: Long,
        durationSeconds: Long
    ) {
        if (durationSeconds <= 0L) return
        dao.insertSession(
            UsageSessionEntity(
                packageName = packageName,
                appName = appName,
                dateKey = QuotaEvaluationEngine.dateKeyFor(endEpochMs),
                startEpochMs = startEpochMs,
                endEpochMs = endEpochMs,
                durationSeconds = durationSeconds
            )
        )
    }

    suspend fun recordBlockAttempt(
        packageName: String,
        appName: String,
        timestampEpochMs: Long = System.currentTimeMillis()
    ) {
        dao.insertBlockAttempt(
            BlockAttemptEntity(
                packageName = packageName,
                appName = appName,
                dateKey = QuotaEvaluationEngine.dateKeyFor(timestampEpochMs),
                timestampEpochMs = timestampEpochMs
            )
        )
    }

    suspend fun getCurrentSettings(): UserSettings = settingsStore.getCurrentSettings()

    suspend fun setPin(pin: String) = settingsStore.setPin(pin)

    suspend fun verifyPin(pin: String): Boolean = settingsStore.verifyPin(pin)

    suspend fun updateGlobalAlerts(alerts: AlertThresholds) =
        settingsStore.updateGlobalAlerts(alerts)

    suspend fun updateThemeMode(mode: AppThemeMode) =
        settingsStore.updateThemeMode(mode)

    suspend fun loadLaunchableInstalledApps(): List<InstalledAppInfo> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolved = pm.queryIntentActivities(mainIntent, PackageManager.MATCH_ALL)
        val selfPkg = context.packageName
        resolved
            .mapNotNull { info ->
                val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                if (pkg == selfPkg) return@mapNotNull null
                val label = info.loadLabel(pm)?.toString()?.trim().takeUnless { it.isNullOrEmpty() }
                    ?: pkg
                InstalledAppInfo(packageName = pkg, appName = label)
            }
            .distinctBy { it.packageName }
            .sortedBy { it.appName.lowercase() }
    }

    fun loadAppIcon(packageName: String): Drawable? {
        return runCatching {
            context.packageManager.getApplicationIcon(packageName)
        }.getOrNull()
    }
}
