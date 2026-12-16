package com.example.service

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.AppOpsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import android.text.TextUtils
import android.view.accessibility.AccessibilityManager
import androidx.compose.runtime.Immutable
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

@Immutable
data class DeviceRestrictionDiagnostics(
    val isXiaomiOrPoco: Boolean = false,
    val osSkinLabel: String = "Android",
    val installerPackage: String? = null,
    val isSideloaded: Boolean = false,
    val isRestrictedSettingsLikely: Boolean = false,
    val isBatteryOptimizationIgnored: Boolean = false
)

@Immutable
data class ProtectionHealth(
    val accessibilityEnabled: Boolean,
    val usageAccessGranted: Boolean,
    val notificationsGranted: Boolean,
    val diagnostics: DeviceRestrictionDiagnostics = DeviceRestrictionDiagnostics(),
    val accessibilityEnabledInSettings: Boolean = accessibilityEnabled,
    val accessibilityConnected: Boolean = accessibilityEnabled,
    val fallbackMonitorActive: Boolean = false
) {
    /**
     * True when Android Settings still shows Accessibility toggled ON, but the OS (e.g., Xiaomi
     * HyperOS after a sideloaded APK update) failed to rebind the live AccessibilityService.
     */
    val accessibilityNeedsReconnect: Boolean
        get() = accessibilityEnabledInSettings && !accessibilityConnected

    val isFullyProtected: Boolean
        get() = accessibilityConnected && usageAccessGranted && notificationsGranted

    val isBlockingCapable: Boolean
        get() = accessibilityConnected || (fallbackMonitorActive && usageAccessGranted)

    val completedCount: Int
        get() = listOf(accessibilityConnected, usageAccessGranted, notificationsGranted).count { it }
}

object PermissionHealthChecker {

    private val TRUSTED_STORE_INSTALLERS = setOf(
        "com.android.vending",          // Google Play Store
        "com.xiaomi.mipicks",           // Xiaomi GetApps
        "com.sec.android.app.samsungapps", // Samsung Galaxy Store
        "com.amazon.venezia",           // Amazon Appstore
        "com.huawei.appmarket"          // Huawei AppGallery
    )

    private val XIAOMI_BRAND_KEYWORDS = setOf(
        "xiaomi",
        "poco",
        "redmi",
        "blackshark"
    )

    fun checkHealth(context: Context): ProtectionHealth {
        val accessibilityConnected = AppBlockerAccessibilityService.isServiceConnected.value
        val accessibilityEnabledInSettings =
            accessibilityConnected || isAccessibilityEnabledInSettings(context)
        val usageAccessGranted = isUsageAccessGranted(context)
        val notificationsGranted = isNotificationsGranted(context)
        val fallbackActive = UsageMonitorForegroundService.isFallbackMonitorRunning.value
        val diagnostics = detectDeviceDiagnostics(
            context = context,
            accessibilityEnabled = accessibilityEnabledInSettings
        )
        return ProtectionHealth(
            accessibilityEnabled = accessibilityConnected,
            usageAccessGranted = usageAccessGranted,
            notificationsGranted = notificationsGranted,
            diagnostics = diagnostics,
            accessibilityEnabledInSettings = accessibilityEnabledInSettings,
            accessibilityConnected = accessibilityConnected,
            fallbackMonitorActive = fallbackActive
        )
    }

    fun detectDeviceDiagnostics(
        context: Context,
        accessibilityEnabled: Boolean = isAccessibilityServiceEnabled(context)
    ): DeviceRestrictionDiagnostics {
        val installer = resolveInstallingPackage(context)
        val hyperOsVersion = readSystemProperty("ro.mi.os.version.name")
        val miuiVersion = readSystemProperty("ro.miui.ui.version.name")
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val batteryIgnored = pm?.isIgnoringBatteryOptimizations(context.packageName) == true

        return classifyDeviceDiagnostics(
            manufacturer = Build.MANUFACTURER.orEmpty(),
            brand = Build.BRAND.orEmpty(),
            sdkInt = Build.VERSION.SDK_INT,
            androidRelease = Build.VERSION.RELEASE ?: Build.VERSION.SDK_INT.toString(),
            hyperOsVersion = hyperOsVersion,
            miuiVersion = miuiVersion,
            installerPackage = installer,
            accessibilityEnabled = accessibilityEnabled,
            isBatteryOptimizationIgnored = batteryIgnored
        )
    }

    internal fun classifyDeviceDiagnostics(
        manufacturer: String,
        brand: String,
        sdkInt: Int,
        androidRelease: String,
        hyperOsVersion: String?,
        miuiVersion: String?,
        installerPackage: String?,
        accessibilityEnabled: Boolean,
        isBatteryOptimizationIgnored: Boolean
    ): DeviceRestrictionDiagnostics {
        val normalizedManufacturer = manufacturer.trim().lowercase()
        val normalizedBrand = brand.trim().lowercase()
        val hasHyperOs = !hyperOsVersion.isNullOrBlank()
        val hasMiui = !miuiVersion.isNullOrBlank()

        val isXiaomiFamily = hasHyperOs ||
            hasMiui ||
            XIAOMI_BRAND_KEYWORDS.any { normalizedManufacturer.contains(it) || normalizedBrand.contains(it) }

        val osSkinLabel = when {
            hasHyperOs -> "HyperOS ${hyperOsVersion!!.trim()}"
            hasMiui -> "MIUI ${miuiVersion!!.trim()}"
            isXiaomiFamily -> "Xiaomi / Poco (Android $androidRelease)"
            else -> "Android $androidRelease"
        }

        val isSideloaded = installerPackage.isNullOrBlank() || installerPackage !in TRUSTED_STORE_INSTALLERS
        val isRestrictedLikely = sdkInt >= Build.VERSION_CODES.TIRAMISU && !accessibilityEnabled && isSideloaded

        return DeviceRestrictionDiagnostics(
            isXiaomiOrPoco = isXiaomiFamily,
            osSkinLabel = osSkinLabel,
            installerPackage = installerPackage,
            isSideloaded = isSideloaded,
            isRestrictedSettingsLikely = isRestrictedLikely,
            isBatteryOptimizationIgnored = isBatteryOptimizationIgnored
        )
    }

