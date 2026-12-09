package com.obdautopro.ai.domain.models

enum class PidCategory(val displayName: String) {
    ENGINE("Engine"),
    AIR("Air / Intake"),
    FUEL("Fuel System"),
    EXHAUST("Exhaust / O2 & EGT"),
    THROTTLE("Throttle & Pedal"),
    ELECTRICAL("Electrical"),
    EMISSIONS("Emissions"),
    DIESEL("Diesel / DPF"),
    TRANSMISSION("Transmission"),
    BODY("Body & Switches"),
    CHASSIS("Chassis & Brakes")
}

enum class SensorAvailability(val label: String) {
    SUPPORTED("Supported"),
    UNSUPPORTED_BY_ECU("Unsupported by ECU"),
    NO_RESPONSE("No Response"),
    UNKNOWN_SUPPORT_PENDING_VERIFICATION("Support Pending Verification"),
    TIMEOUT("Timeout"),
    INVALID_RESPONSE("Invalid Response"),
    NOT_YET_TESTED("Not Yet Tested"),
    OEM_DATA_REQUIRED("OEM Data Required"),
    DEFINITION_REQUIRED("Definition Required"),
    ADAPTER_ERROR("Adapter Error")
}

enum class SensorFilterMode(val label: String) {
    ALL("All"),
    SUPPORTED("Supported"),
    UNSUPPORTED("Unsupported"),
    OEM("OEM"),
    NO_RESPONSE("No Response")
}

enum class DataSourceType(val label: String) {
    STANDARD_OBD("Standard OBD-II"),
    MANUFACTURER_UDS("Manufacturer UDS"),
    KWP2000_OEM("OEM KWP2000"),
    DEMO("Demo Simulation")
}

enum class IdentificationConfidence(val label: String) {
    CONFIRMED("Confirmed"),
    PARTIALLY_IDENTIFIED("Partially Identified"),
    ESTIMATED("Estimated"),
    UNKNOWN("Unknown")
}

data class ObdPid(
    val code: String,
    val name: String,
    val shortName: String,
    val unit: String,
    val minValue: Double,
    val maxValue: Double,
    val expectedDataBytes: Int,
    val category: PidCategory,
    val decimalPlaces: Int = 0,
    val isManufacturerSpecific: Boolean = false,
    val validReferenceRange: ClosedFloatingPointRange<Double>? = null,
    val ecuAddress: String = "7DF",
    val requestService: String = "01",
    val scaling: Double = 1.0,
    val offset: Double = 0.0,
    val isSigned: Boolean = false,
    val confidence: IdentificationConfidence = IdentificationConfidence.CONFIRMED,
    val manufacturerName: String? = null,
    val modelCompatibility: String = "Universal SAE J1979",
    val yearCompatibility: String = "1996+"
)

data class SensorSample(
    val timestampMs: Long,
    val value: Double
)

data class SensorReading(
    val pid: ObdPid,
    val value: Double? = null,
    val minObserved: Double? = null,
    val maxObserved: Double? = null,
    val averageObserved: Double? = null,
    val sampleCount: Long = 0L,
    val updateFrequencyHz: Double = 0.0,
    val ecuSource: String = "Engine ECU (7E8)",
    val discoveryMethod: String = "Not tested",
    val availability: SensorAvailability = SensorAvailability.NOT_YET_TESTED,
    val dataSource: DataSourceType = DataSourceType.STANDARD_OBD,
    val rawHex: String? = null,
    val timestampMs: Long = System.currentTimeMillis(),
    val history: List<SensorSample> = emptyList(),
    val isSimulated: Boolean = false,
    val ecuResponses: Map<String, Double> = emptyMap()
)

data class VehicleProfile(
    val id: String = "default",
    val name: String = "Primary Vehicle",
    val vin: String = "",
    val manufacturer: String = "Not identified",
    val make: String = "Not identified",
    val model: String = "Not identified",
    val modelYear: String = "Not identified",
    val makeModelYear: String = "OBD-II Compliant Vehicle",
    val engineFamily: String = "Not identified",
    val engineInfo: String = "Not identified",
    val fuelType: String = "Not identified",
    val vehiclePlatform: String = "Not verified",
    val calibrationIds: List<String> = emptyList(),
    val ecuName: String = "Not identified",
    val hardwareNumber: String = "Not identified",
    val softwareNumber: String = "Not identified",
    val protocolName: String = "Not detected",
    val confidence: IdentificationConfidence = IdentificationConfidence.UNKNOWN,
    val matchedOemProfileId: String? = null,
    val isManualOverride: Boolean = false,
    val lastIdentifiedMs: Long = 0L
)

data class DiagnosticSession(
    val sessionId: String = "",
    val startedAtMs: Long = 0L,
    val adapterType: AdapterType? = null,
    val adapterHardwareInfo: String = "Not identified",
    val activeProtocol: String = "Not detected",
    val ecuVoltage: String = "--",
    val supportedStandardPids: Set<String> = emptySet(),
    val unsupportedStandardPids: Set<String> = emptySet(),
    val supportedMode09Pids: Set<String> = emptySet(),
    val matchedOemProfileName: String = "Generic OBD-II",
    val adapterCapabilities: AdapterCapabilities? = null,
    val lastError: String? = null,
    val isDemo: Boolean = false
)

data class TripSession(
    val isActive: Boolean = false,
    val startedAtMs: Long = 0L,
    val elapsedSeconds: Long = 0L,
    val distanceKm: Double = 0.0,
    val averageSpeedKmh: Double = 0.0,
    val maxSpeedKmh: Double = 0.0,
    val maxRpm: Double = 0.0,
    val idleSeconds: Long = 0L,
    val drivingSeconds: Long = 0L,
    val isSimulated: Boolean = false
)

data class FuelLevelDiagnosticSnapshot(
    val connectionStateLabel: String = "Disconnected",
    val detectedProtocol: String = "Not detected",
    val ecuResponseHeader: String = "None",
    val raw0100Response: String = "Not queried",
    val raw0120Response: String = "Not queried",
    val parsed0120To013FPids: List<String> = emptyList(),
    val pid2FSupportedByBitmap: Boolean? = null,
    val raw012FResponse: String = "Not queried",
    val parsedByteA012F: Int? = null,
    val calculatedFuelPercent: Double? = null,
    val availability: SensorAvailability = SensorAvailability.NOT_YET_TESTED,
    val failureReason: String? = null,
    val lastUpdatedMs: Long = 0L,
    val isManualVerificationInProgress: Boolean = false
)
