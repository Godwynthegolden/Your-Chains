package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.preferences.AppThemeMode
import com.example.data.preferences.UserSettings
import com.example.domain.AlertThresholds
import com.example.service.ProtectionHealth
import com.example.ui.components.CalmCard
import com.example.ui.components.EditorialHairline
import com.example.ui.components.EditorialSectionEyebrow
import com.example.ui.theme.EditorialEyebrowStyle
import com.example.ui.theme.EditorialMottoStyle
import com.example.ui.theme.EditorialSectionHeading
import com.example.ui.theme.LocalCadenceColors
import com.example.ui.theme.TimerReadoutSmall

@Composable
fun SettingsScreen(
    settings: UserSettings,
    health: ProtectionHealth,
    isBlockerConnected: Boolean,
    armedRuleCount: Int,
    lastDetectedPackage: String?,
    onThemeModeChange: (AppThemeMode) -> Unit,
    onSaveGlobalAlerts: (AlertThresholds) -> Unit,
    onManagePinClick: () -> Unit,
    onRequestAccessibility: () -> Unit,
    onRequestUsageAccess: () -> Unit,
    onRequestNotifications: () -> Unit,
    onPreviewLockScreen: () -> Unit,
    modifier: Modifier = Modifier
) {
    val extended = LocalCadenceColors.current

    var alert1Enabled by remember(settings.globalAlerts) { mutableStateOf(settings.globalAlerts.alert1Enabled) }
    var alert1Minutes by remember(settings.globalAlerts) { mutableIntStateOf(settings.globalAlerts.alert1Minutes) }
    var alert2Enabled by remember(settings.globalAlerts) { mutableStateOf(settings.globalAlerts.alert2Enabled) }
    var alert2Minutes by remember(settings.globalAlerts) { mutableIntStateOf(settings.globalAlerts.alert2Minutes) }
    var alert3Enabled by remember(settings.globalAlerts) { mutableStateOf(settings.globalAlerts.alert3Enabled) }
    var alert3Minutes by remember(settings.globalAlerts) { mutableIntStateOf(settings.globalAlerts.alert3Minutes) }

    val draftAlerts = AlertThresholds(
        alert1Enabled = alert1Enabled,
        alert1Minutes = alert1Minutes,
        alert2Enabled = alert2Enabled,
        alert2Minutes = alert2Minutes,
        alert3Enabled = alert3Enabled,
        alert3Minutes = alert3Minutes
    )
    val hasAlertChanges = draftAlerts != settings.globalAlerts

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
            item(key = "settings_header") {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Settings",
                        style = EditorialSectionHeading,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Appearance, countdown alerts, Guardian PIN, and enforcement",
                        style = MaterialTheme.typography.bodyMedium,
                        color = extended.secondaryInk
                    )
                }
            }

            // Appearance: System | Daylight Stone | Obsidian Dark
            item(key = "appearance_section") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    EditorialSectionEyebrow(text = "Appearance")
                    CalmCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "Surface Theme",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Switch between Daylight Stone, Obsidian Dark, or follow Android",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = extended.secondaryInk
                                )
                            }
                            ThemeModeSegmentedControl(
                                selectedMode = settings.themeMode,
                                onSelectMode = onThemeModeChange
                            )
                        }
                    }
                }
            }

            // Custom X, Y, Z Minute Heads-Up Warnings
            item(key = "alerts_section") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    EditorialSectionEyebrow(text = "Heads-Up Warnings")
                    CalmCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "Countdown Alerts (X, Y, Z)",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Choose when warnings fire before a chain hard-locks",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = extended.secondaryInk
                                )
                            }

                            EditorialHairline()

                            AlertVariableRow(
                                title = "First Warning (X min left)",
                                enabled = alert1Enabled,
                                minutes = alert1Minutes,
                                onEnabledChange = { alert1Enabled = it },
                                onMinutesChange = { alert1Minutes = it },
                                tagPrefix = "alert_x"
                            )
                            EditorialHairline()
                            AlertVariableRow(
                                title = "Second Warning (Y min left)",
                                enabled = alert2Enabled,
                                minutes = alert2Minutes,
                                onEnabledChange = { alert2Enabled = it },
                                onMinutesChange = { alert2Minutes = it },
                                tagPrefix = "alert_y"
                            )
                            EditorialHairline()
                            AlertVariableRow(
                                title = "Final Warning (Z min left)",
                                enabled = alert3Enabled,
                                minutes = alert3Minutes,
                                onEnabledChange = { alert3Enabled = it },
                                onMinutesChange = { alert3Minutes = it },
                                tagPrefix = "alert_z"
                            )

                            EditorialHairline()

                            val activeSummary = draftAlerts.orderedEnabledSlots()
                                .map { "${it.second}m" }
                                .distinct()
                            Text(
                                text = if (activeSummary.isEmpty()) {
                                    "All heads-up warnings are off. Apps still lock immediately at 00:00."
                                } else {
                                    "Alerts trigger at ${activeSummary.joinToString(", ")} remaining before hard lock."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = extended.secondaryInk
                            )

                            Button(
                                onClick = { onSaveGlobalAlerts(draftAlerts) },
                                enabled = hasAlertChanges,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("save_alerts_button"),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Text(
                                    text = if (settings.isPinConfigured) "Save Alerts (PIN Protected)" else "Save Warning Alerts",
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }
                    }
                }
            }

            // Guardian Security
            item(key = "pin_section") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    EditorialSectionEyebrow(text = "Guardian Security")
                    CalmCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(onClick = onManagePinClick)
                                .padding(18.dp)
                                .testTag("manage_pin_card"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = null,
                                tint = if (settings.isPinConfigured) MaterialTheme.colorScheme.primary else extended.warning,
                                modifier = Modifier.size(21.dp)
                            )
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Guardian PIN Protection",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = if (settings.isPinConfigured) {
                                        "Active · PIN required to edit, pause, or delete chains"
                                    } else {
                                        "Not set · Create a 4-digit PIN"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = extended.secondaryInk
                                )
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = "Manage PIN",
                                tint = extended.tertiaryInk,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            // System Protection
            item(key = "health_section") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    EditorialSectionEyebrow(text = "System Protection")
                    CalmCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            HealthStatusLedgerRow(
                                title = "App Blocker Service (Accessibility)",
                                granted = health.accessibilityEnabled,
                                onClick = onRequestAccessibility,
                                tag = "settings_perm_accessibility"
                            )
                            EditorialHairline(modifier = Modifier.padding(horizontal = 18.dp))
                            HealthStatusLedgerRow(
                                title = "Usage Access",
                                granted = health.usageAccessGranted,
                                onClick = onRequestUsageAccess,
                                tag = "settings_perm_usage"
                            )
                            EditorialHairline(modifier = Modifier.padding(horizontal = 18.dp))
                            HealthStatusLedgerRow(
                                title = "Notifications",
                                granted = health.notificationsGranted,
                                onClick = onRequestNotifications,
                                tag = "settings_perm_notifications"
                            )
                        }
                    }
                }
            }

            // Live Blocker Diagnostics
            item(key = "diagnostics_section") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    EditorialSectionEyebrow(text = "Live Blocker Diagnostics")
                    CalmCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            DiagnosticRow(
                                label = "Accessibility Engine",
                                value = if (isBlockerConnected) "Connected & Armed" else "Not Connected",
                                valueColor = if (isBlockerConnected) MaterialTheme.colorScheme.primary else extended.warning,
                                isMono = false
                            )
                            EditorialHairline()
                            DiagnosticRow(
                                label = "Rules Armed in Memory",
                                value = "$armedRuleCount",
                                valueColor = MaterialTheme.colorScheme.onSurface,
                                isMono = true
                            )
                            EditorialHairline()
                            DiagnosticRow(
                                label = "Last Detected App",
                                value = lastDetectedPackage ?: "Waiting for switch",
                                valueColor = extended.secondaryInk,
                                isMono = true
                            )
                            EditorialHairline()
                            Text(
                                text = "Preview the full-screen hard-lock shield rendered over any locked app at 00:00.",
                                style = MaterialTheme.typography.bodySmall,
                                color = extended.secondaryInk
                            )
                            OutlinedButton(
                                onClick = onPreviewLockScreen,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("preview_lock_screen_button"),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Visibility,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Preview Lock Screen",
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }
                    }
                }
            }

            item(key = "brand_footer") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "YOUR CHAINS",
                        style = EditorialEyebrowStyle,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Box(
                        modifier = Modifier
                            .width(20.dp)
                            .height(1.dp)
                            .background(extended.hairline)
                    )
                    Text(
                        text = "True freedom is choosing your own chains",
                        style = EditorialMottoStyle.copy(fontSize = 13.sp),
                        color = extended.secondaryInk
                    )
                }
            }
        }
    }
}

