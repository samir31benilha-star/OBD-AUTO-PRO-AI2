package com.obdautopro.ai.domain.models

/**
 * Physical transport link state between the Android device and the ELM327 adapter.
 * Adapter connection is strictly separated from vehicle ECU communication.
 */
sealed class ConnectionState {
    data object Disconnected : ConnectionState()
    data class Connecting(val adapterLabel: String) : ConnectionState()
    data class Connected(val adapterLabel: String, val adapterType: AdapterType) : ConnectionState()
    data class Error(val message: String, val canRetry: Boolean = true) : ConnectionState()
}

/**
 * Logical OBD-II / ELM327 communication state with the vehicle ECU.
 */
sealed class EcuState {
    data object Disconnected : EcuState()
    data object InitializingAdapter : EcuState()
    data object DetectingProtocol : EcuState()
    data class EcuConnected(
        val adapterVersion: String,
        val protocolName: String
    ) : EcuState()
    data class EcuError(val message: String) : EcuState()
}

/**
 * Unified 7-state representation required by UI status displays.
 */
enum class VehicleLinkPhase(val label: String) {
    DISCONNECTED("Disconnected"),
    ADAPTER_CONNECTING("Adapter connecting"),
    ADAPTER_CONNECTED("Adapter connected"),
    INITIALIZING_ADAPTER("Initializing adapter"),
    DETECTING_ECU_PROTOCOL("Detecting ECU protocol"),
    ECU_CONNECTED("ECU connected"),
    ECU_COMMUNICATION_ERROR("ECU communication error");

    companion object {
        fun resolve(connectionState: ConnectionState, ecuState: EcuState): VehicleLinkPhase {
            return when (connectionState) {
                is ConnectionState.Disconnected -> DISCONNECTED
                is ConnectionState.Connecting -> ADAPTER_CONNECTING
                is ConnectionState.Error -> DISCONNECTED
                is ConnectionState.Connected -> when (ecuState) {
                    is EcuState.Disconnected -> ADAPTER_CONNECTED
                    is EcuState.InitializingAdapter -> INITIALIZING_ADAPTER
                    is EcuState.DetectingProtocol -> DETECTING_ECU_PROTOCOL
                    is EcuState.EcuConnected -> ECU_CONNECTED
                    is EcuState.EcuError -> ECU_COMMUNICATION_ERROR
                }
            }
        }
    }
}
