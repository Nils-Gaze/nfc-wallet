package io.github.temenossavant.lattice.core

import io.github.temenossavant.lattice.core.id.Aamva
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AamvaTest {
    // Made-up sample laid out like the example in the AAMVA 2020 standard (version 10).
    private val v10 = "@\n\u001e\rANSI 636014100102DL00410278ZC03190024DLDAQD1234562\n" +
        "DCSPUBLIC\nDDEN\nDACJOHN\nDDFN\nDADQUINCY\nDDGN\nDCAC\nDCBNONE\nDCDNONE\nDBD08242015\nDBB01311970\n" +
        "DBA01312035\nDBC1\nDAU069 in\nDAYBRO\nDAG789 E OAK ST\nDAIANYTOWN\nDAJCA\nDAK902230000  \nDCF83D9BN217QO983B1\n" +
        "DCGUSA\nDAW180\nDCK12345678900000000\nDDAF\nDDB06062018\r\nZCZCAY\nZCBCORR LENS\n"

    @Test fun parsesModernUsLicence() {
        val id = Aamva.parse(v10)!!
        assertEquals("Driver's licence", id.documentType)
        assertEquals("John Quincy Public", id.fullName)
        assertEquals("D1234562", id.documentNumber)
        assertEquals("California", id.issuer)
        assertEquals("1970-01-31", id.dateOfBirth)
        assertEquals("2015-08-24", id.issueDate)
        assertEquals("2035-01-31", id.expiryDate)
        assertEquals("789 E Oak St\nAnytown, CA 90223", id.address)
        assertTrue(id.extras.contains("Class: C"))
        assertTrue(id.extras.contains("Sex: M"))
        assertTrue(id.extras.contains("Height: 5'9\""))
        assertTrue(id.extras.contains("Eyes: Brown"))
    }

    @Test fun parsesCanadianDatesAndOldNameField() {
        val ca = "@\n\u001e\rANSI 636012030001DL00000000DLDAQS1234-56789-01234\nDAASMITH,JANE,ANN\nDBA20301215\nDBB19851102\n" +
            "DAJON\nDAG1 KING ST W\nDAITORONTO\nDAKM5H 1A1\nDCGCAN\n"
        val id = Aamva.parse(ca)!!
        assertEquals("Jane Ann Smith", id.fullName)
        assertEquals("2030-12-15", id.expiryDate)
        assertEquals("1985-11-02", id.dateOfBirth)
        assertEquals("Ontario", id.issuer)
        assertEquals("S1234-56789-01234", id.documentNumber)
    }

    @Test fun idCardSubfile() {
        val t = "@\n\u001e\rANSI 636015090001ID00310100IDDAQ99887766\nDCSDOE\nDACJANE\nDBA02282030\nDAJTX\n"
        val id = Aamva.parse(t)!!
        assertEquals("ID card", id.documentType)
        assertEquals("Texas", id.issuer)
        assertEquals("Jane Doe", id.fullName)
    }

    @Test fun rejectsOtherBarcodes() {
        assertNull(Aamva.parse("https://example.com"))
        assertNull(Aamva.parse("1234567890128"))
    }
}
