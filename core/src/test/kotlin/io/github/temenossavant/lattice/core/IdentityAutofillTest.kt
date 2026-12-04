package io.github.temenossavant.lattice.core

import io.github.temenossavant.lattice.core.autofill.FieldInfo
import io.github.temenossavant.lattice.core.autofill.IdentityField
import io.github.temenossavant.lattice.core.autofill.IdentityFieldClassifier
import io.github.temenossavant.lattice.core.autofill.IdentityProfile
import io.github.temenossavant.lattice.core.model.WalletItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class IdentityAutofillTest {
    private fun c(vararg hints: String, ac: String? = null, ids: List<String> = emptyList(), label: String? = null) =
        IdentityFieldClassifier.classify(FieldInfo(hints.toList(), ac, ids, label))

    @Test fun classifiesByHintsAndAutocomplete() {
        assertEquals(IdentityField.GIVEN_NAME, c("personGivenName"))
        assertEquals(IdentityField.FAMILY_NAME, c(ac = "shipping family-name"))
        assertEquals(IdentityField.POSTAL_CODE, c("postalCode"))
        assertEquals(IdentityField.CITY, c(ac = "address-level2"))
        assertEquals(IdentityField.STATE, c(ac = "billing address-level1"))
        assertEquals(IdentityField.STREET_LINE1, c(ac = "address-line1"))
        assertEquals(IdentityField.BIRTHDAY, c(ac = "bday"))
        assertNull(c(ac = "cc-name"))
        assertNull(c(ac = "email"))
    }

    @Test fun classifiesByIdsAndLabels() {
        assertEquals(IdentityField.GIVEN_NAME, c(ids = listOf("first_name")))
        assertEquals(IdentityField.FAMILY_NAME, c(label = "Last name"))
        assertEquals(IdentityField.POSTAL_CODE, c(ids = listOf("zip")))
        assertEquals(IdentityField.STREET_LINE2, c(label = "Apartment, suite, etc."))
        assertNull(c(ids = listOf("username")))
        assertNull(c(ids = listOf("card_name")))
    }

    @Test fun profileFromLicence() {
        val id = WalletItem.IdDocument(
            "1", "Driver's licence", documentType = "Driver's licence", fullName = "John Quincy Public",
            dateOfBirth = "1970-01-31", address = "789 E Oak St\nAnytown, CA 90223", issuer = "California",
        )
        val p = IdentityProfile.fromItems(listOf(id)).single()
        assertEquals("John", p.value(IdentityField.GIVEN_NAME))
        assertEquals("Quincy", p.value(IdentityField.MIDDLE_NAME))
        assertEquals("Public", p.value(IdentityField.FAMILY_NAME))
        assertEquals("789 E Oak St", p.value(IdentityField.STREET_LINE1))
        assertEquals("Anytown", p.value(IdentityField.CITY))
        assertEquals("CA", p.value(IdentityField.STATE))
        assertEquals("90223", p.value(IdentityField.POSTAL_CODE))
        assertEquals("United States", p.value(IdentityField.COUNTRY))
        assertEquals("01/31/1970", p.value(IdentityField.BIRTHDAY))
    }

    @Test fun insuranceIsNotAPersonalProfile() {
        val ins = WalletItem.IdDocument("2", "Car insurance", documentType = "Insurance card", fullName = "Jane Doe")
        assertEquals(0, IdentityProfile.fromItems(listOf(ins)).size)
    }
}
