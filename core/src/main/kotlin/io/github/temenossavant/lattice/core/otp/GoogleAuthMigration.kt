package io.github.temenossavant.lattice.core.otp

import java.net.URLDecoder
import java.util.Base64

/**
 * Reads the "Transfer accounts" QR codes from Google Authenticator
 * (otpauth-migration://offline?data=...), a small protobuf payload.
 */
object GoogleAuthMigration {
    fun parse(uri: String): List<TotpSpec> {
        if (!uri.startsWith("otpauth-migration://", ignoreCase = true)) return emptyList()
        val data = uri.substringAfter("data=", "").substringBefore('&')
        if (data.isEmpty()) return emptyList()
        val bytes = try {
            Base64.getDecoder().decode(URLDecoder.decode(data, "UTF-8"))
        } catch (e: IllegalArgumentException) {
            return emptyList()
        }
        val out = mutableListOf<TotpSpec>()
        for ((field, value) in fields(bytes)) {
            if (field == 1 && value is ByteArray) parseOtp(value)?.let(out::add)
        }
        return out
    }

    private fun parseOtp(b: ByteArray): TotpSpec? {
        var secret: ByteArray? = null
        var name = ""
        var issuer = ""
        var algo = 1
        var digits = 1
        var type = 2
        for ((f, v) in fields(b)) when (f) {
            1 -> secret = v as? ByteArray
            2 -> name = (v as? ByteArray)?.decodeToString().orEmpty()
            3 -> issuer = (v as? ByteArray)?.decodeToString().orEmpty()
            4 -> algo = (v as? Long)?.toInt() ?: 1
            5 -> digits = (v as? Long)?.toInt() ?: 1
            6 -> type = (v as? Long)?.toInt() ?: 2
        }
        if (type != 2 || secret == null) return null // only TOTP
        val account = if (':' in name) name.substringAfter(':').trim() else name
        return TotpSpec(
            secret!!, issuer, account,
            when (algo) { 2 -> "SHA256"; 3 -> "SHA512"; else -> "SHA1" },
            if (digits == 2) 8 else 6,
        )
    }

    /** Minimal protobuf reader: varints (Long) and length-delimited fields (ByteArray). */
    private fun fields(b: ByteArray): List<Pair<Int, Any>> {
        val out = mutableListOf<Pair<Int, Any>>()
        var i = 0
        fun varint(): Long {
            var r = 0L
            var shift = 0
            while (i < b.size) {
                val x = b[i++].toInt() and 0xFF
                r = r or ((x and 0x7F).toLong() shl shift)
                if (x and 0x80 == 0) break
                shift += 7
                if (shift > 63) break
            }
            return r
        }
        while (i < b.size) {
            val key = varint()
            val field = (key ushr 3).toInt()
            when ((key and 7).toInt()) {
                0 -> out += field to varint()
                2 -> {
                    val len = varint().toInt()
                    if (len < 0 || i + len > b.size) return out
                    out += field to b.copyOfRange(i, i + len)
                    i += len
                }
                1 -> i += 8
                5 -> i += 4
                else -> return out
            }
        }
        return out
    }
}
