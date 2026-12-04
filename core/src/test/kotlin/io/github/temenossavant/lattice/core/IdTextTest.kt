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
