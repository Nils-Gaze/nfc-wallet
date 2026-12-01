package io.github.temenossavant.lattice.core.emv

import java.security.SecureRandom
import java.time.LocalDate

/** Sends one APDU to the card and returns the full response including SW1 SW2. On Android: IsoDep.transceive. */
fun interface ApduTransceiver {
    fun transceive(command: ByteArray): ByteArray
}

/** What a physical card willingly gives up over contactless, without any PIN. */
data class EmvCardData(
    val pan: String,
    val expiryMonth: Int?,
    val expiryYear: Int?,
    val cardholderName: String?,
    val applicationLabel: String?,
    val aid: String,
)

class EmvReadException(message: String) : Exception(message)

/**
 * Reads the card number and expiry from a contactless EMV card, the same public data any
 * payment terminal sees. It cannot read the CVV, PIN or the card's secret keys (those never
 * leave the chip), so this is an import convenience, not a way to clone a card.
 *
 * Flow: SELECT PPSE -> SELECT AID -> GET PROCESSING OPTIONS -> READ RECORD (per AFL).
 */
class EmvCardReader(private val io: ApduTransceiver, private val today: LocalDate = LocalDate.now()) {

    companion object {
        private val PPSE = "2PAY.SYS.DDF01".toByteArray()

        /** Fallback AIDs when the PPSE directory is missing or empty. */
        val KNOWN_AIDS = listOf(
            "A0000000031010", // Visa credit/debit
            "A0000000032010", // Visa Electron
            "A0000000041010", // Mastercard
            "A0000000043060", // Maestro
            "A00000002501",   // American Express
            "A0000001523010", // Discover
            "A0000000651010", // JCB
            "A000000333010101", // UnionPay debit
            "A000000333010102", // UnionPay credit
            "A0000002771010", // Interac
        )

        private const val T_AID = 0x4F
        private const val T_LABEL = 0x50
        private const val T_PAN = 0x5A
        private const val T_TRACK2 = 0x57
        private const val T_TRACK2_MC = 0x9F6B
        private const val T_EXPIRY = 0x5F24
        private const val T_NAME = 0x5F20
        private const val T_PDOL = 0x9F38
        private const val T_AFL = 0x94
        private const val T_GPO_FMT1 = 0x80
        private const val T_PRIORITY = 0x87
    }

    private val rng = SecureRandom()

    fun read(): EmvCardData {
        val aids = selectPpse().ifEmpty { KNOWN_AIDS }
        var lastError = "No payment application found on this card"
        for (aid in aids) {
            val fci = selectAid(aid.hexToBytes()) ?: continue
            try {
                readApplication(aid, fci)?.let { return it }
                lastError = "Card did not share its number"
            } catch (e: EmvReadException) {
                lastError = e.message ?: lastError
            }
        }
        throw EmvReadException(lastError)
    }

    private fun selectPpse(): List<String> {
        val resp = send(apdu(0x00, 0xA4, 0x04, 0x00, PPSE, le = true)) ?: return emptyList()
        val tlvs = Tlv.parse(resp)
        // Application templates (61) inside the FCI; sort by priority indicator (87), lowest first.
        return tlvs.flatMap { it.findAll(0x61) }
            .mapNotNull { t ->
                val aid = t.find(T_AID)?.value ?: return@mapNotNull null
                val prio = t.find(T_PRIORITY)?.value?.firstOrNull()?.toInt()?.and(0x0F) ?: 15
                prio to aid.toHex()
            }
            .sortedBy { it.first }
            .map { it.second }
            .distinct()
    }

    private fun selectAid(aid: ByteArray): List<Tlv>? =
        send(apdu(0x00, 0xA4, 0x04, 0x00, aid, le = true))?.let { Tlv.parse(it) }

    private fun readApplication(aid: String, fci: List<Tlv>): EmvCardData? {
        var label = Tlv.findIn(fci, T_LABEL)?.value?.decodeToString()?.trim()
        val pdol = Tlv.findIn(fci, T_PDOL)?.value
        val pdolData = buildPdolData(pdol)
        val gpoCmd = apdu(0x80, 0xA8, 0x00, 0x00, byteArrayOf(0x83.toByte(), pdolData.size.toByte()) + pdolData, le = true)
        val gpo = send(gpoCmd) ?: throw EmvReadException("Card refused GET PROCESSING OPTIONS")
        val gpoTlv = Tlv.parse(gpo)

        val collected = mutableListOf<Tlv>()
        collected += gpoTlv
        extract(aid, collected, label)?.let { return it }

        val afl = Tlv.findIn(gpoTlv, T_AFL)?.value
            ?: Tlv.findIn(gpoTlv, T_GPO_FMT1)?.value?.let { if (it.size > 2) it.copyOfRange(2, it.size) else null }

        if (afl != null && afl.size % 4 == 0) {
            for (e in 0 until afl.size / 4) {
                val sfi = (afl[e * 4].toInt() and 0xFF) ushr 3
                val first = afl[e * 4 + 1].toInt() and 0xFF
                val last = afl[e * 4 + 2].toInt() and 0xFF
                for (rec in first..last) {
                    readRecord(sfi, rec)?.let { collected += it }
                    extract(aid, collected, label)?.let { return it }
                }
            }
        } else {
            // No AFL: probe the usual places.
            for (sfi in 1..4) for (rec in 1..4) {
                readRecord(sfi, rec)?.let { collected += it }
                extract(aid, collected, label)?.let { return it }
            }
        }
        return null
    }

