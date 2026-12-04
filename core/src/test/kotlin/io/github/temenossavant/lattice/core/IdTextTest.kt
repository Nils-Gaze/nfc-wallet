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
            VIN 2T1BURHE6KC123456
            INSURED JANE Q DRIVER
        """.trimIndent()
        val id = io.github.temenossavant.lattice.core.id.IdText.parse(ocr)!!
        assertEquals("Insurance card", id.documentType)
        assertEquals("AB-1234567-89", id.documentNumber)
        assertEquals("Acme Mutual Insurance Company", id.issuer)
        assertEquals("2026-06-01", id.issueDate)
        assertEquals("2026-12-01", id.expiryDate)
        assertEquals("Jane Q Driver", id.fullName)
        assertEquals("2T1BURHE6KC123456", id.vin)
        assertEquals("2019 Toyota Corolla", id.vehicle)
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
        assertEquals("1HGCM82633A004352", id.vin)
        assertEquals("2003 Honda", id.vehicle)
    }
}

class IdKindTest {
    @Test fun kindsFromText() {
        val k = io.github.temenossavant.lattice.core.id.IdKind
        assertEquals(io.github.temenossavant.lattice.core.id.IdKind.LICENCE, k.of("Driver's licence"))
        assertEquals(io.github.temenossavant.lattice.core.id.IdKind.LICENCE, k.of("Drivers License"))
        assertEquals(io.github.temenossavant.lattice.core.id.IdKind.PASSPORT, k.of("passport"))
        assertEquals(io.github.temenossavant.lattice.core.id.IdKind.OTHER, k.of("Library card"))
        assertEquals(null, io.github.temenossavant.lattice.core.id.IdKind.SSN.fieldLabel("dob"))
        assertEquals("Policy number", io.github.temenossavant.lattice.core.id.IdKind.INSURANCE.fieldLabel("docNumber"))
    }

    @Test fun hintBeatsKeywords() {
        val ocr = "GEICO\nPOL NO 4455667788\nEFFECTIVE 01/01/2026\nEXPIRATION 07/01/2026"
        val id = io.github.temenossavant.lattice.core.id.IdText.parse(ocr, io.github.temenossavant.lattice.core.id.IdKind.INSURANCE)
        assertEquals("Insurance card", id?.documentType)
        assertEquals("4455667788", id?.documentNumber)
        assertEquals("2026-07-01", id?.expiryDate)
    }
}

class ChecksumTest {
    private val C = io.github.temenossavant.lattice.core.id.Checksums

    @Test fun vinCheckDigitAndRepair() {
        assertTrue(C.vinValid("1HGCM82633A004352"))
        // OCR read the 8 as a B and the 0s as Os.
        assertEquals("1HGCM82633A004352", C.repairVin("1HGCMB2633AOO4352"))
    }

    @Test fun mrzRepair() {
        // ICAO sample: document number L898902C3, check digit 6.
        assertEquals("L898902C3", C.repairMrz("L898902C3", '6', digitsOnly = false))
        assertEquals("740812", C.repairMrz("74O8I2", '2', digitsOnly = true))
    }

    @Test fun bestOfSeveralPasses() {
        val a = "SOCIAL SECURITY\n123-45-6789\nESTABLISHED FOR\n"
        val b = "SOCIAL SECURITY\n123-45-6789\nESTABLISHED FOR\nJOHN Q PUBLIC\n"
        val c = "SOCIAL SECURITY\n128-45-6789\nESTABLISHED FOR\nJOHN Q PUBLIC\n"
        val id = io.github.temenossavant.lattice.core.id.IdText.parseBest(listOf(a, b, c))!!
        assertEquals("123-45-6789", id.documentNumber)
        assertEquals("John Q Public", id.fullName)
    }
}
