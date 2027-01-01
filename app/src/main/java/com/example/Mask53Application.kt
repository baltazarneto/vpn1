package com.example

import android.app.Application
import com.example.data.LeapProviderClient
import com.example.data.Mask53Database
import com.example.data.PreferencesRepository
import com.example.data.ServerRepository
import com.example.data.VpnGateClient
import com.example.vpn.OpenVpnEngineManager

class AppContainer(application: Application) {
    val database: Mask53Database = Mask53Database.getInstance(application)
    val leapClient: LeapProviderClient = LeapProviderClient()
    val vpnGateClient: VpnGateClient = VpnGateClient()
    val serverRepository: ServerRepository = ServerRepository(
        dao = database.serverProfileDao(),
        leapClient = leapClient,
        vpnGateClient = vpnGateClient,
    )
    val preferencesRepository: PreferencesRepository = PreferencesRepository(application)
}

class Mask53Application : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        OpenVpnEngineManager.initialize(this)
    }
}
