package com.obdautopro.ai.domain.models

enum class OemRegion(val displayName: String) {
    AMERICAN("American"),
    FRENCH("French"),
    GERMAN("German"),
    JAPANESE("Japanese"),
    KOREAN("Korean"),
    OTHER("Other European & Asian")
}

enum class SupportLevel(val label: String) {
    VERIFIED("Verified"),
    PARTIALLY_SUPPORTED("Partially Supported"),
    UNAVAILABLE("Unavailable")
}

data class EcuAddressingSpec(
    val moduleType: EcuModuleType,
    val txId: String,
    val rxId: String,
    val protocol: DiagnosticProtocol,
    val supportLevel: SupportLevel,
    val notes: String = ""
)

data class OemSensorDefinition(
    val id: String,
    val sensorName: String,
    val shortName: String,
    val manufacturer: String,
    val profileId: String,
    val modelCompatibility: String,
    val yearCompatibility: String,
    val ecuModule: EcuModuleType,
    val ecuAddress: String,
    val rxAddress: String,
    val requestService: String = "22",
    val pidOrDid: String,
    val category: PidCategory,
    val unit: String,
    val scaling: Double = 1.0,
    val offset: Double = 0.0,
    val isSigned: Boolean = false,
    val expectedBytes: Int = 2,
    val bitMask: Int? = null,
    val bitShift: Int = 0,
    val decimalPlaces: Int = 1,
    val minValue: Double = 0.0,
    val maxValue: Double = 100.0,
    val supportLevel: SupportLevel = SupportLevel.PARTIALLY_SUPPORTED,
    val confidence: IdentificationConfidence = IdentificationConfidence.PARTIALLY_IDENTIFIED,
    val isDefinitionVerified: Boolean = true,
    val formulaDescription: String = "",
    val softwareCompatibility: String = "Universal"
) {
    fun toObdPid(): ObdPid = ObdPid(
        code = if (isDefinitionVerified) {
            "${requestService.uppercase()}${pidOrDid.uppercase()}"
        } else {
            id.uppercase()
        },
        name = sensorName,
        shortName = shortName,
        unit = unit,
        minValue = minValue,
        maxValue = maxValue,
        expectedDataBytes = expectedBytes,
        category = category,
        decimalPlaces = decimalPlaces,
        isManufacturerSpecific = true,
        ecuAddress = ecuAddress,
        requestService = requestService,
        scaling = scaling,
        offset = offset,
        isSigned = isSigned,
        confidence = confidence,
        manufacturerName = manufacturer,
        modelCompatibility = modelCompatibility,
        yearCompatibility = yearCompatibility
    )
}

data class OemDtcDefinition(
    val code: String,
    val description: String,
    val severity: DtcSeverity,
    val possibleCauses: List<String>,
    val diagnosticProcedure: List<String>
)

data class OemManufacturerProfile(
    val id: String,
    val manufacturerName: String,
    val region: OemRegion,
    val legacyProfile: ManufacturerProfile,
    val wmiPrefixes: Set<String>,
    val supportedProtocols: List<DiagnosticProtocol>,
    val ecuAddressing: Map<EcuModuleType, EcuAddressingSpec>,
    val oemSensors: List<OemSensorDefinition>,
    val oemDtcDefinitions: List<OemDtcDefinition> = emptyList(),
    val supportedServices: List<String>,
    val vehicleCompatibility: String,
    val engineDefinitions: List<String>,
    val standardObdSupport: SupportLevel = SupportLevel.VERIFIED,
    val udsMultiEcuSupport: SupportLevel = SupportLevel.PARTIALLY_SUPPORTED,
    val oemPidSupport: SupportLevel = SupportLevel.PARTIALLY_SUPPORTED,
    val oemDtcSupport: SupportLevel = SupportLevel.PARTIALLY_SUPPORTED,
    val bodyChassisSupport: SupportLevel = SupportLevel.UNAVAILABLE,
    val ecuIdentifiers: Set<String> = emptySet(),
    val hardwarePrefixes: Set<String> = emptySet(),
    val softwarePrefixes: Set<String> = emptySet(),
    val calibrationPrefixes: Set<String> = emptySet(),
    val requiresMultiFactorConfirmation: Boolean = false,
    val databaseVersion: String = "2.1.0-oem"
)

enum class AdapterTier(val label: String) {
    GENUINE_STN_ELM("Genuine ELM327 / STN-based"),
    STANDARD_ELM_V1X("Standard ELM327 v1.3–v1.5"),
    CLONE_ELM_LIMITED("Limited ELM327 Clone"),
    WIFI_OBD("Wi-Fi ELM327 TCP"),
    UNKNOWN("Unverified Adapter")
}

data class AdapterCapabilities(
    val adapterName: String,
    val firmwareVersion: String,
    val adapterType: AdapterType,
    val tier: AdapterTier,
    val supportsExtendedCan: Boolean,
    val supportsMultiEcuAddressing: Boolean,
    val supportsIsoTp: Boolean,
    val supportsHighSpeedPolling: Boolean,
    val supportsAtSp0: Boolean,
    val supportsAtSt: Boolean,
    val canRunUniversalOemDiagnostics: Boolean,
    val warnings: List<String> = emptyList()
)

enum class AutoConnectStatus(val label: String) {
    IDLE("Idle"),
    SCANNING("Scanning Compatible OBD Adapters"),
    CONNECTING_TRUSTED("Reconnecting to Trusted Adapter"),
    CONNECTING_BONDED("Connecting to Paired OBD Adapter"),
    CONNECTING_DISCOVERED("Connecting to Discovered OBD Adapter"),
    AWAITING_USER_CHOICE("Select Compatible Adapter"),
    CONNECTED("Connected"),
    WATCHDOG_RECONNECTING("Watchdog Reconnecting"),
    PERMISSION_REQUIRED("Bluetooth Permission Required"),
    FAILED("Auto-Connect Failed")
}

data class TrustedAdapterRecord(
    val id: String,
    val name: String,
    val address: String,
    val type: AdapterType,
    val lastConnectedMs: Long
)

data class AutoConnectState(
    val status: AutoConnectStatus = AutoConnectStatus.IDLE,
    val statusMessage: String = "Ready for automatic OBD adapter detection",
    val candidateDevices: List<AdapterDevice> = emptyList(),
    val trustedAdapter: TrustedAdapterRecord? = null,
    val manualOverrideActive: Boolean = false
)
