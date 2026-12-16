package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface CadenceDao {

    // ── Standalone App Limit Rules ──────────────────────────────────────────

    @Query("SELECT * FROM app_limit_rules ORDER BY createdAtEpochMs ASC")
    fun observeAllRules(): Flow<List<AppLimitRuleEntity>>

    @Query("SELECT * FROM app_limit_rules ORDER BY createdAtEpochMs ASC")
    suspend fun getAllRulesOnce(): List<AppLimitRuleEntity>

    @Query("SELECT * FROM app_limit_rules WHERE isEnabled = 1")
    suspend fun getEnabledRules(): List<AppLimitRuleEntity>

    @Query("SELECT * FROM app_limit_rules WHERE packageName = :packageName LIMIT 1")
    suspend fun getRuleByPackage(packageName: String): AppLimitRuleEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRule(rule: AppLimitRuleEntity)

    @Query("DELETE FROM app_limit_rules WHERE packageName = :packageName")
    suspend fun deleteRule(packageName: String)

    @Query("DELETE FROM app_limit_rules WHERE packageName IN (:packageNames)")
    suspend fun deleteRulesByPackages(packageNames: List<String>)

    @Query(
        """
        UPDATE app_limit_rules
        SET windowStartEpochMs = :windowStartEpochMs,
            usedSecondsInWindow = :usedSecondsInWindow,
            firedAlertsMask = :firedAlertsMask
        WHERE packageName = :packageName
        """
    )
    suspend fun updateWindowProgress(
        packageName: String,
        windowStartEpochMs: Long?,
        usedSecondsInWindow: Long,
        firedAlertsMask: Int
    )

    @Query("UPDATE app_limit_rules SET isEnabled = :isEnabled WHERE packageName = :packageName")
    suspend fun setRuleEnabled(packageName: String, isEnabled: Boolean)

    // ── Bundled Chains (App Groups) ─────────────────────────────────────────

    @Transaction
    @Query("SELECT * FROM chain_bundles ORDER BY createdAtEpochMs ASC")
    fun observeAllBundlesWithMembers(): Flow<List<ChainBundleWithMembers>>

    @Transaction
    @Query("SELECT * FROM chain_bundles ORDER BY createdAtEpochMs ASC")
    suspend fun getAllBundlesWithMembersOnce(): List<ChainBundleWithMembers>

    @Transaction
    @Query("SELECT * FROM chain_bundles WHERE id = :bundleId LIMIT 1")
    suspend fun getBundleWithMembersById(bundleId: Long): ChainBundleWithMembers?

    @Query("SELECT bundleId FROM chain_bundle_members WHERE packageName = :packageName LIMIT 1")
    suspend fun getBundleIdForPackage(packageName: String): Long?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBundle(bundle: ChainBundleEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBundleMembers(members: List<ChainBundleMemberEntity>)

    @Query("DELETE FROM chain_bundle_members WHERE bundleId = :bundleId")
    suspend fun deleteMembersForBundle(bundleId: Long)

    @Query("DELETE FROM chain_bundle_members WHERE packageName = :packageName")
    suspend fun deleteBundleMemberByPackage(packageName: String)

    @Query("DELETE FROM chain_bundles WHERE id = :bundleId")
    suspend fun deleteBundleById(bundleId: Long)

    @Query(
        """
        UPDATE chain_bundles
        SET windowStartEpochMs = :windowStartEpochMs,
            usedSecondsInWindow = :usedSecondsInWindow,
            firedAlertsMask = :firedAlertsMask
        WHERE id = :bundleId
        """
    )
    suspend fun updateBundleWindowProgress(
        bundleId: Long,
        windowStartEpochMs: Long?,
        usedSecondsInWindow: Long,
        firedAlertsMask: Int
    )

    @Query("UPDATE chain_bundles SET isEnabled = :isEnabled WHERE id = :bundleId")
    suspend fun setBundleEnabled(bundleId: Long, isEnabled: Boolean)

    /**
     * Atomically saves a bundled chain, replaces its member packages, and removes any conflicting
     * standalone rules for those packages so enforcement never collides.
     */
    @Transaction
    suspend fun saveBundleWithMembers(
        bundle: ChainBundleEntity,
        members: List<Pair<String, String>>
    ): Long {
        val savedId = if (bundle.id == 0L) {
            upsertBundle(bundle)
        } else {
            upsertBundle(bundle)
            bundle.id
        }
        deleteMembersForBundle(savedId)
        val packageNames = members.map { it.first }
        if (packageNames.isNotEmpty()) {
            deleteRulesByPackages(packageNames)
            upsertBundleMembers(
                members.map { (pkg, appName) ->
                    ChainBundleMemberEntity(
                        packageName = pkg,
                        bundleId = savedId,
                        appName = appName
                    )
                }
            )
        }
        return savedId
    }

    /**
     * Atomically saves a standalone rule and removes that package from any bundle membership
     * so enforcement never conflicts.
     */
    @Transaction
    suspend fun saveStandaloneRuleClean(rule: AppLimitRuleEntity) {
        deleteBundleMemberByPackage(rule.packageName)
        upsertRule(rule)
    }

    // ── Emergency Passes & Discipline Overrides ─────────────────────────────

    @Query("SELECT * FROM emergency_passes")
    fun observeAllEmergencyPasses(): Flow<List<EmergencyPassEntity>>

    @Query("SELECT * FROM emergency_passes")
    suspend fun getAllEmergencyPassesOnce(): List<EmergencyPassEntity>

    @Query("SELECT * FROM emergency_passes WHERE packageName = :packageName LIMIT 1")
    suspend fun getEmergencyPass(packageName: String): EmergencyPassEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertEmergencyPass(pass: EmergencyPassEntity)

    @Query("DELETE FROM emergency_passes WHERE packageName = :packageName")
    suspend fun deleteEmergencyPass(packageName: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDisciplineOverride(override: DisciplineOverrideEntity): Long

    @Query("SELECT * FROM discipline_overrides ORDER BY timestampEpochMs DESC")
    fun observeAllDisciplineOverrides(): Flow<List<DisciplineOverrideEntity>>

    @Query("SELECT * FROM discipline_overrides ORDER BY timestampEpochMs DESC")
    suspend fun getAllDisciplineOverridesOnce(): List<DisciplineOverrideEntity>

    // ── Usage Sessions & Block Attempts ─────────────────────────────────────

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSession(session: UsageSessionEntity): Long

    @Query("SELECT * FROM usage_sessions WHERE startEpochMs >= :sinceEpochMs ORDER BY endEpochMs DESC LIMIT 120")
    fun observeSessionsSince(sinceEpochMs: Long): Flow<List<UsageSessionEntity>>

    @Query("SELECT COALESCE(SUM(durationSeconds), 0) FROM usage_sessions WHERE dateKey = :dateKey")
    fun observeTotalUsageForDate(dateKey: String): Flow<Long>

    @Query(
        """
        SELECT dateKey, COALESCE(SUM(durationSeconds), 0) AS totalSeconds
        FROM usage_sessions
        WHERE startEpochMs >= :sinceEpochMs
        GROUP BY dateKey
        ORDER BY dateKey ASC
        """
    )
    fun observeDailyTotalsSince(sinceEpochMs: Long): Flow<List<DailyUsageAggregate>>

    @Query(
        """
        SELECT packageName, appName, COALESCE(SUM(durationSeconds), 0) AS totalSeconds
        FROM usage_sessions
        WHERE startEpochMs >= :sinceEpochMs
        GROUP BY packageName
        ORDER BY totalSeconds DESC
        """
    )
    fun observeAppUsageSince(sinceEpochMs: Long): Flow<List<AppUsageAggregate>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBlockAttempt(attempt: BlockAttemptEntity): Long

    @Query("SELECT COUNT(*) FROM block_attempts WHERE dateKey = :dateKey")
    fun observeBlockCountForDate(dateKey: String): Flow<Int>

    @Query(
        """
        SELECT packageName, COUNT(*) AS blockCount
        FROM block_attempts
        WHERE timestampEpochMs >= :sinceEpochMs
        GROUP BY packageName
        """
    )
    fun observeBlockCountsSince(sinceEpochMs: Long): Flow<List<AppBlockCount>>

    @Query("SELECT * FROM block_attempts WHERE timestampEpochMs >= :sinceEpochMs ORDER BY timestampEpochMs DESC LIMIT 1000")
    fun observeRecentBlockAttempts(sinceEpochMs: Long): Flow<List<BlockAttemptEntity>>
}
