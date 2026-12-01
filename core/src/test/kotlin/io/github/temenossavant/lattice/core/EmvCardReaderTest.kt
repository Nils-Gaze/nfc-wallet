package io.github.temenossavant.lattice.core

import io.github.temenossavant.lattice.core.emv.ApduTransceiver
import io.github.temenossavant.lattice.core.emv.EmvCardReader
import io.github.temenossavant.lattice.core.emv.EmvReadException
import org.junit.Assert.assertEquals
import org.junit.Test

/** Scripted fake cards built from the EMV Book 3 message formats (test card numbers only). */
class EmvCardReaderTest {
    private fun hex(s: String) = s.filterNot(Char::isWhitespace).chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    private fun ByteArray.hex() = joinToString("") { "%02X".format(it) }

    private class FakeCard(val responses: Map<String, String>) : ApduTransceiver {
        val log = mutableListOf<String>()
        override fun transceive(command: ByteArray): ByteArray {
            val h = command.joinToString("") { "%02X".format(it) }
            log += h
            val key = responses.keys.firstOrNull { h.startsWith(it) } ?: return byteArrayOf(0x6A, 0x82.toByte())
            return responses.getValue(key).filterNot(Char::isWhitespace).chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        }
    }

    @Test fun visaStyleTrack2InGpo() {
        val card = FakeCard(
            mapOf(
                // SELECT PPSE -> FCI with one Visa AID
                "00A404000E325041592E5359532E4444463031" to
                    "6F 23 84 0E 325041592E5359532E4444463031 A5 11 BF0C 0E 61 0C 4F 07 A0000000031010 87 01 01 9000",
                // SELECT AID -> FCI with label and PDOL asking for TTQ, amount, UN
                "00A4040007A0000000031010" to
                    "6F 20 84 07 A0000000031010 A5 15 50 04 56495341 9F38 0C 9F66 04 9F02 06 9F37 04 9F1A 02 9000",
                // GPO -> format 2 with track 2 equivalent
                "80A8" to "77 18 82 02 2000 57 12 4111111111111111 D2904 201 00000000000F 9000",
            ),
        )
        val d = EmvCardReader(card).read()
        assertEquals("4111111111111111", d.pan)
        assertEquals(4, d.expiryMonth)
        assertEquals(2029, d.expiryYear)
        assertEquals("VISA", d.applicationLabel)
        // PDOL was 4+6+4+2 = 16 bytes -> GPO data "83 10 ..."
        assertEquals("80A80000128310", card.log[2].substring(0, 14))
    }

    @Test fun mastercardStyleRecordsViaAfl() {
        val card = FakeCard(
            mapOf(
                "00A404000E" to "6A82", // no PPSE: fall back to known AIDs
                "00A4040007A0000000041010" to "6F 10 84 07 A0000000041010 A5 07 50 05 4D43415244 9000",
                // GPO format 1: AIP 1980, AFL: SFI 1 rec 1-1
                "80A8" to "80 06 1980 08010100 9000",
                // READ RECORD SFI 1 rec 1
                "00B2010C" to "70 1E 5A 08 5555555555554444 5F24 03 270831 5F20 0B 444F452F4A4F484E2020 20 9000",
            ),
        )
        val d = EmvCardReader(card).read()
        assertEquals("5555555555554444", d.pan)
        assertEquals(8, d.expiryMonth)
        assertEquals(2027, d.expiryYear)
        assertEquals("DOE JOHN", d.cardholderName)
    }

    @Test(expected = EmvReadException::class) fun notAPaymentCard() {
        EmvCardReader(FakeCard(emptyMap())).read()
    }
}
