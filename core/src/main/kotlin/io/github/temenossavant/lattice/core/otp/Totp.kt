package io.github.temenossavant.lattice.core.otp

import java.net.URLDecoder
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** Time-based one-time passwords (RFC 6238), the 6-digit codes from authenticator apps. */
data class TotpSpec(
    val secret: ByteArray,
    val issuer: String = "",
    val account: String = "",
    val algorithm: String = "SHA1",
    val digits: Int = 6,
    val period: Int = 30,
) {
    fun code(epochMillis: Long = System.currentTimeMillis()): String = Totp.generate(this, epochMillis / 1000 / period)

    /** Seconds until the current code changes. */
    fun secondsLeft(epochMillis: Long = System.currentTimeMillis()): Int = period - ((epochMillis / 1000) % period).toInt()

    fun toUri(): String {
        val label = listOf(issuer, account).filter { it.isNotBlank() }.joinToString(":").ifBlank { "Lattice" }
        val q = buildList {
            add("secret=" + Base32.encode(secret))
            if (issuer.isNotBlank()) add("issuer=" + java.net.URLEncoder.encode(issuer, "UTF-8").replace("+", "%20"))
            if (algorithm != "SHA1") add("algorithm=$algorithm")
            if (digits != 6) add("digits=$digits")
            if (period != 30) add("period=$period")
        }.joinToString("&")
        return "otpauth://totp/" + java.net.URLEncoder.encode(label, "UTF-8").replace("+", "%20") + "?" + q
    }

    override fun equals(other: Any?) = other is TotpSpec && secret.contentEquals(other.secret) && issuer == other.issuer &&
        account == other.account && algorithm == other.algorithm && digits == other.digits && period == other.period
    override fun hashCode() = secret.contentHashCode()
}

object Totp {
    fun generate(spec: TotpSpec, counter: Long): String {
        val mac = Mac.getInstance(
            when (spec.algorithm.uppercase()) { "SHA256" -> "HmacSHA256"; "SHA512" -> "HmacSHA512"; else -> "HmacSHA1" },
        )
        mac.init(SecretKeySpec(spec.secret, "RAW"))
        val msg = ByteArray(8) { i -> (counter ushr (56 - 8 * i)).toByte() }
        val h = mac.doFinal(msg)
        val o = h[h.size - 1].toInt() and 0x0F
        val bin = ((h[o].toInt() and 0x7F) shl 24) or ((h[o + 1].toInt() and 0xFF) shl 16) or
            ((h[o + 2].toInt() and 0xFF) shl 8) or (h[o + 3].toInt() and 0xFF)
        var mod = 1
        repeat(spec.digits) { mod *= 10 }
        return (bin % mod).toString().padStart(spec.digits, '0')
    }

    /**
     * Accepts an otpauth://totp/ URI or a bare base32 secret (spaces/dashes allowed).
     * Returns null if it isn't usable.
     */
    fun parse(input: String): TotpSpec? {
        val s = input.trim()
        if (s.isEmpty()) return null
        if (!s.startsWith("otpauth://", ignoreCase = true)) {
            val secret = Base32.decode(s) ?: return null
            return if (secret.size >= 5) TotpSpec(secret) else null
        }
        if (!s.startsWith("otpauth://totp/", ignoreCase = true)) return null
        val rest = s.substring("otpauth://totp/".length)
        val label = URLDecoder.decode(rest.substringBefore('?').replace("+", "%2B"), "UTF-8")
        val params = rest.substringAfter('?', "").split('&').filter { '=' in it }.associate {
            it.substringBefore('=').lowercase() to URLDecoder.decode(it.substringAfter('=').replace("+", "%2B"), "UTF-8")
        }
        val secret = Base32.decode(params["secret"] ?: return null) ?: return null
        val issuer = params["issuer"] ?: label.substringBefore(':', "").trim()
        val account = if (':' in label) label.substringAfter(':').trim() else label.trim()
        val digits = params["digits"]?.toIntOrNull()?.takeIf { it in 6..8 } ?: 6
        val period = params["period"]?.toIntOrNull()?.takeIf { it in 10..300 } ?: 30
        val algo = (params["algorithm"] ?: "SHA1").uppercase().takeIf { it in setOf("SHA1", "SHA256", "SHA512") } ?: return null
        return TotpSpec(secret, issuer, account, algo, digits, period)
    }
}

object Base32 {
    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"

    fun decode(input: String): ByteArray? {
        val s = input.uppercase().filter { it != ' ' && it != '-' && it != '=' }
        if (s.isEmpty() || s.any { it !in ALPHABET }) return null
        val out = java.io.ByteArrayOutputStream()
        var buffer = 0
        var bits = 0
        for (c in s) {
            buffer = (buffer shl 5) or ALPHABET.indexOf(c)
            bits += 5
            if (bits >= 8) {
                out.write((buffer ushr (bits - 8)) and 0xFF)
                bits -= 8
            }
        }
        return out.toByteArray()
    }

    fun encode(data: ByteArray): String = buildString {
        var buffer = 0
        var bits = 0
        for (b in data) {
            buffer = (buffer shl 8) or (b.toInt() and 0xFF)
            bits += 8
            while (bits >= 5) {
                append(ALPHABET[(buffer ushr (bits - 5)) and 31])
                bits -= 5
            }
        }
        if (bits > 0) append(ALPHABET[(buffer shl (5 - bits)) and 31])
    }
}
