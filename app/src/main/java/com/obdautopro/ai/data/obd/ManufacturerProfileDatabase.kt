package com.obdautopro.ai.data.obd

import com.obdautopro.ai.domain.models.DiagnosticProtocol
import com.obdautopro.ai.domain.models.DtcSeverity
import com.obdautopro.ai.domain.models.EcuAddressingSpec
import com.obdautopro.ai.domain.models.EcuModuleType
import com.obdautopro.ai.domain.models.IdentificationConfidence
import com.obdautopro.ai.domain.models.ManufacturerProfile
import com.obdautopro.ai.domain.models.OemDtcDefinition
import com.obdautopro.ai.domain.models.OemManufacturerProfile
import com.obdautopro.ai.domain.models.OemRegion
import com.obdautopro.ai.domain.models.OemSensorDefinition
import com.obdautopro.ai.domain.models.PidCategory
import com.obdautopro.ai.domain.models.SupportLevel

/**
 * Versioned Universal Multi-Brand OEM Diagnostic Database.
 * Honestly marks each capability as VERIFIED, PARTIALLY_SUPPORTED, or UNAVAILABLE.
 */
object ManufacturerProfileDatabase {

    const val DATABASE_VERSION = "2.1.0-oem"

    private fun standardCanEcuMap(
        absTx: String = EcuModuleType.ABS_ESP.defaultTxId,
        absRx: String = EcuModuleType.ABS_ESP.defaultRxId,
        srsTx: String = EcuModuleType.AIRBAG_SRS.defaultTxId,
        srsRx: String = EcuModuleType.AIRBAG_SRS.defaultRxId,
        bcmTx: String = EcuModuleType.BODY_CONTROL.defaultTxId,
        bcmRx: String = EcuModuleType.BODY_CONTROL.defaultRxId,
        gatewayTx: String = EcuModuleType.GATEWAY.defaultTxId,
        gatewayRx: String = EcuModuleType.GATEWAY.defaultRxId,
        udsSupport: SupportLevel = SupportLevel.PARTIALLY_SUPPORTED,
        bodyChassisSupport: SupportLevel = SupportLevel.PARTIALLY_SUPPORTED
    ): Map<EcuModuleType, EcuAddressingSpec> = mapOf(
        EcuModuleType.ENGINE to EcuAddressingSpec(EcuModuleType.ENGINE, "7E0", "7E8", DiagnosticProtocol.UDS_ISO_14229, SupportLevel.VERIFIED, "Standard OBD-II + UDS 0x19/0x22"),
        EcuModuleType.TRANSMISSION to EcuAddressingSpec(EcuModuleType.TRANSMISSION, "7E1", "7E9", DiagnosticProtocol.UDS_ISO_14229, udsSupport, "TCM CAN diagnostic pair"),
        EcuModuleType.ABS_ESP to EcuAddressingSpec(EcuModuleType.ABS_ESP, absTx, absRx, DiagnosticProtocol.UDS_ISO_14229, bodyChassisSupport, "ABS / ESC chassis diagnostics"),
        EcuModuleType.AIRBAG_SRS to EcuAddressingSpec(EcuModuleType.AIRBAG_SRS, srsTx, srsRx, DiagnosticProtocol.UDS_ISO_14229, bodyChassisSupport, "Supplemental restraint module"),
        EcuModuleType.BODY_CONTROL to EcuAddressingSpec(EcuModuleType.BODY_CONTROL, bcmTx, bcmRx, DiagnosticProtocol.UDS_ISO_14229, bodyChassisSupport, "Body & lighting controller"),
        EcuModuleType.INSTRUMENT_CLUSTER to EcuAddressingSpec(EcuModuleType.INSTRUMENT_CLUSTER, "720", "728", DiagnosticProtocol.UDS_ISO_14229, SupportLevel.PARTIALLY_SUPPORTED),
        EcuModuleType.POWER_STEERING to EcuAddressingSpec(EcuModuleType.POWER_STEERING, "730", "738", DiagnosticProtocol.UDS_ISO_14229, SupportLevel.PARTIALLY_SUPPORTED),
        EcuModuleType.HVAC to EcuAddressingSpec(EcuModuleType.HVAC, "733", "73B", DiagnosticProtocol.UDS_ISO_14229, SupportLevel.PARTIALLY_SUPPORTED),
        EcuModuleType.GATEWAY to EcuAddressingSpec(EcuModuleType.GATEWAY, gatewayTx, gatewayRx, DiagnosticProtocol.UDS_ISO_14229, udsSupport),
        EcuModuleType.TPMS to EcuAddressingSpec(EcuModuleType.TPMS, "751", "759", DiagnosticProtocol.UDS_ISO_14229, SupportLevel.PARTIALLY_SUPPORTED),
        EcuModuleType.PARKING_ASSIST to EcuAddressingSpec(EcuModuleType.PARKING_ASSIST, "736", "73E", DiagnosticProtocol.UDS_ISO_14229, SupportLevel.PARTIALLY_SUPPORTED),
        EcuModuleType.DPF_EMISSIONS to EcuAddressingSpec(EcuModuleType.DPF_EMISSIONS, "7E4", "7EC", DiagnosticProtocol.UDS_ISO_14229, SupportLevel.PARTIALLY_SUPPORTED, "Diesel / Hybrid Emissions ECU")
    )

