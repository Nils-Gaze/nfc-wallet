package io.github.temenossavant.lattice.core.card

/** Card network detected from the number's prefix (IIN ranges). */
enum class CardNetwork(val display: String) {
    VISA("Visa"), MASTERCARD("Mastercard"), AMEX("American Express"), DISCOVER("Discover"),
    JCB("JCB"), UNIONPAY("UnionPay"), MAESTRO("Maestro"), DINERS("Diners Club"), UNKNOWN("Card");

    companion object {
        fun detect(number: String): CardNetwork {
            val d = number.filter(Char::isDigit)
            if (d.isEmpty()) return UNKNOWN
            fun prefixIn(len: Int, range: IntRange) = d.length >= len && d.take(len).toInt() in range
            return when {
                d.startsWith("4") -> VISA
                prefixIn(2, 51..55) || prefixIn(4, 2221..2720) -> MASTERCARD
                d.startsWith("34") || d.startsWith("37") -> AMEX
                d.startsWith("6011") || d.startsWith("65") || prefixIn(3, 644..649) -> DISCOVER
                prefixIn(4, 3528..3589) -> JCB
                d.startsWith("62") -> UNIONPAY
                d.startsWith("36") || prefixIn(3, 300..305) -> DINERS
                d.startsWith("50") || prefixIn(2, 56..69) -> MAESTRO
                else -> UNKNOWN
            }
        }
    }
}

object PaymentCards {
    /** Luhn (mod 10) checksum, used by every major card network. */
    fun luhnValid(number: String): Boolean {
        val d = number.filter(Char::isDigit)
        if (d.length !in 12..19) return false
        var sum = 0
        var dbl = false
        for (i in d.indices.reversed()) {
            var v = d[i] - '0'
            if (dbl) { v *= 2; if (v > 9) v -= 9 }
            sum += v
            dbl = !dbl
        }
        return sum % 10 == 0
    }

    /** "4111 1111 1111 1111" (Amex: 4-6-5). */
    fun format(number: String): String {
        val d = number.filter(Char::isDigit)
        val groups = if (CardNetwork.detect(d) == CardNetwork.AMEX) listOf(4, 6, 5) else List(5) { 4 }
        val out = StringBuilder()
        var i = 0
        for (g in groups) {
            if (i >= d.length) break
            if (out.isNotEmpty()) out.append(' ')
            out.append(d, i, minOf(d.length, i + g))
            i += g
        }
        if (i < d.length) out.append(' ').append(d.substring(i))
        return out.toString()
    }

    /** "•••• 1111" */
    fun masked(number: String): String {
        val d = number.filter(Char::isDigit)
        return if (d.length < 4) "••••" else "•••• ${d.takeLast(4)}"
    }

    fun formatExpiry(month: Int?, year: Int?): String =
        if (month == null || year == null) "" else "%02d/%02d".format(month, year % 100)
}
