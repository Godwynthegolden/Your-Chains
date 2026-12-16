package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.SettingsApplications
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.service.PermissionHealthChecker
import com.example.service.ProtectionHealth
import com.example.ui.theme.EditorialEyebrowStyle
import com.example.ui.theme.EditorialSectionHeading
import com.example.ui.theme.LocalCadenceColors
import com.example.ui.theme.TimerReadoutSmall

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RestrictedSettingsGuideSheet(
    health: ProtectionHealth,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenAppInfoSettings: () -> Unit,
    onOpenStockAppInfoSettings: () -> Unit,
    onOpenXiaomiAutoStart: () -> Unit,
    onOpenXiaomiBackgroundPopup: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val extended = LocalCadenceColors.current
    val context = LocalContext.current
    val diagnostics = health.diagnostics
    val adbCommand = remember(context.packageName) {
        PermissionHealthChecker.buildAdbAllowRestrictedCommand(context)
    }

    var step1Visited by rememberSaveable { mutableStateOf(false) }
    var step2Visited by rememberSaveable { mutableStateOf(false) }
    var showFallbackTroubleshooter by rememberSaveable { mutableStateOf(false) }
    var adbCopied by remember { mutableStateOf(false) }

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
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Header
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.restricted_guide_eyebrow),
                    style = EditorialEyebrowStyle,
                    color = if (health.accessibilityEnabled) MaterialTheme.colorScheme.primary else extended.warning
                )
                Text(
                    text = stringResource(R.string.restricted_guide_title),
                    style = EditorialSectionHeading,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Android 13+ automatically locks Accessibility for sideloaded APKs. On Xiaomi & Poco (HyperOS / MIUI), the unlock toggle is hidden until you trigger the restriction once and then scroll to the bottom of App Info.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = extended.secondaryInk
                )
            }

            // Live device diagnostic strip
            CalmCard(
                modifier = Modifier.fillMaxWidth(),
                containerColor = MaterialTheme.colorScheme.background
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DiagnosticInfoLine(
                        label = "Device / Skin",
                        value = diagnostics.osSkinLabel,
                        isHighlight = diagnostics.isXiaomiOrPoco
                    )
                    EditorialHairline()
                    DiagnosticInfoLine(
                        label = "Install Source",
                        value = if (diagnostics.isSideloaded) "Sideloaded APK (Restricted by Android)" else "App Store",
                        isHighlight = diagnostics.isSideloaded
                    )
                    EditorialHairline()
                    DiagnosticInfoLine(
                        label = "App Blocker Service",
                        value = if (health.accessibilityEnabled) "Active & Unlocked" else "Off / Restricted",
                        isPositive = health.accessibilityEnabled,
                        isHighlight = !health.accessibilityEnabled
                    )
                }
            }

            if (health.accessibilityEnabled) {
                CalmCard(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.VerifiedUser,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Restricted setting unlocked",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Your Chains App Blocker is active. Complete the Xiaomi / Poco keep-alive settings below so HyperOS never kills it in the background.",
                                style = MaterialTheme.typography.bodySmall,
                                color = extended.secondaryInk
                            )
                        }
                    }
                }
            }

            // 3-Step Guided Unlock Checklist
            EditorialSectionEyebrow(text = "3-Step Unlock Fix")

            CalmCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    GuideStepBlock(
                        stepNumber = 1,
                        title = "Trigger the restriction popup once",
                        description = "Go to Downloaded apps → Your Chains App Blocker and tap the toggle once. When \"Restricted setting\" appears, tap OK and return here. (Android keeps Step 2 hidden until you do this.)",
                        completed = health.accessibilityEnabled || step1Visited,
                        primaryActionLabel = "Open Accessibility Settings",
                        primaryActionIcon = Icons.Rounded.AccessibilityNew,
                        primaryActionTag = "guide_step1_open_accessibility",
                        onPrimaryAction = {
                            step1Visited = true
                            onOpenAccessibilitySettings()
                        }
                    )

                    EditorialHairline(modifier = Modifier.padding(horizontal = 16.dp))

                    GuideStepBlock(
                        stepNumber = 2,
                        title = "Tap \"Allow restricted settings\" in App Info",
                        description = "On Xiaomi / Poco (HyperOS & MIUI), scroll all the way to the very bottom of App Info and tap Allow restricted settings, then confirm your PIN or fingerprint. On stock Android, tap the top-right ⋮ menu.",
                        completed = health.accessibilityEnabled || step2Visited,
                        primaryActionLabel = "Open Your Chains App Info",
                        primaryActionIcon = Icons.Rounded.SettingsApplications,
                        primaryActionTag = "guide_step2_open_app_info",
                        onPrimaryAction = {
                            step2Visited = true
                            onOpenAppInfoSettings()
                        }
                    ) {
                        // Expandable HyperOS / MIUI fallback troubleshooter
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { showFallbackTroubleshooter = !showFallbackTroubleshooter }
                                    .padding(vertical = 8.dp)
                                    .testTag("guide_missing_option_toggle"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Don't see \"Allow restricted settings\" on HyperOS?",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Icon(
                                    imageVector = if (showFallbackTroubleshooter) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                    contentDescription = "Toggle HyperOS fallback options",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }

                            AnimatedVisibility(
                                visible = showFallbackTroubleshooter,
                                enter = expandVertically() + fadeIn(),
                                exit = shrinkVertically() + fadeOut()
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(extended.warmStoneContainer)
                                        .border(0.75.dp, extended.hairline, RoundedCornerShape(12.dp))
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        text = "Some HyperOS Security Center builds hide the 3-dot menu. Try these alternatives:",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )

                                    OutlinedButton(
                                        onClick = {
                                            step2Visited = true
                                            onOpenStockAppInfoSettings()
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .testTag("guide_open_stock_app_info"),
                                        shape = RoundedCornerShape(12.dp)
                                    ) {
                                        Text(
                                            text = "Try Stock Android App Info",
                                            style = MaterialTheme.typography.labelLarge
                                        )
                                    }

                                    Text(
                                        text = "• Session Installer Fix: Reinstalling the APK via a session-based installer (Google Play, SAI / Split APKs Installer, or Install with Options) prevents Android from flagging the app as restricted.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = extended.secondaryInk
                                    )

                                    Text(
                                        text = "• Computer ADB Command (instant unlock):",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )

                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(MaterialTheme.colorScheme.surface)
                                            .border(0.75.dp, extended.hairline, RoundedCornerShape(8.dp))
                                            .padding(10.dp)
                                    ) {
                                        Text(
                                            text = adbCommand,
                                            style = TimerReadoutSmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }

                                    TextButton(
                                        onClick = {
                                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                            cm?.setPrimaryClip(ClipData.newPlainText("ADB Restricted Settings Fix", adbCommand))
                                            adbCopied = true
                                        },
                                        modifier = Modifier.testTag("guide_copy_adb_button")
                                    ) {
                                        Icon(
                                            imageVector = if (adbCopied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(if (adbCopied) "ADB command copied" else "Copy ADB command")
                                    }
                                }
                            }
                        }
                    }

                    EditorialHairline(modifier = Modifier.padding(horizontal = 16.dp))

                    GuideStepBlock(
                        stepNumber = 3,
                        title = "Enable Your Chains App Blocker",
                        description = "Return to Accessibility → Downloaded apps → Your Chains App Blocker and turn Use Your Chains App Blocker ON.",
                        completed = health.accessibilityEnabled,
                        primaryActionLabel = if (health.accessibilityEnabled) "App Blocker Active" else "Return to Accessibility & Turn On",
                        primaryActionIcon = if (health.accessibilityEnabled) Icons.Rounded.CheckCircle else Icons.Rounded.AccessibilityNew,
                        primaryActionTag = "guide_step3_open_accessibility",
                        isEmphasized = !health.accessibilityEnabled && step2Visited,
                        onPrimaryAction = onOpenAccessibilitySettings
                    )
                }
            }

            // Xiaomi / Poco Keep-Alive Checklist
            EditorialSectionEyebrow(text = "Xiaomi / Poco Keep-Alive (HyperOS & MIUI)")

            CalmCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    OemShortcutRow(
                        icon = Icons.Rounded.PowerSettingsNew,
                        title = "Background Autostart",
                        subtitle = "Allows Your Chains to restart automatically after reboots",
                        statusText = null,
                        tag = "guide_xiaomi_autostart",
                        onClick = onOpenXiaomiAutoStart
                    )
                    EditorialHairline(modifier = Modifier.padding(horizontal = 16.dp))
                    OemShortcutRow(
                        icon = Icons.Rounded.Layers,
                        title = "Pop-up Windows in Background",
                        subtitle = "Enable under Other permissions so hard-lock screens always appear",
                        statusText = null,
                        tag = "guide_xiaomi_popup",
                        onClick = onOpenXiaomiBackgroundPopup
                    )
                    EditorialHairline(modifier = Modifier.padding(horizontal = 16.dp))
                    OemShortcutRow(
                        icon = Icons.Rounded.BatteryChargingFull,
                        title = "Battery Saver → No Restrictions",
                        subtitle = "Prevents HyperOS from silently turning off Accessibility",
                        statusText = if (diagnostics.isBatteryOptimizationIgnored) "Unrestricted" else "Check",
                        isStatusPositive = diagnostics.isBatteryOptimizationIgnored,
                        tag = "guide_xiaomi_battery",
                        onClick = onOpenBatterySettings
                    )
                }
            }

            OutlinedButton(
                onClick = onDismiss,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("guide_dismiss_button"),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text(
                    text = if (health.accessibilityEnabled) "Done" else "Close Guide",
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    }
}

