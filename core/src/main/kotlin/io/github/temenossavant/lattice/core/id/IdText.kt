package io.github.temenossavant.lattice.core.id

/**
 * Picks ID fields out of text read from a photo (OCR). OCR is never perfect, so this only fills
 * what it's fairly sure about and the user checks the form before saving.
 *
 * Understands: US Social Security cards, passports (the two machine-readable lines at the
 * bottom), and labelled dates/numbers on other cards (DOB, EXP, ISS, DL/ID numbers).
 */
object IdText {
    fun parse(raw: String): ScannedId? {
        val text = raw.replace('\r', '\n')
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) return null
        mrz(lines)?.let { return it }
        val upper = text.uppercase()
        if ("SOCIAL SECURITY" in upper || "ESTABLISHED FOR" in upper) ssn(lines)?.let { return it }
        return generic(lines)
    }

    // ---- Social Security card ----

    private val SSN = Regex("""(?<!\d)(\d{3})[\s\-–.]{0,2}(\d{2})[\s\-–.]{0,2}(\d{4})(?!\d)""")

    private fun ssn(lines: List<String>): ScannedId? {
        val number = lines.firstNotNullOfOrNull { l -> SSN.find(fixDigits(l))?.let { "${it.groupValues[1]}-${it.groupValues[2]}-${it.groupValues[3]}" } }
        val after = lines.indexOfFirst { "ESTABLISHED" in it.uppercase() }
        val sig = lines.indexOfFirst { "SIGNATURE" in it.uppercase() }
        val candidates = buildList {
            if (after >= 0) addAll(lines.drop(after + 1))
            if (sig > 0) add(lines[sig - 1])
        }
        val name = candidates.firstOrNull(::looksLikeName)?.let(::titleCase).orEmpty()
        if (number == null && name.isEmpty()) return null
        return ScannedId(documentType = "Social Security card", fullName = name, documentNumber = number.orEmpty(), issuer = "Social Security Administration")
    }

    private fun looksLikeName(l: String): Boolean {
        val u = l.uppercase()
        if (listOf("SOCIAL", "SECURITY", "ESTABLISHED", "SIGNATURE", "NUMBER", "UNITED STATES", "ADMINISTRATION").any { it in u }) return false
        val letters = l.count { it.isLetter() }
        val words = l.split(' ').filter { it.isNotBlank() }
        return letters >= 4 && letters >= l.count { !it.isWhitespace() } * 0.85 && words.size in 2..5
    }

    // ---- Passport machine-readable zone (TD3: 2 lines of 44) ----

    private fun mrz(lines: List<String>): ScannedId? {
        val cleaned = lines.map { it.replace(" ", "").uppercase().replace('«', '<') }
        val i = cleaned.indexOfFirst { it.startsWith("P") && it.length >= 40 && it.count { c -> c == '<' } >= 5 }
        if (i < 0 || i + 1 >= cleaned.size) return null
        val l1 = cleaned[i].padEnd(44, '<').take(44)
        val l2 = cleaned[i + 1].padEnd(44, '<').take(44)
        if (l2.count { it.isDigit() } < 12) return null
        val country = l1.substring(2, 5).replace("<", "")
        val names = l1.substring(5).split("<<", limit = 2)
        val surname = names[0].replace('<', ' ').trim()
        val given = names.getOrNull(1)?.replace('<', ' ')?.trim().orEmpty()
        val number = l2.substring(0, 9).replace("<", "")
        val nationality = l2.substring(10, 13).replace("<", "")
        val dob = mrzDate(fixDigits(l2.substring(13, 19)), past = true)
        val sex = l2[20]
        val exp = mrzDate(fixDigits(l2.substring(21, 27)), past = false)
        return ScannedId(
            documentType = "Passport",
            fullName = titleCase(listOf(given, surname).filter { it.isNotEmpty() }.joinToString(" ").replace(Regex("[^A-Z ]"), "")),
            documentNumber = number,
            issuer = country,
            dateOfBirth = dob,
            expiryDate = exp,
            extras = listOfNotNull(
                nationality.takeIf { it.isNotEmpty() }?.let { "Nationality: $it" },
                sex.takeIf { it == 'M' || it == 'F' || it == 'X' }?.let { "Sex: $it" },
            ),
        )
    }

    private fun mrzDate(d: String, past: Boolean): String {
        if (d.length != 6 || !d.all(Char::isDigit)) return ""
        val yy = d.take(2).toInt()
        val m = d.substring(2, 4).toInt()
        val day = d.substring(4, 6).toInt()
        if (m !in 1..12 || day !in 1..31) return ""
        val thisYear = java.time.LocalDate.now().year % 100
        val century = if (past) (if (yy > thisYear) 1900 else 2000) else 2000
        return "%04d-%02d-%02d".format(century + yy, m, day)
    }

    // ---- Other cards: labelled fields ----

    private val DATE = Regex("""(?<!\d)(\d{1,2})[/\-.](\d{1,2})[/\-.](\d{4}|\d{2})(?!\d)""")
    private val ISO = Regex("""(?<!\d)(\d{4})[/\-.](\d{1,2})[/\-.](\d{1,2})(?!\d)""")

    private fun generic(lines: List<String>): ScannedId? {
        fun dateAfter(vararg labels: String): String {
            for ((idx, l) in lines.withIndex()) {
                val u = l.uppercase()
                val at = labels.map { lab -> Regex("""(?<![A-Z])$lab(?![A-Z])""").find(u)?.range?.last ?: -1 }.filter { it >= 0 }.minOrNull() ?: continue
                val rest = fixDigits(l.substring(at + 1)) + " " + fixDigits(lines.getOrNull(idx + 1).orEmpty())
                ISO.find(rest)?.let { return iso(it.groupValues[1].toInt(), it.groupValues[2].toInt(), it.groupValues[3].toInt()) }
                DATE.find(rest)?.let { m ->
                    var y = m.groupValues[3].toInt()
                    if (y < 100) y += if (y > java.time.LocalDate.now().year % 100 + 20) 1900 else 2000
                    return iso(y, m.groupValues[1].toInt(), m.groupValues[2].toInt())
                }
            }
            return ""
        }
        val dob = dateAfter("DOB", "BIRTH", "BORN", "DATE OF BIRTH")
        val exp = dateAfter("EXP", "EXPIRES", "EXPIRY", "EXPIRATION", "VALID UNTIL")
        val iss = dateAfter("ISS", "ISSUED", "ISSUE DATE")
        val number = lines.firstNotNullOfOrNull { l ->
            Regex("""(?<![A-Z])(?:DL|LIC|LICENSE|LICENCE|ID|NO|NUMBER|DOC)\s*(?:NO\.?|#|NUMBER)?\s*[:#.]?\s*([A-Z0-9][A-Z0-9\- ]{4,18}[A-Z0-9])""")
                .find(l.uppercase())?.groupValues?.get(1)?.replace(" ", "")?.takeIf { s -> s.count(Char::isDigit) >= 4 }
        }.orEmpty()
        // Labelled names: "LN SMITH" / "FN JANE", or "NAME JANE SMITH".
        fun after(label: String) = lines.firstNotNullOfOrNull { l ->
            Regex("""^(?:\d+\s*)?$label\s*[:.]?\s+([A-Za-z][A-Za-z' \-]+)$""", RegexOption.IGNORE_CASE).find(l)?.groupValues?.get(1)?.trim()
        }
        val name = after("NAME") ?: listOfNotNull(after("FN"), after("LN")).joinToString(" ").ifBlank { null }
        val result = ScannedId(fullName = name?.let(::titleCase).orEmpty(), documentNumber = number, dateOfBirth = dob, issueDate = iss, expiryDate = exp)
        return result.takeIf { it != ScannedId() }
    }

    private fun iso(y: Int, m: Int, d: Int) = if (m in 1..12 && d in 1..31 && y in 1900..2200) "%04d-%02d-%02d".format(y, m, d) else ""

    /** Common OCR confusions inside numbers. */
    private fun fixDigits(s: String) = s.map {
        when (it) { 'O', 'o', 'Q', 'D' -> '0'; 'I', 'l', '|' -> '1'; 'S' -> '5'; 'B' -> '8'; 'Z' -> '2'; else -> it }
    }.joinToString("").let { fixed ->
        // Only use the fixed version where it sits between digits, so words stay words.
        buildString {
            for (i in s.indices) {
                val c = s[i]
                val near = (i > 0 && s[i - 1].isDigit()) || (i + 1 < s.length && s[i + 1].isDigit())
                append(if (!c.isDigit() && near) fixed[i] else c)
            }
        }
    }

    private fun titleCase(s: String) = s.trim().lowercase().split(Regex("\\s+")).joinToString(" ") { w ->
        w.split('-').joinToString("-") { p -> p.replaceFirstChar(Char::uppercase) }
    }
}
