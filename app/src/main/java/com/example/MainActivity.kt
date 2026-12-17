package com.example

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.AddLink
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.data.local.AppLimitRuleEntity
import com.example.data.local.ChainBundleWithMembers
import com.example.data.repository.InstalledAppInfo
import com.example.domain.EmergencyPassState
import com.example.domain.QuotaStatus
import com.example.service.AppBlockerAccessibilityService
import com.example.service.PermissionHealthChecker
import com.example.ui.CadenceViewModel
import com.example.ui.VoluntaryLockTarget
import com.example.ui.blocked.BlockedAppActivity
import com.example.ui.components.AppPickerBottomSheet
import com.example.ui.components.BundleConfigBottomSheet
import com.example.ui.components.PinGateDialog
import com.example.ui.components.RedirectAppsPickerBottomSheet
import com.example.ui.components.RestrictedSettingsGuideSheet
import com.example.ui.components.RuleConfigBottomSheet
import com.example.ui.components.VoluntaryIntervalLockConfirmDialog
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.CadenceTheme

private enum class CadenceDestination(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    DASHBOARD("dashboard", "Dashboard", Icons.Rounded.Home, Icons.Outlined.Home),
    HISTORY("history", "History", Icons.Rounded.History, Icons.Outlined.History),
    SETTINGS("settings", "Settings", Icons.Rounded.Settings, Icons.Outlined.Settings);

    companion object {
        fun indexOfRoute(route: String?): Int {
            return entries.indexOfFirst { it.route == route }.takeIf { it >= 0 } ?: 0
        }
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val viewModel: CadenceViewModel = viewModel()
            val settings by viewModel.userSettings.collectAsStateWithLifecycle()
            CadenceTheme(themeMode = settings.themeMode) {
                CadenceAppRoot(viewModel = viewModel)
            }
        }
    }
}

