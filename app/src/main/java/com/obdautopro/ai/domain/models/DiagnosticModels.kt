package com.obdautopro.ai.domain.models

enum class DtcFamily(val prefix: Char, val label: String) {
    POWERTRAIN('P', "Powertrain"),
    BODY('B', "Body"),
    CHASSIS('C', "Chassis"),
    NETWORK('U', "Network / Communication");

    companion object {
        fun fromCode(code: String): DtcFamily {
            return when (code.uppercase().firstOrNull()) {
                'B' -> BODY
                'C' -> CHASSIS
                'U' -> NETWORK
                else -> POWERTRAIN
            }
        }
    }
}

enum class DtcStatusType(val label: String) {
    STORED("Stored (Confirmed)"),
    PENDING("Pending"),
    PERMANENT("Permanent"),
    UDS_CURRENT("UDS Active / Stored")
}

enum class DtcSeverity(val label: String) {
    LOW("Low"),
    MEDIUM("Moderate"),
    HIGH("High"),
    CRITICAL("Critical")
}

data class DtcInfo(
    val code: String,
    val family: DtcFamily,
    val description: String,
    val severity: DtcSeverity,
    val possibleCauses: List<String>,
    val symptoms: List<String>,
    val diagnosticProcedure: List<String>,
    val recommendedTests: List<String>,
    val repairSuggestions: List<String>,
    val relatedCodes: List<String> = emptyList()
)

data class DetectedDtc(
    val code: String,
    val info: DtcInfo,
    val ecuSource: String,
    val statusType: DtcStatusType,
    val milRequested: Boolean = false,
    val rawStatusByte: Int? = null,
    val detectedAtMs: Long = System.currentTimeMillis(),
    val freezeFrameSummary: String? = null
)

data class DtcHistoryEntry(
    val code: String,
    val ecuSource: String,
    val statusType: DtcStatusType,
    val timestampMs: Long,
    val action: String // "DETECTED" or "CLEARED"
)

enum class ClearDtcStatus(val label: String, val isInProgress: Boolean) {
    IDLE("Ready", false),
    CHECKING_CONNECTION("Checking Connection & ECU", true),
    SENDING_MODE_04("Sending Mode 04 Clear", true),
    ECU_ACCEPTED("ECU Accepted Clear (0x44)", true),
    VERIFYING("Verifying Remaining Faults", true),
    CLEARED_CONFIRMED("Clear Confirmed by ECU", false),
    NOT_CONFIRMED("Clear Not Confirmed", false),
    ECU_REJECTED("ECU Rejected Clear (NRC)", false),
    TIMEOUT("ECU Timed Out", false),
    NO_COMMUNICATION("No ECU Communication", false)
}

data class EcuClearResponse(
    val ecuAddress: String,
    val accepted: Boolean,
    val rejectedNrc: Int? = null,
    val detail: String = ""
)

data class ClearDtcResult(
    val status: ClearDtcStatus,
    val message: String,
    val acceptedEcus: List<String> = emptyList(),
    val rejectedEcus: List<EcuClearResponse> = emptyList(),
    val storedRemaining: Int = 0,
    val pendingRemaining: Int = 0,
    val permanentRemaining: Int = 0,
    val milStillOn: Boolean = false
)

data class FreezeFrameEntry(
    val pidCode: String,
    val name: String,
    val valueText: String,
    val unit: String,
    val rawHex: String
)

data class FreezeFrameData(
    val triggerDtc: String? = null,
    val available: Boolean = false,
    val capturedAtMs: Long = 0L,
    val entries: List<FreezeFrameEntry> = emptyList(),
    val note: String = "No freeze frame data retrieved"
)

enum class MonitorTestStatus {
    PASS,
    FAIL,
    INCOMPLETE,
    UNKNOWN
}

data class Mode06TestResult(
    val testId: String,
    val componentId: String,
    val testName: String,
    val measuredValue: Double,
    val minLimit: Double?,
    val maxLimit: Double?,
    val unit: String,
    val status: MonitorTestStatus,
    val rawHex: String
)

enum class ReadinessStatus(val label: String) {
    READY("Complete"),
    NOT_READY("Incomplete"),
    UNSUPPORTED("Not Supported")
}

