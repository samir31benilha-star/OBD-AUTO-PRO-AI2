package com.obdautopro.ai.data.obd

import com.obdautopro.ai.domain.models.AdapterCapabilities
import com.obdautopro.ai.domain.models.DetectedDtc
import com.obdautopro.ai.domain.models.DiagnosticProtocol
import com.obdautopro.ai.domain.models.DtcStatusType
import com.obdautopro.ai.domain.models.EcuModuleScanResult
import com.obdautopro.ai.domain.models.EcuModuleStatus
import com.obdautopro.ai.domain.models.EcuModuleType
import com.obdautopro.ai.domain.models.OemManufacturerProfile
import com.obdautopro.ai.domain.models.SupportLevel
import com.obdautopro.ai.utils.HexUtils
import kotlinx.coroutines.delay

/**
 * OEM Profile-Aware Full Multi-System ECU Scanner:
 * Safely scans all 12 automotive modules across ISO 15765-4, ISO-TP, UDS (ISO 14229), KWP2000, and ISO 9141-2
 * using verified manufacturer TX/RX addressing (never blind-scanning arbitrary CAN IDs).
 */
class OEMFullSystemScanner {

    suspend fun scanAllModules(
        engine: Elm327Engine,
        protocolString: String,
        oemProfile: OemManufacturerProfile,
        adapterCapabilities: AdapterCapabilities? = null,
        timeoutMs: Long = 2200L,
        onModuleProgress: (EcuModuleScanResult) -> Unit = {}
    ): List<EcuModuleScanResult> {
        val detectedProtocol = detectProtocolEnum(protocolString)
        val isCanBus = detectedProtocol == DiagnosticProtocol.ISO_15765_4_CAN ||
            detectedProtocol == DiagnosticProtocol.ISO_TP ||
            detectedProtocol == DiagnosticProtocol.UDS_ISO_14229

        val profileSupportsCan = oemProfile.id == ManufacturerProfileDatabase.GENERIC_OBD_PROFILE.id ||
            oemProfile.supportedProtocols.any {
                it == DiagnosticProtocol.ISO_15765_4_CAN ||
                    it == DiagnosticProtocol.ISO_TP ||
                    it == DiagnosticProtocol.UDS_ISO_14229
            }

        val results = mutableListOf<EcuModuleScanResult>()

        // Non-CAN buses (KWP2000, ISO 9141-2, UNKNOWN) or KWP2000-only OEM profiles must NEVER execute CAN ATSH/ATCRA/7DF or UDS commands
        if (!isCanBus || !profileSupportsCan) {
            if (detectedProtocol == DiagnosticProtocol.KWP2000) {
                engine.configureKwp2000Session()
            }
            try {
                for (module in EcuModuleType.entries) {
                    val res = if (module == EcuModuleType.ENGINE) {
                        scanStandardObdEngine(engine, detectedProtocol, timeoutMs, oemProfile)
                    } else {
                        val spec = oemProfile.ecuAddressing[module]
                        EcuModuleScanResult(
                            moduleType = module,
                            txAddress = spec?.txId ?: module.defaultTxId,
                            rxAddress = spec?.rxId ?: module.defaultRxId,
                            protocol = if (!profileSupportsCan) DiagnosticProtocol.KWP2000 else detectedProtocol,
                            status = EcuModuleStatus.NOT_ACCESSIBLE,
                            note = if (!profileSupportsCan && isCanBus) {
                                "${oemProfile.manufacturerName} is KWP2000 K-Line only; CAN/UDS multi-ECU addressing skipped."
                            } else {
                                "Multi-ECU CAN/UDS addressing requires ISO 15765-4 CAN; active bus is ${detectedProtocol.displayName}."
                            }
                        )
                    }
                    results.add(res)
                    onModuleProgress(res)
                }
            } finally {
                if (detectedProtocol == DiagnosticProtocol.KWP2000) {
                    engine.resetBusTiming()
                }
            }
            return results
        }

        val supportsMultiAddressing = adapterCapabilities?.supportsMultiEcuAddressing ?: true
        if (!supportsMultiAddressing) {
            for (module in EcuModuleType.entries) {
                val spec = oemProfile.ecuAddressing[module]
                val tx = spec?.txId ?: module.defaultTxId
                val rx = spec?.rxId ?: module.defaultRxId
                val res = if (module == EcuModuleType.ENGINE) {
                    scanStandardObdEngine(engine, detectedProtocol, timeoutMs, oemProfile)
                } else {
                    EcuModuleScanResult(
                        moduleType = module,
                        txAddress = tx,
                        rxAddress = rx,
                        protocol = detectedProtocol,
                        status = EcuModuleStatus.NOT_ACCESSIBLE,
                        note = "Adapter hardware rejected ATSH/ATCRA addressing — cannot safely address $tx/$rx."
                    )
                }
                results.add(res)
                onModuleProgress(res)
            }
            return results
        }

        engine.setHeadersEnabled(true)
        try {
            for (module in EcuModuleType.entries) {
                val spec = oemProfile.ecuAddressing[module]
                val tx = spec?.txId ?: module.defaultTxId
                val rx = spec?.rxId ?: module.defaultRxId
                val targetProtocol = spec?.protocol ?: if (oemProfile.id == ManufacturerProfileDatabase.GENERIC_OBD_PROFILE.id) {
                    DiagnosticProtocol.ISO_15765_4_CAN
                } else {
                    DiagnosticProtocol.UDS_ISO_14229
                }

                if (spec?.supportLevel == SupportLevel.UNAVAILABLE ||
                    targetProtocol == DiagnosticProtocol.KWP2000 ||
                    targetProtocol == DiagnosticProtocol.ISO_9141_2
                ) {
                    val res = EcuModuleScanResult(
                        moduleType = module,
                        txAddress = tx,
                        rxAddress = rx,
                        protocol = targetProtocol,
                        status = EcuModuleStatus.NOT_ACCESSIBLE,
                        note = spec?.notes?.ifBlank { null }
                            ?: "Marked unavailable for CAN/UDS scan on ${oemProfile.manufacturerName}."
                    )
                    results.add(res)
                    onModuleProgress(res)
                    continue
                }

                val res = scanCanModule(
                    engine = engine,
                    module = module,
                    txAddress = tx,
                    rxAddress = rx,
                    protocol = targetProtocol,
                    oemProfile = oemProfile,
                    timeoutMs = timeoutMs
                )
                results.add(res)
                onModuleProgress(res)
                delay(25L)
            }
        } finally {
            engine.resetDefaultAddressing()
            engine.setHeadersEnabled(false)
        }

        return results
    }

