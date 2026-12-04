package io.github.temenossavant.lattice.core.id

/** Fields read from an ID, ready to drop into the ID form. Blank means "not found". */
data class ScannedId(
    val documentType: String = "",
    val fullName: String = "",
    val documentNumber: String = "",
    val issuer: String = "",
    val dateOfBirth: String = "",
    val issueDate: String = "",
    val expiryDate: String = "",
    val address: String = "",
    val vin: String = "",
    val vehicle: String = "",
    /** Extra lines for the notes (class, sex, height, eyes...). */
    val extras: List<String> = emptyList(),
)

/**
 * Reads the PDF417 barcode on the back of US and Canadian driver's licences and ID cards
 * (AAMVA DL/ID Card Design Standard, versions 1 to 10). Everything happens on the device.
 */
object Aamva {
    /** True if this looks like the text of an AAMVA licence barcode. */
    fun looksLike(text: String): Boolean =
        text.startsWith("@") && (text.contains("ANSI ") || text.contains("AAMVA")) && Regex("""DAQ|DCS|DAA""").containsMatchIn(text)

    fun parse(text: String): ScannedId? {
        if (!looksLike(text)) return null
        val e = elements(text)
        if (e.isEmpty()) return null
        val country = e["DCG"].orEmpty().uppercase()
        val canadian = country == "CAN"

        // Name: separate fields (v2+) or one "LAST,FIRST,MIDDLE" / "LAST$FIRST$MIDDLE" field (v1).
        val first = e["DAC"] ?: e["DCT"]?.replace(',', ' ')
        val middle = e["DAD"]
        val last = e["DCS"] ?: e["DAB"]
        val name = if (first != null || last != null) {
            listOfNotNull(first, middle, last)
        } else {
            e["DAA"]?.split(',', '$')?.map { it.trim() }?.let { p -> (p.drop(1) + p.take(1)) }.orEmpty()
        }.map { it.trim() }.filter { it.isNotEmpty() && !it.equals("NONE", true) && !it.equals("unavl", true) && !it.equals("unavail", true) }
            .joinToString(" ") { titleCase(it) }

        val header = text.take(60)
        val type = when {
            Regex("""DL\d{8}""").containsMatchIn(header) || e.containsKey("DCA") && !e["DCA"].isNullOrBlank() && !header.contains("ID0") -> "Driver's licence"
            Regex("""ID\d{8}""").containsMatchIn(header) -> "ID card"
            else -> "Driver's licence"
        }

        val state = e["DAJ"].orEmpty().trim().uppercase()
        val issuer = REGIONS[state]?.let { if (country.isNotEmpty() && country != "USA" && country != "CAN") "$it, $country" else it } ?: state

        val street = listOfNotNull(e["DAG"], e["DAH"]).map { titleCase(it.trim()) }.filter { it.isNotEmpty() }
        val zip = e["DAK"].orEmpty().trim().let { z ->
            // US ZIPs are often padded "940431234" or "94043    "; show ZIP or ZIP+4.
            val d = z.filter { it.isLetterOrDigit() }
            if (!canadian && d.length == 9 && d.all(Char::isDigit) && !d.endsWith("0000")) "${d.take(5)}-${d.drop(5)}"
            else if (!canadian && d.length >= 5 && d.take(5).all(Char::isDigit)) d.take(5) else z
        }
        val cityLine = listOf(e["DAI"]?.trim()?.let(::titleCase).orEmpty(), listOf(state, zip).filter { it.isNotBlank() }.joinToString(" "))
            .filter { it.isNotBlank() }.joinToString(", ")
        val address = (street + listOf(cityLine)).filter { it.isNotBlank() }.joinToString("\n")

        val extras = buildList {
            e["DCA"]?.trim()?.takeIf { it.isNotEmpty() && !it.equals("NONE", true) }?.let { add("Class: $it") }
            e["DCB"]?.trim()?.takeIf { it.isNotEmpty() && !it.equals("NONE", true) }?.let { add("Restrictions: $it") }
            e["DCD"]?.trim()?.takeIf { it.isNotEmpty() && !it.equals("NONE", true) }?.let { add("Endorsements: $it") }
            when (e["DBC"]?.trim()?.uppercase()) {
                "1", "M" -> add("Sex: M"); "2", "F" -> add("Sex: F"); "9", "X" -> add("Sex: X")
            }
            e["DAU"]?.trim()?.takeIf { it.isNotEmpty() }?.let { add("Height: ${height(it)}") }
            e["DAY"]?.trim()?.takeIf { it.isNotEmpty() && !it.equals("UNK", true) }?.let { add("Eyes: ${EYES[it.uppercase()] ?: it}") }
            e["DCF"]?.trim()?.takeIf { it.isNotEmpty() && !it.equals("NONE", true) }?.let { add("Document discriminator: $it") }
        }

        return ScannedId(
            documentType = type,
            fullName = name,
            documentNumber = e["DAQ"].orEmpty().trim(),
            issuer = issuer,
            dateOfBirth = date(e["DBB"], canadian),
            issueDate = date(e["DBD"], canadian),
            expiryDate = date(e["DBA"], canadian),
            address = address,
            extras = extras,
        )
    }

