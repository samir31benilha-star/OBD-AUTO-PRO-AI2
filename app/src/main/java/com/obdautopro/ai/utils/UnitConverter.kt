package com.obdautopro.ai.utils

enum class UnitSystem(val displayName: String) {
    METRIC("Metric (km/h, °C, kPa)"),
    IMPERIAL("Imperial (mph, °F, psi)")
}

object UnitConverter {
    fun formatValue(rawValue: Double, metricUnit: String, unitSystem: UnitSystem): Pair<Double, String> {
        if (unitSystem == UnitSystem.METRIC) {
            return rawValue to metricUnit
        }
        return when (metricUnit) {
            "km/h" -> (rawValue * 0.621371) to "mph"
            "°C" -> ((rawValue * 9.0 / 5.0) + 32.0) to "°F"
            "kPa" -> (rawValue * 0.145038) to "psi"
            else -> rawValue to metricUnit
        }
    }

    fun formatDistanceKm(km: Double, unitSystem: UnitSystem): Pair<Double, String> {
        return if (unitSystem == UnitSystem.METRIC) {
            km to "km"
        } else {
            (km * 0.621371) to "mi"
        }
    }
}
