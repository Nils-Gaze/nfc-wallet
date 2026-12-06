package io.github.temenossavant.lattice.core

import io.github.temenossavant.lattice.core.id.VehicleBarcode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VehicleBarcodeTest {
    @Test fun labelledInsuranceQr() {
        val r = VehicleBarcode.parse(
            "INSURER=Acme Mutual Insurance Company|POLICY=AB1234567|EFF=01/15/2026|EXP=07/15/2026|VIN=2T1BURHE6KC123456|INSURED=JANE Q DOE",
            insurance = true,
        )!!
        assertEquals("AB1234567", r.documentNumber)
        assertEquals("2T1BURHE6KC123456", r.vin)
        assertEquals("2026-01-15", r.issueDate)
        assertEquals("2026-07-15", r.expiryDate)
        assertEquals("Jane Q Doe", r.fullName)
    }

    @Test fun bareDelimitedFields() {
        val r = VehicleBarcode.parse("0123^20260115^20260715^2019^TOYOTA^COROLLA^2T1BURHE6KC123456", insurance = true)!!
        assertEquals("2T1BURHE6KC123456", r.vin)
        assertEquals("2019 Toyota Corolla", r.vehicle)
        assertEquals("2026-01-15", r.issueDate)
        assertEquals("2026-07-15", r.expiryDate)
    }

    @Test fun checkDigitPicksTheVin() {
        // Another 17-character code (a document id) comes first, but only the VIN checks out.
        val r = VehicleBarcode.parse("REG|1AB2CD3EF4GH5JK67|2T1BURHE6KC123456", insurance = false)!!
        assertEquals("2T1BURHE6KC123456", r.vin)
    }

    @Test fun registrationPlateAndYearMakeModel() {
        val r = VehicleBarcode.parse("PLATE: 7ABC123\nOWNER: JOHN SMITH\n2019 TOYOTA COROLLA\nVIN 2T1BURHE6KC123456", insurance = false)!!
        assertEquals("7ABC123", r.documentNumber)
        assertEquals("2T1BURHE6KC123456", r.vin)
    }

    @Test fun nothingUseful() {
        assertNull(VehicleBarcode.parse("https://example.com/claims", insurance = true))
    }
}
