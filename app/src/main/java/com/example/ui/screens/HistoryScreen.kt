package com.example.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.UsageSessionEntity
import com.example.domain.QuotaEvaluationEngine
import com.example.ui.AppHistoryBreakdownItem
import com.example.ui.HistoryRange
import com.example.ui.HistoryUiState
import com.example.ui.components.AppIconBadge
import com.example.ui.components.CalmCard
import com.example.ui.components.DisciplineAndReclaimedCard
import com.example.ui.components.EditorialHairline
import com.example.ui.components.EditorialReveal
import com.example.ui.components.EditorialSectionEyebrow
import com.example.ui.components.ImpulseHeatmapCard
import com.example.ui.components.RollingMetricText
import com.example.ui.components.SegmentedTabOption
import com.example.ui.components.SlidingSegmentedControl
import com.example.ui.components.VirtualizedLedgerSegment
import com.example.ui.components.WeeklyAllowanceTrendCard
import com.example.ui.components.ledgerSegmentPositionFor
import com.example.ui.theme.EditorialEyebrowStyle
import com.example.ui.theme.EditorialSectionHeading
import com.example.ui.theme.LocalCadenceColors
import com.example.ui.theme.TimerReadoutMedium
import com.example.ui.theme.TimerReadoutSmall

@Composable
fun HistoryScreen(
    uiState: HistoryUiState,
    onSelectRange: (HistoryRange) -> Unit,
    modifier: Modifier = Modifier
) {
    val extended = LocalCadenceColors.current
    val rangeOptions = remember {
        HistoryRange.entries.map { range ->
            SegmentedTabOption(
                value = range,
                label = range.label,
                testTag = "history_range_${range.name.lowercase()}"
            )
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp),
            contentPadding = PaddingValues(
                start = 20.dp,
                end = 20.dp,
                top = 18.dp,
                bottom = 96.dp
            )
        ) {
            item(key = "history_header", contentType = "header") {
                EditorialReveal(delayMillis = 0) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Usage History",
                            style = EditorialSectionHeading,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = "Impulse patterns, discipline streak, and time reclaimed",
                            style = MaterialTheme.typography.bodyMedium,
                            color = extended.secondaryInk
                        )
                    }
                }
                Spacer(modifier = Modifier.height(20.dp))
            }

            item(key = "range_bar", contentType = "range_bar") {
                EditorialReveal(delayMillis = 30) {
                    SlidingSegmentedControl(
                        options = rangeOptions,
                        selectedValue = uiState.selectedRange,
                        onSelect = onSelectRange,
                        height = 44.dp
                    )
                }
                Spacer(modifier = Modifier.height(20.dp))
            }

            item(key = "discipline_reclaimed", contentType = "discipline_reclaimed") {
                EditorialReveal(delayMillis = 55) {
                    DisciplineAndReclaimedCard(
                        streak = uiState.disciplineStreak,
                        reclaimedSeconds = uiState.reclaimedSeconds,
                        totalBlockCount = uiState.totalBlockCount,
                        reclaimedMinutesPerBlock = uiState.reclaimedMinutesPerBlock,
                        rangeLabel = uiState.selectedRange.label
                    )
                }
                Spacer(modifier = Modifier.height(20.dp))
            }

            item(key = "summary_strip", contentType = "summary_strip") {
                EditorialReveal(delayMillis = 80) {
                    HistorySummaryStrip(uiState = uiState)
                }
                Spacer(modifier = Modifier.height(20.dp))
            }

            item(key = "impulse_heatmap", contentType = "impulse_heatmap") {
                EditorialReveal(delayMillis = 100) {
                    ImpulseHeatmapCard(
                        heatmap = uiState.heatmap,
                        rangeLabel = uiState.selectedRange.label
                    )
                }
                Spacer(modifier = Modifier.height(20.dp))
            }

            item(key = "weekly_chart", contentType = "weekly_chart") {
                WeeklyAllowanceTrendCard(
                    trend = uiState.weeklyTrend,
                    title = "7-Day Consumption vs Cap"
                )
                Spacer(modifier = Modifier.height(24.dp))
            }

            item(key = "breakdown_eyebrow", contentType = "section_eyebrow") {
                EditorialSectionEyebrow(
                    text = "By App · ${uiState.selectedRange.label}"
                )
                Spacer(modifier = Modifier.height(12.dp))
            }

            if (uiState.appBreakdown.isEmpty()) {
                item(key = "app_breakdown_empty", contentType = "empty_inline") {
                    CalmCard(modifier = Modifier.fillMaxWidth()) {
                        Box(modifier = Modifier.padding(20.dp)) {
                            EmptyHistoryInline(
                                message = "Sessions and blocked attempts will appear here once you use your limited apps."
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(24.dp))
                }
            } else {
                // Fully virtualized app breakdown ledger
                itemsIndexed(
                    items = uiState.appBreakdown,
                    key = { _, item -> "breakdown_${item.packageName}" },
                    contentType = { _, _ -> "breakdown_row" }
                ) { index, item ->
                    val position = ledgerSegmentPositionFor(index, uiState.appBreakdown.size)
                    VirtualizedLedgerSegment(
                        position = position,
                        modifier = Modifier.animateItem(
                            placementSpec = spring(dampingRatio = 0.85f, stiffness = 360f)
                        )
                    ) {
                        AppBreakdownRow(item = item)
                    }
                }
                item(key = "breakdown_spacer", contentType = "spacer") {
                    Spacer(modifier = Modifier.height(24.dp))
                }
            }

            item(key = "sessions_header", contentType = "section_eyebrow") {
                EditorialSectionEyebrow(
                    text = "Recent Sessions",
                    trailing = {
                        if (uiState.recentSessions.isNotEmpty()) {
                            Text(
                                text = "${uiState.recentSessions.size} logged",
                                style = TimerReadoutSmall,
                                color = extended.secondaryInk
                            )
                        }
                    }
                )
                Spacer(modifier = Modifier.height(12.dp))
            }

            if (uiState.recentSessions.isEmpty()) {
                item(key = "sessions_empty", contentType = "empty_inline") {
                    CalmCard(modifier = Modifier.fillMaxWidth()) {
                        Box(modifier = Modifier.padding(20.dp)) {
                            EmptyHistoryInline(
                                message = "No recorded sessions in this period yet."
                            )
                        }
                    }
                }
            } else {
                // Fully virtualized recent sessions ledger (up to 40+ items recycled cleanly!)
                itemsIndexed(
                    items = uiState.recentSessions,
                    key = { _, session -> "session_${session.id}" },
                    contentType = { _, _ -> "session_row" }
                ) { index, session ->
                    val position = ledgerSegmentPositionFor(index, uiState.recentSessions.size)
                    VirtualizedLedgerSegment(
                        position = position,
                        modifier = Modifier.animateItem(
                            placementSpec = spring(dampingRatio = 0.85f, stiffness = 360f)
                        )
                    ) {
                        SessionHistoryLedgerRow(session = session)
                    }
                }
            }
        }
    }
}

