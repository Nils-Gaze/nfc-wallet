package io.github.temenossavant.lattice.core.id

/**
 * Kinds of ID document. Stored as the item's document type text (its [label]), so older items and
 * custom types keep working: anything that isn't one of these labels is [OTHER].
 */
enum class IdKind(val label: String) {
    LICENCE("Driver's licence"),
    ID_CARD("ID card"),
    PASSPORT("Passport"),
    SSN("Social Security card"),
    REGISTRATION("Vehicle registration"),
    INSURANCE("Insurance card"),
    OTHER("Other document");

    /** Field name for each ID form key (null = field not used for this kind). */
    fun fieldLabel(key: String): String? = when (key) {
        "fullName" -> when (this) {
            REGISTRATION -> "Registered owner"
            INSURANCE -> "Insured name"
            else -> "Full name"
        }
        "docNumber" -> when (this) {
            LICENCE -> "Licence number"
            ID_CARD -> "ID number"
            PASSPORT -> "Passport number"
            SSN -> "Social Security number"
            REGISTRATION -> "Plate number"
            INSURANCE -> "Policy number"
            OTHER -> "Document number"
        }
        "issuer" -> when (this) {
            LICENCE, ID_CARD, REGISTRATION -> "State / province"
            PASSPORT -> "Issuing country"
            SSN -> null
            INSURANCE -> "Insurance company"
            OTHER -> "Issued by"
        }
        "dob" -> if (this in setOf(LICENCE, ID_CARD, PASSPORT, OTHER)) "Date of birth" else null
        "issued" -> when (this) {
            SSN -> null
            INSURANCE -> "Effective date"
            else -> "Issue date"
        }
        "expires" -> when (this) {
            SSN -> null
            INSURANCE -> "Expiration date"
            REGISTRATION -> "Registration expires"
            else -> "Expiry date"
        }
        "address" -> if (this in setOf(LICENCE, ID_CARD, REGISTRATION, OTHER)) "Address" else null
        "vehicle" -> if (this == REGISTRATION || this == INSURANCE) "Vehicle (year, make, model)" else null
        "vin" -> if (this == REGISTRATION || this == INSURANCE) "VIN" else null
        else -> null
    }

    companion object {
        fun of(documentType: String): IdKind {
            val t = documentType.trim().lowercase()
            if (t.isEmpty()) return OTHER
            entries.firstOrNull { it.label.lowercase() == t }?.let { return it }
            return when {
                "driver" in t || "licen" in t -> LICENCE
                "passport" in t -> PASSPORT
                "social security" in t || t == "ssn" -> SSN
                "registration" in t -> REGISTRATION
                "insurance" in t -> INSURANCE
                t == "id" || "id card" in t || "identity" in t || "state id" in t -> ID_CARD
                else -> OTHER
            }
        }
    }
}
