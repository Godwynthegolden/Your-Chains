package com.example

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ExtendedFloatingActionButton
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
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
import com.example.data.repository.InstalledAppInfo
import com.example.service.AppBlockerAccessibilityService
import com.example.service.PermissionHealthChecker
import com.example.ui.CadenceViewModel
import com.example.ui.blocked.BlockedAppActivity
import com.example.ui.components.AppPickerBottomSheet
import com.example.ui.components.PinGateDialog
import com.example.ui.components.RuleConfigBottomSheet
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
    SETTINGS("settings", "Settings", Icons.Rounded.Settings, Icons.Outlined.Settings)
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
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: CadenceDestination.DASHBOARD.route

    val dashboardState by viewModel.dashboardState.collectAsStateWithLifecycle()
    val historyState by viewModel.historyState.collectAsStateWithLifecycle()
    val settings by viewModel.userSettings.collectAsStateWithLifecycle()
    val installedApps by viewModel.installedApps.collectAsStateWithLifecycle()
    val isLoadingApps by viewModel.isLoadingApps.collectAsStateWithLifecycle()
    val pinModalRequest by viewModel.pinModalRequest.collectAsStateWithLifecycle()
    val isBlockerConnected by AppBlockerAccessibilityService.isServiceConnected.collectAsStateWithLifecycle()
    val armedRuleCount by AppBlockerAccessibilityService.armedRuleCount.collectAsStateWithLifecycle()
    val lastDetectedPackage by AppBlockerAccessibilityService.lastDetectedPackage.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }

    var showAppPicker by remember { mutableStateOf(false) }
    var configuringNewApp by remember { mutableStateOf<InstalledAppInfo?>(null) }
    var editingExistingRule by remember { mutableStateOf<AppLimitRuleEntity?>(null) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        viewModel.refreshPermissionHealth()
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.refreshPermissionHealth()
    }

    LaunchedEffect(Unit) {
        viewModel.snackbarMessages.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    fun requestNotifications() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            runCatching {
                context.startActivity(PermissionHealthChecker.createNotificationSettingsIntent(context))
            }
        }
    }

    fun openAccessibilitySettings() {
        runCatching {
            context.startActivity(PermissionHealthChecker.createAccessibilitySettingsIntent())
        }
    }

    fun openUsageAccessSettings() {
        runCatching {
            context.startActivity(PermissionHealthChecker.createUsageAccessSettingsIntent(context))
        }
    }

    fun navigateToDestination(dest: CadenceDestination) {
        if (currentRoute == dest.route) return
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
                                Icon(
                                    imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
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
                    if (currentRoute == CadenceDestination.DASHBOARD.route) {
                        ExtendedFloatingActionButton(
                            onClick = {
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
                        androidx.compose.foundation.layout.Column {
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
                                            Icon(
                                                imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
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
                        .padding(innerPadding)
                ) {
                    composable(CadenceDestination.DASHBOARD.route) {
                        DashboardScreen(
                            uiState = dashboardState,
                            onAddLimitClick = {
                                viewModel.refreshInstalledApps()
                                showAppPicker = true
                            },
                            onRuleCardClick = { rule ->
                                viewModel.requestPinProtectedAction(
                                    subtitle = "Enter your Guardian PIN to edit or remove the limit for ${rule.appName}."
                                ) {
                                    editingExistingRule = rule
                                }
                            },
                            onRequestAccessibility = ::openAccessibilitySettings,
                            onRequestUsageAccess = ::openUsageAccessSettings,
                            onRequestNotifications = ::requestNotifications,
                            onSetupPinClick = { viewModel.openCreatePinModal() }
                        )
                    }

                    composable(CadenceDestination.HISTORY.route) {
                        HistoryScreen(
                            uiState = historyState,
                            onSelectRange = viewModel::selectHistoryRange
                        )
                    }

                    composable(CadenceDestination.SETTINGS.route) {
                        SettingsScreen(
                            settings = settings,
                            health = dashboardState.health,
                            isBlockerConnected = isBlockerConnected,
                            armedRuleCount = armedRuleCount,
                            lastDetectedPackage = lastDetectedPackage,
                            onThemeModeChange = viewModel::updateThemeMode,
                            onSaveGlobalAlerts = { updatedAlerts ->
                                viewModel.requestPinProtectedAction(
                                    subtitle = "Enter your Guardian PIN to update heads-up warning thresholds."
                                ) {
                                    viewModel.saveGlobalAlerts(updatedAlerts)
                                }
                            },
                            onManagePinClick = { viewModel.openChangePinModal() },
                            onRequestAccessibility = ::openAccessibilitySettings,
                            onRequestUsageAccess = ::openUsageAccessSettings,
                            onRequestNotifications = ::requestNotifications,
                            onPreviewLockScreen = {
                                val sampleRule = dashboardState.monitoredApps.firstOrNull()?.rule
                                val previewIntent = BlockedAppActivity.createIntent(
                                    context = context,
                                    packageName = sampleRule?.packageName ?: context.packageName,
                                    appName = sampleRule?.appName ?: "X (Twitter)",
                                    limitMinutes = sampleRule?.limitMinutes ?: 15,
                                    windowHours = sampleRule?.windowHours ?: 4,
                                    usedSeconds = (sampleRule?.limitMinutes ?: 15) * 60L,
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
        val limitedPackages = remember(dashboardState.monitoredApps) {
            dashboardState.monitoredApps.map { it.rule.packageName }.toSet()
        }
        AppPickerBottomSheet(
            installedApps = installedApps,
            isLoading = isLoadingApps,
            alreadyLimitedPackages = limitedPackages,
            onSelectApp = { appInfo ->
                showAppPicker = false
                configuringNewApp = appInfo
            },
            onDismiss = { showAppPicker = false }
        )
    }

    configuringNewApp?.let { appInfo ->
        RuleConfigBottomSheet(
            packageName = appInfo.packageName,
            appName = appInfo.appName,
            existingRule = null,
            globalAlerts = settings.globalAlerts,
            onSave = { limitMin, windowHrs, customEnabled, a1, a2, a3 ->
                viewModel.saveRule(
                    packageName = appInfo.packageName,
                    appName = appInfo.appName,
                    limitMinutes = limitMin,
                    windowHours = windowHrs,
                    customAlertsEnabled = customEnabled,
                    customAlert1Minutes = a1,
                    customAlert2Minutes = a2,
                    customAlert3Minutes = a3,
                    existingRule = null
                )
                configuringNewApp = null
            },
            onDismiss = { configuringNewApp = null }
        )
    }

    editingExistingRule?.let { rule ->
        RuleConfigBottomSheet(
            packageName = rule.packageName,
            appName = rule.appName,
            existingRule = rule,
            globalAlerts = settings.globalAlerts,
            onSave = { limitMin, windowHrs, customEnabled, a1, a2, a3 ->
                viewModel.saveRule(
                    packageName = rule.packageName,
                    appName = rule.appName,
                    limitMinutes = limitMin,
                    windowHours = windowHrs,
                    customAlertsEnabled = customEnabled,
                    customAlert1Minutes = a1,
                    customAlert2Minutes = a2,
                    customAlert3Minutes = a3,
                    existingRule = rule
                )
                editingExistingRule = null
            },
            onToggleEnabled = { enabled ->
                viewModel.toggleRuleEnabled(rule, enabled)
                editingExistingRule = rule.copy(isEnabled = enabled)
            },
            onDelete = {
                viewModel.deleteRule(rule)
                editingExistingRule = null
            },
            onDismiss = { editingExistingRule = null }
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
}
