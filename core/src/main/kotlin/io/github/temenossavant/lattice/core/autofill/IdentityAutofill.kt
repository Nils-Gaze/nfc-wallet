package io.github.temenossavant.lattice.core.autofill

import io.github.temenossavant.lattice.core.id.IdKind
import io.github.temenossavant.lattice.core.model.WalletItem

/** Personal-details fields on a form: name, postal address, birthday. */
enum class IdentityField {
    FULL_NAME, GIVEN_NAME, MIDDLE_NAME, FAMILY_NAME,
    STREET, STREET_LINE1, STREET_LINE2, CITY, STATE, POSTAL_CODE, COUNTRY,
    BIRTHDAY, BIRTH_DAY, BIRTH_MONTH, BIRTH_YEAR,
}

/**
 * Finds name / address / birthday fields, preferring explicit signals (Android autofill hints and
 * HTML autocomplete tokens) and falling back to field ids and labels in several languages.
 */
object IdentityFieldClassifier {
    private fun norm(s: String) = s.lowercase().filter { it.isLetterOrDigit() }

    private val HINTS = mapOf(
        // Android View / androidx autofill hints and HTML autocomplete tokens, normalised.
        "name" to IdentityField.FULL_NAME, "personname" to IdentityField.FULL_NAME, "ccname" to null,
        "givenname" to IdentityField.GIVEN_NAME, "persongivenname" to IdentityField.GIVEN_NAME, "firstname" to IdentityField.GIVEN_NAME,
        "additionalname" to IdentityField.MIDDLE_NAME, "personmiddlename" to IdentityField.MIDDLE_NAME, "middlename" to IdentityField.MIDDLE_NAME,
        "familyname" to IdentityField.FAMILY_NAME, "personfamilyname" to IdentityField.FAMILY_NAME, "lastname" to IdentityField.FAMILY_NAME,
        "streetaddress" to IdentityField.STREET, "postaladdress" to IdentityField.STREET,
        "addressline1" to IdentityField.STREET_LINE1, "addressline2" to IdentityField.STREET_LINE2,
        "addresslevel2" to IdentityField.CITY, "addresslocality" to IdentityField.CITY, "postaladdresslocality" to IdentityField.CITY,
        "addresslevel1" to IdentityField.STATE, "addressregion" to IdentityField.STATE, "postaladdressregion" to IdentityField.STATE,
        "postalcode" to IdentityField.POSTAL_CODE, "postaladdresspostalcode" to IdentityField.POSTAL_CODE, "zipcode" to IdentityField.POSTAL_CODE,
        "country" to IdentityField.COUNTRY, "countryname" to IdentityField.COUNTRY, "addresscountry" to IdentityField.COUNTRY, "postaladdresscountry" to IdentityField.COUNTRY,
        "bday" to IdentityField.BIRTHDAY, "birthdatefull" to IdentityField.BIRTHDAY, "birthdate" to IdentityField.BIRTHDAY,
        "bdayday" to IdentityField.BIRTH_DAY, "birthdateday" to IdentityField.BIRTH_DAY,
        "bdaymonth" to IdentityField.BIRTH_MONTH, "birthdatemonth" to IdentityField.BIRTH_MONTH,
        "bdayyear" to IdentityField.BIRTH_YEAR, "birthdateyear" to IdentityField.BIRTH_YEAR,
    )

    fun classify(f: FieldInfo): IdentityField? {
        val hints = (f.autofillHints + listOfNotNull(f.autocomplete)).flatMap { it.split(' ') }.map(::norm).filter { it.isNotEmpty() }
        // Anything that's clearly a card, login or contact field isn't ours.
        if (hints.any { it.startsWith("cc") || it.startsWith("creditcard") || it in setOf("username", "password", "currentpassword", "newpassword", "email", "emailaddress", "tel", "phone", "phonenumber", "onetimecode") }) return null
        // "shipping"/"billing" section tokens come before the field token: take the last one we know.
        hints.lastOrNull { HINTS.containsKey(it) }?.let { return HINTS[it] }

        val words = (f.identifiers + listOfNotNull(f.label)).map(::norm).filter { it.isNotEmpty() }
        if (words.isEmpty()) return null
        fun any(vararg k: String) = words.any { w -> k.any { w.contains(it) } }
        if (any("card", "cvv", "cvc", "user", "login", "email", "mail", "phone", "tel", "company", "search", "coupon", "promo", "password")) return null
        return when {
            any("firstname", "givenname", "fname", "forename", "vorname", "prenom", "nombre") -> IdentityField.GIVEN_NAME
            any("middlename", "mname", "middleinitial") -> IdentityField.MIDDLE_NAME
            any("lastname", "familyname", "surname", "lname", "nachname", "apellido") -> IdentityField.FAMILY_NAME
            any("fullname", "yourname", "namefull", "recipientname") || words.any { it == "name" } -> IdentityField.FULL_NAME
            any("addressline2", "address2", "addr2", "apartment", "suite", "aptunit") -> IdentityField.STREET_LINE2
            any("addressline1", "address1", "addr1", "streetaddress", "street", "strasse") -> IdentityField.STREET_LINE1
            any("city", "town", "locality", "ort", "ciudad", "ville") -> IdentityField.CITY
            any("state", "province", "region", "county") -> IdentityField.STATE
            any("zip", "postal", "postcode", "plz") -> IdentityField.POSTAL_CODE
            any("country", "land", "pais", "pays") -> IdentityField.COUNTRY
            any("dateofbirth", "birthdate", "birthday", "dob", "geburtsdatum") -> IdentityField.BIRTHDAY
            words.any { it == "address" } -> IdentityField.STREET
            else -> null
        }
    }
}