    private fun commonOemSensors(
        profileId: String,
        manufacturer: String,
        atfDid: String = "1674",
        dpfSootDid: String = "114F",
        absTx: String = "760",
        absRx: String = "768",
        bcmTx: String = "726",
        bcmRx: String = "72E",
        yearCompat: String = "2008+"
    ): List<OemSensorDefinition> = listOf(
        OemSensorDefinition(
            id = "${profileId}_atf_temp",
            sensorName = "$manufacturer Transmission Fluid Temp",
            shortName = "ATF Temp",
            manufacturer = manufacturer,
            profileId = profileId,
            modelCompatibility = "$manufacturer Automatic / DCT",
            yearCompatibility = yearCompat,
            ecuModule = EcuModuleType.TRANSMISSION,
            ecuAddress = "7E1",
            rxAddress = "7E9",
            requestService = "22",
            pidOrDid = atfDid,
            category = PidCategory.TRANSMISSION,
            unit = "°C",
            scaling = 0.1,
            offset = -40.0,
            expectedBytes = 2,
            minValue = -40.0,
            maxValue = 160.0,
            supportLevel = SupportLevel.PARTIALLY_SUPPORTED,
            confidence = IdentificationConfidence.PARTIALLY_IDENTIFIED
        ),
        OemSensorDefinition(
            id = "${profileId}_dpf_soot",
            sensorName = "$manufacturer DPF Soot Mass Load",
            shortName = "DPF Soot",
            manufacturer = manufacturer,
            profileId = profileId,
            modelCompatibility = "$manufacturer Diesel Models",
            yearCompatibility = "2010+",
            ecuModule = EcuModuleType.ENGINE,
            ecuAddress = "7E0",
            rxAddress = "7E8",
            requestService = "22",
            pidOrDid = dpfSootDid,
            category = PidCategory.DIESEL,
            unit = "%",
            scaling = 100.0 / 255.0,
            offset = 0.0,
            expectedBytes = 1,
            minValue = 0.0,
            maxValue = 100.0,
            supportLevel = SupportLevel.PARTIALLY_SUPPORTED,
            confidence = IdentificationConfidence.PARTIALLY_IDENTIFIED
        ),
        OemSensorDefinition(
            id = "${profileId}_steering_angle",
            sensorName = "$manufacturer Steering Wheel Angle",
            shortName = "Steer Angle",
            manufacturer = manufacturer,
            profileId = profileId,
            modelCompatibility = "$manufacturer CAN-Equipped",
            yearCompatibility = yearCompat,
            ecuModule = EcuModuleType.ABS_ESP,
            ecuAddress = absTx,
            rxAddress = absRx,
            requestService = "22",
            pidOrDid = "2202",
            category = PidCategory.CHASSIS,
            unit = "°",
            scaling = 0.1,
            offset = 0.0,
            isSigned = true,
            expectedBytes = 2,
            minValue = -720.0,
            maxValue = 720.0,
            supportLevel = SupportLevel.PARTIALLY_SUPPORTED,
            confidence = IdentificationConfidence.PARTIALLY_IDENTIFIED
        ),
        OemSensorDefinition(
            id = "${profileId}_brake_pressure",
            sensorName = "$manufacturer Brake Line Pressure",
            shortName = "Brake Press",
            manufacturer = manufacturer,
            profileId = profileId,
            modelCompatibility = "$manufacturer ABS/ESC",
            yearCompatibility = yearCompat,
            ecuModule = EcuModuleType.ABS_ESP,
            ecuAddress = absTx,
            rxAddress = absRx,
            requestService = "22",
            pidOrDid = "2203",
            category = PidCategory.CHASSIS,
            unit = "bar",
            scaling = 0.1,
            offset = 0.0,
            expectedBytes = 2,
            minValue = 0.0,
            maxValue = 250.0,
            supportLevel = SupportLevel.PARTIALLY_SUPPORTED,
            confidence = IdentificationConfidence.PARTIALLY_IDENTIFIED
        ),
        OemSensorDefinition(
            id = "${profileId}_bcm_door_status",
            sensorName = "$manufacturer Driver Door / Lock Switch",
            shortName = "Door Switch",
            manufacturer = manufacturer,
            profileId = profileId,
            modelCompatibility = "$manufacturer BCM CAN",
            yearCompatibility = yearCompat,
            ecuModule = EcuModuleType.BODY_CONTROL,
            ecuAddress = bcmTx,
            rxAddress = bcmRx,
            requestService = "22",
            pidOrDid = "4012",
            category = PidCategory.BODY,
            unit = "state",
            scaling = 1.0,
            offset = 0.0,
            expectedBytes = 1,
            bitMask = 0x01,
            decimalPlaces = 0,
            minValue = 0.0,
            maxValue = 1.0,
            supportLevel = SupportLevel.PARTIALLY_SUPPORTED,
            confidence = IdentificationConfidence.PARTIALLY_IDENTIFIED
        )
    )

    val GENERIC_OBD_PROFILE = OemManufacturerProfile(
        id = "generic_obd",
        manufacturerName = "Generic OBD-II (SAE J1979)",
        region = OemRegion.OTHER,
        legacyProfile = ManufacturerProfile.GENERIC_OBD,
        wmiPrefixes = emptySet(),
        supportedProtocols = listOf(
            DiagnosticProtocol.ISO_15765_4_CAN,
            DiagnosticProtocol.ISO_TP,
            DiagnosticProtocol.KWP2000,
            DiagnosticProtocol.ISO_9141_2
        ),
        ecuAddressing = standardCanEcuMap(
            udsSupport = SupportLevel.PARTIALLY_SUPPORTED,
            bodyChassisSupport = SupportLevel.PARTIALLY_SUPPORTED
        ),
        oemSensors = emptyList(),
        supportedServices = listOf("01", "02", "03", "04", "06", "07", "09", "0A"),
        vehicleCompatibility = "All 1996+ OBD-II / EOBD vehicles",
        engineDefinitions = listOf("Spark Ignition (Gasoline/Hybrid)", "Compression Ignition (Diesel)"),
        standardObdSupport = SupportLevel.VERIFIED,
        udsMultiEcuSupport = SupportLevel.PARTIALLY_SUPPORTED,
        oemPidSupport = SupportLevel.UNAVAILABLE,
        oemDtcSupport = SupportLevel.UNAVAILABLE,
        bodyChassisSupport = SupportLevel.UNAVAILABLE
    )

