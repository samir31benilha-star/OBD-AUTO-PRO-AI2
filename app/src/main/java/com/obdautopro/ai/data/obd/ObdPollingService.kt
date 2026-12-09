package com.obdautopro.ai.data.obd

import com.obdautopro.ai.domain.models.DataSourceType
import com.obdautopro.ai.domain.models.FuelLevelDiagnosticSnapshot
import com.obdautopro.ai.domain.models.ObdPid
import com.obdautopro.ai.domain.models.OemSensorDefinition
import com.obdautopro.ai.domain.models.SensorAvailability
import com.obdautopro.ai.domain.models.SensorReading
import com.obdautopro.ai.domain.models.SensorSample
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class ObdPollingService(
    private val scope: CoroutineScope
) {
    private val _readings = MutableStateFlow<Map<String, SensorReading>>(
        ObdPidRegistry.ALL_EXTENSIBLE_PIDS.associate {
            it.code to SensorReading(
                pid = it,
                availability = if (it.isManufacturerSpecific) SensorAvailability.OEM_DATA_REQUIRED else SensorAvailability.NOT_YET_TESTED,
                discoveryMethod = if (it.isManufacturerSpecific) "Select/Confirm OEM Profile" else "Not yet tested",
                dataSource = if (it.isManufacturerSpecific) DataSourceType.MANUFACTURER_UDS else DataSourceType.STANDARD_OBD
            )
        }
    )
    val readings: StateFlow<Map<String, SensorReading>> = _readings.asStateFlow()

    private val _catalogPids = MutableStateFlow<List<ObdPid>>(ObdPidRegistry.ALL_EXTENSIBLE_PIDS)
    val catalogPids: StateFlow<List<ObdPid>> = _catalogPids.asStateFlow()

    private val _isPaused = MutableStateFlow(false)
    val isPaused: StateFlow<Boolean> = _isPaused.asStateFlow()

    private val _fuelDiagnostic = MutableStateFlow(FuelLevelDiagnosticSnapshot())
    val fuelDiagnostic: StateFlow<FuelLevelDiagnosticSnapshot> = _fuelDiagnostic.asStateFlow()

    private val _activeTargetPids = MutableStateFlow<List<ObdPid>>(emptyList())
    val activeTargetPids: StateFlow<List<ObdPid>> = _activeTargetPids.asStateFlow()

    private val _userPriorityPids = MutableStateFlow<List<ObdPid>>(emptyList())

    private var pollingJob: Job? = null
    private val unsupportedPids = mutableSetOf<String>()
    private val runningSums = mutableMapOf<String, Double>()
    private var activeOemDefinitions: Map<String, OemSensorDefinition> = emptyMap()

    fun setPaused(paused: Boolean) {
        _isPaused.value = paused
    }

    fun setPriorityPids(pids: List<ObdPid>) {
        if (pids.isNotEmpty()) {
            _userPriorityPids.value = pids.distinctBy { it.code }
        }
    }

    fun seedRegistry(initialMap: Map<String, SensorReading>) {
        if (initialMap.isNotEmpty()) {
            _readings.value = initialMap
        }
    }

    fun seedSmartDiscovery(
        discovery: SmartDiscoveryResult,
        verifiedOemDefinitions: List<OemSensorDefinition> = discovery.discoveredOemSensors
    ) {
        activeOemDefinitions = verifiedOemDefinitions.associateBy { it.toObdPid().code }
        _catalogPids.value = discovery.activeCatalogPids
        if (discovery.initialRegistry.isNotEmpty()) {
            val merged = _readings.value.toMutableMap()
            discovery.initialRegistry.forEach { (k, v) -> merged[k] = v }
            _readings.value = merged
        }
        unsupportedPids.clear()
        discovery.initialRegistry.values
            .filter { it.availability == SensorAvailability.UNSUPPORTED_BY_ECU }
            .forEach { unsupportedPids.add(it.pid.code) }

        val discoveredTargets = (discovery.discoveredStandardPids + verifiedOemDefinitions.map { it.toObdPid() })
            .distinctBy { it.code }
        if (discoveredTargets.isNotEmpty()) {
            _activeTargetPids.value = discoveredTargets
        }

        val fuelReading = discovery.initialRegistry[ObdPidRegistry.FUEL_LEVEL.code]
        val headerSummary = discovery.ecuHeaders.ifEmpty { listOfNotNull(fuelReading?.ecuSource) }
            .joinToString(", ")
            .ifBlank { "None" }
        _fuelDiagnostic.value = _fuelDiagnostic.value.copy(
            ecuResponseHeader = headerSummary,
            raw0100Response = discovery.raw0100Response.ifBlank { "Not queried" },
            raw0120Response = discovery.raw0120Response.ifBlank { "Not queried" },
            parsed0120To013FPids = discovery.supported0120To013FPids,
            pid2FSupportedByBitmap = discovery.isPid2FSupportedByBitmap,
            availability = fuelReading?.availability ?: SensorAvailability.NOT_YET_TESTED,
            failureReason = when (fuelReading?.availability) {
                SensorAvailability.SUPPORTED, SensorAvailability.NOT_YET_TESTED -> null
                null -> discovery.bitmapErrorReason
                else -> fuelReading.discoveryMethod
            },
            lastUpdatedMs = System.currentTimeMillis()
        )
    }

    /**
     * Controlled manual single-shot query for 012F (Fuel Tank Level Input).
     * Records exact raw response, ECU header, byte A, calculated percentage, and failure reason
     * without adding 012F to continuous polling unless ECU confirms support.
     */
    suspend fun verifyFuelLevelOnce(
        engine: Elm327Engine,
        timeoutMs: Long = 2800L
    ): ObdPidDecoder.RawPidDiagnosticInfo {
        val pid = ObdPidRegistry.FUEL_LEVEL
        val parsed = engine.executeCommandParsed(pid.code, timeoutMs)
        val diag = ObdPidDecoder.decodeWithRawDiagnostics(pid, parsed)
        val reading = diag.reading

        if (reading.availability == SensorAvailability.SUPPORTED && reading.value != null) {
            unsupportedPids.remove(pid.code)
            if (_activeTargetPids.value.none { it.code == pid.code }) {
                _activeTargetPids.value = _activeTargetPids.value + pid
            }
        } else if (reading.availability == SensorAvailability.UNSUPPORTED_BY_ECU) {
            unsupportedPids.add(pid.code)
        }

        updateReading(pid, reading)
        _fuelDiagnostic.value = _fuelDiagnostic.value.copy(
            ecuResponseHeader = diag.ecuHeader.takeIf { it != "None" } ?: _fuelDiagnostic.value.ecuResponseHeader,
            raw012FResponse = diag.rawResponseText,
            parsedByteA012F = diag.byteA,
            calculatedFuelPercent = if (reading.availability == SensorAvailability.SUPPORTED) reading.value else null,
            availability = reading.availability,
            failureReason = if (reading.availability == SensorAvailability.SUPPORTED) null else reading.discoveryMethod,
            lastUpdatedMs = System.currentTimeMillis(),
            isManualVerificationInProgress = false
        )
        return diag
    }

    /**
     * Performs a single clean sweep of all supported discovered PIDs without hammering the bus.
     */
    suspend fun scanAllSupportedOnce(
        engine: Elm327Engine,
        supportedCodes: Set<String>
    ): List<SensorReading> {
        // An empty bitmap result means "no PID support confirmed", not "all PIDs supported".
        // Keep the sweep strictly limited to PIDs positively advertised by the ECU.
        val targets = ObdPidRegistry.ALL_STANDARD_PIDS.filter {
            supportedCodes.contains(it.code)
        }
        val results = mutableListOf<SensorReading>()
        for (pid in targets) {
            val res = engine.executeReadCommandWithRetry(pid.code, timeoutMs = 2200L, maxRetries = 1)
            if (res.isSuccess) {
                val parsed = res.getOrThrow()
                val decoded = if (pid.code == ObdPidRegistry.FUEL_LEVEL.code) {
                    val diag = ObdPidDecoder.decodeWithRawDiagnostics(pid, parsed)
                    recordFuelPollDiagnostics(diag)
                    diag.reading
                } else {
                    ObdPidDecoder.decode(pid, parsed)
                }
                if (decoded.availability == SensorAvailability.UNSUPPORTED_BY_ECU) {
                    unsupportedPids.add(pid.code)
                }
                updateReading(pid, decoded)
                results.add(_readings.value[pid.code] ?: decoded)
            } else {
                val err = res.exceptionOrNull()
                val avail = classifyTransportException(err)
                val failReading = SensorReading(
                    pid = pid,
                    discoveryMethod = "Mode 01 Sweep (${err?.message ?: "Timeout"})",
                    availability = avail
                )
                updateReading(pid, failReading)
                if (pid.code == ObdPidRegistry.FUEL_LEVEL.code) {
                    _fuelDiagnostic.value = _fuelDiagnostic.value.copy(
                        raw012FResponse = err?.message ?: "TIMEOUT",
                        parsedByteA012F = null,
                        calculatedFuelPercent = null,
                        availability = avail,
                        failureReason = failReading.discoveryMethod,
                        lastUpdatedMs = System.currentTimeMillis()
                    )
                }
                results.add(failReading)
            }
            delay(15L)
        }
        return results
    }

    fun startPolling(
        engine: Elm327Engine,
        supportedPidHints: Set<String>,
        refreshIntervalMsProvider: () -> Long,
        onConnectionLost: (Throwable) -> Unit
    ) {
        stopPolling()
        unsupportedPids.clear()
        runningSums.clear()

        val initialMap = _readings.value.toMutableMap()
        ObdPidRegistry.ALL_EXTENSIBLE_PIDS.forEach { pid ->
            if (pid.isManufacturerSpecific) {
                if (initialMap[pid.code] == null) {
                    initialMap[pid.code] = SensorReading(
                        pid = pid,
                        availability = SensorAvailability.OEM_DATA_REQUIRED,
                        discoveryMethod = "OEM Profile Required",
                        dataSource = DataSourceType.MANUFACTURER_UDS
                    )
                }
            } else {
                val existing = initialMap[pid.code]
                val preservedNonUnsupported = existing?.availability in setOf(
                    SensorAvailability.TIMEOUT,
                    SensorAvailability.NO_RESPONSE,
                    SensorAvailability.UNKNOWN_SUPPORT_PENDING_VERIFICATION,
                    SensorAvailability.ADAPTER_ERROR,
                    SensorAvailability.INVALID_RESPONSE,
                    SensorAvailability.DEFINITION_REQUIRED
                )
                // Never treat a failed/empty 0100 bitmap as universal support.
                // Only poll a PID after the ECU has explicitly advertised it.
                val supported = supportedPidHints.contains(pid.code)
                if (!supported && !preservedNonUnsupported) {
                    unsupportedPids.add(pid.code)
                    initialMap[pid.code] = SensorReading(
                        pid = pid,
                        availability = SensorAvailability.UNSUPPORTED_BY_ECU,
                        discoveryMethod = if (pid.code == ObdPidRegistry.FUEL_LEVEL.code) {
                            "Not supported by this ECU (manufacturer fuel definition may be required)"
                        } else {
                            "Absent in ECU Mode 01 Bitmap"
                        },
                        dataSource = DataSourceType.STANDARD_OBD
                    )
                } else if (!supported && preservedNonUnsupported) {
                    // Do NOT overwrite NO DATA / TIMEOUT / pending verification with UNSUPPORTED_BY_ECU,
                    // and do NOT poll an unverified range continuously until manually verified or rediscovered
                    unsupportedPids.add(pid.code)
                } else {
                    initialMap[pid.code] = existing?.copy(
                        availability = if (existing.availability == SensorAvailability.SUPPORTED) {
                            SensorAvailability.SUPPORTED
                        } else {
                            SensorAvailability.NOT_YET_TESTED
                        }
                    ) ?: SensorReading(
                        pid = pid,
                        availability = SensorAvailability.NOT_YET_TESTED,
                        discoveryMethod = if (supportedPidHints.contains(pid.code)) {
                            "Mode 01 Supported Bitmap"
                        } else {
                            "Pending ECU response"
                        },
                        dataSource = DataSourceType.STANDARD_OBD
                    )
                }
            }
        }
        _readings.value = initialMap

        val discoveredSupportedTargets = ObdPidRegistry.ALL_STANDARD_PIDS.filter {
            supportedPidHints.contains(it.code) && !unsupportedPids.contains(it.code)
        }
        _activeTargetPids.value = (discoveredSupportedTargets + activeOemDefinitions.values.map { it.toObdPid() })
            .distinctBy { it.code }

        var rotatingCursor = 0

        pollingJob = scope.launch {
            while (currentCoroutineContext().isActive) {
                if (_isPaused.value) {
                    delay(200L)
                    continue
                }

                val cycleStart = System.currentTimeMillis()
                val allSupportedStd = ObdPidRegistry.ALL_STANDARD_PIDS.filter { pid ->
                    supportedPidHints.contains(pid.code) && !unsupportedPids.contains(pid.code)
                }

                val supportedCodesNow = allSupportedStd.mapTo(mutableSetOf()) { it.code }
                val userPriority = _userPriorityPids.value.filter { !it.isManufacturerSpecific && it.code in supportedCodesNow }
                val fuelIfSupported = if (ObdPidRegistry.FUEL_LEVEL.code in supportedCodesNow) {
                    listOf(ObdPidRegistry.FUEL_LEVEL)
                } else {
                    emptyList()
                }
                val prioritySet = (userPriority + fuelIfSupported).distinctBy { it.code }

                val extraSupported = allSupportedStd.filter { candidate ->
                    prioritySet.none { it.code == candidate.code }
                }

                // Fair sequential scheduler: poll prioritized dashboard + Fuel Level PIDs plus a sequential slice
                // of all remaining discovered supported PIDs so every supported sensor updates over time without truncation.
                val batchSize = 8
                val sequentialSlice = if (extraSupported.isNotEmpty()) {
                    buildList {
                        val count = minOf(batchSize, extraSupported.size)
                        for (i in 0 until count) {
                            add(extraSupported[(rotatingCursor + i) % extraSupported.size])
                        }
                        rotatingCursor = (rotatingCursor + count) % extraSupported.size
                    }
                } else {
                    emptyList()
                }

                val stdPids = (prioritySet + sequentialSlice).distinctBy { it.code }
                val oemPids = (_userPriorityPids.value + _catalogPids.value)
                    .distinctBy { it.code }
                    .filter { it.isManufacturerSpecific && activeOemDefinitions.containsKey(it.code) }

                if (stdPids.isEmpty() && oemPids.isEmpty()) {
                    delay(1000L)
                    continue
                }

                for (pid in stdPids) {
                    if (!currentCoroutineContext().isActive || _isPaused.value) break

                    val result = engine.executeReadCommandWithRetry(pid.code, timeoutMs = 2000L, maxRetries = 1)
                    if (result.isFailure) {
                        val err = result.exceptionOrNull() ?: IllegalStateException("Read failed")
                        if (err is CancellationException) throw err
                        val isTransportFailure = err is IllegalStateException &&
                            err.message?.contains("not connected", ignoreCase = true) == true
                        if (isTransportFailure) {
                            onConnectionLost(err)
                            return@launch
                        }
                        val failAvail = classifyTransportException(err)
                        val failReading = SensorReading(
                            pid = pid,
                            discoveryMethod = "Poll Error: ${err.message ?: "Timeout"}",
                            availability = failAvail
                        )
                        updateReading(pid = pid, newReading = failReading)
                        if (pid.code == ObdPidRegistry.FUEL_LEVEL.code) {
                            _fuelDiagnostic.value = _fuelDiagnostic.value.copy(
                                raw012FResponse = err.message ?: "TIMEOUT",
                                parsedByteA012F = null,
                                calculatedFuelPercent = null,
                                availability = failAvail,
                                failureReason = failReading.discoveryMethod,
                                lastUpdatedMs = System.currentTimeMillis()
                            )
                        }
                        continue
                    }

                    val parsed = result.getOrThrow()
                    val decoded = if (pid.code == ObdPidRegistry.FUEL_LEVEL.code) {
                        val diag = ObdPidDecoder.decodeWithRawDiagnostics(pid, parsed)
                        recordFuelPollDiagnostics(diag)
                        diag.reading
                    } else {
                        ObdPidDecoder.decode(pid, parsed)
                    }
                    if (decoded.availability == SensorAvailability.UNSUPPORTED_BY_ECU) {
                        unsupportedPids.add(pid.code)
                    }
                    updateReading(pid, decoded)
                }

                if (oemPids.isNotEmpty() && currentCoroutineContext().isActive && !_isPaused.value) {
                    val udsOemPids = oemPids.filter { pid ->
                        val def = activeOemDefinitions[pid.code]
                        def != null && def.isDefinitionVerified && !def.requestService.equals("01", ignoreCase = true)
                    }
                    if (udsOemPids.isNotEmpty()) {
                        engine.setHeadersEnabled(true)
                        try {
                            for (pid in udsOemPids) {
                                if (!currentCoroutineContext().isActive || _isPaused.value) break
                                val def = activeOemDefinitions[pid.code] ?: continue
                                if (engine.setTargetEcuAddress(def.ecuAddress, def.rxAddress)) {
                                    val parsed = engine.executeCommandParsed("${def.requestService}${def.pidOrDid}", timeoutMs = 1800L)
                                    val decoded = ObdPidDecoder.decodeOemUdsSensor(def, parsed)
                                    updateReading(pid, decoded)
                                }
                            }
                        } finally {
                            engine.resetDefaultAddressing()
                            engine.setHeadersEnabled(false)
                        }
                    }
                }

                val elapsed = System.currentTimeMillis() - cycleStart
                val targetDelay = (refreshIntervalMsProvider() - elapsed).coerceAtLeast(60L)
                delay(targetDelay)
            }
        }
    }

    fun stopPolling() {
        pollingJob?.cancel()
        pollingJob = null
    }

    fun resetReadings() {
        stopPolling()
        unsupportedPids.clear()
        runningSums.clear()
        activeOemDefinitions = emptyMap()
        _activeTargetPids.value = emptyList()
        _userPriorityPids.value = emptyList()
        _isPaused.value = false
        _fuelDiagnostic.value = FuelLevelDiagnosticSnapshot()
        _catalogPids.value = ObdPidRegistry.ALL_EXTENSIBLE_PIDS
        _readings.value = ObdPidRegistry.ALL_EXTENSIBLE_PIDS.associate {
            it.code to SensorReading(
                pid = it,
                availability = if (it.isManufacturerSpecific) SensorAvailability.OEM_DATA_REQUIRED else SensorAvailability.NOT_YET_TESTED,
                discoveryMethod = if (it.isManufacturerSpecific) "OEM Profile Required" else "Not yet tested",
                dataSource = if (it.isManufacturerSpecific) DataSourceType.MANUFACTURER_UDS else DataSourceType.STANDARD_OBD
            )
        }
    }

    private fun recordFuelPollDiagnostics(diag: ObdPidDecoder.RawPidDiagnosticInfo) {
        val reading = diag.reading
        _fuelDiagnostic.value = _fuelDiagnostic.value.copy(
            ecuResponseHeader = diag.ecuHeader.takeIf { it != "None" } ?: _fuelDiagnostic.value.ecuResponseHeader,
            raw012FResponse = diag.rawResponseText,
            parsedByteA012F = diag.byteA,
            calculatedFuelPercent = if (reading.availability == SensorAvailability.SUPPORTED) reading.value else null,
            availability = reading.availability,
            failureReason = if (reading.availability == SensorAvailability.SUPPORTED) null else reading.discoveryMethod,
            lastUpdatedMs = System.currentTimeMillis()
        )
    }

    private fun classifyTransportException(err: Throwable?): SensorAvailability {
        val msg = err?.message.orEmpty().uppercase()
        return when {
            msg.contains("TIMEOUT") -> SensorAvailability.TIMEOUT
            msg.contains("NOT CONNECTED") || msg.contains("CLOSED") || msg.contains("BROKEN") ->
                SensorAvailability.ADAPTER_ERROR
            else -> SensorAvailability.TIMEOUT
        }
    }

    private fun updateReading(pid: ObdPid, newReading: SensorReading) {
        val currentMap = _readings.value.toMutableMap()
        val previous = currentMap[pid.code]
        val newValue = newReading.value
        val now = System.currentTimeMillis()

        val merged = if (newValue != null && newReading.availability == SensorAvailability.SUPPORTED) {
            val prevMin = previous?.minObserved
            val prevMax = previous?.maxObserved
            val prevCount = previous?.sampleCount ?: 0L
            val newCount = prevCount + 1L
            val newSum = (runningSums[pid.code] ?: 0.0) + newValue
            runningSums[pid.code] = newSum
            val avg = newSum / newCount

            val prevTs = previous?.timestampMs ?: 0L
            val hz = if (prevTs > 0L && now > prevTs && prevCount > 0L) {
                (1000.0 / (now - prevTs).coerceAtLeast(20L)).coerceIn(0.1, 50.0)
            } else {
                0.0
            }

            val updatedHistory = ((previous?.history.orEmpty()) + SensorSample(now, newValue)).takeLast(60)

            newReading.copy(
                minObserved = if (prevMin == null) newValue else minOf(prevMin, newValue),
                maxObserved = if (prevMax == null) newValue else maxOf(prevMax, newValue),
                averageObserved = avg,
                sampleCount = newCount,
                updateFrequencyHz = hz,
                timestampMs = now,
                history = updatedHistory
            )
        } else {
            newReading.copy(
                minObserved = previous?.minObserved,
                maxObserved = previous?.maxObserved,
                averageObserved = previous?.averageObserved,
                sampleCount = previous?.sampleCount ?: 0L,
                history = previous?.history.orEmpty(),
                timestampMs = now
            )
        }
        currentMap[pid.code] = merged
        _readings.value = currentMap
    }
}
