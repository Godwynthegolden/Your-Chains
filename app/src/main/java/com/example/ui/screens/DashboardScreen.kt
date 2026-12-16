package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AddLink
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.QueryStats
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.AppLimitRuleEntity
import com.example.domain.QuotaEvaluationEngine
import com.example.domain.QuotaStatus
import com.example.service.ProtectionHealth
import com.example.ui.DashboardUiState
import com.example.ui.MonitoredAppCardModel
import com.example.ui.components.AppIconBadge
import com.example.ui.components.CalmCard
import com.example.ui.components.EditorialHairline
import com.example.ui.components.EditorialSectionEyebrow
import com.example.ui.components.EditorialStatusLabel
import com.example.ui.components.QuotaProgressRing
import com.example.ui.components.WeeklyAllowanceTrendCard
import com.example.ui.theme.EditorialBrandDisplay
import com.example.ui.theme.EditorialEyebrowStyle
import com.example.ui.theme.EditorialMottoStyle
import com.example.ui.theme.EditorialSectionHeading
import com.example.ui.theme.LocalCadenceColors
import com.example.ui.theme.TimerReadoutMedium
import com.example.ui.theme.TimerReadoutSmall

@Composable
fun DashboardScreen(
    uiState: DashboardUiState,
    onAddLimitClick: () -> Unit,
    onRuleCardClick: (AppLimitRuleEntity) -> Unit,
    onRequestAccessibility: () -> Unit,
    onRequestUsageAccess: () -> Unit,
    onRequestNotifications: () -> Unit,
    onSetupPinClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val extended = LocalCadenceColors.current

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter
    ) {
        // Subtle architectural stone & eucalyptus canopy fading gently into canvas
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(210.dp)
                .align(Alignment.TopCenter)
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_chains_editorial_1797383516978),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .alpha(0.22f)
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.background.copy(alpha = 0.2f),
                                MaterialTheme.colorScheme.background.copy(alpha = 0.78f),
                                MaterialTheme.colorScheme.background
                            )
                        )
                    )
            )
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp),
            contentPadding = PaddingValues(
                start = 20.dp,
                end = 20.dp,
                top = 18.dp,
                bottom = 112.dp
            ),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            item(key = "header") {
                YourChainsEditorialHeader(health = uiState.health)
            }

            if (!uiState.health.isFullyProtected) {
                item(key = "setup_notice") {
                    ExpandableProtectionNotice(
                        health = uiState.health,
                        onRequestAccessibility = onRequestAccessibility,
                        onRequestUsageAccess = onRequestUsageAccess,
                        onRequestNotifications = onRequestNotifications
                    )
                }
            }

            if (uiState.monitoredApps.isNotEmpty() && !uiState.settings.isPinConfigured) {
                item(key = "pin_nudge") {
                    QuietPinNudgeRow(onSetupPinClick = onSetupPinClick)
                }
            }

            item(key = "editorial_stat_strip") {
                EditorialMetricsStrip(uiState = uiState)
            }

            item(key = "weekly_trend") {
                WeeklyAllowanceTrendCard(
                    trend = uiState.weeklyTrend,
                    title = "Weekly Allowance"
                )
            }

            item(key = "section_title") {
                EditorialSectionEyebrow(
                    text = "Active Chains",
                    modifier = Modifier.padding(top = 4.dp),
                    trailing = {
                        if (uiState.monitoredApps.isNotEmpty()) {
                            Text(
                                text = "${uiState.monitoredApps.size} ${if (uiState.monitoredApps.size == 1) "app" else "apps"}",
                                style = TimerReadoutSmall,
                                color = extended.secondaryInk
                            )
                        }
                    }
                )
            }

            if (uiState.monitoredApps.isEmpty()) {
                item(key = "empty_state") {
                    EmptyRulesCard(onAddLimitClick = onAddLimitClick)
                }
            } else {
                // Unified architectural editorial ledger sheet with inset 0.75.dp hairlines
                item(key = "active_chains_ledger") {
                    CalmCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            uiState.monitoredApps.forEachIndexed { index, cardModel ->
                                MonitoredAppLedgerRow(
                                    model = cardModel,
                                    isPinProtected = uiState.settings.isPinConfigured,
                                    onClick = { onRuleCardClick(cardModel.rule) }
                                )
                                if (index < uiState.monitoredApps.lastIndex) {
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
private fun YourChainsEditorialHeader(health: ProtectionHealth) {
    val extended = LocalCadenceColors.current
    val isReady = health.isBlockingCapable

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 2.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.dashboard_title),
                style = EditorialBrandDisplay,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.testTag("app_brand_title")
            )

            // Quiet architectural status dot + label (zero loud bordered capsules)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(top = 4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(
                            if (isReady) MaterialTheme.colorScheme.primary else extended.warning
                        )
                )
                Text(
                    text = if (isReady) "ARMED" else "SETUP",
                    style = EditorialEyebrowStyle,
                    color = if (isReady) MaterialTheme.colorScheme.primary else extended.warning
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Delicate botanical accent rule separating brand title and motto
        Box(
            modifier = Modifier
                .width(26.dp)
                .height(1.5.dp)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.55f))
        )

        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = stringResource(R.string.app_motto),
            style = EditorialMottoStyle,
            color = extended.secondaryInk,
            modifier = Modifier.testTag("app_brand_motto")
        )
    }
}

