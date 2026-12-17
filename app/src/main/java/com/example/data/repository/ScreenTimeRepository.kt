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
import com.example.data.local.CadenceDatabase
import com.example.data.local.ChainBundleEntity
import com.example.data.local.ChainBundleWithMembers
import com.example.data.local.DailyUsageAggregate
import com.example.data.local.DisciplineOverrideEntity
import com.example.data.local.EmergencyPassEntity
import com.example.data.local.RulesBackupSnapshotStore
import com.example.data.local.UsageSessionEntity
import com.example.data.preferences.AppThemeMode
import com.example.data.preferences.UserSettings
import com.example.data.preferences.UserSettingsStore
import com.example.domain.AlertThresholds
import com.example.domain.QuotaEvaluationEngine
import com.example.domain.StoicReflectionsLibrary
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
    val allBundles: Flow<List<ChainBundleWithMembers>> = dao.observeAllBundlesWithMembers()
    val allEmergencyPasses: Flow<List<EmergencyPassEntity>> = dao.observeAllEmergencyPasses()
    val allDisciplineOverrides: Flow<List<DisciplineOverrideEntity>> =
        dao.observeAllDisciplineOverrides()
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

    // ── Standalone Rules ────────────────────────────────────────────────────

    suspend fun getRuleByPackage(packageName: String): AppLimitRuleEntity? =
        dao.getRuleByPackage(packageName)

    suspend fun getAllRulesOnce(): List<AppLimitRuleEntity> = dao.getAllRulesOnce()

    suspend fun getEnabledRules(): List<AppLimitRuleEntity> = dao.getEnabledRules()

    suspend fun getAllBundlesOnce(): List<ChainBundleWithMembers> = dao.getAllBundlesWithMembersOnce()

    suspend fun getAllEmergencyPassesOnce(): List<EmergencyPassEntity> = dao.getAllEmergencyPassesOnce()

    suspend fun getAllDisciplineOverridesOnce(): List<DisciplineOverrideEntity> =
        dao.getAllDisciplineOverridesOnce()

    suspend fun hasAnyEnabledChains(): Boolean {
        if (dao.getEnabledRules().isNotEmpty()) return true
        return dao.getAllBundlesWithMembersOnce().any { it.bundle.isEnabled }
    }

    /**
     * Restores all rules and bundled chains from the atomic JSON backup if Room is empty
     * (for instance, right after a schema/corruption rebuild on app update).
     */
    suspend fun restoreFromSnapshotIfEmpty(snapshotStore: RulesBackupSnapshotStore): Boolean =
        withContext(Dispatchers.IO) {
            val existingRules = dao.getAllRulesOnce()
            val existingBundles = dao.getAllBundlesWithMembersOnce()
            if (existingRules.isNotEmpty() || existingBundles.isNotEmpty()) {
                CadenceDatabase.markHealthy()
                return@withContext false
            }

            val snapshot = snapshotStore.loadSnapshot() ?: return@withContext false
            if (snapshot.rules.isEmpty() && snapshot.bundles.isEmpty()) {
                return@withContext false
            }

            snapshot.rules.forEach { rule ->
                dao.saveStandaloneRuleClean(rule)
            }
            snapshot.bundles.forEach { bwm ->
                dao.saveBundleWithMembers(
                    bundle = bwm.bundle.copy(id = 0L),
                    members = bwm.members.map { it.packageName to it.appName }
                )
            }
            CadenceDatabase.markRecoveredFromBackup()
            true
        }

    suspend fun saveRule(rule: AppLimitRuleEntity) {
        dao.saveStandaloneRuleClean(rule)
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

    // ── Bundled Chains ──────────────────────────────────────────────────────

    suspend fun getBundleByPackage(packageName: String): ChainBundleWithMembers? {
        val bundleId = dao.getBundleIdForPackage(packageName) ?: return null
        return dao.getBundleWithMembersById(bundleId)
    }

    suspend fun saveBundleWithMembers(
        bundle: ChainBundleEntity,
        members: List<Pair<String, String>>
    ): Long = dao.saveBundleWithMembers(bundle, members)

    suspend fun deleteBundle(bundleId: Long) {
        dao.deleteBundleById(bundleId)
    }

    suspend fun setBundleEnabled(bundleId: Long, enabled: Boolean) {
        dao.setBundleEnabled(bundleId, enabled)
    }

    suspend fun updateBundleWindowProgress(
        bundleId: Long,
        windowStartEpochMs: Long?,
        usedSecondsInWindow: Long,
        firedAlertsMask: Int
    ) {
        dao.updateBundleWindowProgress(
            bundleId = bundleId,
            windowStartEpochMs = windowStartEpochMs,
            usedSecondsInWindow = usedSecondsInWindow,
            firedAlertsMask = firedAlertsMask
        )
    }

    data class VoluntaryRuleLockOutcome(
        val updatedRule: AppLimitRuleEntity,
        val tick: com.example.domain.TickResult,
        val expiredEmergencyPass: EmergencyPassEntity?
    )

    data class VoluntaryBundleLockOutcome(
        val updatedBundleWithMembers: ChainBundleWithMembers,
        val tick: com.example.domain.TickResult,
        val expiredEmergencyPasses: List<EmergencyPassEntity>
    )

    suspend fun exhaustRuleForCurrentInterval(
        rule: AppLimitRuleEntity,
        globalAlerts: AlertThresholds,
        nowEpochMs: Long = System.currentTimeMillis()
    ): VoluntaryRuleLockOutcome {
        val latestRule = dao.getRuleByPackage(rule.packageName) ?: rule
        val tick = QuotaEvaluationEngine.exhaustCurrentInterval(
            rule = latestRule.toSnapshot(),
            nowEpochMs = nowEpochMs,
            globalAlerts = globalAlerts
        )
        dao.updateWindowProgress(
            packageName = latestRule.packageName,
            windowStartEpochMs = tick.newWindowStartEpochMs,
            usedSecondsInWindow = tick.newUsedSeconds,
            firedAlertsMask = tick.newFiredAlertsMask
        )
        val expiredPass = expireActiveEmergencyPassIfPresent(latestRule.packageName, nowEpochMs)
        val updatedRule = latestRule.copy(
            windowStartEpochMs = tick.newWindowStartEpochMs,
            usedSecondsInWindow = tick.newUsedSeconds,
            firedAlertsMask = tick.newFiredAlertsMask
        )
        return VoluntaryRuleLockOutcome(
            updatedRule = updatedRule,
            tick = tick,
            expiredEmergencyPass = expiredPass
        )
    }

    suspend fun exhaustBundleForCurrentInterval(
        bundleWithMembers: ChainBundleWithMembers,
        globalAlerts: AlertThresholds,
        nowEpochMs: Long = System.currentTimeMillis()
    ): VoluntaryBundleLockOutcome {
        val latestBundle = dao.getBundleWithMembersById(bundleWithMembers.bundle.id) ?: bundleWithMembers
        val tick = QuotaEvaluationEngine.exhaustCurrentInterval(
            rule = latestBundle.bundle.toSnapshot(),
            nowEpochMs = nowEpochMs,
            globalAlerts = globalAlerts
        )
        dao.updateBundleWindowProgress(
            bundleId = latestBundle.bundle.id,
            windowStartEpochMs = tick.newWindowStartEpochMs,
            usedSecondsInWindow = tick.newUsedSeconds,
            firedAlertsMask = tick.newFiredAlertsMask
        )
        val expiredPasses = latestBundle.members.mapNotNull { member ->
            expireActiveEmergencyPassIfPresent(member.packageName, nowEpochMs)
        }
        val updatedBundle = latestBundle.copy(
            bundle = latestBundle.bundle.copy(
                windowStartEpochMs = tick.newWindowStartEpochMs,
                usedSecondsInWindow = tick.newUsedSeconds,
                firedAlertsMask = tick.newFiredAlertsMask
            )
        )
        return VoluntaryBundleLockOutcome(
            updatedBundleWithMembers = updatedBundle,
            tick = tick,
            expiredEmergencyPasses = expiredPasses
        )
    }

    // ── Emergency Passes & Discipline Overrides ─────────────────────────────

    suspend fun getEmergencyPass(packageName: String): EmergencyPassEntity? =
        dao.getEmergencyPass(packageName)

    suspend fun clearEmergencyPass(packageName: String) {
        dao.deleteEmergencyPass(packageName)
    }

    suspend fun expireActiveEmergencyPassIfPresent(
        packageName: String,
        nowEpochMs: Long = System.currentTimeMillis()
    ): EmergencyPassEntity? {
        val existing = dao.getEmergencyPass(packageName) ?: return null
        if (existing.activeUntilEpochMs <= nowEpochMs) return null
        val expired = existing.copy(activeUntilEpochMs = 0L)
        dao.upsertEmergencyPass(expired)
        return expired
    }

    suspend fun grantEmergencyPass(
        packageName: String,
        appName: String,
        bundleName: String? = null,
        durationMinutes: Int,
        cooldownHours: Int,
        nowEpochMs: Long = System.currentTimeMillis()
    ): EmergencyPassEntity {
        val safeDuration = durationMinutes.coerceIn(1, 15)
        val safeCooldown = cooldownHours.coerceIn(1, 24)
        val activeUntil = nowEpochMs + (safeDuration * 60_000L)
        val cooldownUntil = nowEpochMs + (safeCooldown * QuotaEvaluationEngine.MILLIS_PER_HOUR)
        val pass = EmergencyPassEntity(
            packageName = packageName,
            activeUntilEpochMs = activeUntil,
            cooldownUntilEpochMs = cooldownUntil,
            lastGrantedEpochMs = nowEpochMs,
            lastDurationMinutes = safeDuration
        )
        dao.upsertEmergencyPass(pass)
        dao.insertDisciplineOverride(
            DisciplineOverrideEntity(
                packageName = packageName,
                appName = appName,
                bundleName = bundleName,
                dateKey = QuotaEvaluationEngine.dateKeyFor(nowEpochMs),
                timestampEpochMs = nowEpochMs,
                durationMinutes = safeDuration
            )
        )
        return pass
    }

    // ── Sessions & Blocks ───────────────────────────────────────────────────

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

    // ── Settings ────────────────────────────────────────────────────────────

    suspend fun getCurrentSettings(): UserSettings = settingsStore.getCurrentSettings()

    suspend fun setPin(pin: String) = settingsStore.setPin(pin)

    suspend fun verifyPin(pin: String): Boolean = settingsStore.verifyPin(pin)

    suspend fun updateGlobalAlerts(alerts: AlertThresholds) =
        settingsStore.updateGlobalAlerts(alerts)

    suspend fun updateThemeMode(mode: AppThemeMode) =
        settingsStore.updateThemeMode(mode)

    suspend fun updateEmergencyPassConfig(
        enabled: Boolean,
        durationMinutes: Int,
        cooldownHours: Int
    ) = settingsStore.updateEmergencyPassConfig(enabled, durationMinutes, cooldownHours)

    suspend fun updateRedirectAppPackages(packages: List<String>) =
        settingsStore.updateRedirectAppPackages(packages)

    suspend fun updateReclaimedMinutesPerBlock(minutes: Int) =
        settingsStore.updateReclaimedMinutesPerBlock(minutes)

    // ── Installed & Healthy Redirect Apps ───────────────────────────────────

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

    /**
     * Resolves up to 4 installed healthy alternative apps for the "Instead of This" shield.
     * Uses the user's configured list if customized; otherwise auto-detects installed healthy apps.
     */
    fun resolveHealthyRedirectApps(
        settings: UserSettings,
        excludePackages: Set<String> = emptySet(),
        installedApps: List<InstalledAppInfo>? = null
    ): List<InstalledAppInfo> {
        val pm = context.packageManager
        val byPkg: Map<String, InstalledAppInfo> = if (installedApps != null) {
            installedApps.associateBy { it.packageName }
        } else {
            val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }
            pm.queryIntentActivities(mainIntent, PackageManager.MATCH_ALL)
                .mapNotNull { info ->
                    val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                    if (pkg == context.packageName) return@mapNotNull null
                    val label = info.loadLabel(pm)?.toString()?.trim().takeUnless { it.isNullOrEmpty() }
                        ?: pkg
                    InstalledAppInfo(packageName = pkg, appName = label)
                }
                .distinctBy { it.packageName }
                .associateBy { it.packageName }
        }

        val candidatePackages = if (settings.hasCustomizedRedirects) {
            settings.redirectAppPackages
        } else {
            StoicReflectionsLibrary.knownHealthyPackagePriority.filter { it in byPkg }
        }

        return candidatePackages
            .filter { it !in excludePackages }
            .mapNotNull { byPkg[it] }
            .take(4)
    }

    fun loadAppIcon(packageName: String): Drawable? {
        return runCatching {
            context.packageManager.getApplicationIcon(packageName)
        }.getOrNull()
    }
}
