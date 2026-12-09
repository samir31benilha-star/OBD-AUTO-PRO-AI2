package com.obdautopro.ai.utils

object HexUtils {
    private val WHITESPACE_REGEX = Regex("\\s+")
    private val HEX_PAIR_REGEX = Regex("^[0-9A-Fa-f]{2}$")

    fun normalizeHex(input: String): String {
        return input.replace(WHITESPACE_REGEX, "").uppercase()
    }

    fun parseHexBytes(hexString: String): List<Int>? {
        val cleaned = normalizeHex(hexString)
        if (cleaned.isEmpty() || cleaned.length % 2 != 0) return null
        val result = ArrayList<Int>(cleaned.length / 2)
        for (i in cleaned.indices step 2) {
            val pair = cleaned.substring(i, i + 2)
            if (!HEX_PAIR_REGEX.matches(pair)) return null
            result.add(pair.toInt(16))
        }
        return result
    }

    fun toBitmaskSupportedPids(basePid: Int, bytes: List<Int>): Set<String> {
        if (bytes.size < 4) return emptySet()
        val supported = mutableSetOf<String>()
        for (byteIndex in 0 until 4) {
            val b = bytes[byteIndex]
            for (bit in 0 until 8) {
                val mask = 1 shl (7 - bit)
                if ((b and mask) != 0) {
                    val pidNumber = basePid + (byteIndex * 8) + bit + 1
                    supported.add(String.format("01%02X", pidNumber))
                }
            }
        }
        return supported
    }
}
