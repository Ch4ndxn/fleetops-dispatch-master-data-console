package com.example

import android.app.Application
import com.example.core.DeviceTelemetryCollector
import com.example.data.local.AppDatabase
import com.example.data.repository.FleetOpsRepository
import com.example.data.security.SecureSessionStore
import com.example.service.GpsTrackingService

class AppContainer(app: Application) {
    val database: AppDatabase = AppDatabase.getInstance(app)
    val sessionStore: SecureSessionStore = SecureSessionStore(app)
    val telemetryCollector: DeviceTelemetryCollector = DeviceTelemetryCollector(app)
    val repository: FleetOpsRepository = FleetOpsRepository(app, database, sessionStore)
}

class FleetOpsApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        com.example.data.remote.SupabaseClientProvider.loadDeployment(this)
        container = AppContainer(this)
        val store = container.sessionStore
        if (store.loadSession()?.isOfflineSandbox == true) {
            store.setShiftActive(false)
            store.clearSession()
        }
        GpsTrackingService.createNotificationChannels(this)
    }
}
