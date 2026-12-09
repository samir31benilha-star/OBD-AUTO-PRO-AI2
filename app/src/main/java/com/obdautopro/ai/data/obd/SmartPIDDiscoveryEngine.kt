package com.obdautopro.ai.data.obd

import com.obdautopro.ai.domain.models.AdapterCapabilities
import com.obdautopro.ai.domain.models.DataSourceType
import com.obdautopro.ai.domain.models.DiagnosticProtocol
import com.obdautopro.ai.domain.models.ObdPid
import com.obdautopro.ai.domain.models.OemManufacturerProfile
import com.obdautopro.ai.domain.models.OemSensorDefinition
import com.obdautopro.ai.domain.models.SensorAvailability
import com.obdautopro.ai.domain.models.SensorReading
import kotlinx.coroutines.delay

data class SmartDiscoveryResult(
    val supportedMode01Codes: Set<String>,
    val ecuSourcesByPid: Map<String, String>,
    val discoveredStandardPids: List<ObdPid>,
    val discoveredOemSensors: List<OemSensorDefinition>,
    val unsupportedStandardPids: List<ObdPid>,
    val activeCatalogPids: List<ObdPid>,
    val initialRegistry: Map<String, SensorReading>,
    val bitmapErrorReason: String? = null,
    val unverifiedRangeStartPid: Int? = null,
    val supportedPidsByEcu: Map<String, Set<String>> = emptyMap(),
    val raw0100Response: String = "",
    val raw0120Response: String = "",
    val ecuHeaders: List<String> = emptyList(),
    val supported0120To013FPids: List<String> = emptyList(),
    val isPid2FSupportedByBitmap: Boolean? = null
)

/**
 * Two-Layer Smart PID Discovery Engine:
 * - Layer A: Standard OBD-II chained Mode 01 bitmaps (0100 -> 0120 -> 0140 -> 0160 -> 0180 -> 01A0 -> 01C0 -> 01E0)
 *            with byte-aligned CAN/ISO-TP multi-ECU decoding and honest NO DATA / TIMEOUT separation.
 * - Layer B: Matched OEM UDS 0x22 / KWP2000 sensor discovery. Never transmits unverified
 *            "DEFINITION REQUIRED" definitions to the vehicle ECU.
 */
class SmartPIDDiscoveryEngine {

    private data class CachedBitmapDiscovery(
        val maskResult: SupportedMaskDecodeResult,
        val raw0100Response: String,
        val raw0120Response: String,
        val ecuHeaders: List<String>
    )

    private val cachedBitmapsBySession = mutableMapOf<String, CachedBitmapDiscovery>()

    companion object {
        val BITMAP_CHAIN = listOf("0100", "0120", "0140", "0160", "0180", "01A0", "01C0", "01E0")
    }

