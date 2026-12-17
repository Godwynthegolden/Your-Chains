package com.example.domain

import androidx.compose.runtime.Immutable
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class QuotaStatus {
    READY,
    ACTIVE,
    WARNING,
    LOCKED,
    PAUSED
}

@Immutable
data class AlertThresholds(
    val alert1Enabled: Boolean = true,
    val alert1Minutes: Int = 5,
    val alert2Enabled: Boolean = true,
    val alert2Minutes: Int = 2,
    val alert3Enabled: Boolean = true,
    val alert3Minutes: Int = 1
) {
    fun orderedEnabledSlots(): List<Pair<Int, Int>> {
        val slots = mutableListOf<Pair<Int, Int>>()
        if (alert1Enabled && alert1Minutes > 0) slots += 0 to alert1Minutes
        if (alert2Enabled && alert2Minutes > 0) slots += 1 to alert2Minutes
        if (alert3Enabled && alert3Minutes > 0) slots += 2 to alert3Minutes
        return slots.sortedByDescending { it.second }
    }
}

@Immutable
data class QuotaRuleSnapshot(
    val packageName: String,
    val appName: String,
    val limitMinutes: Int,
    val windowHours: Int,
    val isEnabled: Boolean,
    val windowStartEpochMs: Long?,
    val usedSecondsInWindow: Long,
    val firedAlertsMask: Int,
    val customAlertsEnabled: Boolean,
    val customAlert1Minutes: Int,
    val customAlert2Minutes: Int,
    val customAlert3Minutes: Int
)

@Immutable
data class QuotaEvaluation(
    val status: QuotaStatus,
    val limitSeconds: Long,
    val usedSeconds: Long,
    val remainingSeconds: Long,
    val remainingFraction: Float,
    val windowStartEpochMs: Long?,
    val windowEndEpochMs: Long?,
    val cooldownRemainingMs: Long,
    val isWindowExpired: Boolean
)

data class TriggeredAlert(
    val slotIndex: Int,
    val thresholdMinutes: Int,
    val remainingSeconds: Long
)

data class TickResult(
    val newWindowStartEpochMs: Long,
    val newUsedSeconds: Long,
    val newFiredAlertsMask: Int,
    val evaluation: QuotaEvaluation,
    val triggeredAlerts: List<TriggeredAlert>,
    val justLocked: Boolean,
    val windowStartedFresh: Boolean
)

object QuotaEvaluationEngine {

    const val MILLIS_PER_HOUR = 3_600_000L

    fun resolveEffectiveAlerts(
        rule: QuotaRuleSnapshot,
        globalAlerts: AlertThresholds
    ): AlertThresholds {
        return if (rule.customAlertsEnabled) {
            AlertThresholds(
                alert1Enabled = rule.customAlert1Minutes > 0,
                alert1Minutes = rule.customAlert1Minutes,
                alert2Enabled = rule.customAlert2Minutes > 0,
                alert2Minutes = rule.customAlert2Minutes,
                alert3Enabled = rule.customAlert3Minutes > 0,
                alert3Minutes = rule.customAlert3Minutes
            )
        } else {
            globalAlerts
        }
    }

