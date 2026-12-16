package com.example

import android.app.usage.UsageEvents
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import android.os.Looper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppLimitRuleEntity
import com.example.data.local.CadenceDatabase
import com.example.data.local.ChainBundleEntity
import com.example.data.local.ChainBundleMemberEntity
import com.example.data.local.ChainBundleWithMembers
import com.example.data.local.RulesBackupSnapshotStore
import com.example.service.AppBlockerAccessibilityService
import com.example.service.BootCompletedReceiver
import com.example.service.ProtectionHealth
import com.example.service.UsageEventsForegroundTracker
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PostUpdateRecoveryRobolectricTest {

    private lateinit var app: CadenceApplication

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        BootCompletedReceiver.postUpdateGraceDelayMs = 0L
    }

    @After
    fun tearDown() {
        runBlocking {
            app.repository.deleteRule("com.zhiliaoapp.musically")
            app.repository.deleteRule("com.reddit.frontpage")
            app.repository.getAllBundlesOnce().forEach { bwm ->
                app.repository.deleteBundle(bwm.bundle.id)
            }
            app.enforcementCoordinator.stopFallbackTracking(flushSession = false)
        }
        BootCompletedReceiver.postUpdateGraceDelayMs = 1_500L
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun zombieAccessibilityStateIsDetectedHonestly() {
        val zombieWithoutFallback = ProtectionHealth(
            accessibilityEnabled = false,
            usageAccessGranted = true,
            notificationsGranted = true,
            accessibilityEnabledInSettings = true,
            accessibilityConnected = false,
            fallbackMonitorActive = false
        )
        assertTrue(zombieWithoutFallback.accessibilityNeedsReconnect)
        assertFalse(zombieWithoutFallback.isFullyProtected)
        assertFalse(zombieWithoutFallback.isBlockingCapable)
        assertEquals(2, zombieWithoutFallback.completedCount)

        val zombieWithFallback = zombieWithoutFallback.copy(fallbackMonitorActive = true)
        assertTrue(zombieWithFallback.accessibilityNeedsReconnect)
        assertFalse(zombieWithFallback.isFullyProtected)
        assertTrue(zombieWithFallback.isBlockingCapable)

        val fullyConnected = zombieWithFallback.copy(
            accessibilityEnabled = true,
            accessibilityConnected = true,
            fallbackMonitorActive = false
        )
        assertFalse(fullyConnected.accessibilityNeedsReconnect)
        assertTrue(fullyConnected.isFullyProtected)
        assertTrue(fullyConnected.isBlockingCapable)
        assertEquals(3, fullyConnected.completedCount)
    }

    @Test
    fun usageEventsTrackerRetainsLongLivedForegroundAppAndIgnoresSystemUi() {
        val tracker = UsageEventsForegroundTracker(app)
        val t0 = 1_750_000_000_000L

        // User opens TikTok at t0
        val afterOpen = tracker.applyUsageEvent(
            eventType = UsageEvents.Event.ACTIVITY_RESUMED,
            packageName = "com.zhiliaoapp.musically",
            timestampMs = t0,
            nowEpochMs = t0
        )
        assertEquals("com.zhiliaoapp.musically", afterOpen)

        // 20 minutes later, notification shade / SystemUI appears briefly — must NOT lose TikTok
        val t20m = t0 + 20 * 60_000L
        val afterSystemUi = tracker.applyUsageEvent(
            eventType = UsageEvents.Event.ACTIVITY_RESUMED,
            packageName = "com.android.systemui",
            timestampMs = t20m,
            nowEpochMs = t20m
        )
        assertEquals("com.zhiliaoapp.musically", afterSystemUi)

        // User switches away (ACTIVITY_PAUSED strictly after resume)
        val afterPause = tracker.applyUsageEvent(
            eventType = UsageEvents.Event.ACTIVITY_PAUSED,
            packageName = "com.zhiliaoapp.musically",
            timestampMs = t20m + 5_000L,
            nowEpochMs = t20m + 5_000L
        )
        assertNull(afterPause)
    }

    @Test
    fun usageEventsTrackerPreservesForegroundAcrossSameAppActivityTransitions() {
        val tracker = UsageEventsForegroundTracker(app)
        val t0 = 1_750_000_000_000L

        // SplashActivity opens Twitter
        assertEquals(
            "com.twitter.android",
            tracker.applyUsageEvent(
                eventType = UsageEvents.Event.ACTIVITY_RESUMED,
                packageName = "com.twitter.android",
                timestampMs = t0,
                nowEpochMs = t0,
                className = "com.twitter.app.SplashActivity"
            )
        )

        // HomeTimelineActivity resumes 150ms later
        assertEquals(
            "com.twitter.android",
            tracker.applyUsageEvent(
                eventType = UsageEvents.Event.ACTIVITY_RESUMED,
                packageName = "com.twitter.android",
                timestampMs = t0 + 150L,
                nowEpochMs = t0 + 150L,
                className = "com.twitter.app.HomeActivity"
            )
        )

        // SplashActivity emits delayed ACTIVITY_STOPPED 700ms later — must NOT clear Twitter!
        assertEquals(
            "com.twitter.android",
            tracker.applyUsageEvent(
                eventType = UsageEvents.Event.ACTIVITY_STOPPED,
                packageName = "com.twitter.android",
                timestampMs = t0 + 700L,
                nowEpochMs = t0 + 700L,
                className = "com.twitter.app.SplashActivity"
            )
        )

        // HomeActivity itself pauses when user leaves -> now clears cleanly
        assertNull(
            tracker.applyUsageEvent(
                eventType = UsageEvents.Event.ACTIVITY_PAUSED,
                packageName = "com.twitter.android",
                timestampMs = t0 + 5_000L,
                nowEpochMs = t0 + 5_000L,
                className = "com.twitter.app.HomeActivity"
            )
        )
    }

    @Test
    fun fallbackEngineTracksAndHardBlocksWhenAccessibilityUnboundAndYieldsOnReconnect() = runBlocking {
        val t0 = 1_750_000_000_000L
        val coordinator = app.enforcementCoordinator
        coordinator.clock = { t0 + 58_000L }

        app.repository.saveRule(
            AppLimitRuleEntity(
                packageName = "com.zhiliaoapp.musically",
                appName = "TikTok",
                limitMinutes = 1,
                windowHours = 4,
                isEnabled = true,
                windowStartEpochMs = t0,
                usedSecondsInWindow = 58L
            )
        )
        coordinator.primeCachesNow()

        assertFalse(
            "Accessibility should be disconnected before fallback test",
            AppBlockerAccessibilityService.isServiceConnected.value
        )

        var blockedPackage: String? = null
        var lastNotifApp: String? = null

        // Tick 1: 58 -> 59s used (1s left, not locked yet)
        coordinator.processFallbackPoll(
            foregroundPackage = "com.zhiliaoapp.musically",
            isScreenInteractive = true,
            nowEpochMs = t0 + 59_000L,
            onUpdateNotification = { appName, _, _, _, _ -> lastNotifApp = appName },
            onHardBlock = { target, _, _, _ -> blockedPackage = target.packageName }
        )
        assertEquals("TikTok", lastNotifApp)
        assertNull("Should not block with 1s remaining", blockedPackage)
        assertEquals(59L, app.repository.getRuleByPackage("com.zhiliaoapp.musically")?.usedSecondsInWindow)

        // Tick 2: 59 -> 60s used (hits 00:00 -> hard blocks!)
        coordinator.processFallbackPoll(
            foregroundPackage = "com.zhiliaoapp.musically",
            isScreenInteractive = true,
            nowEpochMs = t0 + 60_000L,
            onUpdateNotification = { appName, _, _, _, _ -> lastNotifApp = appName },
            onHardBlock = { target, _, _, _ -> blockedPackage = target.packageName }
        )
        assertEquals("com.zhiliaoapp.musically", blockedPackage)
        assertEquals(60L, app.repository.getRuleByPackage("com.zhiliaoapp.musically")?.usedSecondsInWindow)

        // Now connect AccessibilityService and confirm fallback immediately yields with zero double-counting
        app.repository.saveRule(
            AppLimitRuleEntity(
                packageName = "com.reddit.frontpage",
                appName = "Reddit",
                limitMinutes = 10,
                windowHours = 4,
                isEnabled = true,
                windowStartEpochMs = t0,
                usedSecondsInWindow = 10L
            )
        )
        coordinator.primeCachesNow()

        val controller = Robolectric.buildService(AppBlockerAccessibilityService::class.java)
        val a11yService = controller.create().get()
        try {
            a11yService.connectForTest()
            assertTrue(AppBlockerAccessibilityService.isServiceConnected.value)

            coordinator.processFallbackPoll(
                foregroundPackage = "com.reddit.frontpage",
                isScreenInteractive = true,
                nowEpochMs = t0 + 61_000L,
                onUpdateNotification = { _, _, _, _, _ -> },
                onHardBlock = { _, _, _, _ -> }
            )
            // Usage must NOT have been incremented by fallback while Accessibility is connected
            assertEquals(10L, app.repository.getRuleByPackage("com.reddit.frontpage")?.usedSecondsInWindow)
        } finally {
            a11yService.onDestroy()
        }
    }

    @Test
    fun idempotentMigration1To2SurvivesPartiallyMigratedColumns() {
        val dbName = "test_idempotent_migration.db"
        app.deleteDatabase(dbName)
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(app)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(1) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        // Simulate a v1 table that already contains whyNote from an interrupted upgrade
                        db.execSQL(
                            """
                            CREATE TABLE app_limit_rules (
                                packageName TEXT NOT NULL PRIMARY KEY,
                                appName TEXT NOT NULL,
                                limitMinutes INTEGER NOT NULL,
                                windowHours INTEGER NOT NULL,
                                isEnabled INTEGER NOT NULL,
                                windowStartEpochMs INTEGER,
                                usedSecondsInWindow INTEGER NOT NULL,
                                firedAlertsMask INTEGER NOT NULL,
                                whyNote TEXT NOT NULL DEFAULT ''
                            )
                            """.trimIndent()
                        )
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )

        val db = helper.writableDatabase
        try {
            // Must succeed cleanly without throwing "duplicate column name: whyNote"
            CadenceDatabase.MIGRATION_1_2.migrate(db)
            val cols = CadenceDatabase.readTableColumnNames(db, "app_limit_rules")
            assertTrue("whyNote" in cols)
            assertTrue("customAlertsEnabled" in cols)
            assertTrue("createdAtEpochMs" in cols)

            // Running a second time must also remain completely idempotent
            CadenceDatabase.MIGRATION_1_2.migrate(db)
        } finally {
            db.close()
            helper.close()
            app.deleteDatabase(dbName)
        }
    }

    @Test
    fun snapshotStoreRestoresRulesAndBundlesIntoEmptyDatabase() = runBlocking {
        val snapshotStore = RulesBackupSnapshotStore(app)
        val savedRule = AppLimitRuleEntity(
            packageName = "com.zhiliaoapp.musically",
            appName = "TikTok",
            limitMinutes = 15,
            windowHours = 4,
            isEnabled = true,
            whyNote = "Protect deep work"
        )
        val savedBundle = ChainBundleWithMembers(
            bundle = ChainBundleEntity(
                id = 99L,
                name = "Social Media",
                limitMinutes = 20,
                windowHours = 6,
                isEnabled = true,
                whyNote = "Stay present"
            ),
            members = listOf(
                ChainBundleMemberEntity("com.reddit.frontpage", 99L, "Reddit")
            )
        )

        assertTrue(snapshotStore.saveSnapshot(rules = listOf(savedRule), bundles = listOf(savedBundle)))
        val loaded = snapshotStore.loadSnapshot()
        assertNotNull(loaded)
        assertEquals(1, loaded!!.rules.size)
        assertEquals(1, loaded.bundles.size)

        // Ensure DB is empty first
        app.repository.getAllRulesOnce().forEach { app.repository.deleteRule(it.packageName) }
        app.repository.getAllBundlesOnce().forEach { app.repository.deleteBundle(it.bundle.id) }
        assertTrue(app.repository.getAllRulesOnce().isEmpty())
        assertTrue(app.repository.getAllBundlesOnce().isEmpty())

        // Auto-restore should repopulate everything without Clear All Data
        val restored = app.repository.restoreFromSnapshotIfEmpty(snapshotStore)
        assertTrue(restored)

        val restoredRule = app.repository.getRuleByPackage("com.zhiliaoapp.musically")
        assertNotNull(restoredRule)
        assertEquals("Protect deep work", restoredRule?.whyNote)

        val restoredBundles = app.repository.getAllBundlesOnce()
        assertEquals(1, restoredBundles.size)
        assertEquals("Social Media", restoredBundles.first().bundle.name)
        assertEquals("com.reddit.frontpage", restoredBundles.first().members.first().packageName)
    }

    @Test
    fun packageReplacedReceiverPrimesCachesAndArmsRules() = runBlocking {
        app.repository.saveRule(
            AppLimitRuleEntity(
                packageName = "com.zhiliaoapp.musically",
                appName = "TikTok",
                limitMinutes = 15,
                windowHours = 4,
                isEnabled = true
            )
        )

        val receiver = BootCompletedReceiver()
        receiver.onReceive(app, Intent(Intent.ACTION_MY_PACKAGE_REPLACED))

        // Give the receiver's IO coroutine a moment to complete self-heal
        var attempts = 0
        while (app.enforcementCoordinator.armedRuleCount.value < 1 && attempts < 20) {
            delay(50L)
            attempts++
        }

        assertTrue(
            "Expected MY_PACKAGE_REPLACED receiver to prime armedRuleCount >= 1",
            app.enforcementCoordinator.armedRuleCount.value >= 1
        )
    }
}