    suspend fun discoverLayerAStandardPids(
        engine: Elm327Engine,
        sessionKey: String,
        initial0100Raw: String? = null
    ): SmartDiscoveryResult {
        val cached = cachedBitmapsBySession[sessionKey]
        var bitmapFailure: String? = null
        var unverifiedRangeStartPid: Int? = null
        var raw0100Response = ""
        var raw0120Response = ""
        val discoveredHeaders = linkedSetOf<String>()

        val maskResult = if (cached != null) {
            raw0100Response = cached.raw0100Response
            raw0120Response = cached.raw0120Response
            discoveredHeaders.addAll(cached.ecuHeaders)
            cached.maskResult
        } else {
            val allSupported = linkedSetOf<String>()
            val ecuLabelsByPid = linkedMapOf<String, LinkedHashSet<String>>()
            val perEcuSupported = linkedMapOf<String, MutableSet<String>>()
            var endedAtContinuationZero = false

            for ((index, bitmapCmd) in BITMAP_CHAIN.withIndex()) {
                val rangeStartPid = bitmapCmd.substring(2, 4).toInt(16)
                val parsedRes: ElmResponseParseResult = if (index == 0 && !initial0100Raw.isNullOrBlank()) {
                    Elm327Parser.parseResponse(bitmapCmd, initial0100Raw)
                } else {
                    val res = engine.executeReadCommandWithRetry(bitmapCmd, timeoutMs = 2800L, maxRetries = 1)
                    if (res.isSuccess) {
                        res.getOrThrow()
                    } else {
                        val err = res.exceptionOrNull()
                        val msg = err?.message.orEmpty()
                        if (err is java.net.SocketTimeoutException || msg.contains("timeout", ignoreCase = true) || msg.contains("timed out", ignoreCase = true)) {
                            ElmResponseParseResult.Timeout(2800L, msg)
                        } else {
                            ElmResponseParseResult.ElmError("ADAPTER_ERROR", msg)
                        }
                    }
                }

                val capturedRaw = when (parsedRes) {
                    is ElmResponseParseResult.Success -> parsedRes.rawResponse.ifBlank { parsedRes.cleanedPayload }
                    is ElmResponseParseResult.ElmError -> parsedRes.rawResponse.ifBlank { parsedRes.errorCode }
                    is ElmResponseParseResult.Timeout -> parsedRes.partialResponse.ifBlank { "TIMEOUT (${parsedRes.timeoutMs}ms)" }
                    ElmResponseParseResult.Empty -> "(Empty response)"
                }.let { text ->
                    if (index == 0 && !initial0100Raw.isNullOrBlank() && parsedRes !is ElmResponseParseResult.Success) {
                        initial0100Raw.trim()
                    } else {
                        text
                    }
                }

                if (bitmapCmd == "0100") raw0100Response = capturedRaw
                if (bitmapCmd == "0120") raw0120Response = capturedRaw

                when (parsedRes) {
                    is ElmResponseParseResult.Success -> {
                        val decoded = ObdPidDecoder.decodeSupportedPidMaskLines(bitmapCmd, parsedRes.lines)
                        decoded.supportedPidsByEcu.keys.forEach { key ->
                            val cleanKey = key.trim().uppercase()
                            if (cleanKey.isNotBlank()) {
                                discoveredHeaders.add(if (cleanKey == "DEFAULT") "Unheadered (ATH0)" else cleanKey)
                            }
                        }
                        if (!decoded.hasValidMaskFrame) {
                            // Incomplete or non-mask response: never pretend upper PIDs are confirmed unsupported
                            bitmapFailure = "INVALID_RESPONSE"
                            unverifiedRangeStartPid = rangeStartPid + 1
                            break
                        }
                        allSupported.addAll(decoded.supportedCodes)
                        decoded.supportedPidsByEcu.forEach { (ecu, pids) ->
                            perEcuSupported.getOrPut(ecu) { linkedSetOf() }.addAll(pids)
                        }
                        decoded.ecuSourcesByPid.forEach { (pid, src) ->
                            ecuLabelsByPid.getOrPut(pid) { linkedSetOf() }.add(src)
                        }

                        val nextBitmap = BITMAP_CHAIN.getOrNull(index + 1)
                        if (nextBitmap == null || !decoded.supportedCodes.contains(nextBitmap)) {
                            if (bitmapCmd == "0100") {
                                endedAtContinuationZero = true
                            }
                            break
                        }
                    }
                    is ElmResponseParseResult.ElmError -> {
                        bitmapFailure = parsedRes.errorCode
                        unverifiedRangeStartPid = rangeStartPid + 1
                        break
                    }
                    is ElmResponseParseResult.Timeout -> {
                        bitmapFailure = "TIMEOUT"
                        unverifiedRangeStartPid = rangeStartPid + 1
                        break
                    }
                    ElmResponseParseResult.Empty -> {
                        bitmapFailure = "NO DATA"
                        unverifiedRangeStartPid = rangeStartPid + 1
                        break
                    }
                }
            }

            if (raw0120Response.isBlank() && endedAtContinuationZero) {
                raw0120Response = "Not queried (0120 continuation bit = 0 in 0100)"
            }

            val allSources = ecuLabelsByPid.mapValues { (_, labels) -> labels.joinToString(" + ") }
            SupportedMaskDecodeResult(
                supportedCodes = allSupported,
                ecuSourcesByPid = allSources,
                hasValidMaskFrame = allSupported.isNotEmpty(),
                supportedPidsByEcu = perEcuSupported
            ).also {
                if (it.supportedCodes.isNotEmpty() && bitmapFailure == null) {
                    cachedBitmapsBySession[sessionKey] = CachedBitmapDiscovery(
                        maskResult = it,
                        raw0100Response = raw0100Response,
                        raw0120Response = raw0120Response,
                        ecuHeaders = discoveredHeaders.toList()
                    )
                }
            }
        }

        val supported0120To013FPids = maskResult.supportedCodes
            .filter { code ->
                val pidByte = code.takeLast(2).toIntOrNull(16) ?: -1
                pidByte in 0x20..0x3F
            }
            .sorted()

        val isPid2FSupportedByBitmap: Boolean? = when {
            maskResult.supportedCodes.contains(ObdPidRegistry.FUEL_LEVEL.code) -> true
            unverifiedRangeStartPid != null && unverifiedRangeStartPid <= 0x2F -> null
            else -> false
        }

        val supportedCatalog = mutableListOf<ObdPid>()
        val unsupportedCatalog = mutableListOf<ObdPid>()
        val initialRegistry = linkedMapOf<String, SensorReading>()

        ObdPidRegistry.ALL_EXTENSIBLE_PIDS.forEach { pid ->
            if (pid.isManufacturerSpecific) {
                initialRegistry[pid.code] = SensorReading(
                    pid = pid,
                    ecuSource = "OEM ECU (${pid.ecuAddress})",
                    discoveryMethod = "Select/Confirm OEM Profile",
                    availability = SensorAvailability.OEM_DATA_REQUIRED,
                    dataSource = DataSourceType.MANUFACTURER_UDS
                )
            } else {
                val pidNum = pid.code.takeLast(2).toIntOrNull(16) ?: 0
                val isSupported = maskResult.supportedCodes.contains(pid.code)
                val inUnverifiedRange = unverifiedRangeStartPid != null && pidNum >= unverifiedRangeStartPid

                if (isSupported) {
                    supportedCatalog.add(pid)
                } else if (!inUnverifiedRange) {
                    unsupportedCatalog.add(pid)
                }

                val (availability, method) = when {
                    isSupported -> SensorAvailability.NOT_YET_TESTED to "Mode 01 Supported Bitmap"
                    inUnverifiedRange && bitmapFailure != null -> {
                        val failureUpper = bitmapFailure.uppercase()
                        val upperBitmapRange = (unverifiedRangeStartPid ?: 0) >= 0x21
                        when {
                            failureUpper.contains("NO DATA") || (upperBitmapRange && failureUpper.contains("TIMEOUT")) ->
                                SensorAvailability.UNKNOWN_SUPPORT_PENDING_VERIFICATION to "0120 $bitmapFailure — support unknown / pending verification"
                            failureUpper.contains("TIMEOUT") ->
                                SensorAvailability.TIMEOUT to "Bitmap probe timed out — support unverified"
                            else ->
                                ObdPidDecoder.classifyElmError(bitmapFailure) to "Bitmap error ($bitmapFailure)"
                        }
                    }
                    pid.code == ObdPidRegistry.FUEL_LEVEL.code ->
                        SensorAvailability.UNSUPPORTED_BY_ECU to "Not supported by this ECU (manufacturer fuel definition may be required)"
                    else -> SensorAvailability.UNSUPPORTED_BY_ECU to "Absent in ECU Mode 01 Bitmap"
                }

                initialRegistry[pid.code] = SensorReading(
                    pid = pid,
                    ecuSource = maskResult.ecuSourcesByPid[pid.code] ?: "Engine ECU (7E8)",
                    discoveryMethod = method,
                    availability = availability,
                    dataSource = DataSourceType.STANDARD_OBD
                )
            }
        }

        return SmartDiscoveryResult(
            supportedMode01Codes = maskResult.supportedCodes,
            ecuSourcesByPid = maskResult.ecuSourcesByPid,
            discoveredStandardPids = supportedCatalog,
            discoveredOemSensors = emptyList(),
            unsupportedStandardPids = unsupportedCatalog,
            activeCatalogPids = ObdPidRegistry.ALL_EXTENSIBLE_PIDS,
            initialRegistry = initialRegistry,
            bitmapErrorReason = bitmapFailure,
            unverifiedRangeStartPid = unverifiedRangeStartPid,
            supportedPidsByEcu = maskResult.supportedPidsByEcu,
            raw0100Response = raw0100Response,
            raw0120Response = raw0120Response,
            ecuHeaders = discoveredHeaders.toList(),
            supported0120To013FPids = supported0120To013FPids,
            isPid2FSupportedByBitmap = isPid2FSupportedByBitmap
        )
    }