    private suspend fun scanStandardObdEngine(
        engine: Elm327Engine,
        protocol: DiagnosticProtocol,
        timeoutMs: Long,
        oemProfile: OemManufacturerProfile
    ): EcuModuleScanResult {
        val isKwpBus = protocol == DiagnosticProtocol.KWP2000
        val isD42OnKwp = isKwpBus && oemProfile.id == ChevroletSiriusD42Profile.PROFILE_ID

        val kwpId = if (isD42OnKwp) {
            ChevroletSiriusD42Profile.readKwpEcuIdentification(engine)
        } else {
            null
        }
        val ecuIdentifierText = listOfNotNull(
            kwpId?.ecuSystemName,
            kwpId?.calibrationId?.takeIf { it != kwpId.ecuSystemName }
        ).joinToString(" / ").ifBlank { null }

        val res03 = engine.executeCommand("03", timeoutMs = timeoutMs).getOrNull()
        val mode03Dtcs = if (res03 is ElmResponseParseResult.Success) {
            DtcDecoder.decodeObdDtcResponse(
                lines = res03.lines,
                expectedResponseServiceByte = 0x43,
                statusType = DtcStatusType.STORED
            ).map { dtc -> dtc.copy(info = DtcDatabase.lookup(dtc.code, oemProfile)) }
        } else {
            null
        }

        // Read-only KWP2000 Service 0x18 ONLY when active protocol is genuinely ISO 14230-4 KWP2000
        val kwp18Dtcs = if (isKwpBus && (mode03Dtcs == null || isD42OnKwp)) {
            val res18 = engine.executeCommand("1800FF00", timeoutMs = timeoutMs).getOrNull()
            if (res18 is ElmResponseParseResult.Success && !HexUtils.normalizeHex(res18.cleanedPayload).contains("7F18")) {
                ChevroletSiriusD42Profile.decodeKwp18Dtcs(res18.lines, oemProfile)
            } else {
                emptyList()
            }
        } else {
            emptyList()
        }

        val combinedDtcs = ((mode03Dtcs.orEmpty()) + kwp18Dtcs).distinctBy { it.code }
        if (mode03Dtcs != null || kwp18Dtcs.isNotEmpty()) {
            val method = when {
                kwp18Dtcs.isNotEmpty() && mode03Dtcs != null -> "SAE J1979 Mode 03 + KWP2000 0x18"
                kwp18Dtcs.isNotEmpty() -> "KWP2000 0x18 ReadDTCByStatus"
                else -> "SAE J1979 Mode 03"
            }
            return EcuModuleScanResult(
                moduleType = EcuModuleType.ENGINE,
                txAddress = if (isKwpBus) "0x11" else "OBD",
                rxAddress = if (isKwpBus) "0xF1" else "ECU",
                protocol = protocol,
                status = EcuModuleStatus.FOUND_AND_SCANNED,
                ecuIdentifier = ecuIdentifierText,
                dtcsFound = combinedDtcs,
                note = "Scanned via $method (${oemProfile.manufacturerName})",
                isStandardObd = kwp18Dtcs.isEmpty()
            )
        }

        return when (res03) {
            is ElmResponseParseResult.ElmError -> EcuModuleScanResult(
                moduleType = EcuModuleType.ENGINE,
                txAddress = if (isKwpBus) "0x11" else "OBD",
                rxAddress = if (isKwpBus) "0xF1" else "ECU",
                protocol = protocol,
                status = EcuModuleStatus.NO_RESPONSE,
                ecuIdentifier = ecuIdentifierText,
                note = "ELM response: ${res03.errorCode}",
                isStandardObd = true
            )
            else -> EcuModuleScanResult(
                moduleType = EcuModuleType.ENGINE,
                txAddress = if (isKwpBus) "0x11" else "OBD",
                rxAddress = if (isKwpBus) "0xF1" else "ECU",
                protocol = protocol,
                status = EcuModuleStatus.SCAN_FAILED,
                ecuIdentifier = ecuIdentifierText,
                note = if (isKwpBus) {
                    "Timeout querying Engine OBD Mode 03 / KWP 0x18"
                } else {
                    "Timeout querying Engine OBD Mode 03"
                },
                isStandardObd = true
            )
        }
    }