@Composable
private fun ThemeModeSegmentedControl(
    selectedMode: AppThemeMode,
    onSelectMode: (AppThemeMode) -> Unit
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
        AppThemeMode.entries.forEach { mode ->
            val isSelected = mode == selectedMode
            val icon: ImageVector = when (mode) {
                AppThemeMode.SYSTEM -> Icons.Rounded.BrightnessAuto
                AppThemeMode.DAYLIGHT -> Icons.Rounded.LightMode
                AppThemeMode.OBSIDIAN -> Icons.Rounded.DarkMode
            }
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (isSelected) MaterialTheme.colorScheme.surface else Color.Transparent)
                    .then(
                        if (isSelected) Modifier.border(0.75.dp, extended.hairline, RoundedCornerShape(9.dp))
                        else Modifier
                    )
                    .clickable { onSelectMode(mode) }
                    .testTag("theme_mode_${mode.name.lowercase()}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (isSelected) MaterialTheme.colorScheme.primary else extended.secondaryInk,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = mode.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isSelected) MaterialTheme.colorScheme.onSurface else extended.secondaryInk
                )
            }
        }
    }
}

@Composable
private fun DiagnosticRow(
    label: String,
    value: String,
    valueColor: Color,
    isMono: Boolean
) {
    val extended = LocalCadenceColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = extended.secondaryInk
        )
        Text(
            text = value,
            style = if (isMono) TimerReadoutSmall else MaterialTheme.typography.labelMedium,
            color = valueColor
        )
    }
}

