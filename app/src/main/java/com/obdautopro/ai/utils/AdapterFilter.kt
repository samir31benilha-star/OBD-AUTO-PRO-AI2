package com.obdautopro.ai.utils

import com.obdautopro.ai.domain.models.AdapterDevice
import com.obdautopro.ai.domain.models.AdapterType

/**
 * Filters Bluetooth devices so Auto-Connect never attempts connections to arbitrary
 * consumer peripherals (headphones, watches, keyboards, phones, speakers).
 */
object AdapterFilter {

    private val COMPATIBLE_NAME_KEYWORDS = listOf(
        "OBD", "ELM", "VEEPEAK", "VGATE", "ICAR", "OBDLINK", "BAFX",
        "KONNWEI", "CARISTA", "VLINKER", "TONWON", "NEXAS", "AUTEL",
        "LAUNCH", "BLUEDRIVER", "LELINK", "FOXWELL", "THINKDIAG", "MUCAR",
        "SCANTOOL", "IOS-VLINK", "CHX", "V-LINK", "ELM327", "ODBII", "OBDII"
    )

    private val EXCLUDED_DEVICE_KEYWORDS = listOf(
        "AIRPODS", "GALAXY BUDS", "HEADPHONE", "EARBUD", "SPEAKER",
        "WATCH", "BAND", "TV", "AUDIO", "SOUND", "BOSE", "JBL", "SONY",
        "KEYBOARD", "MOUSE", "PRINTER", "MACBOOK", "IPHONE"
    )

    fun isCompatibleObdAdapter(device: AdapterDevice, trustedAddress: String? = null): Boolean {
        if (device.type == AdapterType.WIFI) return true
        if (!trustedAddress.isNullOrBlank() && device.address.equals(trustedAddress, ignoreCase = true)) {
            return true
        }
        val upperName = device.name.uppercase()
        if (EXCLUDED_DEVICE_KEYWORDS.any { upperName.contains(it) }) {
            return false
        }
        return COMPATIBLE_NAME_KEYWORDS.any { upperName.contains(it) }
    }
}
