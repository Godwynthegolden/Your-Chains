package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.domain.QuotaStatus
import com.example.ui.theme.EditorialEyebrowStyle
import com.example.ui.theme.LocalCadenceColors
import kotlin.math.roundToInt

/**
 * Zero-jank app icon badge backed by process-wide LruCache and off-thread IO decoding.
 * Cache hits render in 0ms synchronously without flicker; cache misses decode off-thread and fade in cleanly.
 */
@Composable
fun AppIconBadge(
    packageName: String,
    appName: String,
    modifier: Modifier = Modifier,
    size: Dp = 42.dp
) {
    val context = LocalContext.current
    val targetPx = with(LocalDensity.current) { (size * 1.5f).toPx().roundToInt().coerceIn(64, 144) }
    val cached = AppIconCache.getCached(packageName)

    val bitmap by produceState(initialValue = cached, key1 = packageName) {
        if (value == null && packageName.isNotEmpty()) {
            value = AppIconCache.load(context, packageName, targetPx)
        }
    }

    val shape = RoundedCornerShape(12.dp)
    if (bitmap != null) {
        val alphaAnim by animateFloatAsState(
            targetValue = 1f,
            animationSpec = tween(durationMillis = if (cached != null) 0 else 160),
            label = "icon_fade"
        )
        Image(
            bitmap = bitmap!!,
            contentDescription = "$appName icon",
            modifier = modifier
                .size(size)
                .clip(shape)
                .graphicsLayer { alpha = alphaAnim }
        )
    } else {
        Box(
            modifier = modifier
                .size(size)
                .clip(shape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = appName.firstOrNull()?.uppercase() ?: "A",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
fun QuotaProgressRing(
    progress: Float,
    status: QuotaStatus,
    modifier: Modifier = Modifier,
    size: Dp = 50.dp,
    strokeWidth: Dp = 3.5.dp,
    centerContent: @Composable () -> Unit = {}
) {
    val extended = LocalCadenceColors.current
    val targetColor = when (status) {
        QuotaStatus.READY, QuotaStatus.ACTIVE -> MaterialTheme.colorScheme.primary
        QuotaStatus.WARNING -> extended.warning
        QuotaStatus.LOCKED -> extended.locked
        QuotaStatus.PAUSED -> extended.tertiaryInk
    }
    val activeColor by animateColorAsState(
        targetValue = targetColor,
        animationSpec = CadenceMotion.ColorTween,
        label = "quota_ring_color"
    )
    val trackColor = extended.subtleTrack
    val animatedSweep by animateFloatAsState(
        targetValue = (progress.coerceIn(0f, 1f) * 360f),
        animationSpec = spring(dampingRatio = 0.86f, stiffness = 240f),
        label = "quota_ring_sweep"
    )

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val strokePx = strokeWidth.toPx()
            val inset = strokePx / 2f + 1.dp.toPx()
            val arcSize = Size(
                (this.size.width - inset * 2f).coerceAtLeast(1f),
                (this.size.height - inset * 2f).coerceAtLeast(1f)
            )
            val topLeft = Offset(inset, inset)

            drawArc(
                color = trackColor,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
            if (animatedSweep > 0.5f) {
                // Soft ambient outer halo for active/warning/locked rings
                if (status != QuotaStatus.PAUSED) {
                    drawArc(
                        color = activeColor.copy(alpha = 0.16f),
                        startAngle = -90f,
                        sweepAngle = animatedSweep,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokePx * 1.9f, cap = StrokeCap.Round)
                    )
                }
                drawArc(
                    color = activeColor,
                    startAngle = -90f,
                    sweepAngle = animatedSweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round)
                )
            }
        }
        centerContent()
    }
}

/**
 * Quiet editorial dot-and-word status indicator with subtle pulsing beacon when live.
 */
@Composable
fun EditorialStatusLabel(
    status: QuotaStatus,
    isLiveInForeground: Boolean = false,
    modifier: Modifier = Modifier
) {
    val extended = LocalCadenceColors.current
    val (label, dotColor, textColor) = when {
        status == QuotaStatus.LOCKED -> Triple("Locked", extended.locked, extended.locked)
        status == QuotaStatus.PAUSED -> Triple("Paused", extended.tertiaryInk, extended.secondaryInk)
        isLiveInForeground -> Triple("Active", MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primary)
        status == QuotaStatus.WARNING -> Triple("Low", extended.warning, extended.warning)
        status == QuotaStatus.ACTIVE -> Triple("In Window", MaterialTheme.colorScheme.primary, extended.secondaryInk)
        else -> Triple("Ready", extended.tertiaryInk, extended.secondaryInk)
    }

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (isLiveInForeground || status == QuotaStatus.WARNING) {
            LivePulseBeacon(
                color = dotColor,
                isPulsing = true,
                dotSize = 6.dp
            )
        } else {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun EditorialHairline(
    modifier: Modifier = Modifier
) {
    val extended = LocalCadenceColors.current
    HorizontalDivider(
        modifier = modifier.fillMaxWidth(),
        thickness = 0.75.dp,
        color = extended.hairline
    )
}

@Composable
fun EditorialSectionEyebrow(
    text: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null
) {
    val extended = LocalCadenceColors.current
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = text.uppercase(),
            style = EditorialEyebrowStyle,
            color = extended.secondaryInk
        )
        if (trailing != null) {
            trailing()
        }
    }
}

@Immutable
data class DayBarPoint(
    val dateKey: String,
    val dayShortLabel: String,
    val totalSeconds: Long,
    val isToday: Boolean
)

/**
 * Architectural editorial ledger sheet with crisp 0.75.dp stone hairline boundary
 * and delicate top-edge sheen highlight.
 */
@Composable
fun CalmCard(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    content: @Composable () -> Unit
) {
    val extended = LocalCadenceColors.current
    val sheenColor = extended.cardTopSheen
    val radius = 18.dp
    Surface(
        modifier = modifier
            .border(
                width = 0.75.dp,
                color = extended.cardBorder,
                shape = RoundedCornerShape(radius)
            )
            .drawWithContent {
                drawContent()
                val r = radius.toPx()
                val stroke = 0.75.dp.toPx()
                drawLine(
                    color = sheenColor,
                    start = Offset(r, stroke),
                    end = Offset(size.width - r, stroke),
                    strokeWidth = stroke
                )
            },
        shape = RoundedCornerShape(radius),
        color = containerColor,
        tonalElevation = 0.dp
    ) {
        content()
    }
}