    /**
     * Controlled manual single-shot verification for PID 012F (Fuel Tank Level Input).
     * Never misclassifies NO DATA or TIMEOUT as UNSUPPORTED_BY_ECU, and never fabricates 0%.
     */
    suspend fun verifyFuelLevelManually(
        engine: Elm327Engine,
        timeoutMs: Long = 2800L
    ): ObdPidDecoder.RawPidDiagnosticInfo {
        val parsed = engine.executeCommandParsed(ObdPidRegistry.FUEL_LEVEL.code, timeoutMs)
        return ObdPidDecoder.decodeWithRawDiagnostics(ObdPidRegistry.FUEL_LEVEL, parsed)
    }

    /**
     * Targeted verification for a PID whose support was pending (e.g. NO DATA on an upper bitmap).
     * Never misclassifies NO DATA as definitive UNSUPPORTED_BY_ECU.
     */
    suspend fun verifySinglePidSupport(
        engine: Elm327Engine,
        pid: ObdPid,
        timeoutMs: Long = 2500L
    ): SensorReading {
        val parsed = engine.executeCommandParsed(pid.code, timeoutMs)
        return when (parsed) {
            is ElmResponseParseResult.ElmError -> {
                if (parsed.isNoData) {
                    SensorReading(
                        pid = pid,
                        availability = SensorAvailability.NO_RESPONSE,
                        discoveryMethod = "NO DATA — support pending verification",
                        rawHex = parsed.rawResponse
                    )
                } else {
                    ObdPidDecoder.decode(pid, parsed)
                }
            }
            is ElmResponseParseResult.Timeout -> SensorReading(
                pid = pid,
                availability = SensorAvailability.TIMEOUT,
                discoveryMethod = "Verification Timeout (${parsed.timeoutMs}ms)",
                rawHex = parsed.partialResponse.ifBlank { null }
            )
            ElmResponseParseResult.Empty -> SensorReading(
                pid = pid,
                availability = SensorAvailability.NO_RESPONSE,
                discoveryMethod = "Empty response — pending verification"
            )
            is ElmResponseParseResult.Success -> ObdPidDecoder.decode(pid, parsed)
        }
    }

