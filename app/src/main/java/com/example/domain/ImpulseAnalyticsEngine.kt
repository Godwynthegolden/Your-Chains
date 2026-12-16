package com.example.domain

import androidx.compose.runtime.Immutable
import com.example.data.local.BlockAttemptEntity
import com.example.data.local.DisciplineOverrideEntity
import com.example.data.local.EmergencyPassEntity
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.max

@Immutable
data class HourlyImpulseCell(
    val hourOfDay: Int,
    val count: Int,
    val intensityLevel: Int, // 0..4
    val topAppName: String?,
    val labelCompact: String,
    val labelRange: String
)

@Immutable
data class ImpulseHeatmapSummary(
    val cells: List<HourlyImpulseCell> = emptyList(),
    val totalBlocks: Int = 0,
    val maxHourlyCount: Int = 0,
    val peakHourOfDay: Int? = null,
    val peakWindowLabel: String? = null,
    val peakWindowCount: Int = 0
)

@Immutable
data class DisciplineStreakSummary(
    val currentStreakDays: Int = 0,
    val bestStreakDays: Int = 0,
    val hasActiveChains: Boolean = false,
    val overriddenToday: Boolean = false,
    val totalOverridesInHistory: Int = 0
)

@Immutable
sealed interface EmergencyPassState {
    data object Disabled : EmergencyPassState
    data object Available : EmergencyPassState
    data class Active(
        val activeUntilEpochMs: Long,
        val remainingSeconds: Long
    ) : EmergencyPassState

    data class OnCooldown(
        val availableAtEpochMs: Long,
        val remainingCooldownMs: Long
    ) : EmergencyPassState
}

object ImpulseAnalyticsEngine {

    fun evaluateEmergencyPass(
        pass: EmergencyPassEntity?,
        enabled: Boolean,
        nowEpochMs: Long
    ): EmergencyPassState {
        if (!enabled) return EmergencyPassState.Disabled
        if (pass == null) return EmergencyPassState.Available

        if (pass.activeUntilEpochMs > nowEpochMs) {
            val remSec = ((pass.activeUntilEpochMs - nowEpochMs + 999L) / 1_000L).coerceAtLeast(1L)
            return EmergencyPassState.Active(
                activeUntilEpochMs = pass.activeUntilEpochMs,
                remainingSeconds = remSec
            )
        }

        if (pass.cooldownUntilEpochMs > nowEpochMs) {
            return EmergencyPassState.OnCooldown(
                availableAtEpochMs = pass.cooldownUntilEpochMs,
                remainingCooldownMs = (pass.cooldownUntilEpochMs - nowEpochMs).coerceAtLeast(0L)
            )
        }

        return EmergencyPassState.Available
    }

    fun computeTimeReclaimedSeconds(
        blockCount: Int,
        reclaimedMinutesPerBlock: Int
    ): Long {
        if (blockCount <= 0 || reclaimedMinutesPerBlock <= 0) return 0L
        return blockCount.toLong() * reclaimedMinutesPerBlock.toLong() * 60L
    }

