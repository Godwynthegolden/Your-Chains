package com.example

import android.app.Application
import com.example.data.local.CadenceDatabase
import com.example.data.local.RulesBackupSnapshotStore
import com.example.data.preferences.UserSettingsStore
import com.example.data.repository.ScreenTimeRepository
import com.example.service.CadenceNotificationManager
import com.example.service.UsageEnforcementCoordinator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class CadenceApplication : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    lateinit var database: CadenceDatabase
        private set

    lateinit var settingsStore: UserSettingsStore
        private set

    lateinit var snapshotStore: RulesBackupSnapshotStore
        private set

    lateinit var repository: ScreenTimeRepository
        private set

    lateinit var notificationManager: CadenceNotificationManager
        private set

    lateinit var enforcementCoordinator: UsageEnforcementCoordinator
        private set

    override fun onCreate() {
        super.onCreate()
        snapshotStore = RulesBackupSnapshotStore(this)
        // Verify or auto-heal SQLite before DAO consumers attach
        CadenceDatabase.verifyOrSelfHeal(this)
        database = CadenceDatabase.getInstance(this)
        settingsStore = UserSettingsStore(this)
        repository = ScreenTimeRepository(
            context = this,
            dao = database.cadenceDao(),
            settingsStore = settingsStore
        )
        notificationManager = CadenceNotificationManager(this)
        notificationManager.ensureChannels()

        enforcementCoordinator = UsageEnforcementCoordinator(
            context = this,
            repository = repository,
            notificationManager = notificationManager,
            snapshotStore = snapshotStore
        )
        enforcementCoordinator.ensureSyncStarted()

        // Run asynchronous self-heal on startup: restore snapshot if DB was rebuilt,
        // prime caches immediately, and start standby fallback tracking if Accessibility is unbound.
        appScope.launch {
            enforcementCoordinator.performSelfHeal(allowStartForegroundService = true)
        }
    }
}
