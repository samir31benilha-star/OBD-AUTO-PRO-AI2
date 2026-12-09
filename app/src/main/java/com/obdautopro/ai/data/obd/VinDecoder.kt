package com.obdautopro.ai.data.obd

data class DecodedVinInfo(
    val vin: String,
    val isValid: Boolean,
    val manufacturer: String,
    val modelYear: String,
    val region: String,
    val plantCode: String,
    val serialNumber: String,
    val make: String = manufacturer,
    val modelHint: String = "Not identified",
    val platformHint: String = "Not verified"
)

object VinDecoder {

    private val WMI_MAP = mapOf(
        // Japanese / Korean
        "JTD" to "Toyota", "JTE" to "Toyota", "JTM" to "Toyota", "JTK" to "Toyota", "JTN" to "Toyota",
        "1NX" to "Toyota", "2T1" to "Toyota", "4T1" to "Toyota", "5TD" to "Toyota", "5YF" to "Toyota", "SB1" to "Toyota",
        "JTH" to "Lexus", "JTJ" to "Lexus", "2T2" to "Lexus", "58A" to "Lexus",
        "JHM" to "Honda", "1HG" to "Honda", "2HG" to "Honda", "5J6" to "Honda", "SHH" to "Honda", "JH4" to "Honda", "19U" to "Honda",
        "JN1" to "Nissan", "JN8" to "Nissan", "1N4" to "Nissan", "3N1" to "Nissan", "5N1" to "Nissan", "SJN" to "Nissan",
        "JM1" to "Mazda", "JM3" to "Mazda", "JMZ" to "Mazda", "3MZ" to "Mazda", "1YV" to "Mazda",
        "JF1" to "Subaru", "JF2" to "Subaru", "4S3" to "Subaru", "4S4" to "Subaru",
        "JA3" to "Mitsubishi", "JA4" to "Mitsubishi", "JMB" to "Mitsubishi", "4A3" to "Mitsubishi", "MMB" to "Mitsubishi",
        "JS1" to "Suzuki", "JS2" to "Suzuki", "JSA" to "Suzuki", "TSM" to "Suzuki",
        "JAA" to "Isuzu", "JAL" to "Isuzu", "4S1" to "Isuzu", "4S2" to "Isuzu", "MP1" to "Isuzu",
        "KMH" to "Hyundai", "KM8" to "Hyundai", "5NP" to "Hyundai", "5NM" to "Hyundai", "TMA" to "Hyundai",
        "KNA" to "Kia", "KND" to "Kia", "KNE" to "Kia", "5XY" to "Kia", "U5Y" to "Kia",
        "KMT" to "Genesis", "KMU" to "Genesis",
        // German & European
        "WVW" to "Volkswagen", "WV1" to "Volkswagen", "WV2" to "Volkswagen", "3VW" to "Volkswagen", "1VW" to "Volkswagen",
        "WAU" to "Audi", "WA1" to "Audi", "TRU" to "Audi", "WUA" to "Audi",
        "WBA" to "BMW", "WBS" to "BMW", "WBX" to "BMW", "WBY" to "BMW", "5UX" to "BMW", "3MW" to "BMW",
        "WDB" to "Mercedes-Benz", "WDD" to "Mercedes-Benz", "WDC" to "Mercedes-Benz", "W1K" to "Mercedes-Benz", "W1N" to "Mercedes-Benz", "4JG" to "Mercedes-Benz", "55S" to "Mercedes-Benz",
        "W0L" to "Opel", "W0V" to "Opel", "VXK" to "Opel",
        "WP0" to "Porsche", "WP1" to "Porsche",
        "YV1" to "Volvo", "YV4" to "Volvo", "LVY" to "Volvo", "7JR" to "Volvo",
        "VF1" to "Renault", "VF6" to "Renault",
        "UU1" to "Dacia",
        "VF3" to "Peugeot", "VR3" to "Peugeot",
        "VF7" to "Citroën", "VR7" to "Citroën",
        "VR1" to "DS Automobiles",
        "ZFA" to "Fiat", "3C3" to "Fiat",
        "ZAR" to "Alfa Romeo",
        "VSS" to "SEAT", "TMB" to "Škoda",
        // American
        "1FA" to "Ford", "1FB" to "Ford", "1FC" to "Ford", "1FD" to "Ford", "1FM" to "Ford", "1FT" to "Ford", "2FM" to "Ford", "3FA" to "Ford", "WF0" to "Ford",
        "1G1" to "Chevrolet", "1GC" to "Chevrolet", "2G1" to "Chevrolet", "3G1" to "Chevrolet", "KL1" to "Chevrolet", "KL8" to "Chevrolet",
        "1GK" to "GMC", "1GT" to "GMC", "2GK" to "GMC", "3GT" to "GMC",
        "1G6" to "Cadillac", "1GY" to "Cadillac",
        "1C3" to "Chrysler", "2C3" to "Chrysler", "3C4" to "Chrysler",
        "1B3" to "Dodge", "1D7" to "Dodge", "2B3" to "Dodge", "2D4" to "Dodge", "3D4" to "Dodge",
        "1C4" to "Jeep", "1J4" to "Jeep", "1J8" to "Jeep", "ZAC" to "Jeep"
    )