@Composable
private fun CadenceAppRoot(
    viewModel: CadenceViewModel = viewModel()
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: CadenceDestination.DASHBOARD.route

    // Only collect lightweight modal state at root — screen states are scoped inside each destination
    // to completely prevent 1-second dashboard ticks from recomposing the whole app shell!
    val pinModalRequest by viewModel.pinModalRequest.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    var showAppPicker by remember { mutableStateOf(false) }
    var configuringNewApp by remember { mutableStateOf<InstalledAppInfo?>(null) }
    var editingExistingRule by remember { mutableStateOf<AppLimitRuleEntity?>(null) }
    var creatingNewBundle by remember { mutableStateOf(false) }
    var editingExistingBundle by remember { mutableStateOf<ChainBundleWithMembers?>(null) }
    var showRedirectPicker by remember { mutableStateOf(false) }
    var showRestrictedGuide by remember { mutableStateOf(false) }
    var awaitingAccessibilityReturn by remember { mutableStateOf(false) }
    var isDashboardFabExpanded by remember { mutableStateOf(true) }
    var pendingVoluntaryLock by remember { mutableStateOf<VoluntaryLockTarget?>(null) }
    var closeSheetAfterVoluntaryLock by remember { mutableStateOf(false) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        viewModel.refreshPermissionHealth()
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.refreshPermissionHealth()
        viewModel.ensureEnforcementSynced()
        if (awaitingAccessibilityReturn) {
            awaitingAccessibilityReturn = false
            if (!PermissionHealthChecker.isAccessibilityServiceEnabled(context)) {
                showRestrictedGuide = true
            }
        }
    }

    LaunchedEffect(Unit) {
        viewModel.snackbarMessages.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    val requestNotifications = remember(context) {
        {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                runCatching {
                    context.startActivity(PermissionHealthChecker.createNotificationSettingsIntent(context))
                }
            }
            Unit
        }
    }

    val openAccessibilitySettingsDirect = remember(context) {
        {
            runCatching {
                context.startActivity(PermissionHealthChecker.createAccessibilitySettingsIntent(context))
            }
            Unit
        }
    }

    val requestAccessibilityWithGuide = remember(context, viewModel) {
        {
            val health = viewModel.permissionHealth.value
            if (health.accessibilityNeedsReconnect) {
                // Already enabled in Android Settings; user only needs to toggle off/on to wake HyperOS/Android
                openAccessibilitySettingsDirect()
            } else if (!health.accessibilityEnabled &&
                (health.diagnostics.isXiaomiOrPoco || health.diagnostics.isRestrictedSettingsLikely)
            ) {
                showRestrictedGuide = true
            } else {
                if (!health.accessibilityEnabled) {
                    awaitingAccessibilityReturn = true
                }
                openAccessibilitySettingsDirect()
            }
        }
    }

    val openAppInfoSettings = remember(context) {
        {
            runCatching {
                context.startActivity(PermissionHealthChecker.createAppInfoSettingsIntent(context))
            }
            Unit
        }
    }

    val openStockAppInfoSettings = remember(context) {
        {
            runCatching {
                context.startActivity(PermissionHealthChecker.createStockAppInfoSettingsIntent(context))
            }
            Unit
        }
    }

    val openXiaomiAutoStart = remember(context) {
        {
            runCatching {
                context.startActivity(PermissionHealthChecker.createXiaomiAutoStartIntent(context))
            }
            Unit
        }
    }

    val openXiaomiBackgroundPopup = remember(context) {
        {
            runCatching {
                context.startActivity(PermissionHealthChecker.createXiaomiBackgroundPopupIntent(context))
            }
            Unit
        }
    }

    val openBatterySettings = remember(context) {
        {
            runCatching {
                context.startActivity(PermissionHealthChecker.createBatteryOptimizationSettingsIntent(context))
            }
            Unit
        }
    }

    val openUsageAccessSettings = remember(context) {
        {
            runCatching {
                context.startActivity(PermissionHealthChecker.createUsageAccessSettingsIntent(context))
            }
            Unit
        }
    }

    fun navigateToDestination(dest: CadenceDestination) {
        if (currentRoute == dest.route) return
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        navController.navigate(dest.route) {
            popUpTo(CadenceDestination.DASHBOARD.route) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavigationRail = maxWidth >= 600.dp

        Row(modifier = Modifier.fillMaxSize()) {
            if (useNavigationRail) {
                NavigationRail(
                    containerColor = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.statusBarsPadding()
                ) {
                    CadenceDestination.entries.forEach { dest ->
                        val selected = currentRoute == dest.route
                        NavigationRailItem(
                            selected = selected,
                            onClick = { navigateToDestination(dest) },
                            icon = {
                                AnimatedNavIcon(
                                    selected = selected,
                                    selectedIcon = dest.selectedIcon,
                                    unselectedIcon = dest.unselectedIcon,
                                    contentDescription = dest.label
                                )
                            },
                            label = { Text(dest.label) },
                            modifier = Modifier.testTag("nav_rail_${dest.route}")
                        )
                    }
                }
            }

            Scaffold(
                modifier = Modifier.fillMaxSize(),
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                floatingActionButton = {
                    AnimatedVisibility(
                        visible = currentRoute == CadenceDestination.DASHBOARD.route,
                        enter = fadeIn(tween(200)) + scaleIn(
                            initialScale = 0.85f,
                            animationSpec = spring(dampingRatio = 0.78f, stiffness = 420f)
                        ),
                        exit = fadeOut(tween(150)) + scaleOut(targetScale = 0.85f)
                    ) {
                        ExtendedFloatingActionButton(
                            expanded = isDashboardFabExpanded,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                viewModel.refreshInstalledApps()
                                showAppPicker = true
                            },
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.testTag("fab_add_app_limit"),
                            icon = {
                                Icon(
                                    imageVector = Icons.Rounded.AddLink,
                                    contentDescription = "Add app limit"
                                )
                            },
                            text = { Text("Add Chain") }
                        )
                    }
                },
                bottomBar = {
                    if (!useNavigationRail) {
                        Column {
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outline,
                                thickness = 0.75.dp
                            )
                            NavigationBar(
                                containerColor = MaterialTheme.colorScheme.surface,
                                tonalElevation = 0.dp
                            ) {
                                CadenceDestination.entries.forEach { dest ->
                                    val selected = currentRoute == dest.route
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { navigateToDestination(dest) },
                                        icon = {
                                            AnimatedNavIcon(
                                                selected = selected,
                                                selectedIcon = dest.selectedIcon,
                                                unselectedIcon = dest.unselectedIcon,
                                                contentDescription = dest.label
                                            )
                                        },
                                        label = { Text(dest.label) },
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                            selectedTextColor = MaterialTheme.colorScheme.primary,
                                            indicatorColor = MaterialTheme.colorScheme.primaryContainer
                                        ),
                                        modifier = Modifier.testTag("nav_bar_${dest.route}")
                                    )
                                }
                            }
                        }
                    }
                }
            ) { innerPadding ->
                NavHost(
                    navController = navController,
                    startDestination = CadenceDestination.DASHBOARD.route,
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .padding(innerPadding),
                    enterTransition = {
                        val fromIdx = CadenceDestination.indexOfRoute(initialState.destination.route)
                        val toIdx = CadenceDestination.indexOfRoute(targetState.destination.route)
                        val direction = if (toIdx >= fromIdx) 1 else -1
                        fadeIn(tween(220, easing = FastOutSlowInEasing)) +
                            slideInHorizontally(tween(240, easing = FastOutSlowInEasing)) { width ->
                                (width * 0.08f * direction).toInt()
                            }
                    },
                    exitTransition = {
                        val fromIdx = CadenceDestination.indexOfRoute(initialState.destination.route)
                        val toIdx = CadenceDestination.indexOfRoute(targetState.destination.route)
                        val direction = if (toIdx >= fromIdx) -1 else 1
                        fadeOut(tween(160, easing = FastOutSlowInEasing)) +
                            slideOutHorizontally(tween(220, easing = FastOutSlowInEasing)) { width ->
                                (width * 0.05f * direction).toInt()
                            }
                    },
                    popEnterTransition = {
                        fadeIn(tween(220, easing = FastOutSlowInEasing)) +
                            slideInHorizontally(tween(240, easing = FastOutSlowInEasing)) { width ->
                                -(width * 0.08f).toInt()
                            }
                    },
                    popExitTransition = {
                        fadeOut(tween(160, easing = FastOutSlowInEasing)) +
                            slideOutHorizontally(tween(220, easing = FastOutSlowInEasing)) { width ->
                                (width * 0.05f).toInt()
                            }
                    }
                ) {
                    composable(CadenceDestination.DASHBOARD.route) {
                        val dashboardState by viewModel.dashboardState.collectAsStateWithLifecycle()
                        DashboardScreen(
                            uiState = dashboardState,
                            onAddLimitClick = {
                                viewModel.refreshInstalledApps()
                                showAppPicker = true
                            },
                            onAddBundleClick = {
                                viewModel.refreshInstalledApps()
                                creatingNewBundle = true
                            },
                            onRuleCardClick = { rule ->
                                viewModel.requestPinProtectedAction(
                                    subtitle = "Enter your Guardian PIN to edit or remove the limit for ${rule.appName}."
                                ) {
                                    editingExistingRule = rule
                                }
                            },
                            onBundleCardClick = { bundleWithMembers ->
                                viewModel.requestPinProtectedAction(
                                    subtitle = "Enter your Guardian PIN to edit or remove the ${bundleWithMembers.bundle.name} bundle."
                                ) {
                                    viewModel.refreshInstalledApps()
                                    editingExistingBundle = bundleWithMembers
                                }
                            },
                            onVoluntaryLockRuleClick = { rule ->
                                closeSheetAfterVoluntaryLock = false
                                pendingVoluntaryLock = viewModel.buildVoluntaryLockTarget(rule)
                            },
                            onVoluntaryLockBundleClick = { bundleWithMembers ->
                                closeSheetAfterVoluntaryLock = false
                                pendingVoluntaryLock = viewModel.buildVoluntaryLockTarget(bundleWithMembers)
                            },
                            onRequestAccessibility = requestAccessibilityWithGuide,
                            onReconnectAccessibility = openAccessibilitySettingsDirect,
                            onVerifyEngine = { viewModel.runEngineSelfHeal(showSnackbar = true) },
                            onRequestUsageAccess = openUsageAccessSettings,
                            onRequestNotifications = requestNotifications,
                            onOpenRestrictedGuide = { showRestrictedGuide = true },
                            onSetupPinClick = { viewModel.openCreatePinModal() },
                            onFabExpandedChange = { expanded -> isDashboardFabExpanded = expanded }
                        )
                    }

                    composable(CadenceDestination.HISTORY.route) {
                        val historyState by viewModel.historyState.collectAsStateWithLifecycle()
                        HistoryScreen(
                            uiState = historyState,
                            onSelectRange = viewModel::selectHistoryRange
                        )
                    }

                    composable(CadenceDestination.SETTINGS.route) {
                        val settings by viewModel.userSettings.collectAsStateWithLifecycle()
                        val health by viewModel.permissionHealth.collectAsStateWithLifecycle()
                        val isBlockerConnected by AppBlockerAccessibilityService.isServiceConnected.collectAsStateWithLifecycle()
                        val isFallbackMonitorRunning by viewModel.isFallbackMonitorRunning.collectAsStateWithLifecycle()
                        val databaseHealthStatus by viewModel.databaseHealthStatus.collectAsStateWithLifecycle()
                        val armedRuleCount by viewModel.armedRuleCount.collectAsStateWithLifecycle()
                        val lastDetectedPackage by viewModel.lastDetectedPackage.collectAsStateWithLifecycle()
                        val resolvedRedirectApps by viewModel.resolvedRedirectApps.collectAsStateWithLifecycle()

                        SettingsScreen(
                            settings = settings,
                            health = health,
                            isBlockerConnected = isBlockerConnected,
                            isFallbackMonitorRunning = isFallbackMonitorRunning,
                            databaseHealthStatus = databaseHealthStatus,
                            armedRuleCount = armedRuleCount,
                            lastDetectedPackage = lastDetectedPackage,
                            resolvedRedirectApps = resolvedRedirectApps,
                            onVerifyAndSelfHeal = { viewModel.runEngineSelfHeal(showSnackbar = true) },
                            onThemeModeChange = viewModel::updateThemeMode,
                            onSaveGlobalAlerts = { updatedAlerts ->
                                viewModel.requestPinProtectedAction(
                                    subtitle = "Enter your Guardian PIN to update heads-up warning thresholds."
                                ) {
                                    viewModel.saveGlobalAlerts(updatedAlerts)
                                }
                            },
                            onSaveEmergencyPassConfig = { enabled, durationMin, cooldownHrs ->
                                viewModel.requestPinProtectedAction(
                                    subtitle = "Enter your Guardian PIN to update Emergency Pass rules."
                                ) {
                                    viewModel.saveEmergencyPassConfig(enabled, durationMin, cooldownHrs)
                                }
                            },
                            onEditRedirectAppsClick = {
                                viewModel.refreshInstalledApps()
                                showRedirectPicker = true
                            },
                            onSaveReclaimedMinutes = viewModel::saveReclaimedMinutesPerBlock,
                            onManagePinClick = { viewModel.openChangePinModal() },
                            onRequestAccessibility = requestAccessibilityWithGuide,
                            onRequestUsageAccess = openUsageAccessSettings,
                            onRequestNotifications = requestNotifications,
                            onOpenRestrictedGuide = { showRestrictedGuide = true },
                            onPreviewLockScreen = {
                                val snapshot = viewModel.dashboardState.value
                                val sampleBundle = snapshot.monitoredBundles.firstOrNull()?.bundleWithMembers
                                val sampleRule = snapshot.monitoredApps.firstOrNull()?.rule
                                val previewPkg = sampleBundle?.members?.firstOrNull()?.packageName
                                    ?: sampleRule?.packageName
                                    ?: context.packageName
                                val previewAppName = sampleBundle?.members?.firstOrNull()?.appName
                                    ?: sampleRule?.appName
                                    ?: "Instagram"
                                val previewBundleName = sampleBundle?.bundle?.name
                                val previewWhy = sampleBundle?.bundle?.whyNote
                                    ?: sampleRule?.whyNote
                                    ?: ""
                                val previewLimit = sampleBundle?.bundle?.limitMinutes
                                    ?: sampleRule?.limitMinutes
                                    ?: 15
                                val previewWindow = sampleBundle?.bundle?.windowHours
                                    ?: sampleRule?.windowHours
                                    ?: 4

                                val previewIntent = BlockedAppActivity.createIntent(
                                    context = context,
                                    packageName = previewPkg,
                                    appName = previewAppName,
                                    bundleName = previewBundleName,
                                    whyNote = previewWhy,
                                    limitMinutes = previewLimit,
                                    windowHours = previewWindow,
                                    usedSeconds = previewLimit * 60L,
                                    unlockAtEpochMs = System.currentTimeMillis() + (3 * 3_600_000L) + (42 * 60_000L),
                                    isPreview = true
                                )
                                context.startActivity(previewIntent)
                            }
                        )
                    }
                }
            }
        }
    }

    if (showAppPicker) {
        val installedApps by viewModel.installedApps.collectAsStateWithLifecycle()
        val isLoadingApps by viewModel.isLoadingApps.collectAsStateWithLifecycle()
        val dashboardState by viewModel.dashboardState.collectAsStateWithLifecycle()
        val limitedPackages = remember(dashboardState.monitoredApps, dashboardState.monitoredBundles) {
            val standalone = dashboardState.monitoredApps.map { it.rule.packageName }
            val bundled = dashboardState.monitoredBundles.flatMap { b ->
                b.bundleWithMembers.members.map { it.packageName }
            }
            (standalone + bundled).toSet()
        }
        AppPickerBottomSheet(
            installedApps = installedApps,
            isLoading = isLoadingApps,
            alreadyLimitedPackages = limitedPackages,
            onSelectApp = { appInfo ->
                showAppPicker = false
                configuringNewApp = appInfo
            },
            onCreateBundleClick = {
                showAppPicker = false
                creatingNewBundle = true
            },
            onDismiss = { showAppPicker = false }
        )
    }

    configuringNewApp?.let { appInfo ->
        val settings by viewModel.userSettings.collectAsStateWithLifecycle()
        RuleConfigBottomSheet(
            packageName = appInfo.packageName,
            appName = appInfo.appName,
            existingRule = null,
            globalAlerts = settings.globalAlerts,
            onSave = { limitMin, windowHrs, customEnabled, a1, a2, a3, whyNote ->
                viewModel.saveRule(
                    packageName = appInfo.packageName,
                    appName = appInfo.appName,
                    limitMinutes = limitMin,
                    windowHours = windowHrs,
                    customAlertsEnabled = customEnabled,
                    customAlert1Minutes = a1,
                    customAlert2Minutes = a2,
                    customAlert3Minutes = a3,
                    whyNote = whyNote,
                    existingRule = null
                )
                configuringNewApp = null
            },
            onDismiss = { configuringNewApp = null }
        )
    }

    editingExistingRule?.let { rule ->
        val settings by viewModel.userSettings.collectAsStateWithLifecycle()
        val dashboardState by viewModel.dashboardState.collectAsStateWithLifecycle()
        val cardModel = dashboardState.monitoredApps.firstOrNull { it.rule.packageName == rule.packageName }
        val canVoluntaryLock = rule.isEnabled && (
            cardModel == null ||
                cardModel.evaluation.status != QuotaStatus.LOCKED ||
                cardModel.emergencyPassState is EmergencyPassState.Active
            )
        RuleConfigBottomSheet(
            packageName = rule.packageName,
            appName = rule.appName,
            existingRule = rule,
            globalAlerts = settings.globalAlerts,
            onSave = { limitMin, windowHrs, customEnabled, a1, a2, a3, whyNote ->
                viewModel.saveRule(
                    packageName = rule.packageName,
                    appName = rule.appName,
                    limitMinutes = limitMin,
                    windowHours = windowHrs,
                    customAlertsEnabled = customEnabled,
                    customAlert1Minutes = a1,
                    customAlert2Minutes = a2,
                    customAlert3Minutes = a3,
                    whyNote = whyNote,
                    existingRule = rule
                )
                editingExistingRule = null
            },
            onToggleEnabled = { enabled ->
                viewModel.toggleRuleEnabled(rule, enabled)
                editingExistingRule = rule.copy(isEnabled = enabled)
            },
            canVoluntaryLock = canVoluntaryLock,
            onVoluntaryLock = {
                closeSheetAfterVoluntaryLock = true
                pendingVoluntaryLock = viewModel.buildVoluntaryLockTarget(rule)
            },
            onDelete = {
                viewModel.deleteRule(rule)
                editingExistingRule = null
            },
            onDismiss = { editingExistingRule = null }
        )
    }

    if (creatingNewBundle || editingExistingBundle != null) {
        val currentEditing = editingExistingBundle
        val installedApps by viewModel.installedApps.collectAsStateWithLifecycle()
        val isLoadingApps by viewModel.isLoadingApps.collectAsStateWithLifecycle()
        val settings by viewModel.userSettings.collectAsStateWithLifecycle()
        val dashboardState by viewModel.dashboardState.collectAsStateWithLifecycle()
        val standalonePackages = remember(dashboardState.monitoredApps) {
            dashboardState.monitoredApps.map { it.rule.packageName }.toSet()
        }
        val otherBundlePackages = remember(dashboardState.monitoredBundles, currentEditing) {
            buildMap {
                dashboardState.monitoredBundles.forEach { b ->
                    if (b.bundleWithMembers.bundle.id != currentEditing?.bundle?.id) {
                        b.bundleWithMembers.members.forEach { member ->
                            put(member.packageName, b.bundleWithMembers.bundle.name)
                        }
                    }
                }
            }
        }

        val bundleCardModel = currentEditing?.let { editing ->
            dashboardState.monitoredBundles.firstOrNull {
                it.bundleWithMembers.bundle.id == editing.bundle.id
            }
        }
        val canVoluntaryLockBundle = currentEditing != null && currentEditing.bundle.isEnabled && (
            bundleCardModel == null ||
                bundleCardModel.evaluation.status != QuotaStatus.LOCKED ||
                bundleCardModel.activeEmergencyMemberName != null
            )

        BundleConfigBottomSheet(
            installedApps = installedApps,
            isLoadingApps = isLoadingApps,
            standaloneLimitedPackages = standalonePackages,
            otherBundlePackages = otherBundlePackages,
            existingBundle = currentEditing,
            globalAlerts = settings.globalAlerts,
            onSave = { name, members, limitMin, windowHrs, customEnabled, a1, a2, a3, whyNote ->
                viewModel.saveBundle(
                    name = name,
                    members = members,
                    limitMinutes = limitMin,
                    windowHours = windowHrs,
                    customAlertsEnabled = customEnabled,
                    customAlert1Minutes = a1,
                    customAlert2Minutes = a2,
                    customAlert3Minutes = a3,
                    whyNote = whyNote,
                    existingBundle = currentEditing
                )
                creatingNewBundle = false
                editingExistingBundle = null
            },
            onToggleEnabled = currentEditing?.let { editing ->
                { enabled ->
                    viewModel.toggleBundleEnabled(editing.bundle, enabled)
                    editingExistingBundle = editing.copy(bundle = editing.bundle.copy(isEnabled = enabled))
                }
            },
            canVoluntaryLock = canVoluntaryLockBundle,
            onVoluntaryLock = currentEditing?.let { editing ->
                {
                    closeSheetAfterVoluntaryLock = true
                    pendingVoluntaryLock = viewModel.buildVoluntaryLockTarget(editing)
                }
            },
            onDelete = currentEditing?.let { editing ->
                {
                    viewModel.deleteBundle(editing.bundle)
                    editingExistingBundle = null
                }
            },
            onDismiss = {
                creatingNewBundle = false
                editingExistingBundle = null
            }
        )
    }

    if (showRedirectPicker) {
        val installedApps by viewModel.installedApps.collectAsStateWithLifecycle()
        val isLoadingApps by viewModel.isLoadingApps.collectAsStateWithLifecycle()
        val settings by viewModel.userSettings.collectAsStateWithLifecycle()
        val resolvedRedirectApps by viewModel.resolvedRedirectApps.collectAsStateWithLifecycle()
        val initialPackages = remember(settings, resolvedRedirectApps) {
            if (settings.hasCustomizedRedirects) settings.redirectAppPackages
            else resolvedRedirectApps.map { it.packageName }
        }
        RedirectAppsPickerBottomSheet(
            installedApps = installedApps,
            isLoading = isLoadingApps,
            initialSelectedPackages = initialPackages,
            onSave = { packages ->
                viewModel.saveRedirectAppPackages(packages)
                showRedirectPicker = false
            },
            onDismiss = { showRedirectPicker = false }
        )
    }

    if (showRestrictedGuide) {
        val health by viewModel.permissionHealth.collectAsStateWithLifecycle()
        RestrictedSettingsGuideSheet(
            health = health,
            onOpenAccessibilitySettings = openAccessibilitySettingsDirect,
            onOpenAppInfoSettings = openAppInfoSettings,
            onOpenStockAppInfoSettings = openStockAppInfoSettings,
            onOpenXiaomiAutoStart = openXiaomiAutoStart,
            onOpenXiaomiBackgroundPopup = openXiaomiBackgroundPopup,
            onOpenBatterySettings = openBatterySettings,
            onDismiss = { showRestrictedGuide = false }
        )
    }

    pinModalRequest?.let { request ->
        PinGateDialog(
            request = request,
            onVerifyPin = { pin -> viewModel.verifyPin(pin) },
            onVerified = { viewModel.completePinVerification() },
            onPinCreated = { newPin, isChange -> viewModel.completePinCreation(newPin, isChange) },
            onDismiss = { viewModel.dismissPinModal() }
        )
    }

    pendingVoluntaryLock?.let { target ->
        VoluntaryIntervalLockConfirmDialog(
            target = target,
            onConfirm = {
                viewModel.confirmVoluntaryIntervalLock(target)
                pendingVoluntaryLock = null
                if (closeSheetAfterVoluntaryLock) {
                    editingExistingRule = null
                    editingExistingBundle = null
                    closeSheetAfterVoluntaryLock = false
                }
            },
            onDismiss = {
                pendingVoluntaryLock = null
                closeSheetAfterVoluntaryLock = false
            }
        )
    }
}

@Composable
private fun AnimatedNavIcon(
    selected: Boolean,
    selectedIcon: ImageVector,
    unselectedIcon: ImageVector,
    contentDescription: String
) {
    val scale by animateFloatAsState(
        targetValue = if (selected) 1.08f else 1.0f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 460f),
        label = "nav_icon_scale"
    )
    Icon(
        imageVector = if (selected) selectedIcon else unselectedIcon,
        contentDescription = contentDescription,
        modifier = Modifier.graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
    )
}
