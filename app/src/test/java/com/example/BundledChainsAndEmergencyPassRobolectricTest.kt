package com.example

import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.ChainBundleEntity
import com.example.domain.EmergencyPassState
import com.example.domain.ImpulseAnalyticsEngine
import com.example.domain.QuotaEvaluationEngine
import com.example.service.AppBlockerAccessibilityService
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class BundledChainsAndEmergencyPassRobolectricTest {

    private lateinit var app: CadenceApplication
    private lateinit var service: AppBlockerAccessibilityService
    private var createdBundleId: Long? = null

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
        runBlocking<Unit> {
            createdBundleId?.let { app.repository.deleteBundle(it) }
            app.repository.clearEmergencyPass("com.instagram.android")
            app.repository.clearEmergencyPass("com.zhiliaoapp.musically")
        }
        service.onDestroy()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun bundledChainSharesPoolAndLocksAllMembersTogether() = runBlocking {
        val t0 = 1_750_000_000_000L
        var now = t0 + 58_000L
        service.clock = { now }

        val bundleId = app.repository.saveBundleWithMembers(
            bundle = ChainBundleEntity(
                name = "Social",
                limitMinutes = 1,
                windowHours = 4,
                isEnabled = true,
                windowStartEpochMs = t0,
                usedSecondsInWindow = 58L,
                whyNote = "Protect my evening focus"
            ),
            members = listOf(
                "com.instagram.android" to "Instagram",
                "com.zhiliaoapp.musically" to "TikTok"
            )
        )
        createdBundleId = bundleId
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))

        // Spend 1 second on Instagram (59/60s used) -> still allowed
        service.handleFullScreenPackage("com.instagram.android", now)
        now += 1_000L
        service.tickTrackedApp("com.instagram.android", now)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertFalse(service.lockOverlayController.isShowing)

        // Switch to TikTok and spend the final 1 second -> shared pool hits 60/60s -> TikTok locked immediately!
        now += 1_000L
        service.handleFullScreenPackage("com.zhiliaoapp.musically", now)
        now += 1_000L
        service.tickTrackedApp("com.zhiliaoapp.musically", now)
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(250))

        assertTrue(
            "Expected TikTok to lock when shared Social bundle pool hits 00:00",
            service.lockOverlayController.isShowing
        )
        assertEquals("com.zhiliaoapp.musically", service.lockOverlayController.currentBlockedPackage)

        // Dismiss shield and attempt to switch back to Instagram -> Instagram MUST ALSO be locked!
        service.lockOverlayController.dismiss()
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        now += 2_000L
        service.handleFullScreenPackage("com.instagram.android", now)
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(250))

        assertTrue(
            "Expected Instagram to also be locked because Social bundle pool is exhausted",
            service.lockOverlayController.isShowing
        )
        assertEquals("com.instagram.android", service.lockOverlayController.currentBlockedPackage)
    }

    @Test
    fun emergencyPassUnlocksOnlyRequestedAppRecordsOverrideAndRelocksOnExpiry() = runBlocking {
        val t0 = 1_750_000_000_000L
        var now = t0 + 10_000L
        service.clock = { now }

        val bundleId = app.repository.saveBundleWithMembers(
            bundle = ChainBundleEntity(
                name = "Social",
                limitMinutes = 15,
                windowHours = 4,
                isEnabled = true,
                windowStartEpochMs = t0,
                usedSecondsInWindow = 900L,
                whyNote = "Stay present"
            ),
            members = listOf(
                "com.instagram.android" to "Instagram",
                "com.zhiliaoapp.musically" to "TikTok"
            )
        )
        createdBundleId = bundleId
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))

        // Grant a 5-minute emergency pass (6-hour cooldown) specifically for Instagram
        app.repository.grantEmergencyPass(
            packageName = "com.instagram.android",
            appName = "Instagram",
            bundleName = "Social",
            durationMinutes = 5,
            cooldownHours = 6,
            nowEpochMs = now
        )
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))

        // Verify DisciplineOverrideEntity was persisted for streak reset
        val overrides = app.repository.allDisciplineOverrides.first()
        assertTrue(
            "Expected emergency pass to record a discipline override",
            overrides.any { it.packageName == "com.instagram.android" && it.bundleName == "Social" }
        )

        // Opening Instagram during its 5-minute emergency pass MUST NOT lock
        service.handleFullScreenPackage("com.instagram.android", now + 1_000L)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertFalse(
            "Expected Instagram to stay unlocked while its emergency pass is active",
            service.lockOverlayController.isShowing
        )

        // Opening TikTok in the SAME bundle MUST STILL lock (emergency pass is per-app only!)
        service.handleFullScreenPackage("com.zhiliaoapp.musically", now + 2_000L)
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(250))
        assertTrue(
            "Expected TikTok to remain locked even while Instagram has an active emergency pass",
            service.lockOverlayController.isShowing
        )
        assertEquals("com.zhiliaoapp.musically", service.lockOverlayController.currentBlockedPackage)

        // Dismiss overlay and jump past the 5-minute emergency pass -> Instagram re-locks and is on 6h cooldown
        service.lockOverlayController.dismiss()
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        val afterPassExpired = now + (5 * 60_000L) + 1_000L
        service.clock = { afterPassExpired }
        service.handleFullScreenPackage("com.instagram.android", afterPassExpired)
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(250))

        assertTrue(
            "Expected Instagram to re-lock immediately once 5-minute emergency pass expires",
            service.lockOverlayController.isShowing
        )

        val persistedPass = app.repository.getEmergencyPass("com.instagram.android")
        val stateAfterExpiry = ImpulseAnalyticsEngine.evaluateEmergencyPass(
            pass = persistedPass,
            enabled = true,
            nowEpochMs = afterPassExpired
        )
        assertTrue(
            "Expected Instagram emergency pass to enter 6-hour cooldown after expiry",
            stateAfterExpiry is EmergencyPassState.OnCooldown
        )
        assertEquals(
            now + (6 * QuotaEvaluationEngine.MILLIS_PER_HOUR),
            (stateAfterExpiry as EmergencyPassState.OnCooldown).availableAtEpochMs
        )
    }
}