    private suspend fun scanCanModule(
        engine: Elm327Engine,
        module: EcuModuleType,
        txAddress: String,
        rxAddress: String,
        protocol: DiagnosticProtocol,
        oemProfile: OemManufacturerProfile,
        timeoutMs: Long
    ): EcuModuleScanResult {
        val addressed = engine.setTargetEcuAddress(txAddress, rxAddress)
        if (!addressed) {
            return EcuModuleScanResult(
                moduleType = module,
                txAddress = txAddress,
                rxAddress = rxAddress,
                protocol = protocol,
                status = EcuModuleStatus.SCAN_FAILED,
                note = "Adapter failed to configure CAN filter ($txAddress / $rxAddress)."
            )
        }

        // Read-only UDS Default Session (10 01)
        val pingRes = engine.executeCommand("1001", timeoutMs = timeoutMs)
        if (pingRes.isFailure) {
            return EcuModuleScanResult(
                moduleType = module,
                txAddress = txAddress,
                rxAddress = rxAddress,
                protocol = protocol,
                status = EcuModuleStatus.SCAN_FAILED,
                note = "Transport error: ${pingRes.exceptionOrNull()?.message}"
            )
        }

        when (val parsedPing = pingRes.getOrThrow()) {
            ElmResponseParseResult.Empty -> {
                return EcuModuleScanResult(
                    moduleType = module,
                    txAddress = txAddress,
                    rxAddress = rxAddress,
                    protocol = protocol,
                    status = EcuModuleStatus.NO_RESPONSE,
                    note = "Module not equipped or asleep (${oemProfile.manufacturerName} $txAddress/$rxAddress)."
                )
            }
            is ElmResponseParseResult.Timeout -> {
                return EcuModuleScanResult(
                    moduleType = module,
                    txAddress = txAddress,
                    rxAddress = rxAddress,
                    protocol = protocol,
                    status = EcuModuleStatus.SCAN_FAILED,
                    note = "Module probe timed out after ${parsedPing.timeoutMs}ms ($txAddress/$rxAddress)."
                )
            }
            is ElmResponseParseResult.ElmError -> {
                if (module == EcuModuleType.ENGINE || module == EcuModuleType.TRANSMISSION) {
                    val obdRes = engine.executeCommand("03", timeoutMs = timeoutMs).getOrNull()
                    if (obdRes is ElmResponseParseResult.Success) {
                        val dtcs = DtcDecoder.decodeObdDtcResponse(
                            lines = obdRes.lines,
                            expectedResponseServiceByte = 0x43,
                            statusType = DtcStatusType.STORED
                        ).map { it.copy(info = DtcDatabase.lookup(it.code, oemProfile)) }
                        return EcuModuleScanResult(
                            moduleType = module,
                            txAddress = txAddress,
                            rxAddress = rxAddress,
                            protocol = DiagnosticProtocol.ISO_15765_4_CAN,
                            status = EcuModuleStatus.FOUND_AND_SCANNED,
                            dtcsFound = dtcs,
                            note = "Responded to SAE J1979 Mode 03 (${dtcs.size} stored DTCs).",
                            isStandardObd = true
                        )
                    }
                }
                return EcuModuleScanResult(
                    moduleType = module,
                    txAddress = txAddress,
                    rxAddress = rxAddress,
                    protocol = protocol,
                    status = EcuModuleStatus.NO_RESPONSE,
                    note = "Bus response: ${parsedPing.errorCode}"
                )
            }
            is ElmResponseParseResult.Success -> {
                val ecuHardwareId = tryReadEcuIdentifier(engine)
                val norm = HexUtils.normalizeHex(parsedPing.cleanedPayload)
                if (norm.contains("7F10")) {
                    val nrc = norm.substringAfter("7F10").take(2)
                    val dtcList = tryReadUdsDtcs(engine, module, oemProfile, timeoutMs)
                    return if (dtcList != null) {
                        EcuModuleScanResult(
                            moduleType = module,
                            txAddress = txAddress,
                            rxAddress = rxAddress,
                            protocol = protocol,
                            status = EcuModuleStatus.FOUND_AND_SCANNED,
                            ecuIdentifier = ecuHardwareId,
                            dtcsFound = dtcList,
                            note = "UDS module active (Session NRC $nrc); DTC read succeeded."
                        )
                    } else {
                        EcuModuleScanResult(
                            moduleType = module,
                            txAddress = txAddress,
                            rxAddress = rxAddress,
                            protocol = protocol,
                            status = if (nrc == "33" || nrc == "22") EcuModuleStatus.NOT_ACCESSIBLE else EcuModuleStatus.FOUND_UNSUPPORTED,
                            ecuIdentifier = ecuHardwareId,
                            note = "Module present (UDS NRC 0x$nrc) — read-only service restricted."
                        )
                    }
                }

                val udsDtcs = tryReadUdsDtcs(engine, module, oemProfile, timeoutMs)
                if (udsDtcs != null) {
                    return EcuModuleScanResult(
                        moduleType = module,
                        txAddress = txAddress,
                        rxAddress = rxAddress,
                        protocol = protocol,
                        status = EcuModuleStatus.FOUND_AND_SCANNED,
                        ecuIdentifier = ecuHardwareId,
                        dtcsFound = udsDtcs,
                        note = "Scanned via ${oemProfile.manufacturerName} UDS 19 02 (${udsDtcs.size} DTCs)"
                    )
                }

                if (module == EcuModuleType.ENGINE || module == EcuModuleType.TRANSMISSION) {
                    val obdRes = engine.executeCommand("03", timeoutMs = timeoutMs).getOrNull()
                    if (obdRes is ElmResponseParseResult.Success) {
                        val dtcs = DtcDecoder.decodeObdDtcResponse(
                            lines = obdRes.lines,
                            expectedResponseServiceByte = 0x43,
                            statusType = DtcStatusType.STORED
                        ).map { it.copy(info = DtcDatabase.lookup(it.code, oemProfile)) }
                        return EcuModuleScanResult(
                            moduleType = module,
                            txAddress = txAddress,
                            rxAddress = rxAddress,
                            protocol = DiagnosticProtocol.ISO_15765_4_CAN,
                            status = EcuModuleStatus.FOUND_AND_SCANNED,
                            ecuIdentifier = ecuHardwareId,
                            dtcsFound = dtcs,
                            note = "Scanned via Mode 03 fallback (${dtcs.size} stored DTCs).",
                            isStandardObd = true
                        )
                    }
                }

                return EcuModuleScanResult(
                    moduleType = module,
                    txAddress = txAddress,
                    rxAddress = rxAddress,
                    protocol = protocol,
                    status = EcuModuleStatus.FOUND_UNSUPPORTED,
                    ecuIdentifier = ecuHardwareId,
                    note = "ECU responded to session ping, but UDS 0x19 DTC service is unsupported."
                )
            }
        }
    }

