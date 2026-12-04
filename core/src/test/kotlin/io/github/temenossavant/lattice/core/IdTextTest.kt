package io.github.temenossavant.lattice.core

import io.github.temenossavant.lattice.core.id.IdText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IdTextTest {
    @Test fun socialSecurityCard() {
        val ocr = """
            SOCIAL SECURITY
            123-45-6789
            THIS NUMBER HAS BEEN ESTABLISHED FOR
            JOHN Q PUBLIC
            SIGNATURE
        """.trimIndent()
        val id = IdText.parse(ocr)!!
        assertEquals("Social Security card", id.documentType)
        assertEquals("123-45-6789", id.documentNumber)
        assertEquals("John Q Public", id.fullName)
    }

    @Test fun ssnWithOcrMistakes() {
        val id = IdText.parse("SOCIAL SECURITY\n12З 45 678O\nESTABLISHED FOR\nJANE DOE\n")!!
        // "З" isn't fixable, so the number isn't trusted; the name still comes through.
        assertEquals("Jane Doe", id.fullName)
        val id2 = IdText.parse("SOCIAL SECURITY\n123 45 678O\nESTABLISHED FOR\nJANE DOE\n")!!
        assertEquals("123-45-6780", id2.documentNumber)
    }

    @Test fun passportMrz() {
        val ocr = "PASSPORT\nP<UTOERIKSSON<<ANNA<MARIA<<<<<<<<<<<<<<<<<<<\nL898902C36UTO7408122F1204159ZE184226B<<<<<10\n"
        val id = IdText.parse(ocr)!!
        assertEquals("Passport", id.documentType)
        assertEquals("Anna Maria Eriksson", id.fullName)
        assertEquals("L898902C3", id.documentNumber)
        assertEquals("1974-08-12", id.dateOfBirth)
        assertEquals("2012-04-15", id.expiryDate)
        assertTrue(id.extras.contains("Sex: F"))
    }

    @Test fun labelledCard() {
        val ocr = "DRIVER LICENSE\nDL D1234567\nEXP 01/31/2030\nLN SMITH\nFN JANE\nDOB 02/14/1990\nISS 01/31/2022"
        val id = IdText.parse(ocr)!!
        assertEquals("D1234567", id.documentNumber)
        assertEquals("2030-01-31", id.expiryDate)
        assertEquals("1990-02-14", id.dateOfBirth)
        assertEquals("2022-01-31", id.issueDate)
        assertEquals("Jane Smith", id.fullName)
    }

    @Test fun nothingUseful() {
        assertNull(IdText.parse("hello world"))
        assertNull(IdText.parse(""))
    }
}

class VehicleDocsTest {
    @Test fun insuranceCard() {
        val ocr = """
            ACME MUTUAL INSURANCE COMPANY
            AUTOMOBILE INSURANCE IDENTIFICATION CARD
            NAIC NO 12345
            POLICY NUMBER: AB-1234567-89
            EFFECTIVE DATE 06/01/2026   EXPIRATION DATE 12/01/2026
            YEAR MAKE MODEL 2019 TOYOTA COROLLA
            VIN 2T1BURHE5KC123456
            INSURED JANE Q DRIVER
        """.trimIndent()
        val id = io.github.temenossavant.lattice.core.id.IdText.parse(ocr)!!
        assertEquals("Insurance card", id.documentType)
        assertEquals("AB-1234567-89", id.documentNumber)
        assertEquals("Acme Mutual Insurance Company", id.issuer)
        assertEquals("2026-06-01", id.issueDate)
        assertEquals("2026-12-01", id.expiryDate)
        assertEquals("Jane Q Driver", id.fullName)
        assertTrue(id.extras.contains("VIN: 2T1BURHE5KC123456"))
        assertTrue(id.extras.any { it.startsWith("Vehicle: 2019 Toyota Corolla") })
        assertTrue(id.extras.contains("NAIC: 12345"))
    }

    @Test fun registration() {
        val ocr = """
            VEHICLE REGISTRATION CARD
            LICENSE PLATE 8ABC123
            VIN 1HGCM82633A004352
            YEAR 2003 MAKE HONDA
            REGISTERED OWNER JOHN PUBLIC
            EXPIRES 03/15/2027
        """.trimIndent()
        val id = io.github.temenossavant.lattice.core.id.IdText.parse(ocr)!!
        assertEquals("Vehicle registration", id.documentType)
        assertEquals("8ABC123", id.documentNumber)
        assertEquals("2027-03-15", id.expiryDate)
        assertEquals("John Public", id.fullName)
        assertTrue(id.extras.contains("VIN: 1HGCM82633A004352"))
    }
}
