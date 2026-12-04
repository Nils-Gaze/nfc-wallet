package io.github.temenossavant.lattice.core.id

/** Check-digit validation used to catch and repair OCR mistakes. */
object Checksums {
    // ---- VIN (North America: 9th character is a check digit) ----

    private val VIN_WEIGHTS = intArrayOf(8, 7, 6, 5, 4, 3, 2, 10, 0, 9, 8, 7, 6, 5, 4, 3, 2)

    private fun vinValue(c: Char): Int = when (c) {
        in '0'..'9' -> c - '0'
        'A', 'J' -> 1; 'B', 'K', 'S' -> 2; 'C', 'L', 'T' -> 3; 'D', 'M', 'U' -> 4; 'E', 'N', 'V' -> 5
        'F', 'W' -> 6; 'G', 'P', 'X' -> 7; 'H', 'Y' -> 8; 'R', 'Z' -> 9
        else -> -1
    }

    fun vinValid(v: String): Boolean {
        if (v.length != 17) return false
        var sum = 0
        for (i in v.indices) { val x = vinValue(v[i]); if (x < 0) return false; sum += x * VIN_WEIGHTS[i] }
        val r = sum % 11
        return v[8] == if (r == 10) 'X' else ('0' + r)
    }

    /** Characters OCR often confuses, both ways. */
    private val CONFUSE = mapOf(
        '0' to "DQ", 'D' to "0", '1' to "L7T", 'L' to "1", '5' to "S", 'S' to "5", '8' to "B", 'B' to "8",
        '2' to "Z", 'Z' to "2", '6' to "G", 'G' to "6", '4' to "A", 'A' to "4", '7' to "1T", 'T' to "17",
        'U' to "V", 'V' to "U", 'M' to "N", 'N' to "M", 'H' to "N", 'E' to "F", 'F' to "E", 'C' to "G",
    )

    /**
     * Cleans an OCR'd VIN: I/O/Q can't appear in VINs (they're 1/0/0). If the check digit then
     * fails, tries changing one commonly-confused character until it passes. Returns null if the
     * text can't be a VIN at all.
     */
    fun repairVin(raw: String): String? {
        val v = raw.uppercase().filter { it.isLetterOrDigit() }.map { when (it) { 'O', 'Q' -> '0'; 'I' -> '1'; else -> it } }.joinToString("")
        if (v.length != 17) return null
        if (vinValid(v)) return v
        // Only North American VINs (WMI starting 1-5) are guaranteed to carry a check digit.
        if (v[0] !in '1'..'5') return v
        for (i in v.indices) for (alt in CONFUSE[v[i]].orEmpty()) {
            val t = v.substring(0, i) + alt + v.substring(i + 1)
            if (vinValid(t)) return t
        }
        return v // non-North-American VINs have no check digit; keep as read
    }

    // ---- Passport MRZ (ICAO 9303: weights 7,3,1) ----

    private fun mrzValue(c: Char): Int = when (c) {
        in '0'..'9' -> c - '0'
        in 'A'..'Z' -> c - 'A' + 10
        '<' -> 0
        else -> -1
    }

    fun mrzCheck(field: String): Int? {
        var sum = 0
        val w = intArrayOf(7, 3, 1)
        for ((i, c) in field.withIndex()) { val x = mrzValue(c); if (x < 0) return null; sum += x * w[i % 3] }
        return sum % 10
    }

    fun mrzValid(field: String, check: Char): Boolean = check.isDigit() && mrzCheck(field) == check - '0'

    /** Repairs an MRZ field so it matches its check digit, trying one confused character at a time. */
    fun repairMrz(field: String, check: Char, digitsOnly: Boolean): String {
        val base = if (digitsOnly) field.map { when (it) { 'O', 'Q', 'D' -> '0'; 'I', 'L' -> '1'; 'S' -> '5'; 'B' -> '8'; 'Z' -> '2'; 'G' -> '6'; else -> it } }.joinToString("") else field
        if (mrzValid(base, check)) return base
        for (i in base.indices) for (alt in CONFUSE[base[i]].orEmpty()) {
            if (digitsOnly && !alt.isDigit()) continue
            val t = base.substring(0, i) + alt + base.substring(i + 1)
            if (mrzValid(t, check)) return t
        }
        return base
    }
}
