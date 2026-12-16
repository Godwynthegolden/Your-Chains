package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalCadenceColors
import kotlinx.coroutines.delay

/**
 * Cohesive editorial spring physics & timing tokens for Your Chains.
 */
object CadenceMotion {
    val SnappySpring = spring<Float>(
        dampingRatio = 0.78f,
        stiffness = 520f
    )
    val FluidSpring = spring<Float>(
        dampingRatio = 0.84f,
        stiffness = 320f
    )
    val GentleSpring = spring<Float>(
        dampingRatio = 0.88f,
        stiffness = 220f
    )
    val PressSpring = spring<Float>(
        dampingRatio = 0.72f,
        stiffness = Spring.StiffnessMediumLow
    )
    val ColorTween = tween<Color>(
        durationMillis = 220,
        easing = FastOutSlowInEasing
    )
}

/**
 * GPU-accelerated tactile press scale + optional subtle haptic confirmation.
 * Runs purely in the graphicsLayer phase so pressing never triggers layout or recomposition storms.
 */
fun Modifier.tactileClickable(
    enabled: Boolean = true,
    pressedScale: Float = 0.976f,
    enableHaptics: Boolean = true,
    onClick: () -> Unit
): Modifier = composed {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val haptic = LocalHapticFeedback.current
    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled) pressedScale else 1f,
        animationSpec = CadenceMotion.PressSpring,
        label = "tactile_press_scale"
    )

    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(
            interactionSource = interactionSource,
            indication = ripple(),
            enabled = enabled,
            onClick = {
                if (enableHaptics) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
                onClick()
            }
        )
}

/**
 * Isolated pulsing beacon dot. Reading the infinite transition strictly in graphicsLayer
 * ensures pulsing never invalidates parent rows or LazyColumn items.
 */
@Composable
fun LivePulseBeacon(
    color: Color,
    isPulsing: Boolean,
    dotSize: Dp = 7.dp,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.size(dotSize * 2.2f),
        contentAlignment = Alignment.Center
    ) {
        if (isPulsing) {
            val infinite = rememberInfiniteTransition(label = "live_pulse")
            val pulseProgress by infinite.animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 1_800, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Restart
                ),
                label = "pulse_ring"
            )
            Box(
                modifier = Modifier
                    .size(dotSize)
                    .graphicsLayer {
                        val s = 1f + pulseProgress * 1.45f
                        scaleX = s
                        scaleY = s
                        alpha = (1f - pulseProgress) * 0.42f
                    }
                    .clip(CircleShape)
                    .background(color)
            )
        }
        Box(
            modifier = Modifier
                .size(dotSize)
                .clip(CircleShape)
                .background(color)
        )
    }
}

/**
 * Vertical odometer-style animated text readout for numbers, percentages, and durations.
 */
