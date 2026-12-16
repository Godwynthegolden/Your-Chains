package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.DisciplineStreakSummary
import com.example.domain.HourlyImpulseCell
import com.example.domain.ImpulseHeatmapSummary
import com.example.domain.QuotaEvaluationEngine
import com.example.ui.theme.EditorialEyebrowStyle
import com.example.ui.theme.LocalCadenceColors
import com.example.ui.theme.TimerDisplayLarge
import com.example.ui.theme.TimerReadoutSmall

@Composable
fun DisciplineAndReclaimedCard(
    streak: DisciplineStreakSummary,
    reclaimedSeconds: Long,
    totalBlockCount: Int,
    reclaimedMinutesPerBlock: Int,
    rangeLabel: String,
    modifier: Modifier = Modifier
) {
    val extended = LocalCadenceColors.current

    CalmCard(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .testTag("discipline_streak_metric"),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.LocalFireDepartment,
                        contentDescription = null,
                        tint = if (streak.currentStreakDays > 0) MaterialTheme.colorScheme.primary else extended.tertiaryInk,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = "DISCIPLINE STREAK",
                        style = EditorialEyebrowStyle,
                        color = extended.tertiaryInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                RollingMetricText(
                    text = if (!streak.hasActiveChains) {
                        "—"
                    } else if (streak.currentStreakDays == 1) {
                        "1 day"
                    } else {
                        "${streak.currentStreakDays} days"
                    },
                    style = TimerDisplayLarge.copy(fontSize = 23.sp),
                    color = if (streak.overriddenToday) extended.warning else MaterialTheme.colorScheme.onSurface
                )

                Text(
                    text = when {
                        !streak.hasActiveChains -> "Add a chain to begin"
                        streak.overriddenToday -> "Reset today · Best ${streak.bestStreakDays}d"
                        streak.bestStreakDays > streak.currentStreakDays -> "Unbroken · Best ${streak.bestStreakDays}d"
                        else -> "No emergency overrides"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = extended.secondaryInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            VerticalDivider(
                thickness = 0.75.dp,
                color = extended.hairline,
                modifier = Modifier
                    .padding(horizontal = 14.dp)
                    .height(54.dp)
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .testTag("time_reclaimed_metric"),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Restore,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = "RECLAIMED · ${rangeLabel.uppercase()}",
                        style = EditorialEyebrowStyle,
                        color = extended.tertiaryInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                RollingMetricText(
                    text = if (reclaimedSeconds > 0L) {
                        QuotaEvaluationEngine.formatReadableMinutes(reclaimedSeconds)
                    } else {
                        "0m"
                    },
                    style = TimerDisplayLarge.copy(fontSize = 23.sp),
                    color = MaterialTheme.colorScheme.primary
                )

                Text(
                    text = if (totalBlockCount > 0) {
                        "$totalBlockCount ${if (totalBlockCount == 1) "block" else "blocks"} × ${reclaimedMinutesPerBlock}m est."
                    } else {
                        "~${reclaimedMinutesPerBlock}m saved per block"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = extended.secondaryInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun ImpulseHeatmapCard(
    heatmap: ImpulseHeatmapSummary,
    rangeLabel: String,
    modifier: Modifier = Modifier
) {
    val extended = LocalCadenceColors.current
    val haptic = LocalHapticFeedback.current
    var selectedHour by remember(heatmap) {
        mutableIntStateOf(heatmap.peakHourOfDay ?: -1)
    }

    val bands = remember {
        listOf(
            "Night" to (0..5),
            "Morning" to (6..11),
            "Afternoon" to (12..17),
            "Evening" to (18..23)
        )
    }

    CalmCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("impulse_heatmap_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Impulse Heatmap",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Blocked attempts by hour · $rangeLabel",
                        style = MaterialTheme.typography.bodySmall,
                        color = extended.secondaryInk
                    )
                }

                if (heatmap.peakWindowLabel != null) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(extended.lockedContainer)
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(extended.locked)
                        )
                        Text(
                            text = "Peak ${heatmap.peakWindowLabel}",
                            style = MaterialTheme.typography.labelSmall,
                            color = extended.onLockedContainer
                        )
                    }
                }
            }

            if (heatmap.cells.size == 24) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    bands.forEach { (bandName, hourRange) ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = bandName,
                                style = MaterialTheme.typography.labelSmall,
                                color = extended.tertiaryInk,
                                modifier = Modifier.width(62.dp),
                                maxLines = 1
                            )
                            hourRange.forEach { hour ->
                                val cell = heatmap.cells[hour]
                                val isSelected = selectedHour == hour
                                HeatmapHourTile(
                                    cell = cell,
                                    isSelected = isSelected,
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        selectedHour = if (isSelected) -1 else hour
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }

            EditorialHairline()

            val inspectedCell = heatmap.cells.getOrNull(selectedHour)
            AnimatedContent(
                targetState = inspectedCell,
                transitionSpec = {
                    fadeIn(tween(180, easing = FastOutSlowInEasing)) togetherWith
                        fadeOut(tween(140, easing = FastOutSlowInEasing))
                },
                label = "heatmap_detail_strip"
            ) { cell ->
                if (cell != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = cell.labelRange,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (cell.count == 0) {
                                    "No blocked attempts during this hour"
                                } else if (cell.topAppName != null) {
                                    "Most resisted: ${cell.topAppName}"
                                } else {
                                    "High-temptation window"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = extended.secondaryInk
                            )
                        }
                        Text(
                            text = "${cell.count} ${if (cell.count == 1) "block" else "blocks"}",
                            style = TimerReadoutSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = if (cell.count > 0) extended.locked else extended.tertiaryInk
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (heatmap.totalBlocks == 0) {
                                "Blocked attempts will illuminate your temptation hours here."
                            } else {
                                "Tap any hour tile to inspect resisted attempts."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = extended.secondaryInk,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        HeatmapLegend()
                    }
                }
            }
        }
    }
}

@Composable
private fun HeatmapHourTile(
    cell: HourlyImpulseCell,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val extended = LocalCadenceColors.current
    val fillColor by animateColorAsState(
        targetValue = heatmapColorForLevel(cell.intensityLevel),
        animationSpec = CadenceMotion.ColorTween,
        label = "heatmap_fill_${cell.hourOfDay}"
    )
    val borderColor by animateColorAsState(
        targetValue = if (isSelected) MaterialTheme.colorScheme.onSurface else extended.hairline.copy(alpha = 0.7f),
        animationSpec = CadenceMotion.ColorTween,
        label = "heatmap_border_${cell.hourOfDay}"
    )
    val scale by animateFloatAsState(
        targetValue = if (isSelected) 1.07f else 1f,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = 460f),
        label = "heatmap_scale_${cell.hourOfDay}"
    )
    val labelColor = when {
        cell.intensityLevel >= 3 -> Color.White
        cell.intensityLevel >= 1 -> extended.onLockedContainer
        else -> extended.tertiaryInk
    }

    Box(
        modifier = modifier
            .height(34.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(8.dp))
            .background(fillColor)
            .border(
                width = if (isSelected) 1.5.dp else 0.5.dp,
                color = borderColor,
                shape = RoundedCornerShape(8.dp)
            )
            .clickable(onClick = onClick)
            .testTag("heatmap_hour_${cell.hourOfDay}"),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = if (cell.count > 0) "${cell.count}" else cell.labelCompact,
            style = TimerReadoutSmall.copy(
                fontSize = 10.5.sp,
                fontWeight = if (cell.count > 0) FontWeight.SemiBold else FontWeight.Normal
            ),
            color = labelColor,
            maxLines = 1
        )
    }
}

@Composable
private fun HeatmapLegend() {
    val extended = LocalCadenceColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text(
            text = "Less",
            style = MaterialTheme.typography.labelSmall,
            color = extended.tertiaryInk
        )
        (0..4).forEach { level ->
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(heatmapColorForLevel(level))
            )
        }
        Text(
            text = "More",
            style = MaterialTheme.typography.labelSmall,
            color = extended.tertiaryInk
        )
    }
}

@Composable
private fun heatmapColorForLevel(level: Int): Color {
    val extended = LocalCadenceColors.current
    return when (level) {
        0 -> extended.warmStoneContainer
        1 -> extended.locked.copy(alpha = 0.20f)
        2 -> extended.locked.copy(alpha = 0.42f)
        3 -> extended.locked.copy(alpha = 0.70f)
        else -> extended.locked
    }
}
