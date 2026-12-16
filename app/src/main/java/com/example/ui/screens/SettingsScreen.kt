package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Restore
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.stringResource
import com.example.R
import com.example.data.local.DatabaseHealthStatus
import com.example.data.preferences.AppThemeMode
import com.example.data.preferences.UserSettings
import com.example.data.repository.InstalledAppInfo
import com.example.domain.AlertThresholds
import com.example.service.ProtectionHealth
import com.example.ui.components.AppIconBadge
import com.example.ui.components.CalmCard
import com.example.ui.components.EditorialHairline
import com.example.ui.components.EditorialReveal
import com.example.ui.components.EditorialSectionEyebrow
import com.example.ui.components.LivePulseBeacon
import com.example.ui.components.RollingMetricText
import com.example.ui.components.SegmentedTabOption
import com.example.ui.components.SlidingSegmentedControl
import com.example.ui.components.tactileClickable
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
    isFallbackMonitorRunning: Boolean = false,
    databaseHealthStatus: DatabaseHealthStatus = DatabaseHealthStatus.HEALTHY,
    armedRuleCount: Int,
    lastDetectedPackage: String?,
    resolvedRedirectApps: List<InstalledAppInfo>,
    onVerifyAndSelfHeal: () -> Unit = {},
    onThemeModeChange: (AppThemeMode) -> Unit,
    onSaveGlobalAlerts: (AlertThresholds) -> Unit,
    onSaveEmergencyPassConfig: (enabled: Boolean, durationMinutes: Int, cooldownHours: Int) -> Unit,
    onEditRedirectAppsClick: () -> Unit,
    onSaveReclaimedMinutes: (Int) -> Unit,
    onManagePinClick: () -> Unit,
    onRequestAccessibility: () -> Unit,
    onRequestUsageAccess: () -> Unit,
    onRequestNotifications: () -> Unit,
    onOpenRestrictedGuide: () -> Unit,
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

    var emergencyEnabled by remember(settings) { mutableStateOf(settings.emergencyPassEnabled) }
    var emergencyDurationMin by remember(settings) { mutableIntStateOf(settings.emergencyDurationMinutes) }
    var emergencyCooldownHrs by remember(settings) { mutableIntStateOf(settings.emergencyCooldownHours) }

    var reclaimedMinPerBlock by remember(settings) { mutableIntStateOf(settings.reclaimedMinutesPerBlock) }

    val draftAlerts = AlertThresholds(
        alert1Enabled = alert1Enabled,
        alert1Minutes = alert1Minutes,
        alert2Enabled = alert2Enabled,
        alert2Minutes = alert2Minutes,
        alert3Enabled = alert3Enabled,
        alert3Minutes = alert3Minutes
    )
    val hasAlertChanges = draftAlerts != settings.globalAlerts
    val hasEmergencyChanges = emergencyEnabled != settings.emergencyPassEnabled ||
        emergencyDurationMin != settings.emergencyDurationMinutes ||
        emergencyCooldownHrs != settings.emergencyCooldownHours

    val themeOptions = remember {
        AppThemeMode.entries.map { mode ->
            SegmentedTabOption(
                value = mode,
                label = mode.label,
                icon = when (mode) {
                    AppThemeMode.SYSTEM -> Icons.Rounded.BrightnessAuto
                    AppThemeMode.DAYLIGHT -> Icons.Rounded.LightMode
                    AppThemeMode.OBSIDIAN -> Icons.Rounded.DarkMode
                },
                testTag = "theme_mode_${mode.name.lowercase()}"
            )
        }
    }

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
            item(key = "settings_header", contentType = "header") {
                EditorialReveal(delayMillis = 0) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Settings",
                            style = EditorialSectionHeading,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = "Emergency pass, mindful redirects, alerts, and enforcement",
                            style = MaterialTheme.typography.bodyMedium,
                            color = extended.secondaryInk
                        )
                    }
                }
            }

            // Appearance: System | Daylight Stone | Obsidian Dark
            item(key = "appearance_section", contentType = "section_card") {
                EditorialReveal(delayMillis = 35) {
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
                                SlidingSegmentedControl(
                                    options = themeOptions,
                                    selectedValue = settings.themeMode,
                                    onSelect = onThemeModeChange,
                                    height = 46.dp
                                )
                            }
                        }
                    }
                }
            }

            // Customizable Emergency Usage Pass (default 5m per 6h)
            item(key = "emergency_pass_section", contentType = "section_card") {
                EditorialReveal(delayMillis = 65) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        EditorialSectionEyebrow(text = "Emergency Usage Pass")
                        CalmCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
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
                                            imageVector = Icons.Rounded.Bolt,
                                            contentDescription = null,
                                            tint = extended.warning,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Column {
                                            Text(
                                                text = "Allow Emergency Pass",
                                                style = MaterialTheme.typography.titleMedium,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = "5-second hold unlocks one app briefly; resets Discipline Streak",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = extended.secondaryInk
                                            )
                                        }
                                    }
                                    Switch(
                                        checked = emergencyEnabled,
                                        onCheckedChange = { emergencyEnabled = it },
                                        modifier = Modifier.testTag("emergency_enabled_switch")
                                    )
                                }

                                AnimatedVisibility(
                                    visible = emergencyEnabled,
                                    enter = expandVertically(spring(dampingRatio = 0.85f, stiffness = 360f)) + fadeIn(),
                                    exit = shrinkVertically(spring(dampingRatio = 0.9f, stiffness = 420f)) + fadeOut()
                                ) {
                                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                        EditorialHairline()
                                        SettingsCompactStepperRow(
                                            label = "Pass Duration",
                                            valueText = "$emergencyDurationMin min",
                                            onDec = { if (emergencyDurationMin > 1) emergencyDurationMin-- },
                                            onInc = { if (emergencyDurationMin < 15) emergencyDurationMin++ },
                                            tagPrefix = "emergency_duration"
                                        )
                                        EditorialHairline()
                                        SettingsCompactStepperRow(
                                            label = "Cooldown Per App",
                                            valueText = "$emergencyCooldownHrs ${if (emergencyCooldownHrs == 1) "hr" else "hrs"}",
                                            onDec = { if (emergencyCooldownHrs > 1) emergencyCooldownHrs-- },
                                            onInc = { if (emergencyCooldownHrs < 24) emergencyCooldownHrs++ },
                                            tagPrefix = "emergency_cooldown"
                                        )
                                        Text(
                                            text = "Each app gets $emergencyDurationMin min of emergency access once every $emergencyCooldownHrs ${if (emergencyCooldownHrs == 1) "hour" else "hours"}. On bundles, only the opened app unlocks.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = extended.secondaryInk
                                        )
                                    }
                                }

                                Button(
                                    onClick = {
                                        onSaveEmergencyPassConfig(
                                            emergencyEnabled,
                                            emergencyDurationMin,
                                            emergencyCooldownHrs
                                        )
                                    },
                                    enabled = hasEmergencyChanges,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("save_emergency_config_button"),
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Text(
                                        text = if (settings.isPinConfigured) "Save Emergency Pass (PIN)" else "Save Emergency Pass",
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // "Instead of This" Lock Screen Redirects
            item(key = "redirects_section", contentType = "section_card") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    EditorialSectionEyebrow(text = "Lock Screen Redirects")
                    CalmCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Air,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "“Instead of This” Alternatives",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "One-tap healthy apps shown alongside the 60s breathing timer",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = extended.secondaryInk
                                    )
                                }
                            }

                            if (resolvedRedirectApps.isNotEmpty()) {
                                EditorialHairline()
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    resolvedRedirectApps.take(4).forEach { app ->
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(4.dp),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            AppIconBadge(
                                                packageName = app.packageName,
                                                appName = app.appName,
                                                size = 34.dp
                                            )
                                            Text(
                                                text = app.appName,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = extended.secondaryInk,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            } else {
                                Text(
                                    text = "No apps chosen yet — shield shows the built-in 60s Breathing Reset.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = extended.secondaryInk
                                )
                            }

                            OutlinedButton(
                                onClick = onEditRedirectAppsClick,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("edit_redirects_button"),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Text(
                                    text = if (resolvedRedirectApps.isEmpty()) "Choose Healthy Redirect Apps" else "Customize Healthy Apps (${resolvedRedirectApps.size}/4)",
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }
                    }
                }
            }

            // Time Reclaimed Estimate Calibration
            item(key = "reclaimed_calibration_section", contentType = "section_card") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    EditorialSectionEyebrow(text = "Time Reclaimed Estimate")
                    CalmCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Restore,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Minutes Saved Per Blocked Impulse",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "Used to estimate hours reclaimed in Usage History",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = extended.secondaryInk
                                    )
                                }
                            }
                            SettingsCompactStepperRow(
                                label = "Estimate per block",
                                valueText = "$reclaimedMinPerBlock min",
                                onDec = {
                                    if (reclaimedMinPerBlock > 5) {
                                        reclaimedMinPerBlock--
                                        onSaveReclaimedMinutes(reclaimedMinPerBlock)
                                    }
                                },
                                onInc = {
                                    if (reclaimedMinPerBlock < 30) {
                                        reclaimedMinPerBlock++
                                        onSaveReclaimedMinutes(reclaimedMinPerBlock)
                                    }
                                },
                                tagPrefix = "reclaimed_min"
                            )
                        }
                    }
                }
            }

            // Custom X, Y, Z Minute Heads-Up Warnings
            item(key = "alerts_section", contentType = "section_card") {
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
            item(key = "pin_section", contentType = "section_card") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    EditorialSectionEyebrow(text = "Guardian Security")
                    CalmCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .tactileClickable(pressedScale = 0.985f, onClick = onManagePinClick)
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
            item(key = "health_section", contentType = "section_card") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    EditorialSectionEyebrow(text = "System Protection")
                    CalmCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            HealthStatusLedgerRow(
                                title = "App Blocker Service (Accessibility)",
                                granted = health.accessibilityConnected,
                                statusText = when {
                                    health.accessibilityConnected -> "Active"
                                    health.accessibilityNeedsReconnect -> "Reconnect"
                                    else -> "Enable"
                                },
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
                            EditorialHairline(modifier = Modifier.padding(horizontal = 18.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .tactileClickable(pressedScale = 0.985f, onClick = onOpenRestrictedGuide)
                                    .padding(horizontal = 18.dp, vertical = 14.dp)
                                    .testTag("settings_restricted_settings_guide"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = "Xiaomi / Poco & Restricted Settings Fix",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = if (!health.accessibilityEnabled) {
                                            "Unlock \"Restricted setting\" & HyperOS keep-alive"
                                        } else {
                                            "HyperOS / MIUI Autostart, background pop-ups & battery"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = extended.secondaryInk
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = if (!health.accessibilityEnabled) "Guide" else "Keep-Alive",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (!health.accessibilityEnabled) extended.warning else MaterialTheme.colorScheme.primary
                                    )
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                        contentDescription = "Open Xiaomi and Restricted Settings guide",
                                        tint = extended.tertiaryInk,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Live Blocker Diagnostics
            item(key = "diagnostics_section", contentType = "section_card") {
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
                                value = when {
                                    isBlockerConnected -> "Connected & Armed"
                                    health.accessibilityNeedsReconnect -> "Paused by OS · Reconnect"
                                    else -> "Not Connected"
                                },
                                valueColor = if (isBlockerConnected) MaterialTheme.colorScheme.primary else extended.warning,
                                isMono = false,
                                showPulse = isBlockerConnected
                            )
                            EditorialHairline()
                            DiagnosticRow(
                                label = "Standby Usage Guard",
                                value = when {
                                    isFallbackMonitorRunning -> "Active (UsageStats)"
                                    health.usageAccessGranted -> "Ready (Standby)"
                                    else -> "Needs Usage Access"
                                },
                                valueColor = when {
                                    isFallbackMonitorRunning -> MaterialTheme.colorScheme.primary
                                    health.usageAccessGranted -> extended.secondaryInk
                                    else -> extended.warning
                                },
                                isMono = false,
                                showPulse = isFallbackMonitorRunning
                            )
                            EditorialHairline()
                            DiagnosticRow(
                                label = "Database & Backup",
                                value = databaseHealthStatus.displayLabel,
                                valueColor = if (databaseHealthStatus == DatabaseHealthStatus.REBUILT_EMPTY) {
                                    extended.warning
                                } else {
                                    MaterialTheme.colorScheme.primary
                                },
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
                                label = "Device & Install Source",
                                value = "${health.diagnostics.osSkinLabel} · ${if (health.diagnostics.isSideloaded) "Sideloaded" else "Store"}",
                                valueColor = if (health.diagnostics.isRestrictedSettingsLikely) extended.warning else extended.secondaryInk,
                                isMono = false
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
                                text = stringResource(R.string.settings_verify_self_heal_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = extended.secondaryInk
                            )
                            Button(
                                onClick = onVerifyAndSelfHeal,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("verify_self_heal_engine_button"),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = stringResource(R.string.settings_verify_self_heal_cta),
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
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

            item(key = "brand_footer", contentType = "footer") {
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
private fun DiagnosticRow(
    label: String,
    value: String,
    valueColor: Color,
    isMono: Boolean,
    showPulse: Boolean = false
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
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            if (showPulse) {
                LivePulseBeacon(color = valueColor, dotSize = 7.dp, isPulsing = true)
            }
            Text(
                text = value,
                style = if (isMono) TimerReadoutSmall else MaterialTheme.typography.labelMedium,
                color = valueColor
            )
        }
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
    val haptic = LocalHapticFeedback.current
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

        AnimatedVisibility(
            visible = enabled,
            enter = expandVertically(spring(dampingRatio = 0.85f, stiffness = 360f)) + fadeIn(),
            exit = shrinkVertically(spring(dampingRatio = 0.9f, stiffness = 420f)) + fadeOut()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                IconButton(
                    onClick = {
                        if (minutes > 1) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onMinutesChange(minutes - 1)
                        }
                    },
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
                    onClick = {
                        if (minutes < 180) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onMinutesChange(minutes + 1)
                        }
                    },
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
    tag: String,
    statusText: String? = null
) {
    val extended = LocalCadenceColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .tactileClickable(pressedScale = 0.985f, onClick = onClick)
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
                text = statusText ?: if (granted) "Active" else "Enable",
                style = MaterialTheme.typography.labelMedium,
                color = if (granted) MaterialTheme.colorScheme.primary else extended.warning
            )
        }
    }
}

@Composable
private fun SettingsCompactStepperRow(
    label: String,
    valueText: String,
    onDec: () -> Unit,
    onInc: () -> Unit,
    tagPrefix: String
) {
    val extended = LocalCadenceColors.current
    val haptic = LocalHapticFeedback.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            IconButton(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onDec()
                },
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(extended.warmStoneContainer)
                    .testTag("${tagPrefix}_dec")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Remove,
                    contentDescription = "Decrease $label"
                )
            }
            RollingMetricText(
                text = valueText,
                style = TimerReadoutSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.primary
            )
            IconButton(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onInc()
                },
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(extended.warmStoneContainer)
                    .testTag("${tagPrefix}_inc")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = "Increase $label"
                )
            }
        }
    }
}
