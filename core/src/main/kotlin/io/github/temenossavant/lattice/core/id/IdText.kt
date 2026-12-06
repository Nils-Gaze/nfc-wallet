package io.github.temenossavant.lattice.core.id

/**
 * Picks ID fields out of text read from a photo (OCR). OCR is never perfect, so this only fills
 * what it's fairly sure about and the user checks the form before saving.
 *
 * Understands: US Social Security cards, passports (the two machine-readable lines at the
 * bottom), and labelled dates/numbers on other cards (DOB, EXP, ISS, DL/ID numbers).
 */
object IdText {
    /**
     * @param hint the kind of document the user said this is; its reader is tried first, which is
     *        more reliable than guessing from keywords in imperfect OCR text.
     */
    fun parse(raw: String, hint: IdKind? = null): ScannedId? {
        val text = raw.replace('\r', '\n')
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) return null
        when (hint) {
            IdKind.PASSPORT -> mrz(lines)
            IdKind.SSN -> ssn(lines)
            IdKind.INSURANCE -> vehicleDoc(lines, insurance = true)
            IdKind.REGISTRATION -> vehicleDoc(lines, insurance = false)
            else -> null
        }?.let { return it }
        mrz(lines)?.let { return it }
        val upper = text.uppercase()
        if ("SOCIAL SECURITY" in upper || "ESTABLISHED FOR" in upper) ssn(lines)?.let { return it }
        if (Regex("INSURANCE|POLICY|INSURED|NAIC|INSURER").containsMatchIn(upper)) vehicleDoc(lines, insurance = true)?.let { return it }
        if (Regex("REGISTRATION|\\bVIN\\b|PLATE|LICENSE NO|VEHICLE").containsMatchIn(upper)) vehicleDoc(lines, insurance = false)?.let { return it }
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

    // ---- Vehicle registration and auto insurance cards ----

    /** 17 characters, letters except I/O/Q, with at least a few digits. */
    private val VIN = Regex("""(?<![A-Z0-9])([A-HJ-NPR-Z0-9]{17})(?![A-Z0-9])""")