@Composable
fun RollingMetricText(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier
) {
    val animatedColor by animateColorAsState(
        targetValue = color,
        animationSpec = CadenceMotion.ColorTween,
        label = "rolling_metric_color"
    )
    AnimatedContent(
        targetState = text,
        transitionSpec = {
            (slideInVertically(
                animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
                initialOffsetY = { it / 3 }
            ) + fadeIn(animationSpec = tween(200))) togetherWith
                (slideOutVertically(
                    animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
                    targetOffsetY = { -it / 3 }
                ) + fadeOut(animationSpec = tween(160)))
        },
        modifier = modifier,
        label = "rolling_metric_text"
    ) { target ->
        Text(
            text = target,
            style = style,
            color = animatedColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * One-time subtle staggered GPU reveal on initial screen entrance.
 * Uses rememberSaveable so scrolling back never replays distracting entrances.
 */
@Composable
fun EditorialReveal(
    delayMillis: Int = 0,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    var revealed by rememberSaveable { mutableStateOf(false) }
    val progress = remember { Animatable(if (revealed) 1f else 0f) }

    LaunchedEffect(Unit) {
        if (!revealed) {
            if (delayMillis > 0) delay(delayMillis.toLong())
            progress.animateTo(
                targetValue = 1f,
                animationSpec = spring(dampingRatio = 0.86f, stiffness = 340f)
            )
            revealed = true
        }
    }

    val slidePx = with(LocalDensity.current) { 14.dp.toPx() }
    Box(
        modifier = modifier.graphicsLayer {
            val p = progress.value
            alpha = p.coerceIn(0f, 1f)
            translationY = (1f - p) * slidePx
        }
    ) {
        content()
    }
}

@Immutable
data class SegmentedTabOption<T>(
    val value: T,
    val label: String,
    val icon: ImageVector? = null,
    val testTag: String
)

/**
 * Flagship spring-animated sliding-pill segmented control.
 * Renders the moving pill purely via graphicsLayer translation for 120fps smoothness.
 */
@Composable
fun <T> SlidingSegmentedControl(
    options: List<SegmentedTabOption<T>>,
    selectedValue: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 44.dp
) {
    val extended = LocalCadenceColors.current
    val haptic = LocalHapticFeedback.current
    val selectedIndex = remember(options, selectedValue) {
        options.indexOfFirst { it.value == selectedValue }.coerceAtLeast(0)
    }
    val animatedIndex by animateFloatAsState(
        targetValue = selectedIndex.toFloat(),
        animationSpec = CadenceMotion.SnappySpring,
        label = "segmented_pill_slide"
    )

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(13.dp))
            .background(extended.warmStoneContainer)
            .border(0.75.dp, extended.hairline, RoundedCornerShape(13.dp))
            .padding(3.dp)
    ) {
        val count = options.size.coerceAtLeast(1)
        val segmentWidth = maxWidth / count
        val segmentWidthPx = with(LocalDensity.current) { segmentWidth.toPx() }

        // Sliding elevated pill indicator (GPU translation only)
        Box(
            modifier = Modifier
                .width(segmentWidth)
                .fillMaxHeight()
                .graphicsLayer {
                    translationX = animatedIndex * segmentWidthPx
                }
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surface)
                .border(0.75.dp, extended.cardBorder, RoundedCornerShape(10.dp))
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            options.forEach { option ->
                val isSelected = option.value == selectedValue
                val contentColor by animateColorAsState(
                    targetValue = if (isSelected) MaterialTheme.colorScheme.primary else extended.secondaryInk,
                    animationSpec = CadenceMotion.ColorTween,
                    label = "seg_color_${option.testTag}"
                )
                val labelColor by animateColorAsState(
                    targetValue = if (isSelected) MaterialTheme.colorScheme.onSurface else extended.secondaryInk,
                    animationSpec = CadenceMotion.ColorTween,
                    label = "seg_text_${option.testTag}"
                )

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            if (!isSelected) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelect(option.value)
                            }
                        }
                        .testTag(option.testTag),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    if (option.icon != null) {
                        Icon(
                            imageVector = option.icon,
                            contentDescription = null,
                            tint = contentColor,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                    }
                    Text(
                        text = option.label,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (option.icon != null) labelColor else contentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

enum class LedgerSegmentPosition {
    SINGLE,
    TOP,
    MIDDLE,
    BOTTOM
}

fun ledgerSegmentPositionFor(index: Int, totalCount: Int): LedgerSegmentPosition = when {
    totalCount <= 1 -> LedgerSegmentPosition.SINGLE
    index == 0 -> LedgerSegmentPosition.TOP
    index == totalCount - 1 -> LedgerSegmentPosition.BOTTOM
    else -> LedgerSegmentPosition.MIDDLE
}

/**
 * Position-aware architectural ledger surface allowing LazyColumn itemsIndexed(...) to
 * visually stitch into a single continuous editorial card while keeping 100% LazyColumn recycling.
 */
@Composable
fun VirtualizedLedgerSegment(
    position: LedgerSegmentPosition,
    modifier: Modifier = Modifier,
    showBottomHairline: Boolean = position == LedgerSegmentPosition.TOP || position == LedgerSegmentPosition.MIDDLE,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    content: @Composable () -> Unit
) {
    val extended = LocalCadenceColors.current
    val radius = 18.dp
    val shape = remember(position) {
        when (position) {
            LedgerSegmentPosition.SINGLE -> RoundedCornerShape(radius)
            LedgerSegmentPosition.TOP -> RoundedCornerShape(topStart = radius, topEnd = radius)
            LedgerSegmentPosition.MIDDLE -> RoundedCornerShape(0.dp)
            LedgerSegmentPosition.BOTTOM -> RoundedCornerShape(bottomStart = radius, bottomEnd = radius)
        }
    }
    val borderColor = extended.cardBorder
    val sheenColor = extended.cardTopSheen

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .drawWithContent {
                drawContent()
                val stroke = 0.75.dp.toPx()
                val half = stroke / 2f
                val r = radius.toPx()
                val w = size.width
                val h = size.height

                when (position) {
                    LedgerSegmentPosition.SINGLE -> {
                        drawRoundRect(
                            color = borderColor,
                            topLeft = Offset(half, half),
                            size = Size(w - stroke, h - stroke),
                            cornerRadius = CornerRadius(r, r),
                            style = Stroke(width = stroke)
                        )
                        drawLine(
                            color = sheenColor,
                            start = Offset(r, stroke),
                            end = Offset(w - r, stroke),
                            strokeWidth = stroke
                        )
                    }

                    LedgerSegmentPosition.TOP -> {
                        val path = Path().apply {
                            moveTo(half, h)
                            lineTo(half, r)
                            quadraticTo(half, half, r, half)
                            lineTo(w - r, half)
                            quadraticTo(w - half, half, w - half, r)
                            lineTo(w - half, h)
                        }
                        drawPath(path = path, color = borderColor, style = Stroke(width = stroke))
                        drawLine(
                            color = sheenColor,
                            start = Offset(r, stroke),
                            end = Offset(w - r, stroke),
                            strokeWidth = stroke
                        )
                    }

                    LedgerSegmentPosition.MIDDLE -> {
                        drawLine(
                            color = borderColor,
                            start = Offset(half, 0f),
                            end = Offset(half, h),
                            strokeWidth = stroke
                        )
                        drawLine(
                            color = borderColor,
                            start = Offset(w - half, 0f),
                            end = Offset(w - half, h),
                            strokeWidth = stroke
                        )
                    }

                    LedgerSegmentPosition.BOTTOM -> {
                        val path = Path().apply {
                            moveTo(half, 0f)
                            lineTo(half, h - r)
                            quadraticTo(half, h - half, r, h - half)
                            lineTo(w - r, h - half)
                            quadraticTo(w - half, h - half, w - half, h - r)
                            lineTo(w - half, 0f)
                        }
                        drawPath(path = path, color = borderColor, style = Stroke(width = stroke))
                    }
                }
            },
        shape = shape,
        color = containerColor,
        tonalElevation = 0.dp
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            content()
            if (showBottomHairline) {
                EditorialHairline(modifier = Modifier.padding(horizontal = 18.dp))
            }
        }
    }
}
