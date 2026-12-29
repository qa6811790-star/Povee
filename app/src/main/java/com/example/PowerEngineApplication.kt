package com.example

import android.app.Application
import android.content.ComponentCallbacks2
import com.example.data.AppDatabase
import com.example.data.EnginePreferencesRepository
import com.example.data.TelemetryRepository
import com.example.ipc.IpcSecurityManager
import com.example.ipc.PolyforgeConnectionManager
import com.example.monitoring.DeviceTelemetryMonitor
import com.example.optimization.PerformanceOptimizer

class AppContainer(application: Application) {
    val database: AppDatabase = AppDatabase.getInstance(application)
    val telemetryRepository: TelemetryRepository = TelemetryRepository(database)
    val preferencesRepository: EnginePreferencesRepository = EnginePreferencesRepository(application)
    val securityManager: IpcSecurityManager = IpcSecurityManager(application)
    val deviceMonitor: DeviceTelemetryMonitor = DeviceTelemetryMonitor(application)
    val optimizer: PerformanceOptimizer = PerformanceOptimizer(application)
    val connectionManager: PolyforgeConnectionManager = PolyforgeConnectionManager(
        context = application,
        securityManager = securityManager,
        telemetryRepository = telemetryRepository
    )

    init {
        connectionManager.setDirectiveProvider {
            val active = optimizer.state.value.activeMode
            optimizer.state.value.lastDirective
                ?: optimizer.buildDirective(active, "Active Power Engine profile")
        }
    }
}

class PowerEngineApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        container.deviceMonitor.updateTrimMemoryLevel(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL) {
            container.optimizer.trimAppMemory()
        }
    }

    override fun onTerminate() {
        super.onTerminate()
        container.deviceMonitor.stopThermalListener()
        container.optimizer.release()
    }
}