    private fun readRecord(sfi: Int, rec: Int): List<Tlv>? {
        if (sfi !in 1..30 || rec !in 1..255) return null
        return send(byteArrayOf(0x00, 0xB2.toByte(), rec.toByte(), ((sfi shl 3) or 0x04).toByte(), 0x00))?.let { Tlv.parse(it) }
    }

    private fun extract(aid: String, tlvs: List<Tlv>, label: String?): EmvCardData? {
        var pan = Tlv.findIn(tlvs, T_PAN)?.value?.let(::bcdDigits)
        var expM: Int? = null
        var expY: Int? = null
        Tlv.findIn(tlvs, T_EXPIRY)?.value?.let(::bcdDigits)?.takeIf { it.length >= 4 }?.let {
            expY = 2000 + it.substring(0, 2).toInt(); expM = it.substring(2, 4).toInt()
        }
        val track2 = (Tlv.findIn(tlvs, T_TRACK2) ?: Tlv.findIn(tlvs, T_TRACK2_MC))?.value?.let(::bcdDigits)
        if (track2 != null) {
            // Track 2 equivalent: PAN 'D' YYMM service-code discretionary...
            val sep = track2.indexOf('D')
            if (sep > 0) {
                if (pan == null) pan = track2.substring(0, sep)
                if (expM == null && track2.length >= sep + 5) {
                    expY = 2000 + track2.substring(sep + 1, sep + 3).toInt()
                    expM = track2.substring(sep + 3, sep + 5).toInt()
                }
            }
        }
        if (pan == null || pan.length < 12) return null
        val name = Tlv.findIn(tlvs, T_NAME)?.value?.decodeToString()?.trim()
            ?.replace('/', ' ')?.replace(Regex("\\s+"), " ")?.takeIf { it.isNotBlank() }
        return EmvCardData(pan, expM?.takeIf { it in 1..12 }, expY, name, label?.takeIf { it.isNotBlank() }, aid)
    }

    /** BCD nibbles to string; 0xD becomes 'D' (track 2 separator), 0xF padding is dropped. */
    private fun bcdDigits(b: ByteArray): String = buildString {
        for (x in b) for (n in intArrayOf((x.toInt() ushr 4) and 0xF, x.toInt() and 0xF)) when {
            n <= 9 -> append(('0' + n))
            n == 0xD -> append('D')
            else -> {}
        }
    }

    /** Fills the card's requested data objects with neutral terminal values. Amount is zero. */
    private fun buildPdolData(pdol: ByteArray?): ByteArray {
        if (pdol == null) return ByteArray(0)
        val out = java.io.ByteArrayOutputStream()
        var i = 0
        while (i < pdol.size) {
            var tag = pdol[i++].toInt() and 0xFF
            if (tag and 0x1F == 0x1F) {
                while (i < pdol.size) {
                    val b = pdol[i++].toInt() and 0xFF
                    tag = (tag shl 8) or b
                    if (b and 0x80 == 0) break
                }
            }
            if (i >= pdol.size) break
            val len = pdol[i++].toInt() and 0xFF
            out.write(valueFor(tag, len))
        }
        return out.toByteArray()
    }

    private fun valueFor(tag: Int, len: Int): ByteArray {
        val v: ByteArray = when (tag) {
            0x9F66 -> byteArrayOf(0x36, 0x00, 0x00, 0x00)                // TTQ: qVSDC, EMV contact, online PIN, signature
            0x9F1A, 0x5F2A -> byteArrayOf(0x08, 0x40)                     // country / currency: 840
            0x9A -> "%02d%02d%02d".format(today.year % 100, today.monthValue, today.dayOfMonth).hexToBytes()
            0x9C -> byteArrayOf(0x00)                                       // transaction type: purchase
            0x9F37 -> ByteArray(4).also(rng::nextBytes)                     // unpredictable number
            0x9F35 -> byteArrayOf(0x22)                                     // terminal type
            0x9F40 -> byteArrayOf(0x8E.toByte(), 0x00, 0xB0.toByte(), 0x50, 0x05)
            0x9F33 -> byteArrayOf(0xE0.toByte(), 0xF8.toByte(), 0xC8.toByte())
            else -> ByteArray(len)                                          // amounts, TVR, etc: zeros
        }
        return when {
            v.size == len -> v
            v.size > len -> v.copyOfRange(v.size - len, v.size)
            else -> ByteArray(len - v.size) + v
        }
    }

    private fun apdu(cla: Int, ins: Int, p1: Int, p2: Int, data: ByteArray, le: Boolean): ByteArray =
        byteArrayOf(cla.toByte(), ins.toByte(), p1.toByte(), p2.toByte(), data.size.toByte()) + data +
            (if (le) byteArrayOf(0x00) else ByteArray(0))

    /** Returns response data on 90 00, handling 61xx (more data) and 6Cxx (wrong Le). Null on other status words. */
    private fun send(cmd: ByteArray): ByteArray? {
        var resp = io.transceive(cmd)
        var guard = 0
        while (resp.size >= 2 && guard++ < 8) {
            val sw1 = resp[resp.size - 2].toInt() and 0xFF
            val sw2 = resp[resp.size - 1].toInt() and 0xFF
            when (sw1) {
                0x90 -> return if (sw2 == 0) resp.copyOfRange(0, resp.size - 2) else null
                0x6C -> resp = io.transceive(cmd.copyOf().also { it[it.size - 1] = sw2.toByte() })
                0x61 -> {
                    val body = resp.copyOfRange(0, resp.size - 2)
                    val more = io.transceive(byteArrayOf(0x00, 0xC0.toByte(), 0x00, 0x00, sw2.toByte()))
                    resp = body + more
                }
                else -> return null
            }
        }
        return null
    }
}
