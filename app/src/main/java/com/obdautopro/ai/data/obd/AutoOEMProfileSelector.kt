package com.obdautopro.ai.data.obd

import com.obdautopro.ai.domain.models.DiagnosticProtocol
import com.obdautopro.ai.domain.models.IdentificationConfidence
import com.obdautopro.ai.domain.models.ManufacturerProfile
import com.obdautopro.ai.domain.models.OemManufacturerProfile
import com.obdautopro.ai.domain.models.VehicleProfile

data class OemProfileSelectionOutcome(
    val selectedProfile: OemManufacturerProfile,
    val confidence: IdentificationConfidence,
    val selectionReason: String,
    val isManualOverride: Boolean,
    val requiresManualConfirmation: Boolean,
    val incompatibleNotice: String? = null,
    val confirmationCandidateProfileId: String? = null,
    val confirmationPrompt: String? = null
)

/**
 * Automated Multi-Factor OEM Diagnostic Profile Selector:
 * 1. Explicit manual profile override
 * 2. Multi-factor Chevrolet Sirius D42 verification (ECU ID, HW/SW, Cal ID, VIN, Model, Engine, Protocol)
 *    - Never selects Sirius D42 from Chevrolet brand or KL1 WMI alone
 *    - Requests confirmation if Sirius D42 is plausible but ECU ID/HW/SW is unconfirmed
 * 3. VIN WMI exact match
 * 4. Explicit stored/decoded manufacturer match
 * 5. Calibration / ECU name heuristic match
 * 6. Legacy fallback or safe Generic SAE J1979 OBD-II profile
 */
class AutoOEMProfileSelector {

