package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ShowChart
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.QuotaEvaluationEngine
import com.example.ui.theme.EditorialEyebrowStyle
import com.example.ui.theme.LocalCadenceColors
import com.example.ui.theme.TimerReadoutMedium
import com.example.ui.theme.TimerReadoutSmall
import kotlin.math.max
import kotlin.math.roundToInt

enum class TrendChartMode {
    AREA,
    BAR
}

@Immutable
data class DailyAllowancePoint(
    val dateKey: String,
    val dayShortLabel: String,
    val usedSeconds: Long,
    val allowanceSeconds: Long,
    val isToday: Boolean
) {
    val consumptionPercent: Int
        get() = if (allowanceSeconds <= 0L) 0
        else ((usedSeconds.toDouble() / allowanceSeconds.toDouble()) * 100.0).roundToInt().coerceAtLeast(0)
}

@Immutable
data class WeeklyTrendSummary(
    val days: List<DailyAllowancePoint> = emptyList(),
    val dailyAllowanceSeconds: Long = 0L,
    val weeklyTotalSeconds: Long = 0L,
    val averageAllowancePercent: Int = 0
)

@Composable
fun WeeklyAllowanceTrendCard(
    trend: WeeklyTrendSummary,
    modifier: Modifier = Modifier,
    title: String = "Weekly Allowance"
) {
    val extended = LocalCadenceColors.current
    val haptic = LocalHapticFeedback.current
    var chartMode by remember { mutableStateOf(TrendChartMode.AREA) }
    var selectedIndex by remember(trend.days.size) {
        mutableIntStateOf((trend.days.size - 1).coerceAtLeast(0))
    }

    val safeIndex = selectedIndex.coerceIn(0, (trend.days.size - 1).coerceAtLeast(0))
    val selectedDay = trend.days.getOrNull(safeIndex)

    fun selectDayWithHaptic(idx: Int) {
        val clamped = idx.coerceIn(0, (trend.days.size - 1).coerceAtLeast(0))
        if (clamped != selectedIndex) {
            selectedIndex = clamped
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    CalmCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("weekly_trend_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 18.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = if (trend.dailyAllowanceSeconds > 0L) {
                            "Daily cap · ${QuotaEvaluationEngine.formatReadableMinutes(trend.dailyAllowanceSeconds)}"
                        } else {
                            "Add a chain to track daily allowance"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = extended.secondaryInk
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                ChartModeSegmentedToggle(
                    mode = chartMode,
                    onModeChange = { next ->
                        if (next != chartMode) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            chartMode = next
                        }
                    }
                )
            }

            // Luminous hairline-divided editorial inspection strip with rolling counters
            if (selectedDay != null) {
                Spacer(modifier = Modifier.height(14.dp))
                EditorialHairline()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 11.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = if (selectedDay.isToday) {
                                "TODAY · ${selectedDay.dayShortLabel.uppercase()}"
                            } else {
                                selectedDay.dayShortLabel.uppercase()
                            },
                            style = EditorialEyebrowStyle,
                            color = extended.tertiaryInk
                        )
                        Row(
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            RollingMetricText(
                                text = QuotaEvaluationEngine.formatReadableMinutes(selectedDay.usedSeconds),
                                style = TimerReadoutMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "used",
                                style = MaterialTheme.typography.bodySmall,
                                color = extended.secondaryInk,
                                modifier = Modifier.padding(bottom = 2.dp)
                            )
                        }
                    }

                    if (selectedDay.allowanceSeconds > 0L) {
                        val pct = selectedDay.consumptionPercent
                        val pctColor = when {
                            pct >= 100 -> extended.locked
                            pct >= 80 -> extended.warning
                            else -> MaterialTheme.colorScheme.primary
                        }
                        Column(
                            horizontalAlignment = Alignment.End,
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "CAP CONSUMED",
                                style = EditorialEyebrowStyle,
                                color = extended.tertiaryInk
                            )
                            RollingMetricText(
                                text = "$pct%",
                                style = TimerReadoutMedium,
                                color = pctColor
                            )
                        }
                    }
                }
                EditorialHairline()
            }

            Spacer(modifier = Modifier.height(16.dp))

            val maxValueSeconds = remember(trend) {
                val maxUsed = trend.days.maxOfOrNull { it.usedSeconds } ?: 0L
                val benchmark = trend.dailyAllowanceSeconds
                max(maxUsed, benchmark).coerceAtLeast(600L)
            }

            val midLabel = remember(maxValueSeconds) {
                QuotaEvaluationEngine.formatReadableMinutes(maxValueSeconds / 2L)
            }
            val topLabel = remember(maxValueSeconds) {
                QuotaEvaluationEngine.formatReadableMinutes(maxValueSeconds)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top
            ) {
                Column(
                    modifier = Modifier
                        .height(148.dp)
                        .padding(end = 10.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                    horizontalAlignment = Alignment.End
                ) {
                    Text(
                        text = topLabel,
                        style = TimerReadoutSmall,
                        color = extended.tertiaryInk
                    )
                    Text(
                        text = midLabel,
                        style = TimerReadoutSmall,
                        color = extended.tertiaryInk
                    )
                    Text(
                        text = "0m",
                        style = TimerReadoutSmall,
                        color = extended.tertiaryInk
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    AnimatedContent(
                        targetState = chartMode,
                        transitionSpec = {
                            fadeIn(tween(220, easing = FastOutSlowInEasing)) togetherWith
                                fadeOut(tween(160, easing = FastOutSlowInEasing))
                        },
                        label = "trend_chart_mode"
                    ) { activeMode ->
                        when (activeMode) {
                            TrendChartMode.AREA -> {
                                AreaTrendCanvas(
                                    days = trend.days,
                                    selectedIndex = safeIndex,
                                    maxValueSeconds = maxValueSeconds,
                                    dailyAllowanceSeconds = trend.dailyAllowanceSeconds,
                                    onSelectDay = ::selectDayWithHaptic
                                )
                            }

                            TrendChartMode.BAR -> {
                                BarComparisonCanvas(
                                    days = trend.days,
                                    selectedIndex = safeIndex,
                                    maxValueSeconds = maxValueSeconds,
                                    dailyAllowanceSeconds = trend.dailyAllowanceSeconds,
                                    onSelectDay = ::selectDayWithHaptic
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        trend.days.forEachIndexed { index, point ->
                            val isSelected = index == safeIndex
                            val indicatorWidth by animateDpAsState(
                                targetValue = if (isSelected) 14.dp else 0.dp,
                                animationSpec = spring(dampingRatio = 0.78f, stiffness = 440f),
                                label = "day_underline_$index"
                            )
                            val labelColor by animateColorAsState(
                                targetValue = if (isSelected) MaterialTheme.colorScheme.primary else extended.secondaryInk,
                                animationSpec = CadenceMotion.ColorTween,
                                label = "day_color_$index"
                            )
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { selectDayWithHaptic(index) }
                                    .padding(vertical = 4.dp)
                                    .testTag("trend_day_$index"),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    text = point.dayShortLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (isSelected || point.isToday) FontWeight.Bold else FontWeight.Medium,
                                    color = labelColor
                                )
                                Box(
                                    modifier = Modifier
                                        .width(indicatorWidth)
                                        .height(2.dp)
                                        .background(
                                            MaterialTheme.colorScheme.primary,
                                            RoundedCornerShape(2.dp)
                                        )
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            EditorialHairline()
            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    LegendDotItem(
                        color = MaterialTheme.colorScheme.primary,
                        label = "Daily used"
                    )
                    if (trend.dailyAllowanceSeconds > 0L) {
                        LegendDotItem(
                            color = extended.allowanceLine,
                            label = "Allowance cap",
                            isDashed = true
                        )
                    }
                }

                Text(
                    text = if (trend.dailyAllowanceSeconds > 0L) {
                        "Avg ${trend.averageAllowancePercent}% cap"
                    } else {
                        "7d · ${QuotaEvaluationEngine.formatReadableMinutes(trend.weeklyTotalSeconds)}"
                    },
                    style = TimerReadoutSmall,
                    color = extended.secondaryInk
                )
            }
        }
    }
}

@Composable
private fun ChartModeSegmentedToggle(
    mode: TrendChartMode,
    onModeChange: (TrendChartMode) -> Unit
) {
    val extended = LocalCadenceColors.current
    val segmentWidthDp = 36.dp
    val segmentWidthPx = with(LocalDensity.current) { segmentWidthDp.toPx() }
    val slideFraction by animateFloatAsState(
        targetValue = if (mode == TrendChartMode.AREA) 0f else 1f,
        animationSpec = CadenceMotion.SnappySpring,
        label = "chart_mode_pill"
    )

    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(extended.warmStoneContainer)
            .border(0.75.dp, extended.hairline, RoundedCornerShape(10.dp))
            .padding(2.dp)
    ) {
        Box(
            modifier = Modifier
                .size(width = segmentWidthDp, height = 30.dp)
                .graphicsLayer { translationX = slideFraction * segmentWidthPx }
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surface)
                .border(0.75.dp, extended.cardBorder, RoundedCornerShape(8.dp))
        )

        Row {
            ToggleSegmentIcon(
                selected = mode == TrendChartMode.AREA,
                icon = Icons.AutoMirrored.Rounded.ShowChart,
                contentDescription = "Area trend chart",
                tag = "chart_mode_area",
                onClick = { onModeChange(TrendChartMode.AREA) }
            )
            ToggleSegmentIcon(
                selected = mode == TrendChartMode.BAR,
                icon = Icons.Rounded.BarChart,
                contentDescription = "Bar comparison chart",
                tag = "chart_mode_bar",
                onClick = { onModeChange(TrendChartMode.BAR) }
            )
        }
    }
}

@Composable
private fun ToggleSegmentIcon(
    selected: Boolean,
    icon: ImageVector,
    contentDescription: String,
    tag: String,
    onClick: () -> Unit
) {
    val extended = LocalCadenceColors.current
    val tint by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primary else extended.secondaryInk,
        animationSpec = CadenceMotion.ColorTween,
        label = "chart_toggle_$tag"
    )
    Box(
        modifier = Modifier
            .size(width = 36.dp, height = 30.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .testTag(tag),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(17.dp)
        )
    }
}

@Composable
private fun AreaTrendCanvas(
    days: List<DailyAllowancePoint>,
    selectedIndex: Int,
    maxValueSeconds: Long,
    dailyAllowanceSeconds: Long,
    onSelectDay: (Int) -> Unit
) {
    val extended = LocalCadenceColors.current
    val primary = MaterialTheme.colorScheme.primary
    val surfaceColor = MaterialTheme.colorScheme.surface

    val reveal = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        reveal.animateTo(
            targetValue = 1f,
            animationSpec = spring(dampingRatio = 0.86f, stiffness = 210f)
        )
    }

    val animatedSelectedPos by animateFloatAsState(
        targetValue = selectedIndex.toFloat(),
        animationSpec = CadenceMotion.SnappySpring,
        label = "area_crosshair_slide"
    )

    // Pre-allocated drawing primitives (zero GC churn during frame draws!)
    val gridDash = remember { PathEffect.dashPathEffect(floatArrayOf(5f, 7f), 0f) }
    val capDash = remember { PathEffect.dashPathEffect(floatArrayOf(10f, 7f), 0f) }
    val cursorDash = remember { PathEffect.dashPathEffect(floatArrayOf(5f, 5f), 0f) }
    val linePath = remember { Path() }
    val areaPath = remember { Path() }

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(148.dp)
            .pointerInput(days.size) {
                if (days.isEmpty()) return@pointerInput
                detectTapGestures { offset ->
                    val slot = size.width.toFloat() / days.size.toFloat()
                    val idx = (offset.x / slot).toInt().coerceIn(0, days.lastIndex)
                    onSelectDay(idx)
                }
            }
            .pointerInput(days.size) {
                if (days.isEmpty()) return@pointerInput
                detectHorizontalDragGestures { change, _ ->
                    val slot = size.width.toFloat() / days.size.toFloat()
                    val idx = (change.position.x / slot).toInt().coerceIn(0, days.lastIndex)
                    onSelectDay(idx)
                }
            }
    ) {
        val topPad = 10.dp.toPx()
        val bottomPad = 8.dp.toPx()
        val chartHeight = (size.height - topPad - bottomPad).coerceAtLeast(1f)
        val baselineY = topPad + chartHeight
        val progress = reveal.value

        for (step in 0..2) {
            val y = topPad + chartHeight * (step / 2f)
            drawLine(
                color = extended.hairline,
                start = Offset(0f, y),
                end = Offset(size.width, y),
                strokeWidth = 0.75.dp.toPx(),
                pathEffect = if (step == 2) null else gridDash
            )
        }

        if (dailyAllowanceSeconds > 0L) {
            val capRatio = (dailyAllowanceSeconds.toFloat() / maxValueSeconds.toFloat()).coerceIn(0f, 1f)
            val capY = baselineY - (chartHeight * capRatio)
            drawLine(
                color = extended.allowanceLine,
                start = Offset(0f, capY),
                end = Offset(size.width, capY),
                strokeWidth = 1.25.dp.toPx(),
                pathEffect = capDash
            )
        }

        if (days.isEmpty()) return@Canvas

        val slotWidth = size.width / days.size.toFloat()
        val points = days.mapIndexed { index, point ->
            val x = (index * slotWidth) + (slotWidth / 2f)
            val ratio = (point.usedSeconds.toFloat() / maxValueSeconds.toFloat()).coerceIn(0f, 1f) * progress
            val y = baselineY - (chartHeight * ratio)
            Offset(x, y)
        }

        linePath.reset()
        linePath.moveTo(points.first().x, points.first().y)
        for (i in 0 until points.lastIndex) {
            val p0 = points[i]
            val p1 = points[i + 1]
            val midX = (p0.x + p1.x) / 2f
            linePath.cubicTo(midX, p0.y, midX, p1.y, p1.x, p1.y)
        }

        areaPath.reset()
        areaPath.addPath(linePath)
        areaPath.lineTo(points.last().x, baselineY)
        areaPath.lineTo(points.first().x, baselineY)
        areaPath.close()

        drawPath(
            path = areaPath,
            brush = Brush.verticalGradient(
                colors = listOf(extended.chartGradientStart, extended.chartGradientEnd),
                startY = topPad,
                endY = baselineY
            )
        )

        // Smoothly sliding vertical crosshair
        val cursorX = (animatedSelectedPos * slotWidth) + (slotWidth / 2f)
        drawLine(
            color = primary.copy(alpha = 0.28f),
            start = Offset(cursorX, topPad),
            end = Offset(cursorX, baselineY),
            strokeWidth = 1.dp.toPx(),
            pathEffect = cursorDash
        )

        drawPath(
            path = linePath,
            color = primary,
            style = Stroke(
                width = 2.25.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )

        points.forEachIndexed { index, pt ->
            val isSelected = index == selectedIndex
            if (isSelected) {
                drawCircle(
                    color = primary.copy(alpha = 0.16f),
                    radius = 10.dp.toPx(),
                    center = pt
                )
                drawCircle(
                    color = primary,
                    radius = 4.8.dp.toPx(),
                    center = pt
                )
                drawCircle(
                    color = surfaceColor,
                    radius = 2.1.dp.toPx(),
                    center = pt
                )
            } else {
                drawCircle(
                    color = surfaceColor,
                    radius = 3.2.dp.toPx(),
                    center = pt
                )
                drawCircle(
                    color = primary.copy(alpha = 0.8f),
                    radius = 2.1.dp.toPx(),
                    center = pt
                )
            }
        }
    }
}