/** One person's details taken from an ID item, ready to drop into identity fields. */
data class IdentityProfile(
    val itemId: String,
    val title: String,
    val values: Map<IdentityField, String>,
) {
    fun value(f: IdentityField): String? = values[f]?.takeIf { it.isNotBlank() }

    companion object {
        /** Kinds of ID whose name/address/birthday belong to you (not insurance, registration...). */
        private val PERSONAL = setOf(IdKind.LICENCE, IdKind.ID_CARD, IdKind.PASSPORT, IdKind.OTHER)

        fun fromItems(items: List<WalletItem>): List<IdentityProfile> =
            items.filterIsInstance<WalletItem.IdDocument>()
                .filter { IdKind.of(it.documentType) in PERSONAL && (it.fullName.isNotBlank() || it.address.isNotBlank()) }
                .sortedByDescending { if (it.address.isNotBlank()) 1 else 0 }
                .map(::from)

        fun from(item: WalletItem.IdDocument): IdentityProfile {
            val v = mutableMapOf<IdentityField, String>()
            val parts = item.fullName.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
            if (parts.isNotEmpty()) {
                v[IdentityField.FULL_NAME] = parts.joinToString(" ")
                v[IdentityField.GIVEN_NAME] = parts.first()
                if (parts.size >= 2) v[IdentityField.FAMILY_NAME] = parts.last()
                if (parts.size >= 3) v[IdentityField.MIDDLE_NAME] = parts.subList(1, parts.size - 1).joinToString(" ")
            }
            parseAddress(item.address, item.issuer)?.let { a ->
                v[IdentityField.STREET] = a.streetLines.joinToString("\n")
                a.streetLines.getOrNull(0)?.let { v[IdentityField.STREET_LINE1] = it }
                a.streetLines.getOrNull(1)?.let { v[IdentityField.STREET_LINE2] = it }
                a.city?.let { v[IdentityField.CITY] = it }
                a.state?.let { v[IdentityField.STATE] = it }
                a.postalCode?.let { v[IdentityField.POSTAL_CODE] = it }
                a.country?.let { v[IdentityField.COUNTRY] = it }
            }
            Regex("^(\\d{4})-(\\d{2})-(\\d{2})$").find(item.dateOfBirth.trim())?.let { m ->
                val (y, mo, d) = m.destructured
                v[IdentityField.BIRTHDAY] = "$mo/$d/$y"
                v[IdentityField.BIRTH_YEAR] = y
                v[IdentityField.BIRTH_MONTH] = mo
                v[IdentityField.BIRTH_DAY] = d
            }
            val kind = IdKind.of(item.documentType)
            return IdentityProfile(item.id, item.label.ifBlank { kind.label }, v)
        }

        data class Address(val streetLines: List<String>, val city: String?, val state: String?, val postalCode: String?, val country: String?)

        /** "789 E Oak St\nAnytown, CA 90223" -> parts. Last line is "City, ST ZIP" (US/Canada style). */
        fun parseAddress(text: String, issuer: String = ""): Address? {
            val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
            if (lines.isEmpty()) return null
            val last = lines.last()
            val m = Regex("^(.+?),\\s*([A-Za-z]{2})\\s+([A-Za-z0-9][A-Za-z0-9 \\-]{2,9})$").find(last)
            return if (m != null && lines.size >= 2) {
                val (city, st, zip) = m.destructured
                val upperSt = st.uppercase()
                val canada = upperSt in setOf("AB", "BC", "MB", "NB", "NL", "NS", "NT", "NU", "ON", "PE", "QC", "SK", "YT")
                Address(lines.dropLast(1), city.trim(), upperSt, zip.trim().uppercase(), if (canada) "Canada" else "United States")
            } else {
                Address(lines, null, null, null, null)
            }
        }
    }
}
