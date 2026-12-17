package com.example

import com.example.domain.AlertThresholds
import com.example.domain.QuotaEvaluationEngine
import com.example.domain.QuotaRuleSnapshot
import com.example.domain.QuotaStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuotaEvaluationEngineTest {

    private fun sampleRule(
        limitMinutes: Int = 15,
        windowHours: Int = 4,
        windowStartEpochMs: Long? = null,
        usedSecondsInWindow: Long = 0L,
        firedAlertsMask: Int = 0,
        customAlertsEnabled: Boolean = false,
        customAlert1Minutes: Int = 5,
        customAlert2Minutes: Int = 2,
        customAlert3Minutes: Int = 1
    ) = QuotaRuleSnapshot(
        packageName = "com.twitter.android",
        appName = "X",
        limitMinutes = limitMinutes,
        windowHours = windowHours,
        isEnabled = true,
        windowStartEpochMs = windowStartEpochMs,
        usedSecondsInWindow = usedSecondsInWindow,
        firedAlertsMask = firedAlertsMask,
        customAlertsEnabled = customAlertsEnabled,
        customAlert1Minutes = customAlert1Minutes,
        customAlert2Minutes = customAlert2Minutes,
        customAlert3Minutes = customAlert3Minutes
    )

    @Test
    fun firstOpenStartsFixedYHourWindowAndLocksAtZero() {
        val t0 = 1_700_000_000_000L
        val alerts = AlertThresholds(
            alert1Enabled = true, alert1Minutes = 5,
            alert2Enabled = true, alert2Minutes = 2,
            alert3Enabled = true, alert3Minutes = 1
        )
        val initial = sampleRule(limitMinutes = 15, windowHours = 4)

        // Before first open, rule is READY with full 15 minutes
        val beforeEval = QuotaEvaluationEngine.evaluate(initial, t0, alerts)
        assertEquals(QuotaStatus.READY, beforeEval.status)
        assertEquals(900L, beforeEval.remainingSeconds)

        // First open starts fixed 4h window at t0
        val firstTick = QuotaEvaluationEngine.advanceActiveUsage(initial, 1L, t0, alerts)
        assertTrue(firstTick.windowStartedFresh)
        assertEquals(t0, firstTick.newWindowStartEpochMs)
        assertEquals(1L, firstTick.newUsedSeconds)
        assertEquals(QuotaStatus.ACTIVE, firstTick.evaluation.status)
        assertEquals(t0 + 4 * QuotaEvaluationEngine.MILLIS_PER_HOUR, firstTick.evaluation.windowEndEpochMs)

        // Use remaining 899 seconds -> hits exact 00:00 and locks immediately
        val nearEndRule = initial.copy(
            windowStartEpochMs = t0,
            usedSecondsInWindow = 899L,
            firedAlertsMask = 0b111
        )
        val lockTick = QuotaEvaluationEngine.advanceActiveUsage(nearEndRule, 1L, t0 + 900_000L, alerts)
        assertTrue(lockTick.justLocked)
        assertEquals(QuotaStatus.LOCKED, lockTick.evaluation.status)
        assertEquals(0L, lockTick.evaluation.remainingSeconds)

        // Still strictly locked 1 millisecond before 4h expires
        val lockedRule = nearEndRule.copy(usedSecondsInWindow = 900L)
        val justBeforeReset = QuotaEvaluationEngine.evaluate(
            lockedRule,
            t0 + 4 * QuotaEvaluationEngine.MILLIS_PER_HOUR - 1L,
            alerts
        )
        assertEquals(QuotaStatus.LOCKED, justBeforeReset.status)

        // Cleanly resets to READY at exact 4h mark
        val atReset = QuotaEvaluationEngine.evaluate(
            lockedRule,
            t0 + 4 * QuotaEvaluationEngine.MILLIS_PER_HOUR,
            alerts
        )
        assertEquals(QuotaStatus.READY, atReset.status)
        assertTrue(atReset.isWindowExpired)
        assertEquals(900L, atReset.remainingSeconds)
    }

    @Test
    fun customXYZAlertsTriggerOncePerWindowInOrder() {
        val t0 = 1_700_000_000_000L
        val globalAlerts = AlertThresholds(
            alert1Enabled = true, alert1Minutes = 7,
            alert2Enabled = true, alert2Minutes = 3,
            alert3Enabled = true, alert3Minutes = 1
        )
        var rule = sampleRule(limitMinutes = 15, windowHours = 4, windowStartEpochMs = t0)

        // Jump to 7m remaining (used = 8m = 480s)
        val tickX = QuotaEvaluationEngine.advanceActiveUsage(rule, 480L, t0 + 480_000L, globalAlerts)
        assertEquals(1, tickX.triggeredAlerts.size)
        assertEquals(7, tickX.triggeredAlerts.first().thresholdMinutes)
        rule = rule.copy(usedSecondsInWindow = tickX.newUsedSeconds, firedAlertsMask = tickX.newFiredAlertsMask)

        // Next second should NOT re-fire X alert
        val tickXAgain = QuotaEvaluationEngine.advanceActiveUsage(rule, 1L, t0 + 481_000L, globalAlerts)
        assertTrue(tickXAgain.triggeredAlerts.isEmpty())
        rule = rule.copy(usedSecondsInWindow = tickXAgain.newUsedSeconds, firedAlertsMask = tickXAgain.newFiredAlertsMask)

        // Jump to 3m remaining (used = 720s, delta = 239s)
        val tickY = QuotaEvaluationEngine.advanceActiveUsage(rule, 239L, t0 + 720_000L, globalAlerts)
        assertEquals(1, tickY.triggeredAlerts.size)
        assertEquals(3, tickY.triggeredAlerts.first().thresholdMinutes)
        rule = rule.copy(usedSecondsInWindow = tickY.newUsedSeconds, firedAlertsMask = tickY.newFiredAlertsMask)

        // Jump to 1m remaining (used = 840s, delta = 120s)
        val tickZ = QuotaEvaluationEngine.advanceActiveUsage(rule, 120L, t0 + 840_000L, globalAlerts)
        assertEquals(1, tickZ.triggeredAlerts.size)
        assertEquals(1, tickZ.triggeredAlerts.first().thresholdMinutes)
        assertFalse(tickZ.justLocked)
    }

    @Test
    fun perAppCustomAlertsOverrideGlobalAlerts() {
        val t0 = 1_700_000_000_000L
        val globalAlerts = AlertThresholds(
            alert1Enabled = true, alert1Minutes = 10,
            alert2Enabled = true, alert2Minutes = 5,
            alert3Enabled = true, alert3Minutes = 2
        )
        val rule = sampleRule(
            limitMinutes = 10,
            windowHours = 2,
            windowStartEpochMs = t0,
            customAlertsEnabled = true,
            customAlert1Minutes = 4,
            customAlert2Minutes = 2,
            customAlert3Minutes = 0
        )

        // At 5 minutes remaining (300s used): global would fire 5m, but custom overrides to 4m so none fires yet
        val tickAt5m = QuotaEvaluationEngine.advanceActiveUsage(rule, 300L, t0 + 300_000L, globalAlerts)
        assertTrue(tickAt5m.triggeredAlerts.isEmpty())

        // At 4 minutes remaining (360s used): custom 4m alert fires!
        val updated = rule.copy(usedSecondsInWindow = tickAt5m.newUsedSeconds, firedAlertsMask = tickAt5m.newFiredAlertsMask)
        val tickAt4m = QuotaEvaluationEngine.advanceActiveUsage(updated, 60L, t0 + 360_000L, globalAlerts)
        assertEquals(1, tickAt4m.triggeredAlerts.size)
        assertEquals(4, tickAt4m.triggeredAlerts.first().thresholdMinutes)
    }

    @Test
    fun exhaustCurrentIntervalFromActivePreservesWindowAndLocksUntilWindowEnds() {
        val t0 = 1_700_000_000_000L
        val tNow = t0 + 180_000L
        val activeRule = sampleRule(
            limitMinutes = 15,
            windowHours = 4,
            windowStartEpochMs = t0,
            usedSecondsInWindow = 180L
        )

        val result = QuotaEvaluationEngine.exhaustCurrentInterval(activeRule, tNow)
        assertFalse(result.windowStartedFresh)
        assertTrue(result.justLocked)
        assertEquals(t0, result.newWindowStartEpochMs)
        assertEquals(900L, result.newUsedSeconds)
        assertEquals(QuotaStatus.LOCKED, result.evaluation.status)
        assertEquals(0L, result.evaluation.remainingSeconds)
        assertEquals(t0 + 4 * QuotaEvaluationEngine.MILLIS_PER_HOUR, result.evaluation.windowEndEpochMs)

        // Remains locked before window end, resets cleanly at window end
        val lockedSnapshot = activeRule.copy(
            windowStartEpochMs = result.newWindowStartEpochMs,
            usedSecondsInWindow = result.newUsedSeconds,
            firedAlertsMask = result.newFiredAlertsMask
        )
        assertEquals(
            QuotaStatus.LOCKED,
            QuotaEvaluationEngine.evaluate(
                lockedSnapshot,
                t0 + 4 * QuotaEvaluationEngine.MILLIS_PER_HOUR - 1L
            ).status
        )
        val afterReset = QuotaEvaluationEngine.evaluate(
            lockedSnapshot,
            t0 + 4 * QuotaEvaluationEngine.MILLIS_PER_HOUR
        )
        assertEquals(QuotaStatus.READY, afterReset.status)
        assertEquals(900L, afterReset.remainingSeconds)
    }

    @Test
    fun exhaustCurrentIntervalFromReadyStartsWindowNowAndLocksUntilComplete() {
        val tNow = 1_700_000_000_000L
        val readyRule = sampleRule(limitMinutes = 10, windowHours = 2, windowStartEpochMs = null)

        val result = QuotaEvaluationEngine.exhaustCurrentInterval(readyRule, tNow)
        assertTrue(result.windowStartedFresh)
        assertTrue(result.justLocked)
        assertEquals(tNow, result.newWindowStartEpochMs)
        assertEquals(600L, result.newUsedSeconds)
        assertEquals(QuotaStatus.LOCKED, result.evaluation.status)
        assertEquals(0L, result.evaluation.remainingSeconds)
        assertEquals(tNow + 2 * QuotaEvaluationEngine.MILLIS_PER_HOUR, result.evaluation.windowEndEpochMs)
    }
}