    private fun resolveInstallingPackage(context: Context): String? {
        return runCatching {
            val pm = context.packageManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                pm.getInstallSourceInfo(context.packageName).installingPackageName
            } else {
                @Suppress("DEPRECATION")
                pm.getInstallerPackageName(context.packageName)
            }
        }.getOrNull()
    }

    private fun readSystemProperty(key: String): String? {
        return runCatching {
            val systemProperties = Class.forName("android.os.SystemProperties")
            val getMethod = systemProperties.getMethod("get", String::class.java, String::class.java)
            (getMethod.invoke(null, key, "") as? String)?.takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    fun isAccessibilityServiceEnabled(context: Context): Boolean {
        if (AppBlockerAccessibilityService.isServiceConnected.value) return true
        return isAccessibilityEnabledInSettings(context)
    }

    fun isAccessibilityEnabledInSettings(context: Context): Boolean {
        val expectedComponent = ComponentName(context, AppBlockerAccessibilityService::class.java)

        val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
        val enabledList = runCatching {
            am?.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK).orEmpty()
        }.getOrDefault(emptyList())
        if (enabledList.any { info ->
                val svc = info.resolveInfo?.serviceInfo
                svc != null &&
                    svc.packageName == expectedComponent.packageName &&
                    svc.name == expectedComponent.className
            }
        ) {
            return true
        }

        val enabledServices = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false

        val splitter = TextUtils.SimpleStringSplitter(':')
        splitter.setString(enabledServices)
        while (splitter.hasNext()) {
            val componentString = splitter.next()
            val enabledComponent = ComponentName.unflattenFromString(componentString)
            if (enabledComponent != null && enabledComponent == expectedComponent) {
                return true
            }
        }
        return false
    }

    fun isUsageAccessGranted(context: Context): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager
            ?: return false
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun isNotificationsGranted(context: Context): Boolean {
        val systemEnabled = NotificationManagerCompat.from(context).areNotificationsEnabled()
        if (!systemEnabled) return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun createAccessibilitySettingsIntent(context: Context? = null): Intent {
        return Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (context != null) {
                val componentName = ComponentName(context, AppBlockerAccessibilityService::class.java)
                val flattened = componentName.flattenToString()
                putExtra(":settings:fragment_args_key", flattened)
                putExtra(
                    ":settings:show_fragment_args",
                    Bundle().apply { putString(":settings:fragment_args_key", flattened) }
                )
            }
        }
    }

    fun createAppInfoSettingsIntent(context: Context): Intent {
        return Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    /**
     * On some MIUI / HyperOS builds, Xiaomi's Security Center intercepts ACTION_APPLICATION_DETAILS_SETTINGS
     * and hides the top-right 3-dot "Allow restricted settings" menu. Targeting com.android.settings directly
     * opens the stock AOSP App Info screen when available, falling back cleanly to standard App Info.
     */
    fun createStockAppInfoSettingsIntent(context: Context): Intent {
        val stockIntent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
            setPackage("com.android.settings")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return if (canResolve(context, stockIntent)) stockIntent else createAppInfoSettingsIntent(context)
    }

    fun createXiaomiAutoStartIntent(context: Context): Intent {
        val candidates = listOf(
            Intent().apply {
                component = ComponentName(
                    "com.miui.securitycenter",
                    "com.miui.permcenter.autostart.AutoStartManagementActivity"
                )
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            },
            Intent("miui.intent.action.OP_AUTO_START").apply {
                addCategory(Intent.CATEGORY_DEFAULT)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        )
        return candidates.firstOrNull { canResolve(context, it) } ?: createAppInfoSettingsIntent(context)
    }

    fun createXiaomiBackgroundPopupIntent(context: Context): Intent {
        val permEditorIntent = Intent("miui.intent.action.APP_PERM_EDITOR").apply {
            putExtra("extra_pkgname", context.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return if (canResolve(context, permEditorIntent)) {
            permEditorIntent
        } else {
            createAppInfoSettingsIntent(context)
        }
    }

    fun createBatteryOptimizationSettingsIntent(context: Context): Intent {
        val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return if (canResolve(context, intent)) intent else createAppInfoSettingsIntent(context)
    }

    fun createUsageAccessSettingsIntent(context: Context): Intent {
        return Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }.let { targeted ->
            if (canResolve(context, targeted)) {
                targeted
            } else {
                Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
        }
    }

    fun createNotificationSettingsIntent(context: Context): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } else {
            createAppInfoSettingsIntent(context)
        }
    }

    fun buildAdbAllowRestrictedCommand(context: Context): String =
        "adb shell appops set ${context.packageName} ACCESS_RESTRICTED_SETTINGS allow"

    private fun canResolve(context: Context, intent: Intent): Boolean {
        return runCatching {
            context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY) != null
        }.getOrDefault(false)
    }
}

