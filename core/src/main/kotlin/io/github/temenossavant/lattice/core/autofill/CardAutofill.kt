package io.github.temenossavant.lattice.core.autofill

/** Payment-form fields Lattice knows how to fill. */
enum class CardField { NUMBER, EXPIRY_DATE, EXPIRY_MONTH, EXPIRY_YEAR, HOLDER, SECURITY_CODE }

/**
 * Everything Android tells us about one input field, from native apps (autofillHints, view id)
 * and from browsers (HTML autocomplete / name / id attributes).
 */
data class FieldInfo(
    val autofillHints: List<String> = emptyList(),
    val autocomplete: String? = null,
    val identifiers: List<String> = emptyList(),
    val label: String? = null,
)

/**
 * Decides which fields of a form are card fields. Explicit signals (autofill hints, HTML
 * autocomplete) win; otherwise it falls back to name/id/label heuristics. Pure Kotlin so it
 * can be unit-tested.
 */
object CardFieldClassifier {
    private fun norm(s: String) = s.lowercase().filter { it.isLetterOrDigit() }

    private val explicit = mapOf(
        // Android View.AUTOFILL_HINT_* constants
        "creditcardnumber" to CardField.NUMBER,
        "creditcardexpirationdate" to CardField.EXPIRY_DATE,
        "creditcardexpirationmonth" to CardField.EXPIRY_MONTH,
        "creditcardexpirationyear" to CardField.EXPIRY_YEAR,
        "creditcardsecuritycode" to CardField.SECURITY_CODE,
        // HTML autocomplete tokens
        "ccnumber" to CardField.NUMBER,
        "ccexp" to CardField.EXPIRY_DATE,
        "ccexpmonth" to CardField.EXPIRY_MONTH,
        "ccexpyear" to CardField.EXPIRY_YEAR,
        "cccsc" to CardField.SECURITY_CODE,
        "ccname" to CardField.HOLDER,
    )

    fun classify(f: FieldInfo): CardField? {
        for (h in f.autofillHints + listOfNotNull(f.autocomplete)) {
            // autocomplete can be "billing cc-number" etc: check each token
            for (tok in h.split(' ')) explicit[norm(tok)]?.let { return it }
        }
        val words = (f.identifiers + listOfNotNull(f.label)).map(::norm).filter { it.isNotEmpty() }
        if (words.isEmpty()) return null
        fun any(vararg keys: String) = words.any { w -> keys.any { w.contains(it) } }
        fun exact(vararg keys: String) = words.any { it in keys }
        return when {
            any("cvc", "cvv", "csc", "securitycode", "cardverification") -> CardField.SECURITY_CODE
            any("nameoncard", "cardholder", "cardname", "holdername", "ccname") -> CardField.HOLDER
            any("cardnumber", "ccnum", "cardno", "creditcardnum", "debitcardnum", "kartennummer", "numerodetarjeta") ||
                exact("pan", "cc", "card", "creditcard") -> CardField.NUMBER
            any("expmonth", "expirymonth", "expirationmonth", "ccmonth", "cardmonth") || exact("mm", "month") -> CardField.EXPIRY_MONTH
            any("expyear", "expiryyear", "expirationyear", "ccyear", "cardyear") || exact("yy", "yyyy", "year") -> CardField.EXPIRY_YEAR
            any("expir", "mmyy", "validthru", "validuntil", "ccexp", "cardexp") || exact("exp", "expiry") -> CardField.EXPIRY_DATE
            else -> null
        }
    }
}

/** Formatting values for card forms, and reading them back when the user saves a new card. */
object CardFill {
    /** "MM/YY" by default; adapts to the field's max length. */
    fun expiryText(month: Int, year: Int, maxLength: Int = 0): String = when (maxLength) {
        4 -> "%02d%02d".format(month, year % 100)
        6 -> "%02d%04d".format(month, year)
        in 7..Int.MAX_VALUE -> "%02d/%04d".format(month, year).let { if (maxLength == 7) it else "%02d/%02d".format(month, year % 100) }
        else -> "%02d/%02d".format(month, year % 100)
    }

    fun yearText(year: Int, maxLength: Int = 0): String = if (maxLength == 2) "%02d".format(year % 100) else year.toString()

    fun monthText(month: Int): String = "%02d".format(month)

    /** Index of the dropdown option that means [value] (a month 1-12 or a year), or null. */
    fun listIndex(options: List<String>, value: Int, isYear: Boolean): Int? {
        val targets = if (isYear) setOf(value, value % 100) else setOf(value)
        val monthNames = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
        options.forEachIndexed { i, raw ->
            val o = raw.trim().lowercase()
            val n = Regex("\\d+").find(o)?.value?.toIntOrNull()
            if (n != null && n in targets && (isYear || n in 1..12)) return i
            if (!isYear && n == null && o.startsWith(monthNames[value - 1])) return i
        }
        return null
    }

    /** Parses "MM/YY", "MMYY", "MM/YYYY", "MM - YY". Returns (month, fullYear) or null. */
    fun parseExpiry(text: String): Pair<Int, Int>? {
        val d = text.filter(Char::isDigit)
        val (m, y) = when (d.length) {
            3 -> d.substring(0, 1).toInt() to 2000 + d.substring(1).toInt()
            4 -> d.substring(0, 2).toInt() to 2000 + d.substring(2).toInt()
            6 -> d.substring(0, 2).toInt() to d.substring(2).toInt()
            else -> return null
        }
        return if (m in 1..12 && y in 2000..2099) m to y else null
    }

    fun parseYear(text: String): Int? {
        val n = text.filter(Char::isDigit).toIntOrNull() ?: return null
        return when (n) { in 0..99 -> 2000 + n; in 2000..2099 -> n; else -> null }
    }

    fun parseMonth(text: String): Int? {
        val n = text.filter(Char::isDigit).toIntOrNull()
        if (n != null) return n.takeIf { it in 1..12 }
        val names = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
        val i = names.indexOfFirst { text.trim().lowercase().startsWith(it) }
        return if (i >= 0) i + 1 else null
    }
}
