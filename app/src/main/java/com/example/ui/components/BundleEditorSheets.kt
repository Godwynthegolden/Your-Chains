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
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Layers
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
import com.example.data.local.ChainBundleWithMembers
import com.example.data.repository.InstalledAppInfo
import com.example.domain.AlertThresholds
import com.example.domain.StoicReflectionsLibrary
import com.example.ui.theme.LocalCadenceColors
import com.example.ui.theme.TimerReadoutMedium

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BundleConfigBottomSheet(
    installedApps: List<InstalledAppInfo>,
    isLoadingApps: Boolean,
    standaloneLimitedPackages: Set<String>,
    otherBundlePackages: Map<String, String>,
    existingBundle: ChainBundleWithMembers?,
    globalAlerts: AlertThresholds,
    onSave: (
        name: String,
        members: List<InstalledAppInfo>,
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

    var bundleName by remember(existingBundle) {
        mutableStateOf(existingBundle?.bundle?.name ?: "Social")
    }
    var selectedPackages by remember(existingBundle) {
        mutableStateOf(
            existingBundle?.members?.map { it.packageName }?.toSet() ?: emptySet()
        )
    }
    var searchQuery by remember { mutableStateOf("") }
    var limitMinutes by remember(existingBundle) {
        mutableIntStateOf(existingBundle?.bundle?.limitMinutes ?: 15)
    }
    var windowHours by remember(existingBundle) {
        mutableIntStateOf(existingBundle?.bundle?.windowHours ?: 4)
    }
    var whyNote by remember(existingBundle) {
        mutableStateOf(existingBundle?.bundle?.whyNote ?: "")
    }
    var customAlertsEnabled by remember(existingBundle) {
        mutableStateOf(existingBundle?.bundle?.customAlertsEnabled ?: false)
    }
    var customAlert1 by remember(existingBundle) {
        mutableIntStateOf(existingBundle?.bundle?.customAlert1Minutes ?: globalAlerts.alert1Minutes)
    }
    var customAlert2 by remember(existingBundle) {
        mutableIntStateOf(existingBundle?.bundle?.customAlert2Minutes ?: globalAlerts.alert2Minutes)
    }
    var customAlert3 by remember(existingBundle) {
        mutableIntStateOf(existingBundle?.bundle?.customAlert3Minutes ?: globalAlerts.alert3Minutes)
    }

    val maxAllowedMinutes = (windowHours * 60 - 1).coerceAtLeast(1)
    if (limitMinutes > maxAllowedMinutes) {
        limitMinutes = maxAllowedMinutes
    }

    val minutePresets = listOf(5, 10, 15, 20, 30, 45, 60)
    val hourPresets = listOf(1, 2, 4, 6, 8, 12, 24)

    val initialMemberPackages = remember(existingBundle) {
        existingBundle?.members?.map { it.packageName }?.toSet() ?: emptySet()
    }
    // Ensure already-existing members show up at the top without jumping mid-selection
    val allSelectableApps = remember(installedApps, existingBundle, initialMemberPackages) {
        val byPkg = linkedMapOf<String, InstalledAppInfo>()
        existingBundle?.members?.forEach { m ->
            byPkg[m.packageName] = InstalledAppInfo(m.packageName, m.appName)
        }
        installedApps.forEach { app ->
            byPkg[app.packageName] = app
        }
        byPkg.values.sortedWith(
            compareByDescending<InstalledAppInfo> { it.packageName in initialMemberPackages }
                .thenBy { it.appName.lowercase() }
        )
    }

    val filteredApps = remember(allSelectableApps, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) allSelectableApps
        else allSelectableApps.filter {
            it.appName.lowercase().contains(q) || it.packageName.lowercase().contains(q)
        }
    }

    val selectedAppInfos = remember(allSelectableApps, selectedPackages) {
        allSelectableApps.filter { it.packageName in selectedPackages }
    }

    val canSave = bundleName.trim().isNotEmpty() && selectedAppInfos.size >= 2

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
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Layers,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (existingBundle == null) "Forge Bundled Chain" else "Edit Bundled Chain",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Combine apps sharing one dopamine loop into a single pool.",
                        style = MaterialTheme.typography.bodySmall,
                        color = extended.secondaryInk
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Bundle Name Presets + Field
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StoicReflectionsLibrary.bundleNamePresets.forEach { preset ->
                    FilterChip(
                        selected = bundleName.equals(preset, ignoreCase = true),
                        onClick = { bundleName = preset },
                        label = { Text(preset) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                        )
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            OutlinedTextField(
                value = bundleName,
                onValueChange = { bundleName = it },
                label = { Text("Bundle Name") },
                placeholder = { Text("e.g., Social, Video, News") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("bundle_name_input"),
                shape = RoundedCornerShape(14.dp)
            )

            Spacer(modifier = Modifier.height(16.dp))

            // Multi-App Selector
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Apps in Bundle (pick 2+)",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "${selectedAppInfos.size} selected",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (selectedAppInfos.size >= 2) MaterialTheme.colorScheme.primary else extended.warning
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search apps to bundle...") },
                leadingIcon = {
                    Icon(imageVector = Icons.Rounded.Search, contentDescription = null)
                },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("bundle_app_search_input"),
                shape = RoundedCornerShape(14.dp)
            )

            Spacer(modifier = Modifier.height(10.dp))

            if (isLoadingApps) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 210.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .border(0.75.dp, extended.hairline, RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.background.copy(alpha = 0.45f)),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    items(
                        items = filteredApps,
                        key = { it.packageName },
                        contentType = { "bundle_app_row" }
                    ) { appInfo ->
                        val isSelected = appInfo.packageName in selectedPackages
                        val existingOtherBundle = otherBundlePackages[appInfo.packageName]
                        val isStandalone = appInfo.packageName in standaloneLimitedPackages
                        val canToggle = existingOtherBundle == null

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .tactileClickable(enabled = canToggle, pressedScale = 0.985f) {
                                    selectedPackages = if (isSelected) {
                                        selectedPackages - appInfo.packageName
                                    } else {
                                        selectedPackages + appInfo.packageName
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                                .testTag("bundle_pick_${appInfo.packageName}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AppIconBadge(
                                packageName = appInfo.packageName,
                                appName = appInfo.appName,
                                size = 34.dp
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = appInfo.appName,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = if (canToggle) MaterialTheme.colorScheme.onSurface else extended.tertiaryInk,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (existingOtherBundle != null) {
                                    Text(
                                        text = "In $existingOtherBundle bundle",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = extended.tertiaryInk
                                    )
                                } else if (isStandalone) {
                                    Text(
                                        text = "Currently standalone · will move here",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = extended.warning
                                    )
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isSelected) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.surface
                                    )
                                    .border(
                                        width = 1.dp,
                                        color = if (isSelected) MaterialTheme.colorScheme.primary else extended.hairline,
                                        shape = CircleShape
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = "Selected",
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Shared Pool Summary Banner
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
                        text = "$limitMinutes min shared per $windowHours ${if (windowHours == 1) "hour" else "hours"}",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Hitting 00:00 on any app in ${bundleName.ifBlank { "this bundle" }} immediately locks all ${selectedAppInfos.size.coerceAtLeast(2)} apps until the shared window resets.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Shared Quota X Minutes
            BundleStepperRow(
                label = "Shared Pool (X minutes)",
                valueText = "$limitMinutes min",
                onDecrement = { if (limitMinutes > 1) limitMinutes-- },
                onIncrement = { if (limitMinutes < maxAllowedMinutes.coerceAtMost(180)) limitMinutes++ },
                decrementTag = "bundle_limit_dec",
                incrementTag = "bundle_limit_inc"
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

            Spacer(modifier = Modifier.height(16.dp))

            // Shared Window Y Hours
            BundleStepperRow(
                label = "Interval Window (Y hours)",
                valueText = "$windowHours ${if (windowHours == 1) "hour" else "hours"}",
                onDecrement = { if (windowHours > 1) windowHours-- },
                onIncrement = { if (windowHours < 24) windowHours++ },
                decrementTag = "bundle_window_dec",
                incrementTag = "bundle_window_inc"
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

            Spacer(modifier = Modifier.height(16.dp))
            HorizontalDivider(color = extended.cardBorder)
            Spacer(modifier = Modifier.height(14.dp))

            // Personal "Why I Chained This" Note
            Text(
                text = "Why I chained this (shown on lock screen)",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(6.dp))
            OutlinedTextField(
                value = whyNote,
                onValueChange = { if (it.length <= 160) whyNote = it },
                placeholder = { Text(StoicReflectionsLibrary.whyNotePlaceholders.first()) },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("bundle_why_note_input"),
                minLines = 2,
                maxLines = 3,
                shape = RoundedCornerShape(14.dp)
            )

            Spacer(modifier = Modifier.height(14.dp))
            HorizontalDivider(color = extended.cardBorder)
            Spacer(modifier = Modifier.height(12.dp))

            // Custom Alerts Toggle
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
                            text = "Custom Bundle Alerts",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (customAlertsEnabled) "Override global X, Y, Z warnings"
                            else "Using global (${globalAlerts.alert1Minutes}m, ${globalAlerts.alert2Minutes}m, ${globalAlerts.alert3Minutes}m)",
                            style = MaterialTheme.typography.bodySmall,
                            color = extended.secondaryInk
                        )
                    }
                }
                Switch(
                    checked = customAlertsEnabled,
                    onCheckedChange = { customAlertsEnabled = it }
                )
            }

            AnimatedVisibility(
                visible = customAlertsEnabled,
                enter = expandVertically(spring(dampingRatio = 0.85f, stiffness = 360f)) + fadeIn(),
                exit = shrinkVertically(spring(dampingRatio = 0.9f, stiffness = 420f)) + fadeOut()
            ) {
                Column(
                    modifier = Modifier.padding(top = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    BundleCompactAlertRow("Warning 1 (X min)", customAlert1, (limitMinutes - 1).coerceAtLeast(1)) { customAlert1 = it }
                    BundleCompactAlertRow("Warning 2 (Y min)", customAlert2, (limitMinutes - 1).coerceAtLeast(1)) { customAlert2 = it }
                    BundleCompactAlertRow("Warning 3 (Z min)", customAlert3, (limitMinutes - 1).coerceAtLeast(1)) { customAlert3 = it }
                }
            }

            if (existingBundle != null && onToggleEnabled != null) {
                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(color = extended.cardBorder)
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = "Bundle Active",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Pause enforcement for all apps in this bundle.",
                            style = MaterialTheme.typography.bodySmall,
                            color = extended.secondaryInk
                        )
                    }
                    Switch(
                        checked = existingBundle.bundle.isEnabled,
                        onCheckedChange = onToggleEnabled,
                        modifier = Modifier.testTag("bundle_enabled_switch")
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            Button(
                onClick = {
                    onSave(
                        bundleName,
                        selectedAppInfos,
                        limitMinutes,
                        windowHours,
                        customAlertsEnabled,
                        customAlert1,
                        customAlert2,
                        customAlert3,
                        whyNote
                    )
                },
                enabled = canSave,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("save_bundle_button"),
                shape = RoundedCornerShape(16.dp)
            ) {
                Text(
                    text = if (existingBundle == null) "Activate Bundled Chain" else "Save Bundle",
                    style = MaterialTheme.typography.labelLarge
                )
            }

            if (existingBundle != null && canVoluntaryLock && onVoluntaryLock != null) {
                Spacer(modifier = Modifier.height(10.dp))
                VoluntaryIntervalLockSheetButton(
                    label = stringResource(R.string.voluntary_lock_button_bundle),
                    testTag = "sheet_voluntary_lock_bundle_button",
                    onClick = onVoluntaryLock
                )
            }

            if (existingBundle != null && onDelete != null) {
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onDelete,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("delete_bundle_button"),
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
                        text = "Remove Bundled Chain",
                        color = extended.locked,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RedirectAppsPickerBottomSheet(
    installedApps: List<InstalledAppInfo>,
    isLoading: Boolean,
    initialSelectedPackages: List<String>,
    onSave: (List<String>) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val extended = LocalCadenceColors.current
    var query by remember { mutableStateOf("") }
    var selected by remember(initialSelectedPackages) {
        mutableStateOf(initialSelectedPackages.take(4))
    }

    val filtered = remember(installedApps, query, selected) {
        val trimmed = query.trim().lowercase()
        val base = if (trimmed.isEmpty()) installedApps else installedApps.filter {
            it.appName.lowercase().contains(trimmed) || it.packageName.lowercase().contains(trimmed)
        }
        base.sortedWith(
            compareByDescending<InstalledAppInfo> { it.packageName in selected }
                .thenBy { it.appName.lowercase() }
        )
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
                text = "“Instead of This” Redirects",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Pick up to 4 healthy apps shown on your lock shield alongside the 60s breathing timer.",
                style = MaterialTheme.typography.bodySmall,
                color = extended.secondaryInk
            )
            Spacer(modifier = Modifier.height(12.dp))

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search Kindle, Duolingo, Notes...") },
                leadingIcon = { Icon(imageVector = Icons.Rounded.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("redirect_search_input"),
                shape = RoundedCornerShape(14.dp)
            )

            Spacer(modifier = Modifier.height(10.dp))

            if (isLoading) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 340.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(
                        items = filtered,
                        key = { it.packageName },
                        contentType = { "redirect_app_row" }
                    ) { appInfo ->
                        val isChecked = appInfo.packageName in selected
                        val canAdd = isChecked || selected.size < 4
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (isChecked) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                    else MaterialTheme.colorScheme.surface
                                )
                                .border(
                                    width = 0.75.dp,
                                    color = if (isChecked) MaterialTheme.colorScheme.primary else extended.hairline,
                                    shape = RoundedCornerShape(14.dp)
                                )
                                .tactileClickable(enabled = canAdd, pressedScale = 0.985f) {
                                    selected = if (isChecked) {
                                        selected - appInfo.packageName
                                    } else {
                                        (selected + appInfo.packageName).take(4)
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                                .testTag("redirect_pick_${appInfo.packageName}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AppIconBadge(
                                packageName = appInfo.packageName,
                                appName = appInfo.appName,
                                size = 36.dp
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = appInfo.appName,
                                style = MaterialTheme.typography.titleSmall,
                                color = if (canAdd) MaterialTheme.colorScheme.onSurface else extended.tertiaryInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isChecked) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.surface
                                    )
                                    .border(
                                        width = 1.dp,
                                        color = if (isChecked) MaterialTheme.colorScheme.primary else extended.hairline,
                                        shape = CircleShape
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                if (isChecked) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = "Selected",
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Button(
                onClick = { onSave(selected) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("save_redirects_button"),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text(
                    text = "Save Redirects (${selected.size}/4)",
                    style = MaterialTheme.typography.labelLarge
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun BundleStepperRow(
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
private fun BundleCompactAlertRow(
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