@Composable
private fun HistorySummaryStrip(uiState: HistoryUiState) {
    val extended = LocalCadenceColors.current
    Column(modifier = Modifier.fillMaxWidth()) {
        EditorialHairline()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            HistoryMetricCell(
                label = "TOTAL USED",
                value = QuotaEvaluationEngine.formatReadableMinutes(uiState.totalUsageSeconds),
                valueColor = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f)
            )
            VerticalDivider(
                thickness = 0.75.dp,
                color = extended.hairline,
                modifier = Modifier.height(34.dp)
            )
            HistoryMetricCell(
                label = "DAILY AVG",
                value = QuotaEvaluationEngine.formatReadableMinutes(uiState.averageDailySeconds),
                valueColor = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 14.dp)
            )
            VerticalDivider(
                thickness = 0.75.dp,
                color = extended.hairline,
                modifier = Modifier.height(34.dp)
            )
            HistoryMetricCell(
                label = "BLOCKED",
                value = "${uiState.totalBlockCount}",
                valueColor = if (uiState.totalBlockCount > 0) extended.locked
                else MaterialTheme.colorScheme.onBackground,
                modifier = Modifier
                    .weight(0.85f)
                    .padding(start = 14.dp)
            )
        }
        EditorialHairline()
    }
}

@Composable
private fun HistoryMetricCell(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    val extended = LocalCadenceColors.current
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = label,
            style = EditorialEyebrowStyle,
            color = extended.tertiaryInk,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        RollingMetricText(
            text = value,
            style = TimerReadoutMedium,
            color = valueColor
        )
    }
}

@Composable
private fun AppBreakdownRow(item: AppHistoryBreakdownItem) {
    val extended = LocalCadenceColors.current
    val animatedShare by animateFloatAsState(
        targetValue = item.shareFraction,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 260f),
        label = "app_share_${item.packageName}"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppIconBadge(
                packageName = item.packageName,
                appName = item.appName,
                size = 36.dp
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.appName,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = QuotaEvaluationEngine.formatReadableMinutes(item.totalSeconds),
                    style = TimerReadoutSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            if (item.blockCount > 0) {
                Text(
                    text = "${item.blockCount} blocked",
                    style = MaterialTheme.typography.labelSmall,
                    color = extended.locked
                )
            }
        }
        LinearProgressIndicator(
            progress = { animatedShare },
            modifier = Modifier
                .fillMaxWidth()
                .height(3.5.dp)
                .clip(RoundedCornerShape(50)),
            color = MaterialTheme.colorScheme.primary,
            trackColor = extended.subtleTrack,
            strokeCap = StrokeCap.Round
        )
    }
}

@Composable
private fun SessionHistoryLedgerRow(session: UsageSessionEntity) {
    val extended = LocalCadenceColors.current
    val formattedRange = remember(session.id, session.startEpochMs, session.endEpochMs) {
        "${session.dateKey} · ${QuotaEvaluationEngine.formatTimeOfDay(session.startEpochMs)} – ${QuotaEvaluationEngine.formatTimeOfDay(session.endEpochMs)}"
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AppIconBadge(
            packageName = session.packageName,
            appName = session.appName,
            size = 36.dp
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = session.appName,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = formattedRange,
                style = MaterialTheme.typography.bodySmall,
                color = extended.secondaryInk
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = QuotaEvaluationEngine.formatReadableMinutes(session.durationSeconds),
            style = TimerReadoutSmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun EmptyHistoryInline(message: String) {
    val extended = LocalCadenceColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.History,
            contentDescription = null,
            tint = extended.tertiaryInk,
            modifier = Modifier.size(20.dp)
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = extended.secondaryInk
        )
    }
}