@Composable
private fun BarComparisonCanvas(
    days: List<DailyAllowancePoint>,
    selectedIndex: Int,
    maxValueSeconds: Long,
    dailyAllowanceSeconds: Long,
    onSelectDay: (Int) -> Unit
) {
    val extended = LocalCadenceColors.current
    val primary = MaterialTheme.colorScheme.primary
    val secondaryBar = MaterialTheme.colorScheme.primaryContainer

    val reveal = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        reveal.animateTo(
            targetValue = 1f,
            animationSpec = spring(dampingRatio = 0.82f, stiffness = 240f)
        )
    }

    val gridDash = remember { PathEffect.dashPathEffect(floatArrayOf(5f, 7f), 0f) }
    val capDash = remember { PathEffect.dashPathEffect(floatArrayOf(10f, 7f), 0f) }

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(148.dp)
            .pointerInput(days.size) {
                if (days.isEmpty()) return@pointerInput
                detectTapGestures { offset ->
                    val slot = size.width.toFloat() / days.size.toFloat()
                    val idx = (offset.x / slot).toInt().coerceIn(0, days.lastIndex)
                    onSelectDay(idx)
                }
            }
            .pointerInput(days.size) {
                if (days.isEmpty()) return@pointerInput
                detectHorizontalDragGestures { change, _ ->
                    val slot = size.width.toFloat() / days.size.toFloat()
                    val idx = (change.position.x / slot).toInt().coerceIn(0, days.lastIndex)
                    onSelectDay(idx)
                }
            }
    ) {
        val topPad = 10.dp.toPx()
        val bottomPad = 8.dp.toPx()
        val chartHeight = (size.height - topPad - bottomPad).coerceAtLeast(1f)
        val baselineY = topPad + chartHeight
        val progress = reveal.value

        for (step in 0..2) {
            val y = topPad + chartHeight * (step / 2f)
            drawLine(
                color = extended.hairline,
                start = Offset(0f, y),
                end = Offset(size.width, y),
                strokeWidth = 0.75.dp.toPx(),
                pathEffect = if (step == 2) null else gridDash
            )
        }

        if (days.isNotEmpty()) {
            val slotWidth = size.width / days.size.toFloat()
            val barWidth = (slotWidth * 0.44f).coerceAtMost(24.dp.toPx())
            val capRatio = if (dailyAllowanceSeconds > 0L) {
                (dailyAllowanceSeconds.toFloat() / maxValueSeconds.toFloat()).coerceIn(0f, 1f)
            } else {
                0f
            }
            val trackHeight = chartHeight * capRatio
            val cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())

            days.forEachIndexed { index, point ->
                val left = (index * slotWidth) + (slotWidth - barWidth) / 2f

                if (trackHeight > 4.dp.toPx()) {
                    drawRoundRect(
                        color = extended.warmStoneContainer,
                        topLeft = Offset(left, baselineY - trackHeight),
                        size = Size(barWidth, trackHeight),
                        cornerRadius = cornerRadius
                    )
                }

                val usedRatio = (point.usedSeconds.toFloat() / maxValueSeconds.toFloat()).coerceIn(0f, 1f) * progress
                val minHeight = if (point.usedSeconds > 0L) 6.dp.toPx() else 3.dp.toPx()
                val usedHeight = (chartHeight * usedRatio).coerceAtLeast(minHeight * progress.coerceAtLeast(0.15f))
                val barColor = when {
                    point.consumptionPercent >= 100 && index == selectedIndex -> extended.locked
                    point.consumptionPercent >= 80 && index == selectedIndex -> extended.warning
                    index == selectedIndex -> primary
                    point.usedSeconds > 0L -> secondaryBar
                    else -> extended.subtleTrack
                }

                drawRoundRect(
                    color = barColor,
                    topLeft = Offset(left, baselineY - usedHeight),
                    size = Size(barWidth, usedHeight),
                    cornerRadius = cornerRadius
                )
            }
        }

        if (dailyAllowanceSeconds > 0L) {
            val capRatio = (dailyAllowanceSeconds.toFloat() / maxValueSeconds.toFloat()).coerceIn(0f, 1f)
            val capY = baselineY - (chartHeight * capRatio)
            drawLine(
                color = extended.allowanceLine,
                start = Offset(0f, capY),
                end = Offset(size.width, capY),
                strokeWidth = 1.25.dp.toPx(),
                pathEffect = capDash
            )
        }
    }
}

@Composable
private fun LegendDotItem(
    color: Color,
    label: String,
    isDashed: Boolean = false
) {
    val extended = LocalCadenceColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        if (isDashed) {
            Box(
                modifier = Modifier
                    .width(12.dp)
                    .height(1.75.dp)
                    .background(color, RoundedCornerShape(2.dp))
            )
        } else {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(color)
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = extended.secondaryInk
        )
    }
}
