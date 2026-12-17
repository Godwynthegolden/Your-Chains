package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.AppLimitRuleEntity
import com.example.data.repository.InstalledAppInfo
import com.example.domain.AlertThresholds
import com.example.ui.theme.LocalCadenceColors
import com.example.ui.theme.TimerReadoutMedium

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppPickerBottomSheet(
    installedApps: List<InstalledAppInfo>,
    isLoading: Boolean,
    alreadyLimitedPackages: Set<String>,
    onSelectApp: (InstalledAppInfo) -> Unit,
    onCreateBundleClick: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val extended = LocalCadenceColors.current
    var query by remember { mutableStateOf("") }

    val filtered = remember(installedApps, query) {
        val trimmed = query.trim().lowercase()
        if (trimmed.isEmpty()) installedApps
        else installedApps.filter {
            it.appName.lowercase().contains(trimmed) || it.packageName.lowercase().contains(trimmed)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
        ) {
            Text(
                text = "Forge a New Chain",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Limit a single app or bundle multiple apps into one shared pool.",
                style = MaterialTheme.typography.bodyMedium,
                color = extended.secondaryInk
            )
            Spacer(modifier = Modifier.height(14.dp))

            // Mode switcher: Single App | Bundled Chain
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(extended.warmStoneContainer)
                    .border(0.75.dp, extended.hairline, RoundedCornerShape(12.dp))
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(MaterialTheme.colorScheme.surface)
                        .border(0.75.dp, extended.hairline, RoundedCornerShape(9.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Single App",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .clickable { onCreateBundleClick() }
                        .testTag("switch_to_bundle_chain_tab"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Bundled Chain",
                        style = MaterialTheme.typography.labelLarge,
                        color = extended.secondaryInk
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("app_search_input"),
                placeholder = { Text("Search installed apps...") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null
                    )
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp)
            )

            Spacer(modifier = Modifier.height(14.dp))

            if (isLoading) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            } else if (filtered.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No matching apps found.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = extended.secondaryInk
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(
                        items = filtered,
                        key = { it.packageName },
                        contentType = { "app_picker_row" }
                    ) { appInfo ->
                        val isAlreadyLimited = appInfo.packageName in alreadyLimitedPackages
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(
                                    if (isAlreadyLimited) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                                    else MaterialTheme.colorScheme.surface
                                )
                                .border(
                                    width = 1.dp,
                                    color = extended.cardBorder,
                                    shape = RoundedCornerShape(16.dp)
                                )
                                .tactileClickable(
                                    enabled = !isAlreadyLimited,
                                    pressedScale = 0.982f
                                ) { onSelectApp(appInfo) }
                                .padding(horizontal = 14.dp, vertical = 12.dp)
                                .testTag("pick_app_${appInfo.packageName}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AppIconBadge(
                                packageName = appInfo.packageName,
                                appName = appInfo.appName,
                                size = 40.dp
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = appInfo.appName,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = appInfo.packageName,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = extended.secondaryInk,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (isAlreadyLimited) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = "Already limited",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "Limited",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                    item { Spacer(modifier = Modifier.height(16.dp)) }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RuleConfigBottomSheet(
    packageName: String,
    appName: String,
    existingRule: AppLimitRuleEntity?,
    globalAlerts: AlertThresholds,
    onSave: (
        limitMinutes: Int,
        windowHours: Int,
        customAlertsEnabled: Boolean,
        customAlert1: Int,
        customAlert2: Int,
        customAlert3: Int,
        whyNote: String
    ) -> Unit,
    onToggleEnabled: ((Boolean) -> Unit)? = null,
    canVoluntaryLock: Boolean = false,
    onVoluntaryLock: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val extended = LocalCadenceColors.current

    var limitMinutes by remember(existingRule) {
        mutableIntStateOf(existingRule?.limitMinutes ?: 15)
    }
    var windowHours by remember(existingRule) {
        mutableIntStateOf(existingRule?.windowHours ?: 4)
    }
    var whyNote by remember(existingRule) {
        mutableStateOf(existingRule?.whyNote ?: "")
    }
    var customAlertsEnabled by remember(existingRule) {
        mutableStateOf(existingRule?.customAlertsEnabled ?: false)
    }
    var customAlert1 by remember(existingRule) {
        mutableIntStateOf(existingRule?.customAlert1Minutes ?: globalAlerts.alert1Minutes)
    }
    var customAlert2 by remember(existingRule) {
        mutableIntStateOf(existingRule?.customAlert2Minutes ?: globalAlerts.alert2Minutes)
    }
    var customAlert3 by remember(existingRule) {
        mutableIntStateOf(existingRule?.customAlert3Minutes ?: globalAlerts.alert3Minutes)
    }

    val maxAllowedMinutes = (windowHours * 60 - 1).coerceAtLeast(1)
    if (limitMinutes > maxAllowedMinutes) {
        limitMinutes = maxAllowedMinutes
    }

    val minutePresets = listOf(5, 10, 15, 20, 30, 45, 60)
    val hourPresets = listOf(1, 2, 4, 6, 8, 12, 24)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 22.dp, vertical = 6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                AppIconBadge(
                    packageName = packageName,
                    appName = appName,
                    size = 48.dp
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = appName,
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (existingRule == null) "New interval quota" else "Edit interval quota",
                        style = MaterialTheme.typography.bodyMedium,
                        color = extended.secondaryInk
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Live Rule Summary Banner
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Text(
                        text = "$limitMinutes min allowed per $windowHours ${if (windowHours == 1) "hour" else "hours"}",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Your ${windowHours}h cycle starts when you first open $appName, then locks until the cycle ends.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // X Minutes Section
            NumericStepperSection(
                label = "Allowed Time (X minutes)",
                valueText = "$limitMinutes min",
                onDecrement = { if (limitMinutes > 1) limitMinutes-- },
                onIncrement = { if (limitMinutes < maxAllowedMinutes.coerceAtMost(180)) limitMinutes++ },
                decrementTag = "limit_min_dec",
                incrementTag = "limit_min_inc"
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                minutePresets.filter { it <= maxAllowedMinutes }.forEach { preset ->
                    FilterChip(
                        selected = limitMinutes == preset,
                        onClick = { limitMinutes = preset },
                        label = { Text("${preset}m") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                        )
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Y Hours Section
            NumericStepperSection(
                label = "Interval Window (Y hours)",
                valueText = "$windowHours ${if (windowHours == 1) "hour" else "hours"}",
                onDecrement = { if (windowHours > 1) windowHours-- },
                onIncrement = { if (windowHours < 24) windowHours++ },
                decrementTag = "window_hr_dec",
                incrementTag = "window_hr_inc"
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                hourPresets.forEach { preset ->
                    FilterChip(
                        selected = windowHours == preset,
                        onClick = { windowHours = preset },
                        label = { Text("${preset}h") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                        )
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))
            HorizontalDivider(color = extended.cardBorder)
            Spacer(modifier = Modifier.height(14.dp))

            // Personal "Why I Chained This" Reminder
            Text(
                text = "Why I chained this (shown on lock screen)",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(6.dp))
            OutlinedTextField(
                value = whyNote,
                onValueChange = { if (it.length <= 160) whyNote = it },
                placeholder = { Text("e.g., So I can read before bed instead of scrolling") },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("rule_why_note_input"),
                minLines = 2,
                maxLines = 3,
                shape = RoundedCornerShape(14.dp)
            )

            Spacer(modifier = Modifier.height(14.dp))
            HorizontalDivider(color = extended.cardBorder)
            Spacer(modifier = Modifier.height(14.dp))

            // Optional Per-App Custom X / Y / Z Alerts Override
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.NotificationsActive,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = "Custom Alerts for $appName",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (customAlertsEnabled) "Override global X, Y, Z warnings"
                            else "Using global warnings (${globalAlerts.alert1Minutes}m, ${globalAlerts.alert2Minutes}m, ${globalAlerts.alert3Minutes}m)",
                            style = MaterialTheme.typography.bodySmall,
                            color = extended.secondaryInk
                        )
                    }
                }
                Switch(
                    checked = customAlertsEnabled,
                    onCheckedChange = { customAlertsEnabled = it },
                    modifier = Modifier.testTag("rule_custom_alerts_switch")
                )
            }

            AnimatedVisibility(
                visible = customAlertsEnabled,
                enter = expandVertically(spring(dampingRatio = 0.85f, stiffness = 360f)) + fadeIn(),
                exit = shrinkVertically(spring(dampingRatio = 0.9f, stiffness = 420f)) + fadeOut()
            ) {
                Column(
                    modifier = Modifier.padding(top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CompactAlertStepperRow(
                        label = "Warning 1 (X min before lock)",
                        minutes = customAlert1,
                        maxMinutes = (limitMinutes - 1).coerceAtLeast(1),
                        onChange = { customAlert1 = it }
                    )
                    CompactAlertStepperRow(
                        label = "Warning 2 (Y min before lock)",
                        minutes = customAlert2,
                        maxMinutes = (limitMinutes - 1).coerceAtLeast(1),
                        onChange = { customAlert2 = it }
                    )
                    CompactAlertStepperRow(
                        label = "Warning 3 (Z min before lock)",
                        minutes = customAlert3,
                        maxMinutes = (limitMinutes - 1).coerceAtLeast(1),
                        onChange = { customAlert3 = it }
                    )
                }
            }

            if (existingRule != null && onToggleEnabled != null) {
                Spacer(modifier = Modifier.height(14.dp))
                HorizontalDivider(color = extended.cardBorder)
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = "Rule Active",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Pause temporarily without deleting your schedule.",
                            style = MaterialTheme.typography.bodySmall,
                            color = extended.secondaryInk
                        )
                    }
                    Switch(
                        checked = existingRule.isEnabled,
                        onCheckedChange = onToggleEnabled,
                        modifier = Modifier.testTag("rule_enabled_switch")
                    )
                }
            }

            Spacer(modifier = Modifier.height(22.dp))

            Button(
                onClick = {
                    onSave(
                        limitMinutes,
                        windowHours,
                        customAlertsEnabled,
                        customAlert1,
                        customAlert2,
                        customAlert3,
                        whyNote
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("save_rule_button"),
                shape = RoundedCornerShape(16.dp)
            ) {
                Text(
                    text = if (existingRule == null) "Activate App Limit" else "Save Changes",
                    style = MaterialTheme.typography.labelLarge
                )
            }

            if (existingRule != null && canVoluntaryLock && onVoluntaryLock != null) {
                Spacer(modifier = Modifier.height(10.dp))
                VoluntaryIntervalLockSheetButton(
                    label = stringResource(R.string.voluntary_lock_button_app),
                    testTag = "sheet_voluntary_lock_rule_button",
                    onClick = onVoluntaryLock
                )
            }

            if (existingRule != null && onDelete != null) {
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onDelete,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("delete_rule_button"),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = null,
                        tint = extended.locked,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Remove App Limit",
                        color = extended.locked,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))
        }
    }
}

@Composable
private fun NumericStepperSection(
    label: String,
    valueText: String,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
    decrementTag: String,
    incrementTag: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            IconButton(
                onClick = onDecrement,
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .testTag(decrementTag)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Remove,
                    contentDescription = "Decrease $label",
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
            RollingMetricText(
                text = valueText,
                style = TimerReadoutMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.primary
            )
            IconButton(
                onClick = onIncrement,
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .testTag(incrementTag)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = "Increase $label",
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
private fun CompactAlertStepperRow(
    label: String,
    minutes: Int,
    maxMinutes: Int,
    onChange: (Int) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            IconButton(
                onClick = { onChange((minutes - 1).coerceAtLeast(0)) },
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Remove,
                    contentDescription = "Decrease alert minutes",
                    modifier = Modifier.size(18.dp)
                )
            }
            Text(
                text = if (minutes == 0) "Off" else "${minutes}m",
                style = TimerReadoutMedium,
                color = MaterialTheme.colorScheme.primary
            )
            IconButton(
                onClick = { onChange((minutes + 1).coerceAtMost(maxMinutes.coerceAtLeast(1))) },
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = "Increase alert minutes",
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