@Composable
private fun DiagnosticInfoLine(
    label: String,
    value: String,
    isPositive: Boolean = false,
    isHighlight: Boolean = false
) {
    val extended = LocalCadenceColors.current
    val valueColor = when {
        isPositive -> MaterialTheme.colorScheme.primary
        isHighlight -> extended.warning
        else -> MaterialTheme.colorScheme.onSurface
    }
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
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = valueColor
        )
    }
}

@Composable
private fun GuideStepBlock(
    stepNumber: Int,
    title: String,
    description: String,
    completed: Boolean,
    primaryActionLabel: String,
    primaryActionIcon: ImageVector,
    primaryActionTag: String,
    isEmphasized: Boolean = false,
    onPrimaryAction: () -> Unit,
    extraContent: (@Composable () -> Unit)? = null
) {
    val extended = LocalCadenceColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(
                        if (completed) MaterialTheme.colorScheme.primary
                        else extended.warmStoneContainer
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (completed) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = "Step completed",
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(15.dp)
                    )
                } else {
                    Text(
                        text = "$stepNumber",
                        style = TimerReadoutSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = extended.secondaryInk
                )
            }
        }

        if (isEmphasized) {
            Button(
                onClick = onPrimaryAction,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag(primaryActionTag),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(
                    imageVector = primaryActionIcon,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = primaryActionLabel,
                    style = MaterialTheme.typography.labelLarge
                )
            }
        } else {
            OutlinedButton(
                onClick = onPrimaryAction,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag(primaryActionTag),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(
                    imageVector = primaryActionIcon,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = primaryActionLabel,
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }

        extraContent?.invoke()
    }
}

@Composable
private fun OemShortcutRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    statusText: String?,
    isStatusPositive: Boolean = false,
    tag: String,
    onClick: () -> Unit
) {
    val extended = LocalCadenceColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 13.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (isStatusPositive) MaterialTheme.colorScheme.primary else extended.secondaryInk,
            modifier = Modifier.size(20.dp)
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
        if (statusText != null) {
            Text(
                text = statusText,
                style = MaterialTheme.typography.labelMedium,
                color = if (isStatusPositive) MaterialTheme.colorScheme.primary else extended.warning
            )
            Spacer(modifier = Modifier.width(4.dp))
        }
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = "Open $title",
            tint = extended.tertiaryInk,
            modifier = Modifier.size(18.dp)
        )
    }
}
