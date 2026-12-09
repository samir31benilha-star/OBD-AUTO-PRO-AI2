package com.obdautopro.ai.data.obd

import com.obdautopro.ai.domain.models.IdentificationConfidence
import com.obdautopro.ai.domain.models.VehicleProfile

data class UniversalIdentificationResult(
    val profile: VehicleProfile,
    val supportedMode09Pids: Set<String>,
    val respondingEcuAddresses: Set<String>,
    val requiresManualVehicleInput: Boolean,
    val rawEcuResponses: Map<String, String>
)

/**
 * Universal Vehicle Identification Engine:
 * - Queries Mode 09 PIDs 00, 02 (VIN), 04 (Calibration IDs), 0A (ECU Name)
 * - Falls back to UDS 22 F190 (VIN) & 22 F18C (ECU serial/hardware) on CAN if Mode 09 unavailable
 * - Queries read-only KWP2000 0x1A ECU Identification on KWP2000/ISO-9141 buses (e.g. Sirius D42)
 * - Queries Fuel Type (Mode 01 PID 51)
 * - Decodes bitmaps & fuel codes cleanly on exact byte boundaries via IsoTpAssembler
 */
class UniversalVehicleIdentificationEngine {

    suspend fun identifyVehicle(
        engine: Elm327Engine,
        protocolName: String,
        supportedMode01Pids: Set<String>,
        existingProfile: VehicleProfile
    ): UniversalIdentificationResult {
        val rawResponses = linkedMapOf<String, String>()
        val respondingEcus = linkedSetOf<String>()
        val protoUpper = protocolName.uppercase()
        val isCanBus = protoUpper.contains("15765") || protoUpper.contains("CAN")
        val isKwpOrIso9141 = protoUpper.contains("14230") || protoUpper.contains("KWP") || protoUpper.contains("9141")

        // 1. Mode 09 Bitmap (0900)
        val mode09Res = engine.executeCommand("0900", timeoutMs = 3000L).getOrNull()
        val supportedMode09 = if (mode09Res is ElmResponseParseResult.Success) {
            rawResponses["0900"] = mode09Res.cleanedPayload
            IsoTpAssembler.assemble(mode09Res.lines).forEach { respondingEcus.add(it.ecuAddress) }
            decodeMode09Bitmask(mode09Res.lines)
        } else {
            emptySet()
        }

        // 2. VIN via Mode 09 PID 02
        var retrievedVin = ""
        if (supportedMode09.isEmpty() || supportedMode09.contains("0902")) {
            val vinRes = engine.executeCommand("0902", timeoutMs = 4500L).getOrNull()
            if (vinRes is ElmResponseParseResult.Success) {
                rawResponses["0902"] = vinRes.cleanedPayload
                retrievedVin = extractVinFromMode09(vinRes.lines)
            }
        }

        // 2b. UDS 22 F190 fallback if Mode 09 VIN was unavailable on CAN
        if (retrievedVin.isBlank() && isCanBus) {
            val udsVinRes = engine.executeCommand("22F190", timeoutMs = 2500L).getOrNull()
            if (udsVinRes is ElmResponseParseResult.Success) {
                rawResponses["22F190"] = udsVinRes.cleanedPayload
                val candidate = extractAsciiUdsRecord(udsVinRes.lines, 0xF1, 0x90)
                    .filter { it.isLetterOrDigit() }
                    .uppercase()
                if (VinDecoder.isValidVin(candidate.take(17))) {
                    retrievedVin = candidate.take(17)
                }
            }
        }

        // 3. Calibration IDs (Mode 09 PID 04)
        val calibrationIds = mutableListOf<String>()
        if (supportedMode09.isEmpty() || supportedMode09.contains("0904")) {
            val calRes = engine.executeCommand("0904", timeoutMs = 3500L).getOrNull()
            if (calRes is ElmResponseParseResult.Success) {
                rawResponses["0904"] = calRes.cleanedPayload
                calibrationIds.addAll(extractAsciiRecords(calRes.lines, headerPrefix = listOf(0x49, 0x04)))
            }
        }

        // 4. ECU Name (Mode 09 PID 0A)
        var ecuName = if (supportedMode09.isEmpty() || supportedMode09.contains("090A")) {
            val ecuRes = engine.executeCommand("090A", timeoutMs = 3500L).getOrNull()
            if (ecuRes is ElmResponseParseResult.Success) {
                rawResponses["090A"] = ecuRes.cleanedPayload
                extractAsciiRecords(ecuRes.lines, headerPrefix = listOf(0x49, 0x0A))
                    .firstOrNull() ?: "Not identified"
            } else {
                "Not identified"
            }
        } else {
            "Not identified"
        }

        var hardwareNumber = existingProfile.hardwareNumber
        var softwareNumber = existingProfile.softwareNumber

        // 4b. UDS 22 F18C / F187 hardware tag fallback on CAN
        if (ecuName == "Not identified" && isCanBus) {
            val udsHw = engine.executeCommand("22F18C", timeoutMs = 2000L).getOrNull()
            if (udsHw is ElmResponseParseResult.Success) {
                val hw = extractAsciiUdsRecord(udsHw.lines, 0xF1, 0x8C)
                if (hw.isNotBlank()) {
                    ecuName = hw
                    hardwareNumber = hw
                }
            }
        }

        // 4c. Read-only KWP2000 0x1A ECU identification fallback on KWP2000/ISO-9141-2 buses
        if (isKwpOrIso9141 && (retrievedVin.isBlank() || ecuName == "Not identified" || calibrationIds.isEmpty())) {
            val kwpId = ChevroletSiriusD42Profile.readKwpEcuIdentification(engine)
            rawResponses.putAll(kwpId.rawRecords)
            if (retrievedVin.isBlank() && !kwpId.vin.isNullOrBlank()) {
                retrievedVin = kwpId.vin
            }
            if (ecuName == "Not identified" && !kwpId.ecuSystemName.isNullOrBlank()) {
                ecuName = kwpId.ecuSystemName
            }
            if (!kwpId.ecuHardwareNumber.isNullOrBlank()) {
                hardwareNumber = kwpId.ecuHardwareNumber
            }
            if (!kwpId.ecuSoftwareNumber.isNullOrBlank()) {
                softwareNumber = kwpId.ecuSoftwareNumber
            }
            if (!kwpId.calibrationId.isNullOrBlank() && !calibrationIds.contains(kwpId.calibrationId)) {
                calibrationIds.add(kwpId.calibrationId)
            }
        }

        // 5. Fuel Type (Mode 01 PID 51)
        val fuelType = if (supportedMode01Pids.contains("0151")) {
            val fuelRes = engine.executeCommand("0151", timeoutMs = 2500L).getOrNull()
            if (fuelRes is ElmResponseParseResult.Success) {
                rawResponses["0151"] = fuelRes.cleanedPayload
                parseFuelType(fuelRes.lines)
            } else {
                "Not identified"
            }
        } else {
            "Not identified"
        }

        val decodedVin = if (retrievedVin.isNotBlank()) VinDecoder.decode(retrievedVin) else null
        val validVin = decodedVin != null && decodedVin.isValid

        val confidence = when {
            validVin && decodedVin?.manufacturer?.startsWith("Manufacturer (") == false && calibrationIds.isNotEmpty() ->
                IdentificationConfidence.CONFIRMED
            validVin && decodedVin?.manufacturer?.startsWith("Manufacturer (") == false ->
                IdentificationConfidence.CONFIRMED
            validVin ->
                IdentificationConfidence.PARTIALLY_IDENTIFIED
            ecuName != "Not identified" || calibrationIds.isNotEmpty() || hardwareNumber != "Not identified" ->
                IdentificationConfidence.ESTIMATED
            existingProfile.isManualOverride && existingProfile.manufacturer != "Not identified" ->
                IdentificationConfidence.PARTIALLY_IDENTIFIED
            else -> IdentificationConfidence.UNKNOWN
        }

        val requiresManual = !validVin &&
            (!existingProfile.isManualOverride || existingProfile.manufacturer == "Not identified")

        val matchedOem = when {
            validVin -> ManufacturerProfileDatabase.findByVin(decodedVin!!.vin)
                ?: ManufacturerProfileDatabase.findByManufacturerName(decodedVin.manufacturer)
            existingProfile.matchedOemProfileId != null ->
                ManufacturerProfileDatabase.findById(existingProfile.matchedOemProfileId)
            else -> null
        }

        val profile = if (validVin) {
            val make = decodedVin!!.make
            val model = decodedVin.modelHint
            val label = listOfNotNull(
                decodedVin.modelYear.takeIf { it != "Not identified" },
                make,
                model.takeIf { it != "Not identified" }
            ).joinToString(" ").ifBlank { make }

            VehicleProfile(
                id = decodedVin.vin,
                name = label,
                vin = decodedVin.vin,
                manufacturer = decodedVin.manufacturer,
                make = make,
                model = model,
                modelYear = decodedVin.modelYear,
                makeModelYear = label,
                engineFamily = if (fuelType != "Not identified") "$fuelType Powertrain" else "Not identified",
                engineInfo = if (ecuName != "Not identified") ecuName else "Standard OBD-II Powertrain",
                fuelType = fuelType,
                vehiclePlatform = decodedVin.platformHint,
                calibrationIds = calibrationIds,
                ecuName = ecuName,
                hardwareNumber = hardwareNumber,
                softwareNumber = softwareNumber,
                protocolName = protocolName,
                confidence = confidence,
                matchedOemProfileId = matchedOem?.id,
                isManualOverride = false,
                lastIdentifiedMs = System.currentTimeMillis()
            )
        } else {
            existingProfile.copy(
                vin = retrievedVin.ifBlank { existingProfile.vin },
                ecuName = if (ecuName != "Not identified") ecuName else existingProfile.ecuName,
                hardwareNumber = hardwareNumber,
                softwareNumber = softwareNumber,
                calibrationIds = calibrationIds.ifEmpty { existingProfile.calibrationIds },
                fuelType = if (fuelType != "Not identified") fuelType else existingProfile.fuelType,
                protocolName = protocolName,
                confidence = confidence,
                matchedOemProfileId = matchedOem?.id ?: existingProfile.matchedOemProfileId,
                lastIdentifiedMs = System.currentTimeMillis()
            )
        }

        return UniversalIdentificationResult(
            profile = profile,
            supportedMode09Pids = supportedMode09,
            respondingEcuAddresses = respondingEcus,
            requiresManualVehicleInput = requiresManual,
            rawEcuResponses = rawResponses
        )
    }