    private suspend fun tryReadEcuIdentifier(engine: Elm327Engine): String? {
        val res = engine.executeCommand("22F187", timeoutMs = 1200L).getOrNull()
        if (res !is ElmResponseParseResult.Success) return null
        val frames = IsoTpAssembler.assemble(res.lines)
        for (frame in frames) {
            val idx = findSubsequence(frame.dataBytes, listOf(0x62, 0xF1, 0x87))
            if (idx >= 0) {
                val txt = IsoTpAssembler.extractAscii(frame.dataBytes, idx + 3)
                if (txt.isNotBlank()) return txt
            }
        }
        return null
    }

    private suspend fun tryReadUdsDtcs(
        engine: Elm327Engine,
        module: EcuModuleType,
        oemProfile: OemManufacturerProfile,
        timeoutMs: Long
    ): List<DetectedDtc>? {
        val dtcRes = engine.executeCommand("19028F", timeoutMs = timeoutMs).getOrNull() ?: return null
        if (dtcRes !is ElmResponseParseResult.Success) return null
        val norm = HexUtils.normalizeHex(dtcRes.cleanedPayload)
        if (norm.contains("7F19")) return null
        if (!norm.contains("5902")) return null
        return DtcDecoder.decodeUds1902Response(dtcRes.lines, module.displayName)
            .map { it.copy(info = DtcDatabase.lookup(it.code, oemProfile)) }
    }

    fun detectProtocolEnum(protocolString: String): DiagnosticProtocol {
        val p = protocolString.uppercase()
        return when {
            p.contains("9141") -> DiagnosticProtocol.ISO_9141_2
            p.contains("14230") || p.contains("KWP") -> DiagnosticProtocol.KWP2000
            p.contains("14229") || p.contains("UDS") -> DiagnosticProtocol.UDS_ISO_14229
            p.contains("15765") || p.contains("CAN") -> DiagnosticProtocol.ISO_15765_4_CAN
            else -> DiagnosticProtocol.UNKNOWN
        }
    }

    private fun findSubsequence(bytes: List<Int>, pattern: List<Int>): Int {
        if (pattern.isEmpty() || bytes.size < pattern.size) return -1
        for (i in 0..(bytes.size - pattern.size)) {
            if (bytes.subList(i, i + pattern.size) == pattern) return i
        }
        return -1
    }
}