data class ReadinessMonitor(
    val name: String,
    val isContinuous: Boolean,
    val status: ReadinessStatus
)

data class CheckEngineStatus(
    val milOn: Boolean = false,
    val ecuDtcCount: Int = 0,
    val storedCount: Int = 0,
    val pendingCount: Int = 0,
    val permanentCount: Int = 0,
    val isCompressionIgnition: Boolean = false,
    val freezeFrameAvailable: Boolean = false,
    val monitors: List<ReadinessMonitor> = emptyList(),
    val emissionsReadyVerdict: String = "Not scanned yet",
    val isEmissionsReady: Boolean = false,
    val lastScanMs: Long = 0L
)

enum class DiagnosticProtocol(val displayName: String) {
    ISO_15765_4_CAN("ISO 15765-4 (CAN 11/29-bit)"),
    ISO_TP("ISO-TP (ISO 15765-2)"),
    UDS_ISO_14229("UDS (ISO 14229)"),
    KWP2000("ISO 14230 (KWP2000)"),
    ISO_9141_2("ISO 9141-2"),
    UNKNOWN("Unknown / Auto")
}

enum class ManufacturerProfile(val displayName: String, val preferredProtocol: DiagnosticProtocol) {
    GENERIC_OBD("Generic OBD-II (Standard SAE J1979)", DiagnosticProtocol.ISO_15765_4_CAN),
    TOYOTA_LEXUS("Toyota / Lexus CAN + UDS", DiagnosticProtocol.UDS_ISO_14229),
    VAG_GROUP("VW / Audi / Skoda / SEAT UDS", DiagnosticProtocol.UDS_ISO_14229),
    FORD_MOTOR("Ford HS/MS-CAN UDS", DiagnosticProtocol.UDS_ISO_14229),
    GM_GMLAN("General Motors CAN / UDS", DiagnosticProtocol.UDS_ISO_14229),
    BMW_MINI("BMW / MINI CAN UDS", DiagnosticProtocol.UDS_ISO_14229),
    STELLANTIS_FCA("Stellantis / FCA / PSA CAN", DiagnosticProtocol.UDS_ISO_14229),
    HYUNDAI_KIA("Hyundai / Kia CAN UDS", DiagnosticProtocol.UDS_ISO_14229)
}

enum class EcuModuleType(val displayName: String, val defaultTxId: String, val defaultRxId: String) {
    ENGINE("Engine ECU (ECM/PCM)", "7E0", "7E8"),
    TRANSMISSION("Transmission ECU (TCM)", "7E1", "7E9"),
    ABS_ESP("ABS / ESP Stability", "760", "768"),
    AIRBAG_SRS("Airbag / SRS", "772", "77A"),
    BODY_CONTROL("Body Control Module (BCM)", "726", "72E"),
    INSTRUMENT_CLUSTER("Instrument Cluster (IPC)", "720", "728"),
    POWER_STEERING("Electric Power Steering (EPS)", "730", "738"),
    HVAC("HVAC Climate Control", "733", "73B"),
    GATEWAY("Central Gateway", "716", "71E"),
    TPMS("Tire Pressure Monitoring (TPMS)", "751", "759"),
    PARKING_ASSIST("Parking Sensors / PAM", "736", "73E"),
    DPF_EMISSIONS("DPF & Emissions Module", "7E4", "7EC")
}

enum class EcuModuleStatus(val label: String) {
    FOUND_AND_SCANNED("Found & Scanned"),
    FOUND_UNSUPPORTED("Found (Unsupported Service)"),
    NO_RESPONSE("No Response"),
    NOT_ACCESSIBLE("Not Accessible"),
    NOT_TESTED("Not Tested"),
    SCAN_FAILED("Scan Failed")
}

data class EcuModuleScanResult(
    val moduleType: EcuModuleType,
    val txAddress: String,
    val rxAddress: String,
    val protocol: DiagnosticProtocol,
    val status: EcuModuleStatus,
    val ecuIdentifier: String? = null,
    val dtcsFound: List<DetectedDtc> = emptyList(),
    val note: String = "",
    val isStandardObd: Boolean = false
)

