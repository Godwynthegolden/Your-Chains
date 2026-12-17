package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AddLink
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.QueryStats
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.AppLimitRuleEntity
import com.example.data.local.ChainBundleWithMembers
import com.example.domain.EmergencyPassState
import com.example.domain.QuotaEvaluationEngine
import com.example.domain.QuotaStatus
import com.example.service.ProtectionHealth
import com.example.ui.ActiveChainLedgerItem
import com.example.ui.DashboardUiState
import com.example.ui.MonitoredAppCardModel
import com.example.ui.MonitoredBundleCardModel
import com.example.ui.components.AppIconBadge
import com.example.ui.components.CalmCard
import com.example.ui.components.EditorialHairline
import com.example.ui.components.EditorialReveal
import com.example.ui.components.EditorialSectionEyebrow
import com.example.ui.components.EditorialStatusLabel
import com.example.ui.components.LivePulseBeacon
import com.example.ui.components.QuotaProgressRing
import com.example.ui.components.RollingMetricText
import com.example.ui.components.VirtualizedLedgerSegment
import com.example.ui.components.VoluntaryIntervalLockCardButton
import com.example.ui.components.WeeklyAllowanceTrendCard
import com.example.ui.components.ledgerSegmentPositionFor
import com.example.ui.components.tactileClickable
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
    onAddBundleClick: () -> Unit,
    onRuleCardClick: (AppLimitRuleEntity) -> Unit,
    onBundleCardClick: (ChainBundleWithMembers) -> Unit,
    onVoluntaryLockRuleClick: (AppLimitRuleEntity) -> Unit = {},
    onVoluntaryLockBundleClick: (ChainBundleWithMembers) -> Unit = {},
    onRequestAccessibility: () -> Unit,
    onReconnectAccessibility: () -> Unit = onRequestAccessibility,
    onVerifyEngine: () -> Unit = {},
    onRequestUsageAccess: () -> Unit,
    onRequestNotifications: () -> Unit,
    onOpenRestrictedGuide: () -> Unit,
    onSetupPinClick: () -> Unit,
    onFabExpandedChange: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val extended = LocalCadenceColors.current
    val listState = rememberLazyListState()
    val parallaxFadeDistancePx = with(LocalDensity.current) { 210.dp.toPx() }

    val isAtTop by remember {
        derivedStateOf {
            listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset < 64
        }
    }
    LaunchedEffect(isAtTop) {
        onFabExpandedChange(isAtTop)
    }

    val backgroundColor = MaterialTheme.colorScheme.background
    val canopyBrush = remember(backgroundColor) {
        Brush.verticalGradient(
            colors = listOf(
                backgroundColor.copy(alpha = 0.16f),
                backgroundColor.copy(alpha = 0.74f),
                backgroundColor
            )
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(backgroundColor),
        contentAlignment = Alignment.TopCenter
    ) {
        // GPU-accelerated parallax stone & eucalyptus canopy (zero recompositions during scroll!)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(220.dp)
                .align(Alignment.TopCenter)
                .graphicsLayer {
                    val scrollPx = if (listState.firstVisibleItemIndex == 0) {
                        listState.firstVisibleItemScrollOffset.toFloat()
                    } else {
                        parallaxFadeDistancePx * 1.5f
                    }
                    translationY = -(scrollPx * 0.42f)
                    alpha = (1f - (scrollPx / parallaxFadeDistancePx)).coerceIn(0f, 1f)
                }
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_chains_editorial_1797383516978),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .alpha(0.24f)
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(canopyBrush)
            )
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp),
            contentPadding = PaddingValues(
                start = 20.dp,
                end = 20.dp,
                top = 18.dp,
                bottom = 112.dp
            )
        ) {
            item(key = "header", contentType = "header") {
                EditorialReveal(delayMillis = 0) {
                    YourChainsEditorialHeader(health = uiState.health)
                }
                Spacer(modifier = Modifier.height(20.dp))
            }

            if (uiState.health.accessibilityNeedsReconnect) {
                item(key = "post_update_reconnect", contentType = "post_update_reconnect") {
                    EditorialReveal(delayMillis = 25) {
                        PostUpdateReconnectCard(
                            health = uiState.health,
                            onReconnectClick = onReconnectAccessibility,
                            onVerifyClick = onVerifyEngine
                        )
                    }
                    Spacer(modifier = Modifier.height(20.dp))
                }
            }

            val needsSetupChecklist = !uiState.health.usageAccessGranted ||
                !uiState.health.notificationsGranted ||
                (!uiState.health.accessibilityEnabledInSettings && !uiState.health.accessibilityConnected)

            if (needsSetupChecklist) {
                item(key = "setup_notice", contentType = "setup_notice") {
                    EditorialReveal(delayMillis = 35) {
                        ExpandableProtectionNotice(
                            health = uiState.health,
                            onRequestAccessibility = onRequestAccessibility,
                            onRequestUsageAccess = onRequestUsageAccess,
                            onRequestNotifications = onRequestNotifications,
                            onOpenRestrictedGuide = onOpenRestrictedGuide
                        )
                    }
                    Spacer(modifier = Modifier.height(20.dp))
                }
            }

            if (uiState.activeChains.isNotEmpty() && !uiState.settings.isPinConfigured) {
                item(key = "pin_nudge", contentType = "pin_nudge") {
                    EditorialReveal(delayMillis = 55) {
                        QuietPinNudgeRow(onSetupPinClick = onSetupPinClick)
                    }
                    Spacer(modifier = Modifier.height(20.dp))
                }
            }

            item(key = "editorial_stat_strip", contentType = "stat_strip") {
                EditorialReveal(delayMillis = 65) {
                    EditorialMetricsStrip(uiState = uiState)
                }
                Spacer(modifier = Modifier.height(20.dp))
            }

            item(key = "weekly_trend", contentType = "weekly_trend") {
                EditorialReveal(delayMillis = 100) {
                    WeeklyAllowanceTrendCard(
                        trend = uiState.weeklyTrend,
                        title = "Weekly Allowance"
                    )
                }
                Spacer(modifier = Modifier.height(24.dp))
            }

            item(key = "section_title", contentType = "section_title") {
                EditorialSectionEyebrow(
                    text = "Active Chains",
                    trailing = {
                        if (uiState.activeChains.isNotEmpty()) {
                            val totalCount = uiState.activeChains.size
                            val bundleCount = uiState.monitoredBundles.size
                            val summaryText = if (bundleCount > 0) {
                                "$totalCount chains · $bundleCount bundled"
                            } else {
                                "$totalCount ${if (totalCount == 1) "chain" else "chains"}"
                            }
                            Text(
                                text = summaryText,
                                style = TimerReadoutSmall,
                                color = extended.secondaryInk
                            )
                        }
                    }
                )
                Spacer(modifier = Modifier.height(12.dp))
            }

            if (uiState.activeChains.isEmpty()) {
                item(key = "empty_state", contentType = "empty_state") {
                    EditorialReveal(delayMillis = 130) {
                        EmptyRulesCard(
                            onAddLimitClick = onAddLimitClick,
                            onAddBundleClick = onAddBundleClick
                        )
                    }
                }
            } else {
                // Fully virtualized architectural ledger rows with smooth placement animations
                itemsIndexed(
                    items = uiState.activeChains,
                    key = { _, item -> item.stableKey },
                    contentType = { _, item ->
                        when (item) {
                            is ActiveChainLedgerItem.Standalone -> "chain_standalone"
                            is ActiveChainLedgerItem.Bundled -> "chain_bundled"
                        }
                    }
                ) { index, item ->
                    val position = ledgerSegmentPositionFor(index, uiState.activeChains.size)
                    VirtualizedLedgerSegment(
                        position = position,
                        modifier = Modifier.animateItem(
                            placementSpec = spring(dampingRatio = 0.85f, stiffness = 360f)
                        )
                    ) {
                        when (item) {
                            is ActiveChainLedgerItem.Standalone -> {
                                MonitoredAppLedgerRow(
                                    model = item.model,
                                    isPinProtected = uiState.settings.isPinConfigured,
                                    onClick = { onRuleCardClick(item.model.rule) },
                                    onVoluntaryLockClick = { onVoluntaryLockRuleClick(item.model.rule) }
                                )
                            }

                            is ActiveChainLedgerItem.Bundled -> {
                                MonitoredBundleLedgerRow(
                                    model = item.model,
                                    isPinProtected = uiState.settings.isPinConfigured,
                                    onClick = { onBundleCardClick(item.model.bundleWithMembers) },
                                    onVoluntaryLockClick = { onVoluntaryLockBundleClick(item.model.bundleWithMembers) }
                                )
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
    val statusLabel = when {
        health.accessibilityConnected -> "ARMED"
        health.accessibilityNeedsReconnect && health.fallbackMonitorActive -> "FALLBACK"
        health.accessibilityNeedsReconnect -> "RECONNECT"
        else -> "SETUP"
    }
    val statusColor = when {
        health.accessibilityConnected -> MaterialTheme.colorScheme.primary
        else -> extended.warning
    }
    val isPulsing = health.accessibilityConnected || health.fallbackMonitorActive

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

            // Quiet architectural status beacon (isolated infinite pulse — zero parent recomposition)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .padding(top = 4.dp)
                    .testTag("header_protection_status")
            ) {
                LivePulseBeacon(
                    color = statusColor,
                    isPulsing = isPulsing,
                    dotSize = 7.dp
                )
                Text(
                    text = statusLabel,
                    style = EditorialEyebrowStyle,
                    color = statusColor
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Box(
            modifier = Modifier
                .width(28.dp)
                .height(1.5.dp)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.6f))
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
 * Single hairline-divided architectural stat strip with smooth rolling numeric transitions
 * and fixed-height dividers (eliminating double-measurement IntrinsicSize.Min overhead).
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
                modifier = Modifier.height(34.dp)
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
                modifier = Modifier.height(34.dp)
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
        RollingMetricText(
            text = value,
            style = TimerReadoutMedium,
            color = valueColor
        )
    }
}

@Composable
private fun PostUpdateReconnectCard(
    health: ProtectionHealth,
    onReconnectClick: () -> Unit,
    onVerifyClick: () -> Unit
) {
    val extended = LocalCadenceColors.current
    CalmCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("post_update_reconnect_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                LivePulseBeacon(
                    color = extended.warning,
                    isPulsing = health.fallbackMonitorActive,
                    dotSize = 8.dp
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.post_update_reconnect_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (health.fallbackMonitorActive) {
                            "Standby Usage Guard active · All data preserved"
                        } else {
                            "Android paused service after update · Data intact"
                        },
                        style = EditorialEyebrowStyle,
                        color = extended.warning
                    )
                }
            }

            Text(
                text = stringResource(
                    if (health.fallbackMonitorActive) {
                        R.string.post_update_reconnect_fallback_active
                    } else {
                        R.string.post_update_reconnect_fallback_inactive
                    }
                ),
                style = MaterialTheme.typography.bodySmall,
                color = extended.secondaryInk
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onReconnectClick,
                    modifier = Modifier
                        .weight(1.35f)
                        .heightIn(min = 48.dp)
                        .testTag("reconnect_accessibility_button"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Shield,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.post_update_reconnect_cta),
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                OutlinedButton(
                    onClick = onVerifyClick,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("verify_engine_dashboard_button"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = stringResource(R.string.post_update_verify_cta),
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun ExpandableProtectionNotice(
    health: ProtectionHealth,
    onRequestAccessibility: () -> Unit,
    onRequestUsageAccess: () -> Unit,
    onRequestNotifications: () -> Unit,
    onOpenRestrictedGuide: () -> Unit
) {
    val extended = LocalCadenceColors.current
    var expanded by rememberSaveable { mutableStateOf(false) }
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = 420f),
        label = "setup_chevron_rotation"
    )

    CalmCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .tactileClickable(pressedScale = 0.985f) { expanded = !expanded }
                    .padding(horizontal = 16.dp, vertical = 14.dp)
                    .testTag("protection_setup_toggle"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    LivePulseBeacon(
                        color = extended.warning,
                        isPulsing = true,
                        dotSize = 7.dp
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
                            } else if (!health.accessibilityEnabled && health.diagnostics.isRestrictedSettingsLikely) {
                                "Tap to unlock Restricted Settings & enable blocking"
                            } else {
                                "Tap to enable real-time app blocking"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = extended.secondaryInk
                        )
                    }
                }
                Icon(
                    imageVector = Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) "Collapse setup" else "Expand setup",
                    tint = extended.secondaryInk,
                    modifier = Modifier
                        .size(20.dp)
                        .graphicsLayer { rotationZ = chevronRotation }
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(spring(dampingRatio = 0.86f, stiffness = 360f)) + fadeIn(),
                exit = shrinkVertically(spring(dampingRatio = 0.9f, stiffness = 420f)) + fadeOut()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    EditorialHairline(modifier = Modifier.padding(horizontal = 16.dp))
                    PermissionNoticeRow(
                        icon = Icons.Rounded.Shield,
                        title = stringResource(R.string.perm_accessibility_title),
                        subtitle = if (!health.accessibilityEnabled &&
                            (health.diagnostics.isXiaomiOrPoco || health.diagnostics.isRestrictedSettingsLikely)
                        ) {
                            stringResource(R.string.perm_accessibility_restricted_hint)
                        } else {
                            stringResource(R.string.perm_accessibility_desc)
                        },
                        granted = health.accessibilityEnabled,
                        tag = "grant_accessibility_row",
                        onClick = onRequestAccessibility
                    )
                    if (!health.accessibilityEnabled) {
                        EditorialHairline(modifier = Modifier.padding(horizontal = 16.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .tactileClickable(pressedScale = 0.985f, onClick = onOpenRestrictedGuide)
                                .padding(horizontal = 16.dp, vertical = 11.dp)
                                .testTag("open_restricted_guide_dashboard"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.HelpOutline,
                                contentDescription = null,
                                tint = extended.warning,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = stringResource(R.string.restricted_guide_cta_unlock),
                                style = MaterialTheme.typography.labelLarge,
                                color = extended.warning,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = "Open Restricted Settings unlock guide",
                                tint = extended.warning,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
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
            .tactileClickable(pressedScale = 0.985f, onClick = onClick)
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

@Composable
private fun MonitoredAppLedgerRow(
    model: MonitoredAppCardModel,
    isPinProtected: Boolean,
    onClick: () -> Unit,
    onVoluntaryLockClick: () -> Unit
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

    val emergencyActive = model.emergencyPassState as? EmergencyPassState.Active
    val primaryTimeText = when {
        emergencyActive != null ->
            "Emergency · ${QuotaEvaluationEngine.formatDurationClock(emergencyActive.remainingSeconds)} left"

        eval.status == QuotaStatus.LOCKED ->
            "Unlocks in ${QuotaEvaluationEngine.formatCooldownCompact(eval.cooldownRemainingMs)}"

        eval.status == QuotaStatus.PAUSED -> "Chain paused"
        eval.status == QuotaStatus.READY -> "${rule.limitMinutes}m ready"
        else -> "${QuotaEvaluationEngine.formatDurationClock(eval.remainingSeconds)} remaining"
    }

    val effectiveAccentColor = if (emergencyActive != null) extended.warning else accentColor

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

    val ringCenterText = when {
        emergencyActive != null -> "${((emergencyActive.remainingSeconds + 59L) / 60L)}m"
        eval.status == QuotaStatus.LOCKED -> "0m"
        eval.status == QuotaStatus.PAUSED -> "—"
        else -> "${((eval.remainingSeconds + 59L) / 60L)}m"
    }

    val canVoluntaryLock = rule.isEnabled && (eval.status != QuotaStatus.LOCKED || emergencyActive != null)

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .tactileClickable(pressedScale = 0.984f, onClick = onClick)
                .padding(
                    start = 18.dp,
                    end = 18.dp,
                    top = 16.dp,
                    bottom = if (canVoluntaryLock) 12.dp else 16.dp
                )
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
                    color = effectiveAccentColor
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
                status = if (emergencyActive != null) QuotaStatus.WARNING else eval.status,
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

        AnimatedVisibility(
            visible = canVoluntaryLock,
            enter = expandVertically(spring(dampingRatio = 0.86f, stiffness = 360f)) + fadeIn(),
            exit = shrinkVertically(spring(dampingRatio = 0.9f, stiffness = 420f)) + fadeOut()
        ) {
            VoluntaryIntervalLockCardButton(
                label = stringResource(R.string.voluntary_lock_button_app),
                testTag = "voluntary_lock_rule_${rule.packageName}",
                onClick = onVoluntaryLockClick,
                modifier = Modifier.padding(start = 18.dp, end = 18.dp, bottom = 14.dp)
            )
        }
    }
}

@Composable
private fun MonitoredBundleLedgerRow(
    model: MonitoredBundleCardModel,
    isPinProtected: Boolean,
    onClick: () -> Unit,
    onVoluntaryLockClick: () -> Unit
) {
    val extended = LocalCadenceColors.current
    val bundle = model.bundleWithMembers.bundle
    val members = model.bundleWithMembers.members
    val eval = model.evaluation

    val ringProgress = when (eval.status) {
        QuotaStatus.LOCKED -> {
            val totalWindowMs = (bundle.windowHours.coerceAtLeast(1) * 3_600_000L).toFloat()
            (1f - (eval.cooldownRemainingMs.toFloat() / totalWindowMs)).coerceIn(0f, 1f)
        }

        else -> eval.remainingFraction
    }

    val accentColor = when {
        model.activeEmergencyMemberName != null -> extended.warning
        eval.status == QuotaStatus.LOCKED -> extended.locked
        eval.status == QuotaStatus.WARNING -> extended.warning
        eval.status == QuotaStatus.PAUSED -> extended.secondaryInk
        else -> MaterialTheme.colorScheme.primary
    }

    val primaryTimeText = when {
        model.activeEmergencyMemberName != null && model.activeEmergencyRemainingSec != null ->
            "Emergency (${model.activeEmergencyMemberName}) · ${
                QuotaEvaluationEngine.formatDurationClock(model.activeEmergencyRemainingSec)
            }"

        eval.status == QuotaStatus.LOCKED ->
            "All ${members.size} locked · Unlocks in ${QuotaEvaluationEngine.formatCooldownCompact(eval.cooldownRemainingMs)}"

        eval.status == QuotaStatus.PAUSED -> "Bundle paused"
        eval.status == QuotaStatus.READY -> "${bundle.limitMinutes}m shared pool ready"
        else -> "${QuotaEvaluationEngine.formatDurationClock(eval.remainingSeconds)} shared left"
    }

    val memberNamesPreview = remember(members) {
        val names = members.map { it.appName }
        when {
            names.size <= 3 -> names.joinToString(", ")
            else -> "${names.take(2).joinToString(", ")} +${names.size - 2}"
        }
    }

    val scheduleSubtitle = if (model.activeMemberAppName != null) {
        "Active: ${model.activeMemberAppName} · ${bundle.limitMinutes}m / ${bundle.windowHours}h"
    } else {
        "$memberNamesPreview · ${bundle.limitMinutes}m / ${bundle.windowHours}h"
    }

    val ringCenterText = when {
        model.activeEmergencyRemainingSec != null -> "${((model.activeEmergencyRemainingSec + 59L) / 60L)}m"
        eval.status == QuotaStatus.LOCKED -> "0m"
        eval.status == QuotaStatus.PAUSED -> "—"
        else -> "${((eval.remainingSeconds + 59L) / 60L)}m"
    }

    val canVoluntaryLock = bundle.isEnabled &&
        (eval.status != QuotaStatus.LOCKED || model.activeEmergencyMemberName != null)

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .tactileClickable(pressedScale = 0.984f, onClick = onClick)
                .padding(
                    start = 18.dp,
                    end = 18.dp,
                    top = 16.dp,
                    bottom = if (canVoluntaryLock) 12.dp else 16.dp
                )
                .testTag("bundle_card_${bundle.id}"),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier.size(width = 48.dp, height = 42.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                val previewMembers = members.take(3)
                if (previewMembers.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Layers,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                } else {
                    previewMembers.forEachIndexed { idx, member ->
                        val xOff = (idx * 9).dp
                        val yOff = if (idx == 1) (-4).dp else if (idx == 2) 4.dp else 0.dp
                        Box(
                            modifier = Modifier
                                .offset(x = xOff, y = yOff)
                                .clip(RoundedCornerShape(9.dp))
                                .border(1.5.dp, MaterialTheme.colorScheme.surface, RoundedCornerShape(9.dp))
                        ) {
                            AppIconBadge(
                                packageName = member.packageName,
                                appName = member.appName,
                                size = 28.dp
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = bundle.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Text(
                        text = "${members.size} APPS",
                        style = EditorialEyebrowStyle,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer)
                            .padding(horizontal = 5.dp, vertical = 2.dp)
                    )
                    EditorialStatusLabel(
                        status = eval.status,
                        isLiveInForeground = model.activeMemberAppName != null
                    )
                }

                Spacer(modifier = Modifier.height(3.dp))

                Text(
                    text = primaryTimeText,
                    style = TimerReadoutSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = accentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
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
                            contentDescription = "PIN protected bundle",
                            tint = extended.tertiaryInk,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            QuotaProgressRing(
                progress = ringProgress,
                status = if (model.activeEmergencyMemberName != null) QuotaStatus.WARNING else eval.status,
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

        AnimatedVisibility(
            visible = canVoluntaryLock,
            enter = expandVertically(spring(dampingRatio = 0.86f, stiffness = 360f)) + fadeIn(),
            exit = shrinkVertically(spring(dampingRatio = 0.9f, stiffness = 420f)) + fadeOut()
        ) {
            VoluntaryIntervalLockCardButton(
                label = stringResource(R.string.voluntary_lock_button_bundle),
                testTag = "voluntary_lock_bundle_${bundle.id}",
                onClick = onVoluntaryLockClick,
                modifier = Modifier.padding(start = 18.dp, end = 18.dp, bottom = 14.dp)
            )
        }
    }
}

@Composable
private fun EmptyRulesCard(
    onAddLimitClick: () -> Unit,
    onAddBundleClick: () -> Unit
) {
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
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onAddBundleClick,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("empty_add_bundle_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Layers,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Forge Bundled Chain (App Group)",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}