    fun extractVinFromMode09(lines: List<String>): String {
        val frames = IsoTpAssembler.assemble(lines)
        for (frame in frames) {
            if (!frame.isComplete) continue
            val bytes = frame.dataBytes
            val headerIndex = findSubsequence(bytes, listOf(0x49, 0x02))
            if (headerIndex >= 0) {
                val offset = if (bytes.getOrNull(headerIndex + 2) in 0x01..0x05) {
                    headerIndex + 3
                } else {
                    headerIndex + 2
                }
                val candidate = IsoTpAssembler.extractAscii(bytes, offset)
                    .filter { it.isLetterOrDigit() }
                    .uppercase()
                if (candidate.length >= 17) return candidate.take(17)
                if (candidate.isNotEmpty()) return candidate
            }
        }
        return ""
    }

    private fun extractAsciiUdsRecord(lines: List<String>, didHi: Int, didLo: Int): String {
        val frames = IsoTpAssembler.assemble(lines)
        for (frame in frames) {
            if (!frame.isComplete) continue
            val idx = findSubsequence(frame.dataBytes, listOf(0x62, didHi, didLo))
            if (idx >= 0) {
                val text = IsoTpAssembler.extractAscii(frame.dataBytes, idx + 3)
                if (text.isNotBlank()) return text
            }
        }
        return ""
    }