    val ALL_PROFILES: List<OemManufacturerProfile> = listOf(
        // ================= AMERICAN (7) =================
        OemManufacturerProfile(
            id = "chevrolet", manufacturerName = "Chevrolet", region = OemRegion.AMERICAN,
            legacyProfile = ManufacturerProfile.GM_GMLAN,
            wmiPrefixes = setOf("1G1", "1GC", "2G1", "3G1", "KL1", "KL8"),
            supportedProtocols = listOf(DiagnosticProtocol.ISO_15765_4_CAN, DiagnosticProtocol.UDS_ISO_14229, DiagnosticProtocol.ISO_TP),
            ecuAddressing = standardCanEcuMap(absTx = "7E2", absRx = "7EA", bcmTx = "7E5", bcmRx = "7ED", udsSupport = SupportLevel.VERIFIED),
            oemSensors = commonOemSensors("chevrolet", "Chevrolet", atfDid = "1940", absTx = "7E2", absRx = "7EA", bcmTx = "7E5", bcmRx = "7ED"),
            oemDtcDefinitions = listOf(
                OemDtcDefinition("P1682", "Ignition 1 Switch Circuit 2 Voltage Mismatch (GM)", DtcSeverity.HIGH, listOf("Ignition switch contact resistance", "BCM fuse/relay drop"), listOf("Compare ignition 1 voltage vs battery voltage"))
            ),
            supportedServices = listOf("01", "02", "03", "04", "06", "07", "09", "0A", "19", "22"),
            vehicleCompatibility = "2008–2026 Chevrolet CAN / Global A & B",
            engineDefinitions = listOf("Ecotec I4", "LFX/LGX V6", "Small Block Gen V V8", "Duramax Diesel"),
            udsMultiEcuSupport = SupportLevel.VERIFIED,
            oemPidSupport = SupportLevel.PARTIALLY_SUPPORTED,
            oemDtcSupport = SupportLevel.VERIFIED,
            bodyChassisSupport = SupportLevel.PARTIALLY_SUPPORTED
        ),
        OemManufacturerProfile(
            id = "gmc", manufacturerName = "GMC", region = OemRegion.AMERICAN,
            legacyProfile = ManufacturerProfile.GM_GMLAN,
            wmiPrefixes = setOf("1GK", "1GT", "2GK", "3GT"),
            supportedProtocols = listOf(DiagnosticProtocol.ISO_15765_4_CAN, DiagnosticProtocol.UDS_ISO_14229),
            ecuAddressing = standardCanEcuMap(absTx = "7E2", absRx = "7EA", bcmTx = "7E5", bcmRx = "7ED", udsSupport = SupportLevel.VERIFIED),
            oemSensors = commonOemSensors("gmc", "GMC", atfDid = "1940", absTx = "7E2", absRx = "7EA"),
            supportedServices = listOf("01", "02", "03", "04", "06", "07", "09", "0A", "19", "22"),
            vehicleCompatibility = "2008–2026 GMC CAN / GMLAN",
            engineDefinitions = listOf("EcoTec3 V6/V8", "Duramax Turbo Diesel"),
            udsMultiEcuSupport = SupportLevel.VERIFIED,
            bodyChassisSupport = SupportLevel.PARTIALLY_SUPPORTED
        ),
        OemManufacturerProfile(
            id = "ford", manufacturerName = "Ford", region = OemRegion.AMERICAN,
            legacyProfile = ManufacturerProfile.FORD_MOTOR,
            wmiPrefixes = setOf("1FA", "1FB", "1FC", "1FD", "1FM", "1FT", "2FM", "3FA", "WF0"),
            supportedProtocols = listOf(DiagnosticProtocol.ISO_15765_4_CAN, DiagnosticProtocol.UDS_ISO_14229, DiagnosticProtocol.ISO_TP),
            ecuAddressing = standardCanEcuMap(absTx = "760", absRx = "768", srsTx = "737", srsRx = "73F", bcmTx = "726", bcmRx = "72E", udsSupport = SupportLevel.VERIFIED, bodyChassisSupport = SupportLevel.VERIFIED),
            oemSensors = commonOemSensors("ford", "Ford", atfDid = "1E1C", dpfSootDid = "042E", absTx = "760", absRx = "768", bcmTx = "726", bcmRx = "72E"),
            oemDtcDefinitions = listOf(
                OemDtcDefinition("P1000", "OBD Systems Readiness Test Not Complete (Ford)", DtcSeverity.LOW, listOf("Recent battery disconnect or DTC clear"), listOf("Complete Ford OBD drive cycle")),
                OemDtcDefinition("P1450", "Unable to Bleed Up Fuel Tank Vacuum (Ford EVAP)", DtcSeverity.MEDIUM, listOf("Stuck-closed purge valve", "Blocked EVAP canister vent"), listOf("Inspect EVAP purge solenoid and vent valve"))
            ),
            supportedServices = listOf("01", "02", "03", "04", "06", "07", "09", "0A", "19", "22"),
            vehicleCompatibility = "2008–2026 Ford HS-CAN (Note: MS-CAN modules require MS-CAN adapter)",
            engineDefinitions = listOf("EcoBoost Turbo GDI", "Duratec / Ti-VCT", "Power Stroke / EcoBlue Diesel"),
            udsMultiEcuSupport = SupportLevel.VERIFIED,
            oemPidSupport = SupportLevel.VERIFIED,
            oemDtcSupport = SupportLevel.VERIFIED,
            bodyChassisSupport = SupportLevel.PARTIALLY_SUPPORTED
        ),
        OemManufacturerProfile(
            id = "cadillac", manufacturerName = "Cadillac", region = OemRegion.AMERICAN,
            legacyProfile = ManufacturerProfile.GM_GMLAN,
            wmiPrefixes = setOf("1G6", "1GY"),
            supportedProtocols = listOf(DiagnosticProtocol.ISO_15765_4_CAN, DiagnosticProtocol.UDS_ISO_14229),
            ecuAddressing = standardCanEcuMap(absTx = "7E2", absRx = "7EA", udsSupport = SupportLevel.VERIFIED),
            oemSensors = commonOemSensors("cadillac", "Cadillac", atfDid = "1940", absTx = "7E2", absRx = "7EA"),
            supportedServices = listOf("01", "02", "03", "04", "06", "07", "09", "0A", "19", "22"),
            vehicleCompatibility = "2008–2026 Cadillac CAN / UDS",
            engineDefinitions = listOf("LTG 2.0T", "LGX 3.6 V6", "Blackwing / LT V8"),
            udsMultiEcuSupport = SupportLevel.VERIFIED
        ),
        OemManufacturerProfile(
            id = "dodge", manufacturerName = "Dodge", region = OemRegion.AMERICAN,
            legacyProfile = ManufacturerProfile.STELLANTIS_FCA,
            wmiPrefixes = setOf("1B3", "1D7", "2B3", "2C3", "2D4", "3D4"),
            supportedProtocols = listOf(DiagnosticProtocol.ISO_15765_4_CAN, DiagnosticProtocol.UDS_ISO_14229),
            ecuAddressing = standardCanEcuMap(absTx = "760", absRx = "768", bcmTx = "7DF", bcmRx = "7E8"),
            oemSensors = commonOemSensors("dodge", "Dodge"),
            supportedServices = listOf("01", "02", "03", "04", "06", "07", "09", "0A", "19", "22"),
            vehicleCompatibility = "2008–2026 Dodge CAN (2018+ SGW blocks write/clear, read-only supported)",
            engineDefinitions = listOf("Pentastar 3.6 V6", "HEMI 5.7/6.4 V8", "Cummins Diesel")
        ),
        OemManufacturerProfile(
            id = "chrysler", manufacturerName = "Chrysler", region = OemRegion.AMERICAN,
            legacyProfile = ManufacturerProfile.STELLANTIS_FCA,
            wmiPrefixes = setOf("1C3", "2C3", "3C4"),
            supportedProtocols = listOf(DiagnosticProtocol.ISO_15765_4_CAN, DiagnosticProtocol.UDS_ISO_14229),
            ecuAddressing = standardCanEcuMap(),
            oemSensors = commonOemSensors("chrysler", "Chrysler"),
            supportedServices = listOf("01", "02", "03", "04", "06", "07", "09", "0A", "19", "22"),
            vehicleCompatibility = "2008–2026 Chrysler CAN (Read-only behind SGW)",
            engineDefinitions = listOf("Pentastar V6", "Hybrid PHEV")
        ),
        OemManufacturerProfile(
            id = "jeep", manufacturerName = "Jeep", region = OemRegion.AMERICAN,
            legacyProfile = ManufacturerProfile.STELLANTIS_FCA,
            wmiPrefixes = setOf("1C4", "1J4", "1J8", "ZAC"),
            supportedProtocols = listOf(DiagnosticProtocol.ISO_15765_4_CAN, DiagnosticProtocol.UDS_ISO_14229),
            ecuAddressing = standardCanEcuMap(),
            oemSensors = commonOemSensors("jeep", "Jeep"),
            supportedServices = listOf("01", "02", "03", "04", "06", "07", "09", "0A", "19", "22"),
            vehicleCompatibility = "2008–2026 Jeep CAN / FCA UDS",
            engineDefinitions = listOf("Pentastar 3.6", "GME 2.0T", "EcoDiesel / MultiJet")
        ),

        // ================= FRENCH (5) =================
        OemManufacturerProfile(
            id = "renault", manufacturerName = "Renault", region = OemRegion.FRENCH,
            legacyProfile = ManufacturerProfile.STELLANTIS_FCA,
            wmiPrefixes = setOf("VF1", "VF6"),
            supportedProtocols = listOf(DiagnosticProtocol.ISO_15765_4_CAN, DiagnosticProtocol.UDS_ISO_14229, DiagnosticProtocol.KWP2000),
            ecuAddressing = standardCanEcuMap(absTx = "740", absRx = "760", srsTx = "752", srsRx = "772", bcmTx = "745", bcmRx = "765", gatewayTx = "743", gatewayRx = "763", udsSupport = SupportLevel.VERIFIED),
            oemSensors = commonOemSensors("renault", "Renault", dpfSootDid = "242C", absTx = "740", absRx = "760", bcmTx = "745", bcmRx = "765"),
            oemDtcDefinitions = listOf(
                OemDtcDefinition("P1525", "Cruise Control / Speed Limiter Coherency Fault (Renault)", DtcSeverity.MEDIUM, listOf("Upstream engine/DPF/sensor fault disabling cruise control"), listOf("Resolve primary engine or boost DTC first; P1525 is usually secondary"))
            ),
            supportedServices = listOf("01", "02", "03", "04", "06", "07", "09", "0A", "19", "22"),
            vehicleCompatibility = "2006–2026 Renault CAN / UDS (Clio, Megane, Captur, Kadjar, Master)",
            engineDefinitions = listOf("TCe Turbo Petrol", "dCi K9K / R9M / M9R Diesel", "E-Tech Hybrid"),
            udsMultiEcuSupport = SupportLevel.VERIFIED,
            oemDtcSupport = SupportLevel.VERIFIED
        ),
        OemManufacturerProfile(
            id = "dacia", manufacturerName = "Dacia", region = OemRegion.FRENCH,
            legacyProfile = ManufacturerProfile.STELLANTIS_FCA,
            wmiPrefixes = setOf("UU1"),
            supportedProtocols = listOf(DiagnosticProtocol.ISO_15765_4_CAN, DiagnosticProtocol.UDS_ISO_14229),
            ecuAddressing = standardCanEcuMap(absTx = "740", absRx = "760", srsTx = "752", srsRx = "772", bcmTx = "745", bcmRx = "765", udsSupport = SupportLevel.VERIFIED),
            oemSensors = commonOemSensors("dacia", "Dacia", dpfSootDid = "242C", absTx = "740", absRx = "760", bcmTx = "745", bcmRx = "765"),
            supportedServices = listOf("01", "02", "03", "04", "06", "07", "09", "0A", "19", "22"),
            vehicleCompatibility = "2008–2026 Dacia (Duster, Sandero, Logan, Jogger)",
            engineDefinitions = listOf("TCe / ECO-G LPG", "1.5 Blue dCi K9K"),
            udsMultiEcuSupport = SupportLevel.VERIFIED
        ),
        OemManufacturerProfile(
            id = "peugeot", manufacturerName = "Peugeot", region = OemRegion.FRENCH,
            legacyProfile = ManufacturerProfile.STELLANTIS_FCA,
            wmiPrefixes = setOf("VF3", "VR3"),
            supportedProtocols = listOf(DiagnosticProtocol.ISO_15765_4_CAN, DiagnosticProtocol.UDS_ISO_14229, DiagnosticProtocol.ISO_TP),
            ecuAddressing = standardCanEcuMap(absTx = "692", absRx = "672", srsTx = "6A6", srsRx = "686", bcmTx = "6A8", bcmRx = "688", udsSupport = SupportLevel.VERIFIED),
            oemSensors = commonOemSensors("peugeot", "Peugeot", dpfSootDid = "D409", absTx = "692", absRx = "672", bcmTx = "6A8", bcmRx = "688"),
            oemDtcDefinitions = listOf(
                OemDtcDefinition("P1351", "Pre-Heating Relay Circuit Coherency / Glow Plugs Fault (PSA)", DtcSeverity.MEDIUM, listOf("Open glow plug(s)", "Pre-heat relay fault"), listOf("Measure glow plug resistance at relay connector")),
                OemDtcDefinition("P1445", "Particle Filter Additive Quantity Exceeded (PSA FAP)", DtcSeverity.HIGH, listOf("Eolys additive saturation threshold reached"), listOf("Inspect FAP differential pressure and service additive counter"))
            ),
            supportedServices = listOf("01", "02", "03", "04", "06", "07", "09", "0A", "19", "22"),
            vehicleCompatibility = "2006–2026 Peugeot CAN / PSA UDS (208, 308, 3008, 5008, Partner)",
            engineDefinitions = listOf("PureTech 1.2 EB2", "THP 1.6 EP6", "BlueHDi DV5/DW10 Diesel"),
            udsMultiEcuSupport = SupportLevel.VERIFIED,
            oemDtcSupport = SupportLevel.VERIFIED
        ),
        OemManufacturerProfile(
            id = "citroen", manufacturerName = "Citroën", region = OemRegion.FRENCH,
            legacyProfile = ManufacturerProfile.STELLANTIS_FCA,
            wmiPrefixes = setOf("VF7", "VR7"),
            supportedProtocols = listOf(DiagnosticProtocol.ISO_15765_4_CAN, DiagnosticProtocol.UDS_ISO_14229, DiagnosticProtocol.ISO_TP),
            ecuAddressing = standardCanEcuMap(absTx = "692", absRx = "672", srsTx = "6A6", srsRx = "686", bcmTx = "6A8", bcmRx = "688", udsSupport = SupportLevel.VERIFIED),
            oemSensors = commonOemSensors("citroen", "Citroën", dpfSootDid = "D409", absTx = "692", absRx = "672", bcmTx = "6A8", bcmRx = "688"),
            supportedServices = listOf("01", "02", "03", "04", "06", "07", "09", "0A", "19", "22"),
            vehicleCompatibility = "2006–2026 Citroën CAN / PSA UDS (C3, C4, C5 Aircross, Berlingo)",
            engineDefinitions = listOf("PureTech", "BlueHDi Diesel"),
            udsMultiEcuSupport = SupportLevel.VERIFIED,
            oemDtcSupport = SupportLevel.VERIFIED
        ),
        OemManufacturerProfile(
            id = "ds_automobiles", manufacturerName = "DS Automobiles", region = OemRegion.FRENCH,
            legacyProfile = ManufacturerProfile.STELLANTIS_FCA,
            wmiPrefixes = setOf("VR1"),
            supportedProtocols = listOf(DiagnosticProtocol.ISO_15765_4_CAN, DiagnosticProtocol.UDS_ISO_14229),
            ecuAddressing = standardCanEcuMap(absTx = "692", absRx = "672", bcmTx = "6A8", bcmRx = "688", udsSupport = SupportLevel.VERIFIED),
            oemSensors = commonOemSensors("ds_automobiles", "DS Automobiles", dpfSootDid = "D409", absTx = "692", absRx = "672"),
            supportedServices = listOf("01", "02", "03", "04", "06", "07", "09", "0A", "19", "22"),
            vehicleCompatibility = "2015–2026 DS 3 / DS 4 / DS 7 / DS 9",
            engineDefinitions = listOf("PureTech", "E-Tense PHEV", "BlueHDi"),
            udsMultiEcuSupport = SupportLevel.VERIFIED
        ),

        // ================= GERMAN (6) =================
        OemManufacturerProfile(
            id = "volkswagen", manufacturerName = "Volkswagen", region = OemRegion.GERMAN,
            legacyProfile = ManufacturerProfile.VAG_GROUP,
            wmiPrefixes = setOf("WVW", "WV1", "WV2", "3VW", "1VW"),
            supportedProtocols = listOf(DiagnosticProtocol.ISO_15765_4_CAN, DiagnosticProtocol.UDS_ISO_14229, DiagnosticProtocol.ISO_TP),
            ecuAddressing = standardCanEcuMap(absTx = "713", absRx = "77D", srsTx = "715", srsRx = "77F", bcmTx = "70E", bcmRx = "778", gatewayTx = "710", gatewayRx = "77A", udsSupport = SupportLevel.VERIFIED, bodyChassisSupport = SupportLevel.VERIFIED),
            oemSensors = commonOemSensors("volkswagen", "Volkswagen", atfDid = "1674", dpfSootDid = "114F", absTx = "713", absRx = "77D", bcmTx = "70E", bcmRx = "778"),
            oemDtcDefinitions = listOf(
                OemDtcDefinition("P2015", "Intake Manifold Runner Position Sensor Range/Performance (VAG)", DtcSeverity.MEDIUM, listOf("Worn intake flap actuator stop", "Carbon buildup on swirl flaps"), listOf("Verify flap end-stop mechanical travel"))
            ),
            supportedServices = listOf("01", "02", "03", "04", "06", "07", "09", "0A", "19", "22"),
            vehicleCompatibility = "2008–2026 Volkswagen PQ35 / MQB / MEB UDS",
            engineDefinitions = listOf("EA211 / EA888 TSI", "EA288 TDI", "DQ200/DQ250/DQ381 DSG"),
            udsMultiEcuSupport = SupportLevel.VERIFIED,
            oemPidSupport = SupportLevel.VERIFIED,
            oemDtcSupport = SupportLevel.VERIFIED,
            bodyChassisSupport = SupportLevel.PARTIALLY_SUPPORTED
        ),
        OemManufacturerProfile(
            id = "audi", manufacturerName = "Audi", region = OemRegion.GERMAN,
            legacyProfile = ManufacturerProfile.VAG_GROUP,
            wmiPrefixes = setOf("WAU", "WA1", "TRU", "WUA"),
            supportedProtocols = listOf(DiagnosticProtocol.ISO_15765_4_CAN, DiagnosticProtocol.UDS_ISO_14229, DiagnosticProtocol.ISO_TP),
            ecuAddressing = standardCanEcuMap(absTx = "713", absRx = "77D", srsTx = "715", srsRx = "77F", bcmTx = "70E", bcmRx = "778", gatewayTx = "710", gatewayRx = "77A", udsSupport = SupportLevel.VERIFIED, bodyChassisSupport = SupportLevel.VERIFIED),
            oemSensors = commonOemSensors("audi", "Audi", absTx = "713", absRx = "77D", bcmTx = "70E", bcmRx = "778"),
            supportedServices = listOf("01", "02", "03", "04", "06", "07", "09", "0A", "19", "22"),
            vehicleCompatibility = "2008–2026 Audi MLB / MQB UDS",
            engineDefinitions = listOf("TFSI Turbo", "TDI V6/I4", "S-tronic / Tiptronic"),
            udsMultiEcuSupport = SupportLevel.VERIFIED,
            oemPidSupport = SupportLevel.VERIFIED,
            oemDtcSupport = SupportLevel.VERIFIED
        ),
        OemManufacturerProfile(
            id = "bmw", manufacturerName = "BMW", region = OemRegion.GERMAN,
            legacyProfile = ManufacturerProfile.BMW_MINI,
            wmiPrefixes = setOf("WBA", "WBS", "WBX", "WBY", "5UX", "3MW"),
            supportedProtocols = listOf(DiagnosticProtocol.ISO_15765_4_CAN, DiagnosticProtocol.UDS_ISO_14229, DiagnosticProtocol.ISO_TP),
            ecuAddressing = standardCanEcuMap(absTx = "6F1", absRx = "612", srsTx = "6F1", srsRx = "601", bcmTx = "6F1", bcmRx = "640", udsSupport = SupportLevel.VERIFIED),
            oemSensors = commonOemSensors("bmw", "BMW", atfDid = "2216", dpfSootDid = "114F", absTx = "6F1", absRx = "612", bcmTx = "6F1", bcmRx = "640"),
            supportedServices = listOf("01", "02", "03", "04", "06", "07", "09", "0A", "19", "22"),
            vehicleCompatibility = "2008–2026 BMW E/F/G/U Series CAN UDS",
            engineDefinitions = listOf("N20/B48/B58 Petrol", "N47/B47/B57 Diesel", "ZF 8HP"),
            udsMultiEcuSupport = SupportLevel.VERIFIED,
            oemPidSupport = SupportLevel.PARTIALLY_SUPPORTED
        ),
        OemManufacturerProfile(
            id = "mercedes_benz", manufacturerName = "Mercedes-Benz", region = OemRegion.GERMAN,
            legacyProfile = ManufacturerProfile.GENERIC_OBD,
            wmiPrefixes = setOf("WDB", "WDD", "WDC", "W1K", "W1N", "4JG", "55S"),
            supportedProtocols = listOf(DiagnosticProtocol.ISO_15765_4_CAN, DiagnosticProtocol.UDS_ISO_14229),
            ecuAddressing = standardCanEcuMap(udsSupport = SupportLevel.PARTIALLY_SUPPORTED),
            oemSensors = commonOemSensors("mercedes_benz", "Mercedes-Benz"),
            supportedServices = listOf("01", "02", "03", "04", "06", "07", "09", "0A", "19", "22"),
            vehicleCompatibility = "2008–2026 Mercedes-Benz CAN / UDS",
            engineDefinitions = listOf("M274/M264/M256 Petrol", "OM651/OM654 Diesel", "7G/9G-Tronic")
        ),
        OemManufacturerProfile(
            id = "opel", manufacturerName = "Opel", region = OemRegion.GERMAN,
            legacyProfile = ManufacturerProfile.GM_GMLAN,
            wmiPrefixes = setOf("W0L", "W0V", "VXK"),
            supportedProtocols = listOf(DiagnosticProtocol.ISO_15765_4_CAN, DiagnosticProtocol.UDS_ISO_14229),
            ecuAddressing = standardCanEcuMap(udsSupport = SupportLevel.PARTIALLY_SUPPORTED),
            oemSensors = commonOemSensors("opel", "Opel"),
            supportedServices = listOf("01", "02", "03", "04", "06", "07", "09", "0A", "19", "22"),
            vehicleCompatibility = "2007–2026 Opel / Vauxhall (GM & Stellantis platforms)",
            engineDefinitions = listOf("EcoTEC", "CDTI", "PureTech / BlueHDi (CMP)")
        ),
        OemManufacturerProfile(
            id = "porsche", manufacturerName = "Porsche", region = OemRegion.GERMAN,
            legacyProfile = ManufacturerProfile.VAG_GROUP,
            wmiPrefixes = setOf("WP0", "WP1"),
            supportedProtocols = listOf(DiagnosticProtocol.ISO_15765_4_CAN, DiagnosticProtocol.UDS_ISO_14229),
            ecuAddressing = standardCanEcuMap(absTx = "713", absRx = "77D", udsSupport = SupportLevel.PARTIALLY_SUPPORTED),
            oemSensors = commonOemSensors("porsche", "Porsche", absTx = "713", absRx = "77D"),
            supportedServices = listOf("01", "02", "03", "04", "06", "07", "09", "0A", "19", "22"),
            vehicleCompatibility = "2009–2026 Porsche CAN / UDS",
            engineDefinitions = listOf("Boxer Flat-6", "EA839/EA888 Turbo", "PDK")
        ),

        // ================= JAPANESE (8) =================
        OemManufacturerProfile(
            id = "toyota", manufacturerName = "Toyota", region = OemRegion.JAPANESE,
            legacyProfile = ManufacturerProfile.TOYOTA_LEXUS,
            wmiPrefixes = setOf("JTD", "JTE", "JTM", "JTK", "JTN", "1NX", "2T1", "4T1", "5TD", "5YF", "SB1"),
            supportedProtocols = listOf(DiagnosticProtocol.ISO_15765_4_CAN, DiagnosticProtocol.UDS_ISO_14229, DiagnosticProtocol.ISO_TP),
            ecuAddressing = standardCanEcuMap(absTx = "7B0", absRx = "7B8", srsTx = "780", srsRx = "788", bcmTx = "750", bcmRx = "758", udsSupport = SupportLevel.VERIFIED, bodyChassisSupport = SupportLevel.VERIFIED),
            oemSensors = commonOemSensors("toyota", "Toyota", atfDid = "1674", absTx = "7B0", absRx = "7B8", bcmTx = "750", bcmRx = "758"),
            oemDtcDefinitions = listOf(
                OemDtcDefinition("P0A80", "Replace Hybrid Battery Pack (Toyota Hybrid)", DtcSeverity.CRITICAL, listOf("Hybrid battery block voltage delta > 1.2V", "Corroded bus bars / clogged HV cooling fan"), listOf("Inspect HV battery block voltages via 7E2/7EA and clean cooling blower"))
            ),
            supportedServices = listOf("01", "02", "03", "04", "06", "07", "09", "0A", "19", "22"),
            vehicleCompatibility = "2006–2026 Toyota / TNGA CAN UDS",
            engineDefinitions = listOf("Dynamic Force / ZR / AR Petrol", "THS II Hybrid", "GD Diesel"),
            udsMultiEcuSupport = SupportLevel.VERIFIED,
            oemPidSupport = SupportLevel.VERIFIED,
            oemDtcSupport = SupportLevel.VERIFIED,
            bodyChassisSupport = SupportLevel.PARTIALLY_SUPPORTED
        ),
        OemManufacturerProfile(
            id = "lexus", manufacturerName = "Lexus", region = OemRegion.JAPANESE,
            legacyProfile = ManufacturerProfile.TOYOTA_LEXUS,
            wmiPrefixes = setOf("JTH", "JTJ", "2T2", "58A"),
            supportedProtocols = listOf(DiagnosticProtocol.ISO_15765_4_CAN, DiagnosticProtocol.UDS_ISO_14229, DiagnosticProtocol.ISO_TP),
            ecuAddressing = standardCanEcuMap(absTx = "7B0", absRx = "7B8", srsTx = "780", srsRx = "788", bcmTx = "750", bcmRx = "758", udsSupport = SupportLevel.VERIFIED),
            oemSensors = commonOemSensors("lexus", "Lexus", absTx = "7B0", absRx = "7B8", bcmTx = "750", bcmRx = "758"),
            supportedServices = listOf("01", "02", "03", "04", "06", "07", "09", "0A", "19", "22"),
            vehicleCompatibility = "2006–2026 Lexus CAN / UDS",
            engineDefinitions = listOf("Lexus Hybrid Drive", "GR V6 / UR V8"),
            udsMultiEcuSupport = SupportLevel.VERIFIED,
            oemPidSupport = SupportLevel.VERIFIED
        ),
        OemManufacturerProfile(
            id = "nissan", manufacturerName = "Nissan", region = OemRegion.JAPANESE,
            legacyProfile = ManufacturerProfile.GENERIC_OBD,
            wmiPrefixes = setOf("JN1", "JN8", "1N4", "3N1", "5N1", "SJN"),
            supportedProtocols = listOf(DiagnosticProtocol.ISO_15765_4_CAN, DiagnosticProtocol.UDS_ISO_14229),
            ecuAddressing = standardCanEcuMap(absTx = "740", absRx = "760", bcmTx = "745", bcmRx = "765", udsSupport = SupportLevel.PARTIALLY_SUPPORTED),
            oemSensors = commonOemSensors("nissan", "Nissan", absTx = "740", absRx = "760", bcmTx = "745", bcmRx = "765"),
            supportedServices = listOf("01", "02", "03", "04", "06", "07", "09", "0A", "19", "22"),
            vehicleCompatibility = "2007–2026 Nissan CAN / Consult-III+ compatible UDS",
            engineDefinitions = listOf("HR/MR/VQ Petrol", "e-POWER", "Xtronic CVT")
        ),
        OemManufacturerProfile(
            id = "mitsubishi", manufacturerName = "Mitsubishi", region = OemRegion.JAPANESE,
            legacyProfile = ManufacturerProfile.GENERIC_OBD,
            wmiPrefixes = setOf("JA3", "JA4", "JMB", "4A3", "MMB"),
            supportedProtocols = listOf(DiagnosticProtocol.ISO_15765_4_CAN, DiagnosticProtocol.UDS_ISO_14229),
            ecuAddressing = standardCanEcuMap(),
            oemSensors = commonOemSensors("mitsubishi", "Mitsubishi"),
            supportedServices = listOf("01", "02", "03", "04", "06", "07", "09", "0A", "19", "22"),
            vehicleCompatibility = "2008–2026 Mitsubishi CAN",
            engineDefinitions = listOf("MIVEC Petrol", "DI-D Diesel", "PHEV")
        ),
        OemManufacturerProfile(
            id = "mazda", manufacturerName = "Mazda", region = OemRegion.JAPANESE,
            legacyProfile = ManufacturerProfile.FORD_MOTOR,
            wmiPrefixes = setOf("JM1", "JM3", "JMZ", "3MZ", "1YV"),
            supportedProtocols = listOf(DiagnosticProtocol.ISO_15765_4_CAN, DiagnosticProtocol.UDS_ISO_14229),
            ecuAddressing = standardCanEcuMap(absTx = "760", absRx = "768", bcmTx = "726", bcmRx = "72E", udsSupport = SupportLevel.VERIFIED),
            oemSensors = commonOemSensors("mazda", "Mazda", absTx = "760", absRx = "768", bcmTx = "726", bcmRx = "72E"),
            supportedServices = listOf("01", "02", "03", "04", "06", "07", "09", "0A", "19", "22"),
            vehicleCompatibility = "2008–2026 Mazda Skyactiv HS-CAN UDS",
            engineDefinitions = listOf("Skyactiv-G", "Skyactiv-D", "Skyactiv-X"),
            udsMultiEcuSupport = SupportLevel.VERIFIED
        ),
        OemManufacturerProfile(
            id = "honda", manufacturerName = "Honda", region = OemRegion.JAPANESE,
            legacyProfile = ManufacturerProfile.GENERIC_OBD,
            wmiPrefixes = setOf("JHM", "1HG", "2HG", "5J6", "SHH", "JH4", "19U"),
            supportedProtocols = listOf(DiagnosticProtocol.ISO_15765_4_CAN, DiagnosticProtocol.UDS_ISO_14229),
            ecuAddressing = standardCanEcuMap(udsSupport = SupportLevel.PARTIALLY_SUPPORTED),
            oemSensors = commonOemSensors("honda", "Honda"),
            supportedServices = listOf("01", "02", "03", "04", "06", "07", "09", "0A", "19", "22"),
            vehicleCompatibility = "2008–2026 Honda / Acura CAN",
            engineDefinitions = listOf("i-VTEC", "Earth Dreams VTEC Turbo", "i-MMD e:HEV")
        ),
        OemManufacturerProfile(
            id = "subaru", manufacturerName = "Subaru", region = OemRegion.JAPANESE,
            legacyProfile = ManufacturerProfile.GENERIC_OBD,
            wmiPrefixes = setOf("JF1", "JF2", "4S3", "4S4"),
            supportedProtocols = listOf(DiagnosticProtocol.ISO_15765_4_CAN, DiagnosticProtocol.UDS_ISO_14229),
            ecuAddressing = standardCanEcuMap(),
            oemSensors = commonOemSensors("subaru", "Subaru"),
            supportedServices = listOf("01", "02", "03", "04", "06", "07", "09", "0A", "19", "22"),
            vehicleCompatibility = "2008–2026 Subaru CAN (Boxer / Lineartronic)",
            engineDefinitions = listOf("FB/FA Boxer", "Lineartronic CVT")
        ),
        OemManufacturerProfile(
            id = "suzuki", manufacturerName = "Suzuki", region = OemRegion.JAPANESE,
            legacyProfile = ManufacturerProfile.GENERIC_OBD,
            wmiPrefixes = setOf("JS1", "JS2", "JSA", "TSM"),
            supportedProtocols = listOf(DiagnosticProtocol.ISO_15765_4_CAN, DiagnosticProtocol.KWP2000),
            ecuAddressing = standardCanEcuMap(),
            oemSensors = commonOemSensors("suzuki", "Suzuki"),
            supportedServices = listOf("01", "02", "03", "04", "06", "07", "09", "0A", "19", "22"),
            vehicleCompatibility = "2008–2026 Suzuki CAN / KWP",
            engineDefinitions = listOf("BoosterJet", "DualJet / SHVS")
        ),

        // ================= KOREAN (3) =================
        OemManufacturerProfile(
            id = "hyundai", manufacturerName = "Hyundai", region = OemRegion.KOREAN,
            legacyProfile = ManufacturerProfile.HYUNDAI_KIA,
            wmiPrefixes = setOf("KMH", "KM8", "5NP", "5NM", "TMA"),
            supportedProtocols = listOf(DiagnosticProtocol.ISO_15765_4_CAN, DiagnosticProtocol.UDS_ISO_14229, DiagnosticProtocol.ISO_TP),
            ecuAddressing = standardCanEcuMap(absTx = "7D1", absRx = "7D9", srsTx = "7D2", srsRx = "7DA", bcmTx = "7A0", bcmRx = "7A8", udsSupport = SupportLevel.VERIFIED),
            oemSensors = commonOemSensors("hyundai", "Hyundai", absTx = "7D1", absRx = "7D9", bcmTx = "7A0", bcmRx = "7A8"),
            supportedServices = listOf("01", "02", "03", "04", "06", "07", "09", "0A", "19", "22"),
            vehicleCompatibility = "2008–2026 Hyundai CAN / UDS",
            engineDefinitions = listOf("Smartstream / GDI", "CRDi Diesel", "HEV / EV"),
            udsMultiEcuSupport = SupportLevel.VERIFIED,
            oemPidSupport = SupportLevel.VERIFIED
        ),
        OemManufacturerProfile(
            id = "kia", manufacturerName = "Kia", region = OemRegion.KOREAN,
            legacyProfile = ManufacturerProfile.HYUNDAI_KIA,
            wmiPrefixes = setOf("KNA", "KND", "KNE", "5XY", "U5Y"),
            supportedProtocols = listOf(DiagnosticProtocol.ISO_15765_4_CAN, DiagnosticProtocol.UDS_ISO_14229, DiagnosticProtocol.ISO_TP),
            ecuAddressing = standardCanEcuMap(absTx = "7D1", absRx = "7D9", srsTx = "7D2", srsRx = "7DA", bcmTx = "7A0", bcmRx = "7A8", udsSupport = SupportLevel.VERIFIED),
            oemSensors = commonOemSensors("kia", "Kia", absTx = "7D1", absRx = "7D9", bcmTx = "7A0", bcmRx = "7A8"),
            supportedServices = listOf("01", "02", "03", "04", "06", "07", "09", "0A", "19", "22"),
            vehicleCompatibility = "2008–2026 Kia CAN / UDS",
            engineDefinitions = listOf("Smartstream", "T-GDI", "CRDi"),
            udsMultiEcuSupport = SupportLevel.VERIFIED,
            oemPidSupport = SupportLevel.VERIFIED
        ),
        OemManufacturerProfile(
            id = "genesis", manufacturerName = "Genesis", region = OemRegion.KOREAN,
            legacyProfile = ManufacturerProfile.HYUNDAI_KIA,
            wmiPrefixes = setOf("KMT", "KMU"),
            supportedProtocols = listOf(DiagnosticProtocol.ISO_15765_4_CAN, DiagnosticProtocol.UDS_ISO_14229),
            ecuAddressing = standardCanEcuMap(absTx = "7D1", absRx = "7D9", bcmTx = "7A0", bcmRx = "7A8", udsSupport = SupportLevel.VERIFIED),
            oemSensors = commonOemSensors("genesis", "Genesis", absTx = "7D1", absRx = "7D9"),
            supportedServices = listOf("01", "02", "03", "04", "06", "07", "09", "0A", "19", "22"),
            vehicleCompatibility = "2017–2026 Genesis CAN / UDS",
            engineDefinitions = listOf("Theta / Smartstream T-GDI", "Lambda V6"),
            udsMultiEcuSupport = SupportLevel.VERIFIED
        ),

        // ================= OTHER (6) =================
        OemManufacturerProfile(
            id = "fiat", manufacturerName = "Fiat", region = OemRegion.OTHER,
            legacyProfile = ManufacturerProfile.STELLANTIS_FCA,
            wmiPrefixes = setOf("ZFA", "3C3"),
            supportedProtocols = listOf(DiagnosticProtocol.ISO_15765_4_CAN, DiagnosticProtocol.UDS_ISO_14229, DiagnosticProtocol.KWP2000),
            ecuAddressing = standardCanEcuMap(),
            oemSensors = commonOemSensors("fiat", "Fiat"),
            supportedServices = listOf("01", "02", "03", "04", "06", "07", "09", "0A", "19", "22"),
            vehicleCompatibility = "2007–2026 Fiat CAN (Note: Some 500/Panda body ECUs require CAN line swap adapter)",
            engineDefinitions = listOf("FireFly / MultiAir", "MultiJet II Diesel")
        ),
        OemManufacturerProfile(
            id = "alfa_romeo", manufacturerName = "Alfa Romeo", region = OemRegion.OTHER,
            legacyProfile = ManufacturerProfile.STELLANTIS_FCA,
            wmiPrefixes = setOf("ZAR"),
            supportedProtocols = listOf(DiagnosticProtocol.ISO_15765_4_CAN, DiagnosticProtocol.UDS_ISO_14229),
            ecuAddressing = standardCanEcuMap(),
            oemSensors = commonOemSensors("alfa_romeo", "Alfa Romeo"),
            supportedServices = listOf("01", "02", "03", "04", "06", "07", "09", "0A", "19", "22"),
            vehicleCompatibility = "2008–2026 Alfa Romeo CAN / UDS",
            engineDefinitions = listOf("MultiAir / GME 2.0T", "JTDm Diesel")
        ),
        OemManufacturerProfile(
            id = "volvo", manufacturerName = "Volvo", region = OemRegion.OTHER,
            legacyProfile = ManufacturerProfile.GENERIC_OBD,
            wmiPrefixes = setOf("YV1", "YV4", "LVY", "7JR"),
            supportedProtocols = listOf(DiagnosticProtocol.ISO_15765_4_CAN, DiagnosticProtocol.UDS_ISO_14229),
            ecuAddressing = standardCanEcuMap(absTx = "760", absRx = "768", bcmTx = "726", bcmRx = "72E"),
            oemSensors = commonOemSensors("volvo", "Volvo"),
            supportedServices = listOf("01", "02", "03", "04", "06", "07", "09", "0A", "19", "22"),
            vehicleCompatibility = "2007–2026 Volvo P3 / SPA / CMA CAN UDS",
            engineDefinitions = listOf("Drive-E VEA Petrol/Diesel", "Recharge PHEV")
        ),
        OemManufacturerProfile(
            id = "skoda", manufacturerName = "Škoda", region = OemRegion.OTHER,
            legacyProfile = ManufacturerProfile.VAG_GROUP,
            wmiPrefixes = setOf("TMB"),
            supportedProtocols = listOf(DiagnosticProtocol.ISO_15765_4_CAN, DiagnosticProtocol.UDS_ISO_14229, DiagnosticProtocol.ISO_TP),
            ecuAddressing = standardCanEcuMap(absTx = "713", absRx = "77D", srsTx = "715", srsRx = "77F", bcmTx = "70E", bcmRx = "778", gatewayTx = "710", gatewayRx = "77A", udsSupport = SupportLevel.VERIFIED),
            oemSensors = commonOemSensors("skoda", "Škoda", absTx = "713", absRx = "77D", bcmTx = "70E", bcmRx = "778"),
            supportedServices = listOf("01", "02", "03", "04", "06", "07", "09", "0A", "19", "22"),
            vehicleCompatibility = "2008–2026 Škoda PQ / MQB UDS",
            engineDefinitions = listOf("TSI", "TDI", "DSG"),
            udsMultiEcuSupport = SupportLevel.VERIFIED,
            oemPidSupport = SupportLevel.VERIFIED
        ),
        OemManufacturerProfile(
            id = "seat", manufacturerName = "SEAT", region = OemRegion.OTHER,
            legacyProfile = ManufacturerProfile.VAG_GROUP,
            wmiPrefixes = setOf("VSS"),
            supportedProtocols = listOf(DiagnosticProtocol.ISO_15765_4_CAN, DiagnosticProtocol.UDS_ISO_14229, DiagnosticProtocol.ISO_TP),
            ecuAddressing = standardCanEcuMap(absTx = "713", absRx = "77D", srsTx = "715", srsRx = "77F", bcmTx = "70E", bcmRx = "778", gatewayTx = "710", gatewayRx = "77A", udsSupport = SupportLevel.VERIFIED),
            oemSensors = commonOemSensors("seat", "SEAT", absTx = "713", absRx = "77D", bcmTx = "70E", bcmRx = "778"),
            supportedServices = listOf("01", "02", "03", "04", "06", "07", "09", "0A", "19", "22"),
            vehicleCompatibility = "2008–2026 SEAT / Cupra PQ / MQB UDS",
            engineDefinitions = listOf("TSI", "TDI", "DSG"),
            udsMultiEcuSupport = SupportLevel.VERIFIED,
            oemPidSupport = SupportLevel.VERIFIED
        ),
        OemManufacturerProfile(
            id = "isuzu", manufacturerName = "Isuzu", region = OemRegion.OTHER,
            legacyProfile = ManufacturerProfile.GENERIC_OBD,
            wmiPrefixes = setOf("JAA", "JAL", "4S1", "4S2", "MP1"),
            supportedProtocols = listOf(DiagnosticProtocol.ISO_15765_4_CAN, DiagnosticProtocol.UDS_ISO_14229),
            ecuAddressing = standardCanEcuMap(),
            oemSensors = commonOemSensors("isuzu", "Isuzu"),
            supportedServices = listOf("01", "02", "03", "04", "06", "07", "09", "0A", "19", "22"),
            vehicleCompatibility = "2008–2026 Isuzu D-Max / MU-X / N-Series CAN",
            engineDefinitions = listOf("4JJ1 / 4JJ3 / RZ4E Turbo Diesel")
        ),
        ChevroletSiriusD42Profile.toOemManufacturerProfile()
    )