    private val YEAR_CODES_MODERN = mapOf(
        'A' to 2010, 'B' to 2011, 'C' to 2012, 'D' to 2013, 'E' to 2014,
        'F' to 2015, 'G' to 2016, 'H' to 2017, 'J' to 2018, 'K' to 2019,
        'L' to 2020, 'M' to 2021, 'N' to 2022, 'P' to 2023, 'R' to 2024,
        'S' to 2025, 'T' to 2026, 'V' to 2027, 'W' to 2028, 'X' to 2029,
        'Y' to 2030, '1' to 2001, '2' to 2002, '3' to 2003, '4' to 2004,
        '5' to 2005, '6' to 2006, '7' to 2007, '8' to 2008, '9' to 2009
    )

    fun isValidVin(rawVin: String): Boolean {
        val vin = rawVin.trim().uppercase()
        if (vin.length != 17) return false
        return vin.all { ch ->
            (ch in '0'..'9' || ch in 'A'..'Z') && ch != 'I' && ch != 'O' && ch != 'Q'
        }
    }

    fun decode(rawVin: String): DecodedVinInfo {
        val vin = rawVin.trim().uppercase()
        if (!isValidVin(vin)) {
            return DecodedVinInfo(
                vin = vin,
                isValid = false,
                manufacturer = "Not identified",
                modelYear = "Not identified",
                region = "Unknown",
                plantCode = "-",
                serialNumber = "-"
            )
        }

        val wmi = vin.substring(0, 3)
        val manufacturer = WMI_MAP[wmi]
            ?: ManufacturerProfileDatabase.findByVin(vin)?.manufacturerName
            ?: WMI_MAP.entries.firstOrNull { wmi.startsWith(it.key.take(2)) }?.value
            ?: "Manufacturer ($wmi)"

        val isNorthAmericanVin = vin[0] in listOf('1', '2', '3', '4', '5')
        val yearChar = vin[9]
        val seventhChar = vin[6]
        val baseYear = YEAR_CODES_MODERN[yearChar]
        val resolvedYear = when {
            baseYear == null -> "Not identified"
            isNorthAmericanVin && seventhChar in '0'..'9' && baseYear >= 2010 -> (baseYear - 30).toString()
            else -> baseYear.toString()
        }

        val region = when (vin[0]) {
            '1', '4', '5' -> "North America (USA)"
            '2' -> "North America (Canada)"
            '3' -> "North America (Mexico)"
            'J' -> "Asia (Japan)"
            'K' -> "Asia (Korea)"
            'L' -> "Asia (China)"
            'M' -> "Asia / SE Asia"
            'S', 'T', 'U', 'V', 'W', 'Y', 'Z' -> "Europe"
            else -> "International"
        }

        // Only populate model/platform hints when explicitly verified in VDS
        val (modelHint, platformHint) = verifyVdsPlatform(vin, manufacturer)

        return DecodedVinInfo(
            vin = vin,
            isValid = true,
            manufacturer = manufacturer,
            modelYear = resolvedYear,
            region = region,
            plantCode = vin[10].toString(),
            serialNumber = vin.substring(11, 17),
            make = manufacturer,
            modelHint = modelHint,
            platformHint = platformHint
        )
    }

    private fun verifyVdsPlatform(vin: String, manufacturer: String): Pair<String, String> {
        val vds = vin.substring(3, 8)
        return when {
            manufacturer == "Volkswagen" && vds.contains("1K") -> "Golf / Jetta Mk5-Mk6" to "VW PQ35"
            manufacturer == "Volkswagen" && vds.contains("5G") -> "Golf Mk7" to "VW MQB"
            manufacturer == "Volkswagen" && vds.contains("3C") -> "Passat B6/B7" to "VW PQ46"
            manufacturer == "Toyota" && vds.startsWith("KARFU") -> "Corolla Hybrid" to "Toyota TNGA-C"
            manufacturer == "Honda" && vds.startsWith("CM8") -> "Accord" to "Honda Global Midsize"
            else -> "Not identified" to "Not verified"
        }
    }
}
