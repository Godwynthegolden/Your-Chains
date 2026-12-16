package com.example

import android.accessibilityservice.AccessibilityService
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppLimitRuleEntity
import com.example.service.AppBlockerAccessibilityService
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AppBlockerEnforcementRobolectricTest {

    private lateinit var app: CadenceApplication
    private lateinit var service: AppBlockerAccessibilityService

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        val controller = Robolectric.buildService(AppBlockerAccessibilityService::class.java)
        service = controller.create().get()
        service.connectForTest()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    @After
    fun tearDown() {
        service.lockOverlayController.forceAddViewFailureForTest = false
        service.usageStatsFallbackOverrideForTest = null
        runBlocking {
            app.repository.deleteRule("com.twitter.android")
            app.repository.deleteRule("com.instagram.android")
        }
        service.onDestroy()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun lockedAppImmediatelyAttachesOverlayTriggersHomeAndLogsAttempt() = runBlocking {
        val t0 = 1_750_000_000_000L
        service.clock = { t0 + 10_000L }

        app.repository.saveRule(
            AppLimitRuleEntity(
                packageName = "com.twitter.android",
                appName = "X",
                limitMinutes = 15,
                windowHours = 4,
                isEnabled = true,
                windowStartEpochMs = t0,
                usedSecondsInWindow = 900L
            )
        )

        service.handleFullScreenPackage("com.twitter.android", t0 + 10_000L)
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(250))

        assertTrue(
            "Expected TYPE_ACCESSIBILITY_OVERLAY hard-lock shield to be attached",
            service.lockOverlayController.isShowing
        )
        assertEquals("com.twitter.android", service.lockOverlayController.currentBlockedPackage)

        val shadowService = Shadows.shadowOf(service)
        assertTrue(
            "Expected GLOBAL_ACTION_HOME eviction to run",
            shadowService.globalActionsPerformed.contains(AccessibilityService.GLOBAL_ACTION_HOME)
        )

        val blocksToday = app.repository.observeTodayBlockCount(t0 + 10_000L).first()
        assertTrue("Expected block attempt to be persisted in Room", blocksToday >= 1)
    }

    @Test
    fun activeSessionTicksToZeroAndHardBlocksAutomatically() = runBlocking {
        val t0 = 1_750_000_000_000L
        var now = t0 + 59_000L
        service.clock = { now }

        app.repository.saveRule(
            AppLimitRuleEntity(
                packageName = "com.twitter.android",
                appName = "X",
                limitMinutes = 1,
                windowHours = 4,
                isEnabled = true,
                windowStartEpochMs = t0,
                usedSecondsInWindow = 59L
            )
        )

        // Enter app with 1 second remaining: should track, NOT block yet
        service.handleFullScreenPackage("com.twitter.android", now)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertFalse(service.lockOverlayController.isShowing)
        assertEquals("com.twitter.android", AppBlockerAccessibilityService.activeForegroundPackage.value)

        // Advance 1 final second -> hits 00:00 and locks immediately!
        now += 1_000L
        service.tickTrackedApp("com.twitter.android", now)
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(250))

        assertTrue(
            "Expected overlay to attach automatically when remaining time hits 00:00",
            service.lockOverlayController.isShowing
        )
        assertEquals("com.twitter.android", service.lockOverlayController.currentBlockedPackage)

        val persisted = app.repository.getRuleByPackage("com.twitter.android")
        assertEquals(60L, persisted?.usedSecondsInWindow)
    }

    @Test
    fun reopenAttemptReblocksDuringCooldownAndUnlocksAfterYHours() = runBlocking {
        val t0 = 1_750_000_000_000L
        val oneHourLater = t0 + 3_600_000L
        val afterFourHours = t0 + (4 * 3_600_000L) + 1_000L

        app.repository.saveRule(
            AppLimitRuleEntity(
                packageName = "com.instagram.android",
                appName = "Instagram",
                limitMinutes = 10,
                windowHours = 4,
                isEnabled = true,
                windowStartEpochMs = t0,
                usedSecondsInWindow = 600L
            )
        )

        // Attempt #1 during cooldown -> blocked
        service.clock = { oneHourLater }
        service.handleFullScreenPackage("com.instagram.android", oneHourLater)
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200))
        assertTrue(service.lockOverlayController.isShowing)

        // User dismisses shield to Home, then immediately tries to reopen -> re-blocked!
        service.lockOverlayController.dismiss()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertFalse(service.lockOverlayController.isShowing)

        service.handleFullScreenPackage("com.instagram.android", oneHourLater + 3_000L)
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200))
        assertTrue("Reopen attempt during cooldown must immediately re-lock", service.lockOverlayController.isShowing)

        // Dismiss and jump past the 4-hour fixed window -> cleanly unlocks with fresh cycle!
        service.lockOverlayController.dismiss()
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        service.clock = { afterFourHours }
        service.handleFullScreenPackage("com.instagram.android", afterFourHours)
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        assertFalse("App must unlock once fixed Y-hour window expires", service.lockOverlayController.isShowing)
        val refreshed = app.repository.getRuleByPackage("com.instagram.android")
        assertEquals(afterFourHours, refreshed?.windowStartEpochMs)
        assertEquals(0L, refreshed?.usedSecondsInWindow)
    }

    @Test
    fun transientSystemUiDoesNotCancelTrackingAndSettingsRemainsAccessible() = runBlocking {
        val t0 = 1_750_000_000_000L
        service.clock = { t0 }

        app.repository.saveRule(
            AppLimitRuleEntity(
                packageName = "com.twitter.android",
                appName = "X",
                limitMinutes = 15,
                windowHours = 4,
                isEnabled = true
            )
        )

        service.handleFullScreenPackage("com.twitter.android", t0)
        assertEquals("com.twitter.android", AppBlockerAccessibilityService.activeForegroundPackage.value)

        // Transient SystemUI / Permission dialog must NOT stop active session countdown
        assertTrue(service.isIgnoredTransientPackage("com.android.systemui"))
        service.handleFullScreenPackage("com.android.systemui", t0 + 1_000L)
        assertEquals("com.twitter.android", AppBlockerAccessibilityService.activeForegroundPackage.value)

        // Android Settings remains accessible unless explicitly added as a limited app
        service.handleFullScreenPackage("com.android.settings", t0 + 2_000L)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertFalse(service.lockOverlayController.isShowing)
    }

    @Test
    fun nonFullscreenPopupOrPipEventIsIgnoredForFullScreenOnlyPolicy() {
        @Suppress("DEPRECATION")
        val nonFullscreenEvent = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED).apply {
            packageName = "com.twitter.android"
            isFullScreen = false
        }

        val resolved = service.resolveActiveFullScreenPackage(nonFullscreenEvent)
        assertNull("Non-fullscreen window events must be ignored when not confirmed in foreground", resolved)
    }

    @Test
    fun nonFullscreenStateChangeStillBlocksWhenUsageStatsConfirmsForeground() = runBlocking {
        val t0 = 1_750_000_000_000L
        service.clock = { t0 + 10_000L }
        service.usageStatsFallbackOverrideForTest = { "com.twitter.android" }

        app.repository.saveRule(
            AppLimitRuleEntity(
                packageName = "com.twitter.android",
                appName = "X",
                limitMinutes = 15,
                windowHours = 4,
                isEnabled = true,
                windowStartEpochMs = t0,
                usedSecondsInWindow = 900L
            )
        )
        app.enforcementCoordinator.primeCachesNow()

        @Suppress("DEPRECATION")
        val hyperOsTransitionEvent = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED).apply {
            packageName = "com.twitter.android"
            isFullScreen = false
        }

        service.onAccessibilityEvent(hyperOsTransitionEvent)
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(250))

        assertTrue(
            "Expected locked app to be blocked when UsageStats confirms foreground despite isFullScreen=false",
            service.lockOverlayController.isShowing
        )
        assertEquals("com.twitter.android", service.lockOverlayController.currentBlockedPackage)
    }

    @Test
    fun overlayAttachmentFailureTriggersHomeEvictionAndBlockedActivityFallback() = runBlocking {
        val t0 = 1_750_000_000_000L
        service.clock = { t0 + 10_000L }
        service.lockOverlayController.forceAddViewFailureForTest = true

        app.repository.saveRule(
            AppLimitRuleEntity(
                packageName = "com.twitter.android",
                appName = "X",
                limitMinutes = 15,
                windowHours = 4,
                isEnabled = true,
                windowStartEpochMs = t0,
                usedSecondsInWindow = 900L
            )
        )

        service.handleFullScreenPackage("com.twitter.android", t0 + 10_000L)
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(250))

        assertFalse(service.lockOverlayController.isShowing)
        val shadowService = Shadows.shadowOf(service)
        assertTrue(
            "Expected immediate GLOBAL_ACTION_HOME eviction when overlay addView fails",
            shadowService.globalActionsPerformed.contains(AccessibilityService.GLOBAL_ACTION_HOME)
        )

        val startedIntent = Shadows.shadowOf(app).nextStartedActivity
        assertEquals(
            "com.example.ui.blocked.BlockedAppActivity",
            startedIntent?.component?.className
        )
        assertEquals("com.twitter.android", startedIntent?.getStringExtra("extra_package"))
    }

    @Test
    fun postUnlockVerificationCatchesAlreadyOpenLockedApp() = runBlocking {
        val t0 = 1_750_000_000_000L
        service.clock = { t0 + 10_000L }
        service.postUnlockRecheckDelaysMs = listOf(10L)

        // Simulate Keyguard still dismissing on first check, then revealing Twitter on delayed re-check
        var checks = 0
        service.usageStatsFallbackOverrideForTest = {
            checks++
            if (checks >= 2) "com.twitter.android" else null
        }

        app.repository.saveRule(
            AppLimitRuleEntity(
                packageName = "com.twitter.android",
                appName = "X",
                limitMinutes = 15,
                windowHours = 4,
                isEnabled = true,
                windowStartEpochMs = t0,
                usedSecondsInWindow = 900L
            )
        )
        app.enforcementCoordinator.primeCachesNow()

        service.triggerPostUnlockVerification()
        kotlinx.coroutines.delay(100L)
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(250))

        assertTrue(
            "Expected post-unlock re-check to catch and lock already-open Twitter",
            service.lockOverlayController.isShowing
        )
        assertEquals("com.twitter.android", service.lockOverlayController.currentBlockedPackage)
    }
}