@Composable
private fun AlertVariableRow(
    title: String,
    enabled: Boolean,
    minutes: Int,
    onEnabledChange: (Boolean) -> Unit,
    onMinutesChange: (Int) -> Unit,
    tagPrefix: String
) {
    val extended = LocalCadenceColors.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Switch(
                checked = enabled,
                onCheckedChange = onEnabledChange,
                modifier = Modifier.testTag("${tagPrefix}_switch")
            )
        }

        if (enabled) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                IconButton(
                    onClick = { if (minutes > 1) onMinutesChange(minutes - 1) },
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(extended.warmStoneContainer)
                        .testTag("${tagPrefix}_dec")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Remove,
                        contentDescription = "Decrease minutes"
                    )
                }

                OutlinedTextField(
                    value = minutes.toString(),
                    onValueChange = { raw ->
                        val digits = raw.filter { it.isDigit() }
                        val parsed = digits.toIntOrNull()
                        if (parsed != null) {
                            onMinutesChange(parsed.coerceIn(1, 180))
                        }
                    },
                    modifier = Modifier
                        .width(104.dp)
                        .testTag("${tagPrefix}_input"),
                    singleLine = true,
                    suffix = { Text("min", style = MaterialTheme.typography.bodySmall) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    textStyle = TimerReadoutSmall.copy(fontWeight = FontWeight.SemiBold),
                    shape = RoundedCornerShape(12.dp)
                )

                IconButton(
                    onClick = { if (minutes < 180) onMinutesChange(minutes + 1) },
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(extended.warmStoneContainer)
                        .testTag("${tagPrefix}_inc")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = "Increase minutes"
                    )
                }

                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = "before lock",
                    style = MaterialTheme.typography.bodySmall,
                    color = extended.secondaryInk
                )
            }
        }
    }
}

@Composable
private fun HealthStatusLedgerRow(
    title: String,
    granted: Boolean,
    onClick: () -> Unit,
    tag: String
) {
    val extended = LocalCadenceColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 14.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = if (granted) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
                contentDescription = null,
                tint = if (granted) MaterialTheme.colorScheme.primary else extended.warning,
                modifier = Modifier.size(17.dp)
            )
            Text(
                text = if (granted) "Active" else "Enable",
                style = MaterialTheme.typography.labelMedium,
                color = if (granted) MaterialTheme.colorScheme.primary else extended.warning
            )
        }
    }
}