    fun buildHourlyHeatmap(
        attempts: List<BlockAttemptEntity>,
        timeZone: TimeZone = TimeZone.getDefault()
    ): ImpulseHeatmapSummary {
        val groupedByHour = Array<MutableList<BlockAttemptEntity>>(24) { mutableListOf() }
        val cal = Calendar.getInstance(timeZone)
        for (attempt in attempts) {
            cal.timeInMillis = attempt.timestampEpochMs
            val hour = cal.get(Calendar.HOUR_OF_DAY).coerceIn(0, 23)
            groupedByHour[hour].add(attempt)
        }

        val maxCount = groupedByHour.maxOfOrNull { it.size } ?: 0
        val cells = (0..23).map { hour ->
            val list = groupedByHour[hour]
            val count = list.size
            val level = when {
                count <= 0 || maxCount <= 0 -> 0
                count * 4 <= maxCount -> 1
                count * 2 <= maxCount -> 2
                count * 4 <= maxCount * 3 -> 3
                else -> 4
            }
            val topApp = list
                .groupingBy { it.appName }
                .eachCount()
                .maxByOrNull { it.value }
                ?.key
            HourlyImpulseCell(
                hourOfDay = hour,
                count = count,
                intensityLevel = level,
                topAppName = topApp,
                labelCompact = formatCompactHour(hour),
                labelRange = "${formatHourLabel(hour)} – ${formatHourLabel((hour + 1) % 24)}"
            )
        }

        val peakCell = cells.maxByOrNull { it.count }?.takeIf { it.count > 0 }

        // Find the strongest contiguous 2-hour temptation window (wrapping around midnight safely)
        var bestWindowStart = -1
        var bestWindowSum = 0
        for (h in 0..23) {
            val pairSum = cells[h].count + cells[(h + 1) % 24].count
            if (pairSum > bestWindowSum) {
                bestWindowSum = pairSum
                bestWindowStart = h
            }
        }

        val peakWindowLabel = if (bestWindowStart >= 0 && bestWindowSum > 0) {
            if (cells[(bestWindowStart + 1) % 24].count == 0) {
                "${formatHourLabel(bestWindowStart)} – ${formatHourLabel((bestWindowStart + 1) % 24)}"
            } else {
                "${formatHourLabel(bestWindowStart)} – ${formatHourLabel((bestWindowStart + 2) % 24)}"
            }
        } else {
            null
        }

        return ImpulseHeatmapSummary(
            cells = cells,
            totalBlocks = attempts.size,
            maxHourlyCount = maxCount,
            peakHourOfDay = peakCell?.hourOfDay,
            peakWindowLabel = peakWindowLabel,
            peakWindowCount = bestWindowSum
        )
    }

    /**
     * Computes consecutive calendar days without an Emergency Pass override.
     * Starts counting from the earliest active/created chain date.
     */
    fun computeDisciplineStreak(
        earliestChainEpochMs: Long?,
        overrides: List<DisciplineOverrideEntity>,
        nowEpochMs: Long,
        timeZone: TimeZone = TimeZone.getDefault()
    ): DisciplineStreakSummary {
        if (earliestChainEpochMs == null) {
            return DisciplineStreakSummary(
                currentStreakDays = 0,
                bestStreakDays = 0,
                hasActiveChains = false,
                overriddenToday = false,
                totalOverridesInHistory = overrides.size
            )
        }

        val startDay = dayIndex(earliestChainEpochMs, timeZone)
        val today = dayIndex(nowEpochMs, timeZone)
        if (today < startDay) {
            return DisciplineStreakSummary(
                currentStreakDays = 1,
                bestStreakDays = 1,
                hasActiveChains = true,
                overriddenToday = false,
                totalOverridesInHistory = overrides.size
            )
        }

        val overrideDays = overrides.map { override ->
            parseDateKeyToDayIndex(override.dateKey, timeZone) ?: dayIndex(override.timestampEpochMs, timeZone)
        }.toSet()

        val overriddenToday = today in overrideDays

        var running = 0
        var best = 0
        for (d in startDay..today) {
            if (d in overrideDays) {
                running = 0
            } else {
                running += 1
                best = max(best, running)
            }
        }

        return DisciplineStreakSummary(
            currentStreakDays = running,
            bestStreakDays = best,
            hasActiveChains = true,
            overriddenToday = overriddenToday,
            totalOverridesInHistory = overrides.size
        )
    }

    private fun dayIndex(epochMs: Long, timeZone: TimeZone): Int {
        val cal = Calendar.getInstance(timeZone).apply {
            timeInMillis = epochMs
            set(Calendar.HOUR_OF_DAY, 12)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return (cal.timeInMillis / 86_400_000L).toInt()
    }

    private fun parseDateKeyToDayIndex(dateKey: String, timeZone: TimeZone): Int? {
        return runCatching {
            val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                this.timeZone = timeZone
            }
            val parsed = fmt.parse(dateKey) ?: return null
            dayIndex(parsed.time, timeZone)
        }.getOrNull()
    }

    fun formatCompactHour(hour: Int): String = when (hour) {
        0 -> "12a"
        in 1..11 -> "${hour}a"
        12 -> "12p"
        else -> "${hour - 12}p"
    }

    fun formatHourLabel(hour: Int): String = when (hour) {
        0 -> "12 AM"
        in 1..11 -> "$hour AM"
        12 -> "12 PM"
        else -> "${hour - 12} PM"
    }
}