    fun evaluate(
        rule: QuotaRuleSnapshot,
        nowEpochMs: Long,
        globalAlerts: AlertThresholds = AlertThresholds()
    ): QuotaEvaluation {
        val limitSeconds = (rule.limitMinutes.coerceAtLeast(1) * 60L)
        val windowDurationMs = rule.windowHours.coerceAtLeast(1) * MILLIS_PER_HOUR

        if (!rule.isEnabled) {
            return QuotaEvaluation(
                status = QuotaStatus.PAUSED,
                limitSeconds = limitSeconds,
                usedSeconds = 0L,
                remainingSeconds = limitSeconds,
                remainingFraction = 1f,
                windowStartEpochMs = null,
                windowEndEpochMs = null,
                cooldownRemainingMs = 0L,
                isWindowExpired = false
            )
        }

        val startMs = rule.windowStartEpochMs
        if (startMs == null) {
            return QuotaEvaluation(
                status = QuotaStatus.READY,
                limitSeconds = limitSeconds,
                usedSeconds = 0L,
                remainingSeconds = limitSeconds,
                remainingFraction = 1f,
                windowStartEpochMs = null,
                windowEndEpochMs = null,
                cooldownRemainingMs = 0L,
                isWindowExpired = false
            )
        }

        val endMs = startMs + windowDurationMs
        if (nowEpochMs >= endMs) {
            return QuotaEvaluation(
                status = QuotaStatus.READY,
                limitSeconds = limitSeconds,
                usedSeconds = 0L,
                remainingSeconds = limitSeconds,
                remainingFraction = 1f,
                windowStartEpochMs = null,
                windowEndEpochMs = null,
                cooldownRemainingMs = 0L,
                isWindowExpired = true
            )
        }

        val clampedUsed = rule.usedSecondsInWindow.coerceIn(0L, limitSeconds)
        val remaining = (limitSeconds - clampedUsed).coerceAtLeast(0L)
        val fraction = (remaining.toFloat() / limitSeconds.toFloat()).coerceIn(0f, 1f)
        val cooldownMs = (endMs - nowEpochMs).coerceAtLeast(0L)

        val effectiveAlerts = resolveEffectiveAlerts(rule, globalAlerts)
        val highestApplicableAlertSec = effectiveAlerts.orderedEnabledSlots()
            .map { it.second * 60L }
            .filter { it < limitSeconds }
            .maxOrNull()
        val warningCutoffSec = highestApplicableAlertSec ?: (limitSeconds / 5L).coerceAtLeast(60L)

        val status = when {
            remaining == 0L -> QuotaStatus.LOCKED
            remaining <= warningCutoffSec -> QuotaStatus.WARNING
            else -> QuotaStatus.ACTIVE
        }

        return QuotaEvaluation(
            status = status,
            limitSeconds = limitSeconds,
            usedSeconds = clampedUsed,
            remainingSeconds = remaining,
            remainingFraction = fraction,
            windowStartEpochMs = startMs,
            windowEndEpochMs = endMs,
            cooldownRemainingMs = cooldownMs,
            isWindowExpired = false
        )
    }

    /**
     * Called when the user is actively using a limited app in the foreground with the screen awake.
     * Starts a fresh fixed Y-hour window if none is active or if the previous window expired.
     */
    fun advanceActiveUsage(
        rule: QuotaRuleSnapshot,
        deltaSeconds: Long,
        nowEpochMs: Long,
        globalAlerts: AlertThresholds
    ): TickResult {
        val limitSeconds = (rule.limitMinutes.coerceAtLeast(1) * 60L)
        val windowDurationMs = rule.windowHours.coerceAtLeast(1) * MILLIS_PER_HOUR
        val existingStart = rule.windowStartEpochMs
        val isFresh = existingStart == null || nowEpochMs >= (existingStart + windowDurationMs)

        val effectiveStart = if (isFresh) nowEpochMs else existingStart!!
        val baseUsed = if (isFresh) 0L else rule.usedSecondsInWindow.coerceIn(0L, limitSeconds)
        val baseMask = if (isFresh) 0 else rule.firedAlertsMask

        val wasLocked = baseUsed >= limitSeconds
        val updatedUsed = (baseUsed + deltaSeconds.coerceAtLeast(0L)).coerceAtMost(limitSeconds)
        val remaining = (limitSeconds - updatedUsed).coerceAtLeast(0L)

        var newMask = baseMask
        val triggered = mutableListOf<TriggeredAlert>()

        if (remaining > 0L) {
            val effectiveAlerts = resolveEffectiveAlerts(rule, globalAlerts)
            val slots = effectiveAlerts.orderedEnabledSlots()
            for ((slotIndex, minutes) in slots) {
                val thresholdSec = minutes * 60L
                val bit = 1 shl slotIndex
                if (thresholdSec < limitSeconds &&
                    remaining <= thresholdSec &&
                    (newMask and bit) == 0
                ) {
                    newMask = newMask or bit
                    triggered += TriggeredAlert(
                        slotIndex = slotIndex,
                        thresholdMinutes = minutes,
                        remainingSeconds = remaining
                    )
                }
            }
        }

        val updatedSnapshot = rule.copy(
            windowStartEpochMs = effectiveStart,
            usedSecondsInWindow = updatedUsed,
            firedAlertsMask = newMask
        )
        val evaluation = evaluate(updatedSnapshot, nowEpochMs, globalAlerts)
        val justLocked = !wasLocked && evaluation.status == QuotaStatus.LOCKED

        return TickResult(
            newWindowStartEpochMs = effectiveStart,
            newUsedSeconds = updatedUsed,
            newFiredAlertsMask = newMask,
            evaluation = evaluation,
            triggeredAlerts = triggered,
            justLocked = justLocked,
            windowStartedFresh = isFresh
        )
    }