    internal fun vehicleDoc(lines: List<String>, insurance: Boolean): ScannedId? {
        val upperLines = lines.map { it.uppercase() }
        fun valueAfter(vararg labels: String, pattern: Regex = Regex("[A-Z0-9][A-Z0-9\\- ]{2,24}[A-Z0-9]")): String? {
            for ((i, u) in upperLines.withIndex()) {
                for (lab in labels) {
                    val at = Regex("(?<![A-Z])" + Regex.escape(lab) + "(?![A-Z])").find(u) ?: continue
                    val rest = u.substring(at.range.last + 1).trimStart(' ', ':', '#', '.', '-')
                    pattern.find(rest)?.let { return it.value.trim() }
                    upperLines.getOrNull(i + 1)?.let { next -> pattern.find(next)?.let { return it.value.trim() } }
                }
            }
            return null
        }
        fun isVin(t: String) = t.length == 17 && t.count(Char::isDigit) >= 5 && Checksums.repairVin(t)?.let { VIN.matches(it) } == true
        val vin = upperLines.firstNotNullOfOrNull { l ->
            val tokens = l.split(Regex("[^A-Z0-9]+")).filter { it.isNotEmpty() }
            tokens.firstOrNull(::isVin)
                ?: tokens.joinToString("").let { joined -> Regex("[A-Z0-9]{17}").findAll(joined.replace(Regex("^.*?VIN"), "")).map { it.value }.firstOrNull(::isVin) }
        }?.let { Checksums.repairVin(it) }
        val plate = valueAfter("PLATE", "LICENSE PLATE", "PLATE NO", "LIC NO", "LICENSE NO", pattern = Regex("[A-Z0-9]{2,8}"))
        val year = Regex("(?<!\\d)(19[5-9]\\d|20[0-4]\\d)(?!\\d)")
        val vehicle = upperLines.firstNotNullOfOrNull { l ->
            if (!Regex("MAKE|MODEL|YEAR|VEHICLE|\\bYR\\b").containsMatchIn(l)) null
            else l.replace(Regex("\\b(YEAR|MAKE|MODEL|VEHICLE|YR|DESCRIPTION)\\b[:/]?"), " ").replace(Regex("\\s+"), " ").trim()
                .takeIf { it.length in 3..40 && year.containsMatchIn(it) }
        } ?: upperLines.firstNotNullOfOrNull { l -> Regex("(19[5-9]\\d|20[0-4]\\d)\\s+([A-Z]{3,}(?:\\s+[A-Z0-9\\-]{2,}){0,2})").find(l)?.value }
        val dates = generic(lines)
        if (insurance) {
            val policy = valueAfter("POLICY NUMBER", "POLICY NO", "POLICY #", "POLICY", "POL NO", "POL #", "POL")
            val naic = valueAfter("NAIC", "NAIC NO", "NAIC #", pattern = Regex("\\d{5}"))
            val company = lines.firstOrNull { l ->
                val u = l.uppercase()
                Regex("INSURANCE (COMPANY|CO|GROUP)|MUTUAL|CASUALTY|INDEMNITY|ASSURANCE|UNDERWRITERS").containsMatchIn(u) && l.count { it.isLetter() } >= 6
            }?.trim()
            val insured = valueAfter("INSURED", "NAMED INSURED", "NAME OF INSURED", pattern = Regex("[A-Z][A-Z' \\-]{3,40}[A-Z]"))
            val eff = dateFor(lines, "EFFECTIVE", "EFF", "FROM")
            val exp = dateFor(lines, "EXPIRATION", "EXPIRES", "EXP", "TO")
            if (policy == null && vin == null && company == null) return null
            return ScannedId(
                documentType = "Insurance card",
                fullName = insured?.let(::titleCase).orEmpty(),
                documentNumber = policy.orEmpty(),
                issuer = company?.let(::titleCase).orEmpty(),
                issueDate = eff,
                expiryDate = exp.ifEmpty { dates?.expiryDate.orEmpty() },
                vin = vin.orEmpty(),
                vehicle = vehicle?.let(::titleCase).orEmpty(),
                extras = listOfNotNull(naic?.let { "NAIC: $it" }),
            )
        }
        val owner = valueAfter("OWNER", "REGISTERED OWNER", "NAME", pattern = Regex("[A-Z][A-Z' \\-]{3,40}[A-Z]"))
        if (plate == null && vin == null) return null
        return ScannedId(
            documentType = "Vehicle registration",
            fullName = owner?.let(::titleCase).orEmpty(),
            documentNumber = plate.orEmpty(),
            issueDate = dates?.issueDate.orEmpty(),
            expiryDate = dateFor(lines, "EXPIRES", "EXPIRATION", "EXP", "VALID THRU", "VALID THROUGH").ifEmpty { dates?.expiryDate.orEmpty() },
            vin = vin.orEmpty(),
            vehicle = vehicle?.let(::titleCase).orEmpty(),
        )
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
        // Each of these fields has a check digit; use it to correct misread characters.
        val number = Checksums.repairMrz(l2.substring(0, 9), digit(l2[9]), digitsOnly = false).replace("<", "")
        val nationality = l2.substring(10, 13).replace("<", "")
        val dob = mrzDate(Checksums.repairMrz(l2.substring(13, 19), digit(l2[19]), digitsOnly = true), past = true)
        val sex = l2[20]
        val exp = mrzDate(Checksums.repairMrz(l2.substring(21, 27), digit(l2[27]), digitsOnly = true), past = false)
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

    private fun dateFor(lines: List<String>, vararg labels: String): String {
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

    private fun generic(lines: List<String>): ScannedId? {
        fun dateAfter(vararg labels: String) = dateFor(lines, *labels)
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

    private fun digit(c: Char) = when (c) { 'O', 'Q', 'D' -> '0'; 'I', 'L' -> '1'; 'S' -> '5'; 'B' -> '8'; 'Z' -> '2'; 'G' -> '6'; else -> c }

    /**
     * Reads several OCR passes of the same photo (different clean-ups and layouts) and combines
     * them: the pass that found the most fields leads, and blanks are filled from the others.
     */
    fun parseBest(texts: List<String>, hint: IdKind? = null): ScannedId? {
        val results = texts.mapNotNull { parse(it, hint) }
        if (results.isEmpty()) return null
        fun score(r: ScannedId) = listOf(r.fullName, r.documentNumber, r.issuer, r.dateOfBirth, r.issueDate, r.expiryDate, r.address, r.vin, r.vehicle)
            .count { it.isNotBlank() } + (if (r.vin.isNotEmpty() && Checksums.vinValid(r.vin)) 2 else 0)
        // Same document type as the majority, so one odd pass can't flip a passport into "ID".
        val type = results.groupingBy { it.documentType }.eachCount().maxByOrNull { it.value }?.key
        val sorted = results.filter { it.documentType == type }.sortedByDescending(::score)
        fun pick(get: (ScannedId) -> String): String {
            // Most common non-blank value; ties go to the best-scoring pass.
            val vals = sorted.map(get).filter { it.isNotBlank() }
            if (vals.isEmpty()) return ""
            val counts = vals.groupingBy { it }.eachCount()
            val top = counts.values.max()
            return vals.first { counts[it] == top }
        }
        val best = sorted.first()
        return best.copy(
            fullName = pick { it.fullName }, documentNumber = pick { it.documentNumber }, issuer = pick { it.issuer },
            dateOfBirth = pick { it.dateOfBirth }, issueDate = pick { it.issueDate }, expiryDate = pick { it.expiryDate },
            address = pick { it.address }, vin = pick { it.vin }, vehicle = pick { it.vehicle },
            extras = sorted.flatMap { it.extras }.distinctBy { it.substringBefore(':') },
        )
    }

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
