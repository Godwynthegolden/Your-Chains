package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.preferences.AppThemeMode
import com.example.data.preferences.UserSettingsStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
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
}
