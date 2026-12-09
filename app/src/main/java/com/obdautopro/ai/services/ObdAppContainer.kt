package com.obdautopro.ai.services

import android.content.Context
import com.obdautopro.ai.data.bluetooth.BluetoothClassicConnection
import com.obdautopro.ai.data.bluetooth.BluetoothDeviceScanner
import com.obdautopro.ai.data.bluetooth.BluetoothLeConnection
import com.obdautopro.ai.data.repository.AiAnalysisRepository
import com.obdautopro.ai.data.repository.DiagnosticHistoryStore
import com.obdautopro.ai.data.repository.ObdRepository
import com.obdautopro.ai.data.repository.PlaceholderAiAnalysisRepository
import com.obdautopro.ai.data.repository.SettingsRepository
import com.obdautopro.ai.data.repository.VehicleProfileStore
import com.obdautopro.ai.data.wifi.WifiConnection
import com.obdautopro.ai.domain.models.AdapterType
import com.obdautopro.ai.domain.usecases.ConnectAdapterUseCase
import com.obdautopro.ai.domain.usecases.DisconnectAdapterUseCase
import com.obdautopro.ai.domain.usecases.RetryConnectionUseCase
import com.obdautopro.ai.domain.usecases.SendDiagnosticCommandUseCase
import com.obdautopro.ai.domain.usecases.ToggleDemoModeUseCase
import com.obdautopro.ai.utils.DefaultDispatcherProvider
import com.obdautopro.ai.utils.DispatcherProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class ObdAppContainer(context: Context) {
    private val appContext = context.applicationContext
    val dispatchers: DispatcherProvider = DefaultDispatcherProvider()
    private val appScope = CoroutineScope(SupervisorJob() + dispatchers.default)

    val settingsRepository = SettingsRepository(appContext)
    val vehicleProfileStore = VehicleProfileStore(appContext)
    val diagnosticHistoryStore = DiagnosticHistoryStore(appContext)
    val aiAnalysisRepository: AiAnalysisRepository = PlaceholderAiAnalysisRepository()

    private val bluetoothScanner = BluetoothDeviceScanner(appContext, appScope)

    val connectionManager = ObdConnectionManager(
        dispatchers = dispatchers,
        connectionFactory = { device, wifiConfig, bleConfig ->
            when (device.type) {
                AdapterType.BLUETOOTH_CLASSIC -> BluetoothClassicConnection(
                    context = appContext,
                    deviceAddress = device.address,
                    dispatchers = dispatchers
                )
                AdapterType.BLUETOOTH_LE -> BluetoothLeConnection(
                    context = appContext,
                    deviceAddress = device.address,
                    bleConfig = bleConfig,
                    dispatchers = dispatchers
                )
                AdapterType.WIFI -> WifiConnection(
                    config = wifiConfig,
                    dispatchers = dispatchers
                )
            }
        },
        vehicleProfileStore = vehicleProfileStore,
        diagnosticHistoryStore = diagnosticHistoryStore,
        aiAnalysisRepository = aiAnalysisRepository,
        settingsRepository = settingsRepository,
        bluetoothScanner = bluetoothScanner
    )

    val obdRepository = ObdRepository(
        connectionManager = connectionManager,
        scanner = bluetoothScanner,
        vehicleProfileStore = vehicleProfileStore,
        diagnosticHistoryStore = diagnosticHistoryStore
    )

    val connectAdapterUseCase = ConnectAdapterUseCase(obdRepository)
    val disconnectAdapterUseCase = DisconnectAdapterUseCase(obdRepository)
    val retryConnectionUseCase = RetryConnectionUseCase(obdRepository)
    val toggleDemoModeUseCase = ToggleDemoModeUseCase(obdRepository)
    val sendDiagnosticCommandUseCase = SendDiagnosticCommandUseCase(obdRepository)

    init {
        appScope.launch {
            settingsRepository.settings.collectLatest { settings ->
                obdRepository.updateSettings(
                    pollingIntervalMs = settings.pollingIntervalMs,
                    autoReconnect = settings.autoReconnect,
                    ecuTimeoutMs = settings.ecuTimeoutMs,
                    manufacturerProfile = settings.manufacturerProfile,
                    matchedOemProfileId = settings.matchedOemProfileId,
                    trustedAdapter = settings.trustedAdapter,
                    wifiConfig = settings.wifiConfig,
                    bleConfig = settings.bleConfig
                )
            }
        }
    }
}
