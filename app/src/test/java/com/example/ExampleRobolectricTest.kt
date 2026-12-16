package com.example

import android.content.Context
import android.os.Build
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import com.example.data.preferences.AppThemeMode
import com.example.data.preferences.UserSettingsStore
import com.example.service.PermissionHealthChecker
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read app name and motto from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    val motto = context.getString(R.string.app_motto)
    assertEquals("Your Chains", appName)
    assertEquals("True freedom is choosing your own chains", motto)
  }

  @Test
  fun `theme mode persists across daylight obsidian and system`() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val store = UserSettingsStore(context)

    store.updateThemeMode(AppThemeMode.OBSIDIAN)
    assertEquals(AppThemeMode.OBSIDIAN, store.settingsFlow.first().themeMode)

    store.updateThemeMode(AppThemeMode.DAYLIGHT)
    assertEquals(AppThemeMode.DAYLIGHT, store.settingsFlow.first().themeMode)

    store.updateThemeMode(AppThemeMode.SYSTEM)
    assertEquals(AppThemeMode.SYSTEM, store.settingsFlow.first().themeMode)
  }

  @Test
  fun `detects Poco HyperOS sideloaded app as restricted on Android 13+`() {
    val diagnostics = PermissionHealthChecker.classifyDeviceDiagnostics(
      manufacturer = "Xiaomi",
      brand = "POCO",
      sdkInt = Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
      androidRelease = "14",
      hyperOsVersion = "OS1.0.8.0",
      miuiVersion = "V816",
      installerPackage = "com.miui.packageinstaller",
      accessibilityEnabled = false,
      isBatteryOptimizationIgnored = false
    )

    assertTrue(diagnostics.isXiaomiOrPoco)
    assertEquals("HyperOS OS1.0.8.0", diagnostics.osSkinLabel)
    assertTrue(diagnostics.isSideloaded)
    assertTrue(diagnostics.isRestrictedSettingsLikely)
  }

  @Test
  fun `Play Store install is not flagged as sideloaded restricted`() {
    val diagnostics = PermissionHealthChecker.classifyDeviceDiagnostics(
      manufacturer = "Xiaomi",
      brand = "Redmi",
      sdkInt = Build.VERSION_CODES.VANILLA_ICE_CREAM,
      androidRelease = "15",
      hyperOsVersion = null,
      miuiVersion = "V14",
      installerPackage = "com.android.vending",
      accessibilityEnabled = false,
      isBatteryOptimizationIgnored = true
    )

    assertTrue(diagnostics.isXiaomiOrPoco)
    assertEquals("MIUI V14", diagnostics.osSkinLabel)
    assertFalse(diagnostics.isSideloaded)
    assertFalse(diagnostics.isRestrictedSettingsLikely)
  }

  @Test
  fun `app info and accessibility intents target package safely`() {
    val context = ApplicationProvider.getApplicationContext<Context>()

    val appInfoIntent = PermissionHealthChecker.createAppInfoSettingsIntent(context)
    assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, appInfoIntent.action)
    assertEquals("package:${context.packageName}", appInfoIntent.data?.toString())

    val a11yIntent = PermissionHealthChecker.createAccessibilitySettingsIntent(context)
    assertEquals(Settings.ACTION_ACCESSIBILITY_SETTINGS, a11yIntent.action)
    assertTrue(a11yIntent.hasExtra(":settings:fragment_args_key"))

    val adbCmd = PermissionHealthChecker.buildAdbAllowRestrictedCommand(context)
    assertEquals(
      "adb shell appops set ${context.packageName} ACCESS_RESTRICTED_SETTINGS allow",
      adbCmd
    )
  }
}
