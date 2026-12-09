package com.obdautopro.ai.data.obd

import com.obdautopro.ai.domain.models.EcuIoCategory
import com.obdautopro.ai.domain.models.EcuIoDataType
import com.obdautopro.ai.domain.models.EcuModuleType
import com.obdautopro.ai.domain.models.ManufacturerProfile

data class UdsDidDefinition(
    val didHex: String,
    val name: String,
    val ecuModule: EcuModuleType,
    val category: EcuIoCategory,
    val dataType: EcuIoDataType,
    val unit: String,
    val supportedProfiles: Set<ManufacturerProfile>,
    val decodeValue: (List<Int>) -> String
)

/**
 * Curated read-only UDS Service 0x22 (ReadDataByIdentifier) catalog.
 * Only read-only DIDs are permitted; output control (0x2F) and write services (0x2E) are strictly prohibited.
 */
object UdsDidCatalog {

    const val IS_WRITE_OR_ACTUATOR_CONTROL_ALLOWED: Boolean = false

    val READ_ONLY_DIDS: List<UdsDidDefinition> = listOf(
        UdsDidDefinition(
            didHex = "F190",
            name = "UDS Vehicle Identification Number",
            ecuModule = EcuModuleType.ENGINE,
            category = EcuIoCategory.UDS_DID,
            dataType = EcuIoDataType.RAW_HEX,
            unit = "",
            supportedProfiles = ManufacturerProfile.entries.toSet(),
            decodeValue = { bytes ->
                val ascii = IsoTpAssembler.extractAscii(bytes)
                if (ascii.length >= 6) ascii else bytes.joinToString(" ") { "%02X".format(it) }
            }
        ),
        UdsDidDefinition(
            didHex = "F18C",
            name = "ECU Serial Number",
            ecuModule = EcuModuleType.ENGINE,
            category = EcuIoCategory.UDS_DID,
            dataType = EcuIoDataType.RAW_HEX,
            unit = "",
            supportedProfiles = ManufacturerProfile.entries.toSet(),
            decodeValue = { bytes ->
                val ascii = IsoTpAssembler.extractAscii(bytes)
                if (ascii.length >= 4) ascii else bytes.joinToString(" ") { "%02X".format(it) }
            }
        ),
        UdsDidDefinition(
            didHex = "114F",
            name = "DPF Soot Load Percentage",
            ecuModule = EcuModuleType.DPF_EMISSIONS,
            category = EcuIoCategory.THERMAL_PRESSURE,
            dataType = EcuIoDataType.PERCENT,
            unit = "%",
            supportedProfiles = setOf(
                ManufacturerProfile.VAG_GROUP,
                ManufacturerProfile.FORD_MOTOR,
                ManufacturerProfile.BMW_MINI,
                ManufacturerProfile.STELLANTIS_FCA,
                ManufacturerProfile.HYUNDAI_KIA
            ),
            decodeValue = { bytes ->
                val raw = bytes.firstOrNull() ?: 0
                String.format("%.1f", (raw * 100.0) / 255.0)
            }
        ),
        UdsDidDefinition(
            didHex = "1674",
            name = "Transmission Fluid Temperature",
            ecuModule = EcuModuleType.TRANSMISSION,
            category = EcuIoCategory.THERMAL_PRESSURE,
            dataType = EcuIoDataType.TEMPERATURE,
            unit = "°C",
            supportedProfiles = setOf(
                ManufacturerProfile.TOYOTA_LEXUS,
                ManufacturerProfile.FORD_MOTOR,
                ManufacturerProfile.GM_GMLAN,
                ManufacturerProfile.HYUNDAI_KIA
            ),
            decodeValue = { bytes ->
                val v = if (bytes.size >= 2) ((bytes[0] shl 8) or bytes[1]) * 0.1 - 40.0 else (bytes.firstOrNull() ?: 40) - 40.0
                String.format("%.1f", v)
            }
        ),
        UdsDidDefinition(
            didHex = "2201",
            name = "ABS Battery Supply Voltage",
            ecuModule = EcuModuleType.ABS_ESP,
            category = EcuIoCategory.ANALOG_INPUT,
            dataType = EcuIoDataType.VOLTAGE,
            unit = "V",
            supportedProfiles = ManufacturerProfile.entries.toSet(),
            decodeValue = { bytes ->
                val mv = if (bytes.size >= 2) ((bytes[0] shl 8) or bytes[1]) else (bytes.firstOrNull() ?: 0) * 100
                String.format("%.2f", mv / 1000.0)
            }
        ),
        UdsDidDefinition(
            didHex = "4012",
            name = "BCM Terminal 15 Ignition Input",
            ecuModule = EcuModuleType.BODY_CONTROL,
            category = EcuIoCategory.DIGITAL_INPUT,
            dataType = EcuIoDataType.BOOLEAN,
            unit = "",
            supportedProfiles = ManufacturerProfile.entries.toSet(),
            decodeValue = { bytes ->
                val b = bytes.firstOrNull() ?: 0
                if ((b and 0x01) != 0) "ACTIVE (ON)" else "INACTIVE (OFF)"
            }
        )
    )

    fun didsForProfile(profile: ManufacturerProfile): List<UdsDidDefinition> {
        return if (profile == ManufacturerProfile.GENERIC_OBD) {
            READ_ONLY_DIDS.filter { ManufacturerProfile.GENERIC_OBD in it.supportedProfiles }
        } else {
            READ_ONLY_DIDS.filter { profile in it.supportedProfiles }
        }
    }
}
