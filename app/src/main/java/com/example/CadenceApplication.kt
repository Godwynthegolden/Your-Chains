package com.example

import android.app.Application
import com.example.data.local.CadenceDatabase
import com.example.data.preferences.UserSettingsStore
import com.example.data.repository.ScreenTimeRepository
import com.example.service.CadenceNotificationManager

class CadenceApplication : Application() {

    lateinit var database: CadenceDatabase
        private set

    lateinit var settingsStore: UserSettingsStore
        private set

    lateinit var repository: ScreenTimeRepository
        private set

    lateinit var notificationManager: CadenceNotificationManager
        private set

    override fun onCreate() {
        super.onCreate()
        database = CadenceDatabase.getInstance(this)
        settingsStore = UserSettingsStore(this)
        repository = ScreenTimeRepository(
            context = this,
            dao = database.cadenceDao(),
            settingsStore = settingsStore
        )
        notificationManager = CadenceNotificationManager(this)
        notificationManager.ensureChannels()
    }
}
