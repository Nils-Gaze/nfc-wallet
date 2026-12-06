package io.github.temenossavant.lattice.core.id

/**
 * Reads the QR or PDF417 code printed on many auto insurance ID cards and vehicle registrations.
 * There's no single format: insurers and states use labelled key/value text, delimited fields
 * ("|", "^", "~", tabs...) or bare values in a fixed order. So this splits the content into
 * fields, runs the same labelled reader used for photos, and then fills gaps from unlabelled
 * fields: the VIN (check digit verified), dates, and a "year make model" run.
 */
object VehicleBarcode {
    private val DELIMS = Regex("[|~^*;\\t\\r\\n\\u001c\\u001d\\u001e\\u001f]+")
    private val YEAR = Regex("(19[5-9]\\d|20[0-4]\\d)")

    fun parse(raw: String, insurance: Boolean): ScannedId? {
        val text = raw.trim()
        if (text.isEmpty()) return null
        // A licence-style AAMVA barcode: take what it has (name, address, dates).
        Aamva.parse(text)?.let { base -> return withVehicle(base, text, insurance) }
        val fields = text.split(DELIMS).map { it.trim() }.filter { it.isNotEmpty() }
        // "KEY=VALUE" / "KEY: VALUE" pairs become labelled lines the text reader understands.
        val lines = fields.map { f -> f.replace(Regex("^([A-Za-z][A-Za-z #._]{1,30})\\s*[=:]\\s*"), "$1: ") }
        val labelled = IdText.vehicleDoc(lines, insurance)
        return withVehicle(labelled ?: ScannedId(documentType = docType(insurance)), fields.joinToString("\n"), insurance, fields)
            .takeIf { it.vin.isNotEmpty() || it.documentNumber.isNotEmpty() || it.vehicle.isNotEmpty() || it.fullName.isNotEmpty() }
    }

    private fun docType(insurance: Boolean) = if (insurance) "Insurance card" else "Vehicle registration"

    private fun withVehicle(base: ScannedId, text: String, insurance: Boolean, fields: List<String> = text.lines()): ScannedId {
        val upper = fields.map { it.uppercase() }
        val found = findVin(upper)
        val vin = found?.takeIf(Checksums::vinValid) ?: base.vin.ifEmpty { found.orEmpty() }
        val vehicle = base.vehicle.ifEmpty { yearMakeModel(upper).orEmpty() }
        val dates = upper.mapNotNull(::bareDate).distinct().sorted()
        var issue = base.issueDate
        var expiry = base.expiryDate
        // Unlabelled dates: on an insurance card the earliest is the effective date and the latest
        // the expiry; registrations work the same way (issued / expires).
        if (dates.size >= 2) {
            if (issue.isEmpty()) issue = dates.first()
            if (expiry.isEmpty()) expiry = dates.last()
        }
        return base.copy(
            documentType = base.documentType.ifEmpty { docType(insurance) }.let { if (Aamva.looksLike(text)) docType(insurance) else it },
            vin = vin, vehicle = vehicle, issueDate = issue, expiryDate = expiry,
        )
    }

    /**
     * A 17-character VIN anywhere in the fields; check-digit-valid ones win. Barcodes carry their
     * own error correction, so unlike OCR there's no need to guess at misread characters.
     */
    internal fun findVin(fields: List<String>): String? {
        val candidates = fields.flatMap { f ->
            Regex("(?<![A-Z0-9])[A-Z0-9]{17}(?![A-Z0-9])").findAll(f).map { it.value }.toList()
        }.filter { c -> c.count(Char::isDigit) >= 5 && c.any(Char::isLetter) }
        return candidates.firstOrNull(Checksums::vinValid)
            ?: candidates.firstOrNull { it[0] !in '1'..'5' && it.none { ch -> ch in "IOQ" } }
    }

    /** "2019 TOYOTA CAMRY" in one field, or "2019", "TOYOTA", "CAMRY" as neighbours. */
    private fun yearMakeModel(fields: List<String>): String? {
        fields.firstNotNullOfOrNull { f ->
            Regex("^${YEAR.pattern}\\s+([A-Z][A-Z\\-]{1,}(?:\\s+[A-Z0-9][A-Z0-9\\-]*){0,3})$").find(f)?.value
        }?.let { return titleCase(it) }
        for ((i, f) in fields.withIndex()) {
            if (!Regex("^${YEAR.pattern}$").matches(f)) continue
            val words = fields.drop(i + 1).take(2).takeWhile { Regex("^[A-Z][A-Z0-9 \\-]{1,20}$").matches(it) && it.any(Char::isLetter) }
            if (words.isNotEmpty()) return titleCase((listOf(f) + words).joinToString(" "))
        }
        return null
    }

    /** A field that is only a date: MM/DD/YYYY, YYYY-MM-DD, YYYYMMDD or MMDDYYYY. */
    internal fun bareDate(f: String): String? {
        val s = f.trim()
        fun iso(y: Int, m: Int, d: Int) = if (m in 1..12 && d in 1..31 && y in 1950..2100) "%04d-%02d-%02d".format(y, m, d) else null
        Regex("^(\\d{1,2})[/\\-.](\\d{1,2})[/\\-.](\\d{4})$").find(s)?.let { val g = it.groupValues; return iso(g[3].toInt(), g[1].toInt(), g[2].toInt()) }
        Regex("^(\\d{4})[/\\-.](\\d{1,2})[/\\-.](\\d{1,2})$").find(s)?.let { val g = it.groupValues; return iso(g[1].toInt(), g[2].toInt(), g[3].toInt()) }
        if (Regex("^\\d{8}$").matches(s)) {
            iso(s.substring(0, 4).toInt(), s.substring(4, 6).toInt(), s.substring(6, 8).toInt())?.let { return it }
            return iso(s.substring(4, 8).toInt(), s.substring(0, 2).toInt(), s.substring(2, 4).toInt())
        }
        return null
    }

    private fun titleCase(s: String) = s.trim().lowercase().split(Regex("\\s+")).joinToString(" ") { it.replaceFirstChar(Char::titlecase) }
}
