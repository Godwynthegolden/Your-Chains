package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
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
import com.example.ui.components.EditorialHairline
import com.example.ui.components.EditorialSectionEyebrow
import com.example.ui.components.WeeklyAllowanceTrendCard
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
            ),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            item(key = "history_header") {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Usage History",
                        style = EditorialSectionHeading,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Daily allowance consumption and blocked impulses",
                        style = MaterialTheme.typography.bodyMedium,
                        color = extended.secondaryInk
                    )
                }
            }

            item(key = "range_bar") {
                HistoryRangeSegmentedBar(
                    selected = uiState.selectedRange,
                    onSelect = onSelectRange
                )
            }

            item(key = "summary_strip") {
                HistorySummaryStrip(uiState = uiState)
            }

            item(key = "weekly_chart") {
                WeeklyAllowanceTrendCard(
                    trend = uiState.weeklyTrend,
                    title = "7-Day Consumption vs Cap"
                )
            }

            item(key = "breakdown_eyebrow") {
                EditorialSectionEyebrow(
                    text = "By App · ${uiState.selectedRange.label}",
                    modifier = Modifier.padding(top = 2.dp)
                )
            }

            item(key = "app_breakdown") {
                CalmCard(modifier = Modifier.fillMaxWidth()) {
                    if (uiState.appBreakdown.isEmpty()) {
                        Box(modifier = Modifier.padding(20.dp)) {
                            EmptyHistoryInline(
                                message = "Sessions and blocked attempts will appear here once you use your limited apps."
                            )
                        }
                    } else {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            uiState.appBreakdown.forEachIndexed { index, item ->
                                AppBreakdownRow(item = item)
                                if (index < uiState.appBreakdown.lastIndex) {
                                    EditorialHairline(
                                        modifier = Modifier.padding(horizontal = 18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item(key = "sessions_header") {
                EditorialSectionEyebrow(
                    text = "Recent Sessions",
                    modifier = Modifier.padding(top = 2.dp),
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
            }

            item(key = "sessions_ledger") {
                CalmCard(modifier = Modifier.fillMaxWidth()) {
                    if (uiState.recentSessions.isEmpty()) {
                        Box(modifier = Modifier.padding(20.dp)) {
                            EmptyHistoryInline(
                                message = "No recorded sessions in this period yet."
                            )
                        }
                    } else {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            uiState.recentSessions.forEachIndexed { index, session ->
                                SessionHistoryLedgerRow(session = session)
                                if (index < uiState.recentSessions.lastIndex) {
                                    EditorialHairline(
                                        modifier = Modifier.padding(horizontal = 18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryRangeSegmentedBar(
    selected: HistoryRange,
    onSelect: (HistoryRange) -> Unit
) {
    val extended = LocalCadenceColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(extended.warmStoneContainer)
            .border(0.75.dp, extended.hairline, RoundedCornerShape(12.dp))
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        HistoryRange.entries.forEach { range ->
            val isSelected = range == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (isSelected) MaterialTheme.colorScheme.surface else Color.Transparent)
                    .then(
                        if (isSelected) Modifier.border(0.75.dp, extended.hairline, RoundedCornerShape(9.dp))
                        else Modifier
                    )
                    .clickable { onSelect(range) }
                    .testTag("history_range_${range.name.lowercase()}"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = range.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isSelected) MaterialTheme.colorScheme.primary else extended.secondaryInk
                )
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
                .height(IntrinsicSize.Min)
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
                modifier = Modifier
                    .fillMaxHeight()
                    .padding(vertical = 4.dp)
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
                modifier = Modifier
                    .fillMaxHeight()
                    .padding(vertical = 4.dp)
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
        Text(
            text = value,
            style = TimerReadoutMedium,
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun AppBreakdownRow(item: AppHistoryBreakdownItem) {
    val extended = LocalCadenceColors.current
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
            progress = { item.shareFraction },
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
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
                text = "${session.dateKey} · ${QuotaEvaluationEngine.formatTimeOfDay(session.startEpochMs)} – ${QuotaEvaluationEngine.formatTimeOfDay(session.endEpochMs)}",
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