    fun selectProfile(
        vehicleProfile: VehicleProfile,
        detectedProtocol: DiagnosticProtocol,
        manualOverrideProfileId: String? = null,
        legacyFallbackProfile: ManufacturerProfile = ManufacturerProfile.GENERIC_OBD
    ): OemProfileSelectionOutcome {
        // Step 1: Honor explicit manual override if selected
        if (!manualOverrideProfileId.isNullOrBlank()) {
            val manual = ManufacturerProfileDatabase.findById(manualOverrideProfileId)
            if (manual != null) {
                return verifyProtocolCompatibility(
                    candidate = manual,
                    detectedProtocol = detectedProtocol,
                    confidence = IdentificationConfidence.CONFIRMED,
                    reason = "Manual OEM profile override selected: ${manual.manufacturerName}",
                    isManual = true,
                    requiresManualConfirmation = false
                )
            }
        }

        // Step 2: Evaluate Chevrolet ECU Sirius D42 (EN) using multi-factor criteria (NEVER brand-only)
        val d42Assessment = ChevroletSiriusD42Profile.evaluateMatch(
            vin = vehicleProfile.vin,
            ecuName = vehicleProfile.ecuName,
            hardwareNumber = vehicleProfile.hardwareNumber,
            softwareNumber = vehicleProfile.softwareNumber,
            calibrationIds = vehicleProfile.calibrationIds,
            model = "${vehicleProfile.model} ${vehicleProfile.makeModelYear}",
            engineInfo = "${vehicleProfile.engineInfo} ${vehicleProfile.engineFamily}",
            detectedProtocol = detectedProtocol
        )
        if (d42Assessment.isConfirmedMatch) {
            val d42Profile = ManufacturerProfileDatabase.findById(ChevroletSiriusD42Profile.PROFILE_ID)
                ?: ChevroletSiriusD42Profile.toOemManufacturerProfile()
            return verifyProtocolCompatibility(
                candidate = d42Profile,
                detectedProtocol = detectedProtocol,
                confidence = d42Assessment.confidence,
                reason = d42Assessment.reason,
                isManual = false,
                requiresManualConfirmation = false
            )
        }

        // Step 3: Match by VIN WMI (highest accuracy for verified CAN/ISO platforms)
        if (VinDecoder.isValidVin(vehicleProfile.vin)) {
            val byVin = ManufacturerProfileDatabase.findByVin(vehicleProfile.vin)
            if (byVin != null) {
                val baseOutcome = verifyProtocolCompatibility(
                    candidate = byVin,
                    detectedProtocol = detectedProtocol,
                    confidence = IdentificationConfidence.CONFIRMED,
                    reason = "Matched via VIN WMI (${vehicleProfile.vin.take(3)}) → ${byVin.manufacturerName}",
                    isManual = false,
                    requiresManualConfirmation = d42Assessment.requiresConfirmation
                )
                return if (d42Assessment.requiresConfirmation) {
                    baseOutcome.copy(
                        confirmationCandidateProfileId = ChevroletSiriusD42Profile.PROFILE_ID,
                        confirmationPrompt = d42Assessment.reason
                    )
                } else {
                    baseOutcome
                }
            }
        }

        // Step 4: Match by previously stored non-D42 matchedOemProfileId or decoded manufacturer name
        // (Do not auto-load CHEVROLET_SIRIUS_D42_EN without confirmation or verified multi-factor proof)
        val storedId = vehicleProfile.matchedOemProfileId?.takeIf {
            it != ChevroletSiriusD42Profile.PROFILE_ID || vehicleProfile.isManualOverride
        }
        val byId = ManufacturerProfileDatabase.findById(storedId)
            ?: ManufacturerProfileDatabase.findByManufacturerName(vehicleProfile.manufacturer)
            ?: ManufacturerProfileDatabase.findByManufacturerName(vehicleProfile.make)
        if (byId != null) {
            val baseOutcome = verifyProtocolCompatibility(
                candidate = byId,
                detectedProtocol = detectedProtocol,
                confidence = vehicleProfile.confidence,
                reason = "Matched via vehicle make/ECU fingerprint → ${byId.manufacturerName}",
                isManual = vehicleProfile.isManualOverride,
                requiresManualConfirmation = vehicleProfile.confidence == IdentificationConfidence.UNKNOWN || d42Assessment.requiresConfirmation
            )
            return if (d42Assessment.requiresConfirmation) {
                baseOutcome.copy(
                    confirmationCandidateProfileId = ChevroletSiriusD42Profile.PROFILE_ID,
                    confirmationPrompt = d42Assessment.reason
                )
            } else {
                baseOutcome
            }
        }

        // Step 5: Match via Calibration ID / ECU Name heuristics (only clear OEM strings)
        val fingerprint = (vehicleProfile.ecuName + " " + vehicleProfile.calibrationIds.joinToString(" ")).uppercase()
        val heuristicMatch = when {
            fingerprint.contains("BOSCH") && fingerprint.contains("VAG") -> ManufacturerProfileDatabase.findById("volkswagen")
            fingerprint.contains("DENSO") && fingerprint.contains("TOYOTA") -> ManufacturerProfileDatabase.findById("toyota")
            fingerprint.contains("PSA") || fingerprint.contains("STELLANTIS") -> ManufacturerProfileDatabase.findById("peugeot")
            fingerprint.contains("FOMOCO") || fingerprint.contains("FORD") -> ManufacturerProfileDatabase.findById("ford")
            fingerprint.contains("GM") || fingerprint.contains("DELCO") -> ManufacturerProfileDatabase.findById("chevrolet")
            fingerprint.contains("KEFICO") || fingerprint.contains("HYUNDAI") || fingerprint.contains("KIA") -> ManufacturerProfileDatabase.findById("hyundai")
            else -> null
        }
        if (heuristicMatch != null) {
            return verifyProtocolCompatibility(
                candidate = heuristicMatch,
                detectedProtocol = detectedProtocol,
                confidence = IdentificationConfidence.ESTIMATED,
                reason = "Estimated via ECU calibration string → ${heuristicMatch.manufacturerName}",
                isManual = false,
                requiresManualConfirmation = true,
                confirmationCandidateProfileId = if (d42Assessment.requiresConfirmation) ChevroletSiriusD42Profile.PROFILE_ID else null,
                confirmationPrompt = if (d42Assessment.requiresConfirmation) d42Assessment.reason else null
            )
        }

        // Step 6: Legacy manual profile setting fallback
        if (legacyFallbackProfile != ManufacturerProfile.GENERIC_OBD) {
            val mapped = ManufacturerProfileDatabase.findByLegacyProfile(legacyFallbackProfile)
            return verifyProtocolCompatibility(
                candidate = mapped,
                detectedProtocol = detectedProtocol,
                confidence = IdentificationConfidence.PARTIALLY_IDENTIFIED,
                reason = "Using user setting profile → ${mapped.manufacturerName}",
                isManual = true,
                requiresManualConfirmation = d42Assessment.requiresConfirmation,
                confirmationCandidateProfileId = if (d42Assessment.requiresConfirmation) ChevroletSiriusD42Profile.PROFILE_ID else null,
                confirmationPrompt = if (d42Assessment.requiresConfirmation) d42Assessment.reason else null
            )
        }

        // Step 7: Safe fallback to Generic SAE J1979 OBD-II (with D42 confirmation candidate if uncertain)
        return OemProfileSelectionOutcome(
            selectedProfile = ManufacturerProfileDatabase.GENERIC_OBD_PROFILE,
            confidence = if (d42Assessment.requiresConfirmation) IdentificationConfidence.PARTIALLY_IDENTIFIED else IdentificationConfidence.UNKNOWN,
            selectionReason = if (d42Assessment.requiresConfirmation) {
                d42Assessment.reason
            } else {
                "VIN/ECU confirmation unavailable — using safe Generic SAE J1979 OBD-II profile until vehicle is confirmed."
            },
            isManualOverride = false,
            requiresManualConfirmation = true,
            confirmationCandidateProfileId = if (d42Assessment.requiresConfirmation) ChevroletSiriusD42Profile.PROFILE_ID else null,
            confirmationPrompt = if (d42Assessment.requiresConfirmation) d42Assessment.reason else null
        )
    }