    /**
     * Layer B: Safely discovers OEM sensors belonging ONLY to the matched OEM profile.
     * - Unverified signals (isDefinitionVerified == false) are registered as DEFINITION_REQUIRED
     *   and NEVER transmitted to the ECU.
     * - Verified SAE Mode 01 mappings (e.g., Sirius D42 EOBD signals) reuse Mode 01 bitmap verification.
     * - CAN UDS 0x22 DIDs are probed only on CAN/UDS buses with hardware addressing support.
     */
    suspend fun discoverLayerBOemSensors(
        engine: Elm327Engine,
        oemProfile: OemManufacturerProfile,
        protocol: DiagnosticProtocol,
        adapterCapabilities: AdapterCapabilities?,
        baseResult: SmartDiscoveryResult,
        timeoutMs: Long = 2000L
    ): SmartDiscoveryResult {
        if (oemProfile.id == ManufacturerProfileDatabase.GENERIC_OBD_PROFILE.id || oemProfile.oemSensors.isEmpty()) {
            return baseResult
        }

        val isCanBus = protocol == DiagnosticProtocol.ISO_15765_4_CAN ||
            protocol == DiagnosticProtocol.UDS_ISO_14229 ||
            protocol == DiagnosticProtocol.ISO_TP

        val updatedMap = baseResult.initialRegistry.toMutableMap()
        val verifiedOemDefs = mutableListOf<OemSensorDefinition>()
        val oemPids = mutableListOf<ObdPid>()

        // Partition unverified definitions out FIRST — never transmit speculative commands
        val (verifiedDefs, unverifiedDefs) = oemProfile.oemSensors.partition { it.isDefinitionVerified }
        unverifiedDefs.forEach { def ->
            val pid = def.toObdPid()
            oemPids.add(pid)
            updatedMap[pid.code] = SensorReading(
                pid = pid,
                ecuSource = def.ecuAddress,
                discoveryMethod = "DEFINITION REQUIRED",
                availability = SensorAvailability.DEFINITION_REQUIRED,
                dataSource = if (protocol == DiagnosticProtocol.KWP2000 || oemProfile.id == ChevroletSiriusD42Profile.PROFILE_ID) {
                    DataSourceType.KWP2000_OEM
                } else {
                    DataSourceType.MANUFACTURER_UDS
                }
            )
        }

        // Handle verified Mode 01 aliases (e.g. Chevrolet Sirius D42 EOBD-confirmed signals) via Layer A bitmap
        val (saeMode01Defs, udsDefs) = verifiedDefs.partition { it.requestService.equals("01", ignoreCase = true) }
        saeMode01Defs.forEach { def ->
            val pidCode = "01${def.pidOrDid.uppercase()}"
            val baseReading = updatedMap[pidCode]
            val pid = ObdPidRegistry.findByCode(pidCode) ?: def.toObdPid()
            if (baseResult.supportedMode01Codes.contains(pidCode)) {
                verifiedOemDefs.add(def)
                if (baseReading != null) {
                    updatedMap[pidCode] = baseReading.copy(
                        discoveryMethod = "${oemProfile.manufacturerName} Verified SAE Mode 01"
                    )
                } else {
                    updatedMap[pidCode] = SensorReading(
                        pid = pid,
                        ecuSource = baseResult.ecuSourcesByPid[pidCode] ?: def.ecuAddress,
                        discoveryMethod = "${oemProfile.manufacturerName} Verified SAE Mode 01",
                        availability = SensorAvailability.NOT_YET_TESTED,
                        dataSource = DataSourceType.STANDARD_OBD
                    )
                }
            }
        }

        if (udsDefs.isEmpty()) {
            val mergedCatalog = (ObdPidRegistry.ALL_EXTENSIBLE_PIDS + oemPids).distinctBy { it.code }
            return baseResult.copy(
                discoveredOemSensors = verifiedOemDefs,
                activeCatalogPids = mergedCatalog,
                initialRegistry = updatedMap
            )
        }

        if (!isCanBus) {
            udsDefs.forEach { def ->
                val pid = def.toObdPid()
                oemPids.add(pid)
                updatedMap[pid.code] = SensorReading(
                    pid = pid,
                    ecuSource = "${def.ecuModule.displayName} (${def.ecuAddress})",
                    discoveryMethod = "Requires CAN/UDS bus (Active: ${protocol.displayName})",
                    availability = SensorAvailability.OEM_DATA_REQUIRED,
                    dataSource = DataSourceType.MANUFACTURER_UDS
                )
            }
            return baseResult.copy(
                discoveredOemSensors = verifiedOemDefs,
                activeCatalogPids = (ObdPidRegistry.ALL_EXTENSIBLE_PIDS + oemPids).distinctBy { it.code },
                initialRegistry = updatedMap
            )
        }

        val canAddress = adapterCapabilities?.supportsMultiEcuAddressing ?: true
        if (!canAddress) {
            udsDefs.forEach { def ->
                val pid = def.toObdPid()
                oemPids.add(pid)
                updatedMap[pid.code] = SensorReading(
                    pid = pid,
                    ecuSource = "${def.ecuModule.displayName} (${def.ecuAddress})",
                    discoveryMethod = "Adapter lacks ATSH/ATCRA CAN addressing",
                    availability = SensorAvailability.ADAPTER_ERROR,
                    dataSource = DataSourceType.MANUFACTURER_UDS
                )
            }
            return baseResult.copy(
                discoveredOemSensors = verifiedOemDefs,
                activeCatalogPids = (ObdPidRegistry.ALL_EXTENSIBLE_PIDS + oemPids).distinctBy { it.code },
                initialRegistry = updatedMap
            )
        }

        engine.setHeadersEnabled(true)
        try {
            for (def in udsDefs) {
                val pid = def.toObdPid()
                oemPids.add(pid)
                val addressed = engine.setTargetEcuAddress(def.ecuAddress, def.rxAddress)
                if (!addressed) {
                    updatedMap[pid.code] = SensorReading(
                        pid = pid,
                        ecuSource = "${def.ecuModule.displayName} (${def.ecuAddress})",
                        discoveryMethod = "ATSH/ATCRA rejected by adapter",
                        availability = SensorAvailability.ADAPTER_ERROR,
                        dataSource = DataSourceType.MANUFACTURER_UDS
                    )
                    continue
                }

                val parsed = engine.executeCommandParsed("${def.requestService}${def.pidOrDid}", timeoutMs = timeoutMs)
                val decoded = ObdPidDecoder.decodeOemUdsSensor(def, parsed)

                if (decoded.availability == SensorAvailability.SUPPORTED) {
                    verifiedOemDefs.add(def)
                }
                updatedMap[pid.code] = decoded
                delay(20L)
            }
        } finally {
            engine.resetDefaultAddressing()
            engine.setHeadersEnabled(false)
        }

        val mergedCatalog = (ObdPidRegistry.ALL_EXTENSIBLE_PIDS + oemPids).distinctBy { it.code }
        return baseResult.copy(
            discoveredOemSensors = verifiedOemDefs,
            activeCatalogPids = mergedCatalog,
            initialRegistry = updatedMap
        )
    }

    fun clearCache() {
        cachedBitmapsBySession.clear()
    }
}