enum class EcuIoCategory(val label: String) {
    DIGITAL_INPUT("Digital Input / Switch"),
    ANALOG_INPUT("Analog / Sensor Voltage"),
    THERMAL_PRESSURE("Temperature / Pressure"),
    ACTUATOR_FEEDBACK("Actuator Command vs Actual"),
    ECU_STATUS_FLAG("ECU Status Flag"),
    UDS_DID("Manufacturer UDS Identifier")
}

enum class EcuIoDataType(val label: String) {
    BOOLEAN("Boolean / Switch"),
    VOLTAGE("Voltage (V)"),
    PERCENT("Percentage (%)"),
    TEMPERATURE("Temperature (°C)"),
    PRESSURE("Pressure (kPa)"),
    ENUM_FLAG("Status Flag"),
    RAW_HEX("Raw Identifier")
}

data class EcuIoParameter(
    val id: String,
    val ecuModule: String,
    val name: String,
    val identifier: String,
    val category: EcuIoCategory,
    val dataType: EcuIoDataType,
    val currentValue: String,
    val unit: String,
    val availability: SensorAvailability,
    val isStandardObd: Boolean,
    val isReadOnly: Boolean = true,
    val note: String = ""
)

enum class ScanStepStatus(val label: String) {
    PENDING("Pending"),
    RUNNING("Running"),
    COMPLETED("Completed"),
    SKIPPED("Skipped"),
    UNSUPPORTED("Unsupported"),
    FAILED("Failed")
}

data class ScanStep(
    val stepNumber: Int,
    val title: String,
    val status: ScanStepStatus = ScanStepStatus.PENDING,
    val detail: String = ""
)

enum class ReportHealthStatus(val label: String) {
    GREEN("Healthy — All Scanned Modules Clear"),
    ORANGE("Attention — Warnings, Pending Faults, or Partial Scan"),
    RED("Action Required — Confirmed Faults Detected"),
    NO_COMMUNICATION("No Communication — ECU Did Not Respond"),
    GRAY("Unavailable — Vehicle Not Scanned")
}

enum class AiLanguage(val code: String, val displayName: String) {
    ENGLISH("en", "English"),
    ARABIC("ar", "العربية"),
    FRENCH("fr", "Français")
}

data class AiDiagnosticAnalysis(
    val generatedAtMs: Long = 0L,
    val language: AiLanguage = AiLanguage.ENGLISH,
    val isPlaceholder: Boolean = true,
    val notice: String = "Offline Diagnostic Placeholder — Live Gemini AI requires enabling Firebase AI Logic.",
    val confirmedFindings: List<String> = emptyList(),
    val faultCombinationSummary: String = "",
    val sensorAbnormalityNotes: List<String> = emptyList(),
    val probableCauses: List<String> = emptyList(),
    val diagnosticPriority: String = "",
    val stepByStepInspection: List<String> = emptyList(),
    val recommendedMeasurements: List<String> = emptyList(),
    val repairGuidance: List<String> = emptyList(),
    val safetyWarnings: List<String> = emptyList()
)

data class VehicleHealthReport(
    val reportId: String = "",
    val generatedAtMs: Long = 0L,
    val vehicleProfile: VehicleProfile = VehicleProfile(),
    val adapterInfo: String = "Not connected",
    val healthStatus: ReportHealthStatus = ReportHealthStatus.GRAY,
    val totalModulesTarget: Int = 0,
    val modulesScannedCount: Int = 0,
    val modulesUnsupportedCount: Int = 0,
    val modulesNoResponseCount: Int = 0,
    val moduleResults: List<EcuModuleScanResult> = emptyList(),
    val totalSupportedSensors: Int = 0,
    val sensorSnapshot: List<SensorReading> = emptyList(),
    val storedDtcs: List<DetectedDtc> = emptyList(),
    val pendingDtcs: List<DetectedDtc> = emptyList(),
    val permanentDtcs: List<DetectedDtc> = emptyList(),
    val checkEngineStatus: CheckEngineStatus = CheckEngineStatus(),
    val freezeFrameData: FreezeFrameData = FreezeFrameData(),
    val mode06Results: List<Mode06TestResult> = emptyList(),
    val aiSummary: String = "",
    val isDemo: Boolean = false,
    val hasCommunication: Boolean = true,
    val dtcScanSucceeded: Boolean = true
)
