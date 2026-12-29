package com.asrumon.kothon

import android.app.Application
import com.asrumon.kothon.data.datastore.SettingsRepository

class KothonApplication : Application() {

    lateinit var settingsRepository: SettingsRepository
        private set

    override fun onCreate() {
        super.onCreate()
        settingsRepository = SettingsRepository(this)
    }
}