    private fun verifyProtocolCompatibility(
        candidate: OemManufacturerProfile,
        detectedProtocol: DiagnosticProtocol,
        confidence: IdentificationConfidence,
        reason: String,
        isManual: Boolean,
        requiresManualConfirmation: Boolean,
        confirmationCandidateProfileId: String? = null,
        confirmationPrompt: String? = null
    ): OemProfileSelectionOutcome {
        val isLegacyBus = detectedProtocol == DiagnosticProtocol.ISO_9141_2 ||
            detectedProtocol == DiagnosticProtocol.KWP2000
        val isCanOrUdsBus = detectedProtocol == DiagnosticProtocol.ISO_15765_4_CAN ||
            detectedProtocol == DiagnosticProtocol.ISO_TP ||
            detectedProtocol == DiagnosticProtocol.UDS_ISO_14229

        val supportsLegacy = candidate.supportedProtocols.contains(detectedProtocol)
        val supportsCan = candidate.supportedProtocols.any {
            it == DiagnosticProtocol.ISO_15765_4_CAN ||
                it == DiagnosticProtocol.ISO_TP ||
                it == DiagnosticProtocol.UDS_ISO_14229
        }

        if (isLegacyBus && !supportsLegacy && candidate.id != ManufacturerProfileDatabase.GENERIC_OBD_PROFILE.id) {
            return OemProfileSelectionOutcome(
                selectedProfile = candidate.copy(oemSensors = emptyList()),
                confidence = confidence,
                selectionReason = "$reason (legacy bus ${detectedProtocol.displayName}: CAN/UDS DIDs disabled)",
                isManualOverride = isManual,
                requiresManualConfirmation = requiresManualConfirmation,
                incompatibleNotice = "Vehicle is on ${detectedProtocol.displayName}; CAN/UDS enhanced PIDs for ${candidate.manufacturerName} are disabled.",
                confirmationCandidateProfileId = confirmationCandidateProfileId,
                confirmationPrompt = confirmationPrompt
            )
        }

        if (isCanOrUdsBus && !supportsCan && candidate.id != ManufacturerProfileDatabase.GENERIC_OBD_PROFILE.id) {
            return OemProfileSelectionOutcome(
                selectedProfile = candidate.copy(oemSensors = emptyList()),
                confidence = confidence,
                selectionReason = "$reason (active bus ${detectedProtocol.displayName}: KWP2000-only OEM features disabled)",
                isManualOverride = isManual,
                requiresManualConfirmation = requiresManualConfirmation,
                incompatibleNotice = "Active bus is ${detectedProtocol.displayName}; ${candidate.manufacturerName} K-Line KWP2000 addressing is disabled on CAN.",
                confirmationCandidateProfileId = confirmationCandidateProfileId,
                confirmationPrompt = confirmationPrompt
            )
        }

        return OemProfileSelectionOutcome(
            selectedProfile = candidate,
            confidence = confidence,
            selectionReason = reason,
            isManualOverride = isManual,
            requiresManualConfirmation = requiresManualConfirmation,
            confirmationCandidateProfileId = confirmationCandidateProfileId,
            confirmationPrompt = confirmationPrompt
        )
    }
}