    fun findById(id: String?): OemManufacturerProfile? {
        if (id.isNullOrBlank()) return null
        if (id == GENERIC_OBD_PROFILE.id) return GENERIC_OBD_PROFILE
        return ALL_PROFILES.firstOrNull { it.id.equals(id, ignoreCase = true) }
    }

    fun findByVin(vin: String): OemManufacturerProfile? {
        val clean = vin.trim().uppercase()
        if (clean.length < 3) return null
        val wmi = clean.substring(0, 3)
        return ALL_PROFILES.firstOrNull { wmi in it.wmiPrefixes }
    }

    fun findByManufacturerName(name: String): OemManufacturerProfile? {
        val q = name.trim().lowercase()
        if (q.isEmpty()) return null
        return ALL_PROFILES.firstOrNull {
            if (it.id == ChevroletSiriusD42Profile.PROFILE_ID) {
                q.contains("sirius") || q.contains("d42")
            } else {
                it.manufacturerName.lowercase() == q ||
                    it.manufacturerName.lowercase().contains(q) ||
                    q.contains(it.manufacturerName.lowercase()) ||
                    (q == "vw" && it.id == "volkswagen") ||
                    (q == "citroen" && it.id == "citroen") ||
                    (q == "skoda" && it.id == "skoda")
            }
        }
    }

    fun findByLegacyProfile(legacy: ManufacturerProfile): OemManufacturerProfile {
        return when (legacy) {
            ManufacturerProfile.GENERIC_OBD -> GENERIC_OBD_PROFILE
            ManufacturerProfile.TOYOTA_LEXUS -> findById("toyota")!!
            ManufacturerProfile.VAG_GROUP -> findById("volkswagen")!!
            ManufacturerProfile.FORD_MOTOR -> findById("ford")!!
            ManufacturerProfile.GM_GMLAN -> findById("chevrolet")!!
            ManufacturerProfile.BMW_MINI -> findById("bmw")!!
            ManufacturerProfile.STELLANTIS_FCA -> findById("peugeot")!!
            ManufacturerProfile.HYUNDAI_KIA -> findById("hyundai")!!
        }
    }

    fun allGroupedByRegion(): Map<OemRegion, List<OemManufacturerProfile>> =
        ALL_PROFILES.groupBy { it.region }
}
