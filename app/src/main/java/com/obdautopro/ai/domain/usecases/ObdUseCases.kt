package com.obdautopro.ai.domain.usecases

import com.obdautopro.ai.data.repository.ObdRepository
import com.obdautopro.ai.domain.models.AdapterDevice
import com.obdautopro.ai.domain.models.BleAdapterConfig
import com.obdautopro.ai.domain.models.WifiConfig

class ConnectAdapterUseCase(private val repository: ObdRepository) {
    operator fun invoke(
        device: AdapterDevice,
        wifiConfig: WifiConfig = WifiConfig(),
        bleConfig: BleAdapterConfig = BleAdapterConfig()
    ) {
        repository.connect(device, wifiConfig, bleConfig)
    }
}

class DisconnectAdapterUseCase(private val repository: ObdRepository) {
    operator fun invoke() = repository.disconnect()
}

class RetryConnectionUseCase(private val repository: ObdRepository) {
    operator fun invoke() = repository.retry()
}

class ToggleDemoModeUseCase(private val repository: ObdRepository) {
    operator fun invoke(enabled: Boolean) = repository.setDemoMode(enabled)
}

class SendDiagnosticCommandUseCase(private val repository: ObdRepository) {
    suspend operator fun invoke(command: String): Result<String> {
        return repository.sendDiagnosticCommand(command)
    }
}
