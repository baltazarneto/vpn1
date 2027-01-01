package com.example

import android.app.Application
import com.example.data.LeapProviderClient
import com.example.data.Mask53Database
import com.example.data.PreferencesRepository
import com.example.data.ServerRepository

class AppContainer(application: Application) {
    val database: Mask53Database = Mask53Database.getInstance(application)
    val leapClient: LeapProviderClient = LeapProviderClient()
    val serverRepository: ServerRepository = ServerRepository(
        dao = database.serverProfileDao(),
        leapClient = leapClient,
    )
    val preferencesRepository: PreferencesRepository = PreferencesRepository(application)
}

class Mask53Application : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
