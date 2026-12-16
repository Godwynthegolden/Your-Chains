package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.domain.QuotaStatus
import com.example.ui.theme.EditorialEyebrowStyle
import com.example.ui.theme.LocalCadenceColors

private fun drawableToBitmap(drawable: Drawable, sizePx: Int = 96): ImageBitmap {
    if (drawable is BitmapDrawable && drawable.bitmap != null) {
        return drawable.bitmap.asImageBitmap()
    }
    val width = drawable.intrinsicWidth.takeIf { it > 0 }?.coerceAtMost(sizePx) ?: sizePx
    val height = drawable.intrinsicHeight.takeIf { it > 0 }?.coerceAtMost(sizePx) ?: sizePx
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    drawable.setBounds(0, 0, canvas.width, canvas.height)
    drawable.draw(canvas)
    return bitmap.asImageBitmap()
}

@Composable
fun AppIconBadge(
    packageName: String,
    appName: String,
    modifier: Modifier = Modifier,
    size: Dp = 42.dp
) {
    val context = LocalContext.current
    val bitmap = remember(packageName) {
        runCatching {
            val drawable = context.packageManager.getApplicationIcon(packageName)
            drawableToBitmap(drawable)
        }.getOrNull()
    }

    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = "$appName icon",
            modifier = modifier
                .size(size)
                .clip(RoundedCornerShape(12.dp))
        )
    } else {
        Box(
            modifier = modifier
                .size(size)
                .clip(RoundedCornerShape(12.dp))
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
    val activeColor = when (status) {
        QuotaStatus.READY, QuotaStatus.ACTIVE -> MaterialTheme.colorScheme.primary
        QuotaStatus.WARNING -> extended.warning
        QuotaStatus.LOCKED -> extended.locked
        QuotaStatus.PAUSED -> extended.tertiaryInk
    }
    val trackColor = extended.subtleTrack
    val animatedSweep by animateFloatAsState(
        targetValue = (progress.coerceIn(0f, 1f) * 360f),
        animationSpec = spring(dampingRatio = 0.88f, stiffness = 240f),
        label = "quota_ring_sweep"
    )

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val strokePx = strokeWidth.toPx()
            val inset = strokePx / 2f
            val arcSize = Size(this.size.width - strokePx, this.size.height - strokePx)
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
 * Quiet editorial dot-and-word status indicator replacing loud filled pills.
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
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(dotColor)
        )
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

data class DayBarPoint(
    val dateKey: String,
    val dayShortLabel: String,
    val totalSeconds: Long,
    val isToday: Boolean
)

/**
 * Architectural editorial ledger sheet with crisp 0.75.dp stone hairline boundary.
 */
@Composable
fun CalmCard(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    content: @Composable () -> Unit
) {
    val extended = LocalCadenceColors.current
    Surface(
        modifier = modifier.border(
            width = 0.75.dp,
            color = extended.cardBorder,
            shape = RoundedCornerShape(18.dp)
        ),
        shape = RoundedCornerShape(18.dp),
        color = containerColor,
        tonalElevation = 0.dp
    ) {
        content()
    }
}
