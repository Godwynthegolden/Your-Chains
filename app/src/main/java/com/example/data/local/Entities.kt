package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.domain.QuotaRuleSnapshot

@Entity(tableName = "app_limit_rules")
data class AppLimitRuleEntity(
    @PrimaryKey val packageName: String,
    val appName: String,
    val limitMinutes: Int,
    val windowHours: Int,
    val isEnabled: Boolean = true,
    val windowStartEpochMs: Long? = null,
    val usedSecondsInWindow: Long = 0L,
    val firedAlertsMask: Int = 0,
    val customAlertsEnabled: Boolean = false,
    val customAlert1Minutes: Int = 5,
    val customAlert2Minutes: Int = 2,
    val customAlert3Minutes: Int = 1,
    val createdAtEpochMs: Long = System.currentTimeMillis()
) {
    fun toSnapshot(): QuotaRuleSnapshot = QuotaRuleSnapshot(
        packageName = packageName,
        appName = appName,
        limitMinutes = limitMinutes,
        windowHours = windowHours,
        isEnabled = isEnabled,
        windowStartEpochMs = windowStartEpochMs,
        usedSecondsInWindow = usedSecondsInWindow,
        firedAlertsMask = firedAlertsMask,
        customAlertsEnabled = customAlertsEnabled,
        customAlert1Minutes = customAlert1Minutes,
        customAlert2Minutes = customAlert2Minutes,
        customAlert3Minutes = customAlert3Minutes
    )
}

@Entity(
    tableName = "usage_sessions",
    indices = [Index(value = ["dateKey"]), Index(value = ["packageName"])]
)
data class UsageSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val packageName: String,
    val appName: String,
    val dateKey: String,
    val startEpochMs: Long,
    val endEpochMs: Long,
    val durationSeconds: Long
)

@Entity(
    tableName = "block_attempts",
    indices = [Index(value = ["dateKey"]), Index(value = ["packageName"])]
)
data class BlockAttemptEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val packageName: String,
    val appName: String,
    val dateKey: String,
    val timestampEpochMs: Long
)

data class DailyUsageAggregate(
    val dateKey: String,
    val totalSeconds: Long
)

data class AppUsageAggregate(
    val packageName: String,
    val appName: String,
    val totalSeconds: Long
)

data class AppBlockCount(
    val packageName: String,
    val blockCount: Int
)