/**
 * Single hairline-divided architectural stat strip replacing three separate boxed cards.
 */
@Composable
private fun EditorialMetricsStrip(uiState: DashboardUiState) {
    val extended = LocalCadenceColors.current
    val remainingDaily = (uiState.dailyAllowanceSeconds - uiState.todayUsageSeconds).coerceAtLeast(0L)

    Column(modifier = Modifier.fillMaxWidth()) {
        EditorialHairline()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
                .padding(vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            EditorialMetricCell(
                label = "USED TODAY",
                value = QuotaEvaluationEngine.formatReadableMinutes(uiState.todayUsageSeconds),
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

            EditorialMetricCell(
                label = "DAILY LEFT",
                value = if (uiState.dailyAllowanceSeconds > 0L) {
                    QuotaEvaluationEngine.formatReadableMinutes(remainingDaily)
                } else {
                    "—"
                },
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

            EditorialMetricCell(
                label = if (uiState.lockedCount > 0) "${uiState.lockedCount} LOCKED" else "BLOCKED",
                value = "${uiState.todayBlockCount}",
                valueColor = if (uiState.todayBlockCount > 0 || uiState.lockedCount > 0) {
                    extended.locked
                } else {
                    MaterialTheme.colorScheme.onBackground
                },
                modifier = Modifier
                    .weight(0.85f)
                    .padding(start = 14.dp)
            )
        }
        EditorialHairline()
    }
}

@Composable
private fun EditorialMetricCell(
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

/**
 * Compact expandable editorial notice bar so setup checklist never dominates the dashboard viewport.
 */
@Composable
private fun ExpandableProtectionNotice(
    health: ProtectionHealth,
    onRequestAccessibility: () -> Unit,
    onRequestUsageAccess: () -> Unit,
    onRequestNotifications: () -> Unit
) {
    val extended = LocalCadenceColors.current
    var expanded by rememberSaveable { mutableStateOf(false) }

    CalmCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 16.dp, vertical = 14.dp)
                    .testTag("protection_setup_toggle"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(extended.warning)
                    )
                    Column {
                        Text(
                            text = "Protection setup · ${health.completedCount}/3 granted",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (expanded) {
                                "Grant permissions below to enforce hard locks"
                            } else {
                                "Tap to enable real-time app blocking"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = extended.secondaryInk
                        )
                    }
                }
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) "Collapse setup" else "Expand setup",
                    tint = extended.secondaryInk,
                    modifier = Modifier.size(20.dp)
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    EditorialHairline(modifier = Modifier.padding(horizontal = 16.dp))
                    PermissionNoticeRow(
                        icon = Icons.Rounded.Shield,
                        title = stringResource(R.string.perm_accessibility_title),
                        subtitle = stringResource(R.string.perm_accessibility_desc),
                        granted = health.accessibilityEnabled,
                        tag = "grant_accessibility_row",
                        onClick = onRequestAccessibility
                    )
                    EditorialHairline(modifier = Modifier.padding(horizontal = 16.dp))
                    PermissionNoticeRow(
                        icon = Icons.Rounded.QueryStats,
                        title = stringResource(R.string.perm_usage_title),
                        subtitle = stringResource(R.string.perm_usage_desc),
                        granted = health.usageAccessGranted,
                        tag = "grant_usage_row",
                        onClick = onRequestUsageAccess
                    )
                    EditorialHairline(modifier = Modifier.padding(horizontal = 16.dp))
                    PermissionNoticeRow(
                        icon = Icons.Rounded.NotificationsNone,
                        title = stringResource(R.string.perm_notifications_title),
                        subtitle = stringResource(R.string.perm_notifications_desc),
                        granted = health.notificationsGranted,
                        tag = "grant_notifications_row",
                        onClick = onRequestNotifications
                    )
                }
            }
        }
    }
}