    /**
     * Voluntarily zeroes out any remaining usage allowance for the current interval.
     * If the rule is currently READY (no active window) or its previous window expired,
     * starts a fresh Y-hour window right now and locks until that window completes.
     */
    fun exhaustCurrentInterval(
        rule: QuotaRuleSnapshot,
        nowEpochMs: Long,
        globalAlerts: AlertThresholds = AlertThresholds()
    ): TickResult {
        val limitSeconds = (rule.limitMinutes.coerceAtLeast(1) * 60L)
        val windowDurationMs = rule.windowHours.coerceAtLeast(1) * MILLIS_PER_HOUR
        val existingStart = rule.windowStartEpochMs
        val isFresh = existingStart == null || nowEpochMs >= (existingStart + windowDurationMs)

        val effectiveStart = if (isFresh) nowEpochMs else existingStart!!
        val wasLocked = !isFresh && rule.usedSecondsInWindow >= limitSeconds
        val exhaustedMask = 0b111

        val updatedSnapshot = rule.copy(
            windowStartEpochMs = effectiveStart,
            usedSecondsInWindow = limitSeconds,
            firedAlertsMask = exhaustedMask
        )
        val evaluation = evaluate(updatedSnapshot, nowEpochMs, globalAlerts)

        return TickResult(
            newWindowStartEpochMs = effectiveStart,
            newUsedSeconds = limitSeconds,
            newFiredAlertsMask = exhaustedMask,
            evaluation = evaluation,
            triggeredAlerts = emptyList(),
            justLocked = !wasLocked && evaluation.status == QuotaStatus.LOCKED,
            windowStartedFresh = isFresh
        )
    }

    fun formatDurationClock(totalSeconds: Long): String {
        val safe = totalSeconds.coerceAtLeast(0L)
        val hours = safe / 3600L
        val minutes = (safe % 3600L) / 60L
        val seconds = safe % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%dh %02dm %02ds", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }

    fun formatCooldownCompact(cooldownMs: Long): String {
        val totalSeconds = (cooldownMs / 1000L).coerceAtLeast(0L)
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return when {
            hours > 0L -> String.format(Locale.US, "%dh %02dm", hours, minutes)
            minutes > 0L -> String.format(Locale.US, "%dm %02ds", minutes, seconds)
            else -> String.format(Locale.US, "%ds", seconds)
        }
    }

    fun formatReadableMinutes(totalSeconds: Long): String {
        val safe = totalSeconds.coerceAtLeast(0L)
        val hours = safe / 3600L
        val minutes = (safe % 3600L) / 60L
        val seconds = safe % 60L
        return when {
            hours > 0L && minutes > 0L -> "${hours}h ${minutes}m"
            hours > 0L -> "${hours}h"
            minutes > 0L -> "${minutes}m"
            safe > 0L -> "${seconds}s"
            else -> "0m"
        }
    }

    private val dateKeyFormatter = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    }

    private val timeOfDayFormatter = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat = SimpleDateFormat("h:mm a", Locale.getDefault())
    }

    fun dateKeyFor(epochMs: Long): String {
        return dateKeyFormatter.get()!!.format(Date(epochMs))
    }

    fun formatTimeOfDay(epochMs: Long): String {
        return timeOfDayFormatter.get()!!.format(Date(epochMs))
    }
}