    /** Element id (3 letters) -> value. Elements are separated by line feeds (or other control chars). */
    internal fun elements(text: String): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        // Subfiles start with "DL" or "ID" right before the first element on some licences ("DLDAQ123...").
        text.split('\n', '\r', '\u001e', '\u001c', '\u001d').forEach { raw ->
            var line = raw.trim()
            val sub = Regex("""^(?:.*?\d{4})?(DL|ID|Z[A-Z])(?=D[A-Z]{2})""").find(line)
            if (sub != null && line.length > sub.range.last + 4) line = line.substring(sub.range.last + 1)
            if (line.length >= 3 && line.substring(0, 3).all { it.isUpperCase() && it.isLetter() } && line[0] == 'D') {
                val key = line.substring(0, 3)
                if (!out.containsKey(key)) out[key] = line.substring(3)
            }
        }
        return out
    }

    /** MMDDCCYY (USA) or CCYYMMDD (Canada) -> yyyy-MM-dd. Falls back to guessing from the digits. */
    internal fun date(v: String?, canadian: Boolean): String {
        val d = v?.filter(Char::isDigit) ?: return ""
        if (d.length != 8) return ""
        fun ok(y: String, m: String, day: String) =
            m.toInt() in 1..12 && day.toInt() in 1..31 && y.toInt() in 1900..2200
        val ymd = Triple(d.substring(0, 4), d.substring(4, 6), d.substring(6, 8))
        val mdy = Triple(d.substring(4, 8), d.substring(0, 2), d.substring(2, 4))
        val pick = if (canadian) listOf(ymd, mdy) else listOf(mdy, ymd)
        val (y, m, day) = pick.firstOrNull { ok(it.first, it.second, it.third) } ?: return ""
        return "$y-$m-$day"
    }

    /** "070 in" / "070" -> 5'10"; "178 cm" stays metric. */
    internal fun height(v: String): String {
        val n = v.filter(Char::isDigit).toIntOrNull() ?: return v
        return if (v.contains("cm", true)) "$n cm" else if (n in 36..96) "${n / 12}'${n % 12}\"" else v
    }

    private fun titleCase(s: String) = s.lowercase().split(' ').joinToString(" ") { w ->
        w.split('-').joinToString("-") { p -> p.split('\'').joinToString("'") { it.replaceFirstChar(Char::uppercase) } }
    }

    private val EYES = mapOf(
        "BLK" to "Black", "BLU" to "Blue", "BRO" to "Brown", "GRY" to "Grey", "GRN" to "Green",
        "HAZ" to "Hazel", "MAR" to "Maroon", "PNK" to "Pink", "DIC" to "Dichromatic",
    )

    private val REGIONS = mapOf(
        "AL" to "Alabama", "AK" to "Alaska", "AZ" to "Arizona", "AR" to "Arkansas", "CA" to "California", "CO" to "Colorado",
        "CT" to "Connecticut", "DE" to "Delaware", "DC" to "District of Columbia", "FL" to "Florida", "GA" to "Georgia",
        "HI" to "Hawaii", "ID" to "Idaho", "IL" to "Illinois", "IN" to "Indiana", "IA" to "Iowa", "KS" to "Kansas",
        "KY" to "Kentucky", "LA" to "Louisiana", "ME" to "Maine", "MD" to "Maryland", "MA" to "Massachusetts",
        "MI" to "Michigan", "MN" to "Minnesota", "MS" to "Mississippi", "MO" to "Missouri", "MT" to "Montana",
        "NE" to "Nebraska", "NV" to "Nevada", "NH" to "New Hampshire", "NJ" to "New Jersey", "NM" to "New Mexico",
        "NY" to "New York", "NC" to "North Carolina", "ND" to "North Dakota", "OH" to "Ohio", "OK" to "Oklahoma",
        "OR" to "Oregon", "PA" to "Pennsylvania", "RI" to "Rhode Island", "SC" to "South Carolina", "SD" to "South Dakota",
        "TN" to "Tennessee", "TX" to "Texas", "UT" to "Utah", "VT" to "Vermont", "VA" to "Virginia", "WA" to "Washington",
        "WV" to "West Virginia", "WI" to "Wisconsin", "WY" to "Wyoming", "PR" to "Puerto Rico", "GU" to "Guam",
        "VI" to "U.S. Virgin Islands", "AS" to "American Samoa", "MP" to "Northern Mariana Islands",
        "AB" to "Alberta", "BC" to "British Columbia", "MB" to "Manitoba", "NB" to "New Brunswick",
        "NL" to "Newfoundland and Labrador", "NS" to "Nova Scotia", "NT" to "Northwest Territories", "NU" to "Nunavut",
        "ON" to "Ontario", "PE" to "Prince Edward Island", "QC" to "Quebec", "SK" to "Saskatchewan", "YT" to "Yukon",
    )
}