@Composable
private fun PermissionNoticeRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    granted: Boolean,
    tag: String,
    onClick: () -> Unit
) {
    val extended = LocalCadenceColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (granted) Icons.Rounded.CheckCircle else icon,
            contentDescription = null,
            tint = if (granted) MaterialTheme.colorScheme.primary else extended.secondaryInk,
            modifier = Modifier.size(19.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = extended.secondaryInk
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        if (granted) {
            Text(
                text = "Active",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
        } else {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = "Open settings",
                tint = extended.tertiaryInk,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun QuietPinNudgeRow(onSetupPinClick: () -> Unit) {
    val extended = LocalCadenceColors.current
    CalmCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.Security,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(19.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Guardian PIN",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Lock rules against impulse edits during cooldowns",
                    style = MaterialTheme.typography.bodySmall,
                    color = extended.secondaryInk
                )
            }
            TextButton(
                onClick = onSetupPinClick,
                modifier = Modifier.testTag("setup_pin_banner_button")
            ) {
                Text(
                    text = "Set PIN",
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    }
}

/**
 * Single crisp row inside the unified Active Chains ledger.
 * Eliminates boxed icon frames, loud filled status pills, and duplicate linear progress bars.
 */
@Composable
private fun MonitoredAppLedgerRow(
    model: MonitoredAppCardModel,
    isPinProtected: Boolean,
    onClick: () -> Unit
) {
    val extended = LocalCadenceColors.current
    val rule = model.rule
    val eval = model.evaluation

    val ringProgress = when (eval.status) {
        QuotaStatus.LOCKED -> {
            val totalWindowMs = (rule.windowHours.coerceAtLeast(1) * 3_600_000L).toFloat()
            (1f - (eval.cooldownRemainingMs.toFloat() / totalWindowMs)).coerceIn(0f, 1f)
        }

        else -> eval.remainingFraction
    }

    val accentColor = when (eval.status) {
        QuotaStatus.LOCKED -> extended.locked
        QuotaStatus.WARNING -> extended.warning
        QuotaStatus.PAUSED -> extended.secondaryInk
        else -> MaterialTheme.colorScheme.primary
    }

    val primaryTimeText = when (eval.status) {
        QuotaStatus.LOCKED -> "Unlocks in ${QuotaEvaluationEngine.formatCooldownCompact(eval.cooldownRemainingMs)}"
        QuotaStatus.PAUSED -> "Chain paused"
        QuotaStatus.READY -> "${rule.limitMinutes}m ready"
        QuotaStatus.ACTIVE, QuotaStatus.WARNING ->
            "${QuotaEvaluationEngine.formatDurationClock(eval.remainingSeconds)} remaining"
    }

    val scheduleSubtitle = when (eval.status) {
        QuotaStatus.LOCKED -> {
            val unlockStr = eval.windowEndEpochMs?.let { QuotaEvaluationEngine.formatTimeOfDay(it) } ?: ""
            "Resets at $unlockStr · ${rule.limitMinutes}m / ${rule.windowHours}h"
        }

        QuotaStatus.READY -> "${rule.limitMinutes}m per ${rule.windowHours}h · Starts on open"
        QuotaStatus.PAUSED -> "${rule.limitMinutes}m per ${rule.windowHours}h · Not enforcing"
        QuotaStatus.ACTIVE, QuotaStatus.WARNING -> {
            val endStr = eval.windowEndEpochMs?.let { QuotaEvaluationEngine.formatTimeOfDay(it) } ?: ""
            "${QuotaEvaluationEngine.formatReadableMinutes(eval.usedSeconds)} of ${rule.limitMinutes}m · Resets $endStr"
        }
    }

    val ringCenterText = when (eval.status) {
        QuotaStatus.LOCKED -> "0m"
        QuotaStatus.PAUSED -> "—"
        else -> "${((eval.remainingSeconds + 59L) / 60L)}m"
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 16.dp)
            .testTag("rule_card_${rule.packageName}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AppIconBadge(
            packageName = rule.packageName,
            appName = rule.appName,
            size = 42.dp
        )

        Spacer(modifier = Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = rule.appName,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                EditorialStatusLabel(
                    status = eval.status,
                    isLiveInForeground = model.isLiveInForeground
                )
            }

            Spacer(modifier = Modifier.height(3.dp))

            Text(
                text = primaryTimeText,
                style = TimerReadoutSmall.copy(fontWeight = FontWeight.SemiBold),
                color = accentColor
            )

            Spacer(modifier = Modifier.height(2.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = scheduleSubtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = extended.secondaryInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (isPinProtected) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = "PIN protected rule",
                        tint = extended.tertiaryInk,
                        modifier = Modifier.size(12.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        QuotaProgressRing(
            progress = ringProgress,
            status = eval.status,
            size = 48.dp,
            strokeWidth = 3.5.dp
        ) {
            Text(
                text = ringCenterText,
                style = TimerReadoutSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun EmptyRulesCard(onAddLimitClick: () -> Unit) {
    val extended = LocalCadenceColors.current
    CalmCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_chains_editorial_1797383516978),
                contentDescription = "Your Chains botanical stone illustration",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(136.dp)
            )
            Column(
                modifier = Modifier.padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = stringResource(R.string.empty_rules_title),
                    style = EditorialSectionHeading,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.empty_rules_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = extended.secondaryInk
                )
                Spacer(modifier = Modifier.height(20.dp))
                Button(
                    onClick = onAddLimitClick,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("empty_add_limit_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AddLink,
                        contentDescription = null,
                        modifier = Modifier.size(19.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.add_app_limit),
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}
