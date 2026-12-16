package com.example

import com.example.data.local.BlockAttemptEntity
import com.example.data.local.DisciplineOverrideEntity
import com.example.data.local.EmergencyPassEntity
import com.example.domain.EmergencyPassState
import com.example.domain.ImpulseAnalyticsEngine
import com.example.domain.QuotaEvaluationEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class ImpulseAnalyticsTest {

    private val utc = TimeZone.getTimeZone("UTC")

    private fun epochUtc(year: Int, monthZeroBased: Int, day: Int, hour: Int, minute: Int = 0): Long {
        return Calendar.getInstance(utc).apply {
            set(year, monthZeroBased, day, hour, minute, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    @Test
    fun heatmapBuckets24HoursFindsPeakWindowAndTopApp() {
        val attempts = listOf(
            // 9 PM: 3 blocks (2 Instagram, 1 TikTok)
            BlockAttemptEntity(packageName = "com.ig", appName = "Instagram", dateKey = "2026-05-10", timestampEpochMs = epochUtc(2026, 4, 10, 21, 5)),
            BlockAttemptEntity(packageName = "com.ig", appName = "Instagram", dateKey = "2026-05-10", timestampEpochMs = epochUtc(2026, 4, 10, 21, 20)),
            BlockAttemptEntity(packageName = "com.tt", appName = "TikTok", dateKey = "2026-05-10", timestampEpochMs = epochUtc(2026, 4, 10, 21, 40)),
            // 10 PM: 4 blocks (3 TikTok, 1 X) -> max hourly count = 4
            BlockAttemptEntity(packageName = "com.tt", appName = "TikTok", dateKey = "2026-05-10", timestampEpochMs = epochUtc(2026, 4, 10, 22, 1)),
            BlockAttemptEntity(packageName = "com.tt", appName = "TikTok", dateKey = "2026-05-10", timestampEpochMs = epochUtc(2026, 4, 10, 22, 15)),
            BlockAttemptEntity(packageName = "com.tt", appName = "TikTok", dateKey = "2026-05-10", timestampEpochMs = epochUtc(2026, 4, 10, 22, 30)),
            BlockAttemptEntity(packageName = "com.x", appName = "X", dateKey = "2026-05-10", timestampEpochMs = epochUtc(2026, 4, 10, 22, 45)),
            // 8 AM: 1 block (intensity 1)
            BlockAttemptEntity(packageName = "com.x", appName = "X", dateKey = "2026-05-10", timestampEpochMs = epochUtc(2026, 4, 10, 8, 12))
        )

        val summary = ImpulseAnalyticsEngine.buildHourlyHeatmap(attempts, timeZone = utc)

        assertEquals(24, summary.cells.size)
        assertEquals(8, summary.totalBlocks)
        assertEquals(4, summary.maxHourlyCount)
        assertEquals(22, summary.peakHourOfDay)
        assertEquals("9 PM – 11 PM", summary.peakWindowLabel)
        assertEquals(7, summary.peakWindowCount)

        assertEquals("Instagram", summary.cells[21].topAppName)
        assertEquals(3, summary.cells[21].intensityLevel)
        assertEquals("TikTok", summary.cells[22].topAppName)
        assertEquals(4, summary.cells[22].intensityLevel)
        assertEquals(1, summary.cells[8].intensityLevel)
        assertEquals(0, summary.cells[3].intensityLevel)
        assertNull(summary.cells[3].topAppName)
    }

    @Test
    fun emptyHeatmapHasZeroBlocksAndNullPeak() {
        val summary = ImpulseAnalyticsEngine.buildHourlyHeatmap(emptyList(), timeZone = utc)
        assertEquals(24, summary.cells.size)
        assertEquals(0, summary.totalBlocks)
        assertNull(summary.peakHourOfDay)
        assertNull(summary.peakWindowLabel)
        assertTrue(summary.cells.all { it.count == 0 && it.intensityLevel == 0 })
    }

    @Test
    fun disciplineStreakTracksUnbrokenDaysAndResetsOnOverride() {
        val day1 = epochUtc(2026, 4, 1, 9, 0) // May 1
        val day7 = epochUtc(2026, 4, 7, 18, 0) // May 7 (7 calendar days inclusive)

        // No overrides -> 7-day unbroken streak
        val cleanStreak = ImpulseAnalyticsEngine.computeDisciplineStreak(
            earliestChainEpochMs = day1,
            overrides = emptyList(),
            nowEpochMs = day7,
            timeZone = utc
        )
        assertTrue(cleanStreak.hasActiveChains)
        assertEquals(7, cleanStreak.currentStreakDays)
        assertEquals(7, cleanStreak.bestStreakDays)
        assertFalse(cleanStreak.overriddenToday)

        // Override on May 5 -> May 1..4 was best (4 days), May 6..7 is current (2 days)
        val overrideMay5 = DisciplineOverrideEntity(
            packageName = "com.ig",
            appName = "Instagram",
            bundleName = "Social",
            timestampEpochMs = epochUtc(2026, 4, 5, 22, 0),
            dateKey = "2026-05-05",
            durationMinutes = 5
        )
        val afterOverride = ImpulseAnalyticsEngine.computeDisciplineStreak(
            earliestChainEpochMs = day1,
            overrides = listOf(overrideMay5),
            nowEpochMs = day7,
            timeZone = utc
        )
        assertEquals(2, afterOverride.currentStreakDays)
        assertEquals(4, afterOverride.bestStreakDays)
        assertFalse(afterOverride.overriddenToday)
        assertEquals(1, afterOverride.totalOverridesInHistory)

        // Override today (May 7) -> current streak resets to 0, best stays 4
        val overrideToday = DisciplineOverrideEntity(
            packageName = "com.ig",
            appName = "Instagram",
            bundleName = "Social",
            timestampEpochMs = epochUtc(2026, 4, 7, 14, 0),
            dateKey = "2026-05-07",
            durationMinutes = 5
        )
        val resetToday = ImpulseAnalyticsEngine.computeDisciplineStreak(
            earliestChainEpochMs = day1,
            overrides = listOf(overrideMay5, overrideToday),
            nowEpochMs = day7,
            timeZone = utc
        )
        assertEquals(0, resetToday.currentStreakDays)
        assertEquals(4, resetToday.bestStreakDays)
        assertTrue(resetToday.overriddenToday)
        assertEquals(2, resetToday.totalOverridesInHistory)
    }

    @Test
    fun disciplineStreakHandlesNoChainsGracefully() {
        val summary = ImpulseAnalyticsEngine.computeDisciplineStreak(
            earliestChainEpochMs = null,
            overrides = emptyList(),
            nowEpochMs = epochUtc(2026, 4, 7, 12, 0),
            timeZone = utc
        )
        assertFalse(summary.hasActiveChains)
        assertEquals(0, summary.currentStreakDays)
        assertEquals(0, summary.bestStreakDays)
    }

    @Test
    fun timeReclaimedCalculatesSecondsFromBlocksAndCalibration() {
        // Default 12 min per block -> 5 blocks = 60 min = 3600s
        assertEquals(3_600L, ImpulseAnalyticsEngine.computeTimeReclaimedSeconds(5, 12))
        // Custom 20 min per block -> 3 blocks = 60 min = 3600s
        assertEquals(3_600L, ImpulseAnalyticsEngine.computeTimeReclaimedSeconds(3, 20))
        // Zero / negative guards
        assertEquals(0L, ImpulseAnalyticsEngine.computeTimeReclaimedSeconds(0, 12))
        assertEquals(0L, ImpulseAnalyticsEngine.computeTimeReclaimedSeconds(5, 0))
    }

    @Test
    fun emergencyPassTransitionsThroughAvailableActiveCooldownAndBack() {
        val t0 = 1_750_000_000_000L
        val fiveMinMs = 5 * 60_000L
        val sixHoursMs = 6 * QuotaEvaluationEngine.MILLIS_PER_HOUR

        // Disabled overrides everything
        assertEquals(
            EmergencyPassState.Disabled,
            ImpulseAnalyticsEngine.evaluateEmergencyPass(pass = null, enabled = false, nowEpochMs = t0)
        )

        // No prior pass -> Available
        assertEquals(
            EmergencyPassState.Available,
            ImpulseAnalyticsEngine.evaluateEmergencyPass(pass = null, enabled = true, nowEpochMs = t0)
        )

        val granted = EmergencyPassEntity(
            packageName = "com.ig",
            activeUntilEpochMs = t0 + fiveMinMs,
            cooldownUntilEpochMs = t0 + sixHoursMs,
            lastGrantedEpochMs = t0,
            lastDurationMinutes = 5
        )

        // 2 minutes after grant -> Active with 180 seconds remaining
        val active = ImpulseAnalyticsEngine.evaluateEmergencyPass(
            pass = granted,
            enabled = true,
            nowEpochMs = t0 + 120_000L
        )
        assertTrue(active is EmergencyPassState.Active)
        assertEquals(180L, (active as EmergencyPassState.Active).remainingSeconds)

        // 10 minutes after grant (past 5m pass, inside 6h cooldown) -> OnCooldown
        val cooldown = ImpulseAnalyticsEngine.evaluateEmergencyPass(
            pass = granted,
            enabled = true,
            nowEpochMs = t0 + 600_000L
        )
        assertTrue(cooldown is EmergencyPassState.OnCooldown)
        assertEquals(t0 + sixHoursMs, (cooldown as EmergencyPassState.OnCooldown).availableAtEpochMs)

        // After 6h cooldown -> Available again
        val availableAgain = ImpulseAnalyticsEngine.evaluateEmergencyPass(
            pass = granted,
            enabled = true,
            nowEpochMs = t0 + sixHoursMs + 1_000L
        )
        assertEquals(EmergencyPassState.Available, availableAgain)
    }
}