    private fun extractAsciiRecords(lines: List<String>, headerPrefix: List<Int>): List<String> {
        val frames = IsoTpAssembler.assemble(lines)
        val out = mutableListOf<String>()
        for (frame in frames) {
            if (!frame.isComplete) continue
            val idx = findSubsequence(frame.dataBytes, headerPrefix)
            if (idx >= 0) {
                val skip = if (frame.dataBytes.getOrNull(idx + 2) in 0x01..0x10) idx + 3 else idx + 2
                val text = IsoTpAssembler.extractAscii(frame.dataBytes, skip)
                if (text.isNotBlank()) out.add(text)
            }
        }
        return out
    }

    private fun decodeMode09Bitmask(lines: List<String>): Set<String> {
        val frames = IsoTpAssembler.assemble(lines)
        val supported = mutableSetOf<String>()
        for (frame in frames) {
            if (!frame.isComplete) continue
            val bytes = frame.dataBytes
            val idx = findSubsequence(bytes, listOf(0x49, 0x00))
            if (idx < 0) continue
            val after = bytes.drop(idx + 2)
            // SAE J1979 Mode 09 00 on CAN includes NODI count byte (01..05) before 4 mask bytes; K-Line omits NODI
            val maskBytes = when {
                after.size >= 5 && after[0] in 0x01..0x05 -> after.subList(1, 5)
                after.size >= 4 -> after.subList(0, 4)
                else -> continue
            }
            for (byteIndex in 0 until 4) {
                val b = maskBytes[byteIndex]
                for (bit in 0 until 8) {
                    if ((b and (1 shl (7 - bit))) != 0) {
                        val pidNum = (byteIndex * 8) + bit + 1
                        supported.add(String.format("09%02X", pidNum))
                    }
                }
            }
        }
        return supported
    }

    private fun parseFuelType(lines: List<String>): String {
        val frames = IsoTpAssembler.assemble(lines)
        for (frame in frames) {
            if (!frame.isComplete) continue
            val idx = findSubsequence(frame.dataBytes, listOf(0x41, 0x51))
            if (idx >= 0 && idx + 2 < frame.dataBytes.size) {
                return ObdPidDecoder.decodeFuelTypeCode(frame.dataBytes[idx + 2])
            }
        }
        return "Not identified"
    }

    private fun findSubsequence(bytes: List<Int>, pattern: List<Int>): Int {
        if (pattern.isEmpty() || bytes.size < pattern.size) return -1
        for (i in 0..(bytes.size - pattern.size)) {
            if (bytes.subList(i, i + pattern.size) == pattern) return i
        }
        return -1
    }
}
