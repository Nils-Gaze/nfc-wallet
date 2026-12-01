package io.github.temenossavant.lattice.core.passwords

import java.security.SecureRandom
import kotlin.math.log2

object PasswordGenerator {
    private val rng = SecureRandom()
    private const val LOWER = "abcdefghijkmnopqrstuvwxyz"
    private const val UPPER = "ABCDEFGHJKLMNPQRSTUVWXYZ"
    private const val DIGITS = "23456789"
    private const val SYMBOLS = "!@#\$%^&*-_=+?"
    private const val CONS = "bcdfghjkmnprstvwz"
    private const val VOWELS = "aeiou"

    data class Options(
        val length: Int = 20,
        val upper: Boolean = true,
        val digits: Boolean = true,
        val symbols: Boolean = true,
    )

    /** Random characters; guarantees at least one of each enabled class. Ambiguous 0/O/1/l/I removed. */
    fun random(o: Options = Options()): String {
        val sets = buildList { add(LOWER); if (o.upper) add(UPPER); if (o.digits) add(DIGITS); if (o.symbols) add(SYMBOLS) }
        val all = sets.joinToString("")
        val len = o.length.coerceIn(8, 128)
        val chars = CharArray(len) { all[rng.nextInt(all.length)] }
        // Put one char from each class at distinct random positions.
        val positions = (0 until len).shuffled(java.util.Random(rng.nextLong())).take(sets.size)
        sets.forEachIndexed { k, set -> chars[positions[k]] = set[rng.nextInt(set.length)] }
        return String(chars)
    }

    /** Easy-to-type syllable words joined by dashes, e.g. "Rovita-Kemuso-Dabeni-7". */
    fun memorable(words: Int = 4): String {
        val list = List(words.coerceIn(3, 10)) {
            val w = buildString { repeat(3) { append(CONS[rng.nextInt(CONS.length)]); append(VOWELS[rng.nextInt(VOWELS.length)]) } }
            w.replaceFirstChar { it.uppercase() }
        }
        return list.joinToString("-") + "-" + DIGITS[rng.nextInt(DIGITS.length)]
    }

    /** Rough entropy estimate in bits from the character classes used. Good enough for a strength meter. */
    fun entropyBits(pw: String): Double {
        if (pw.isEmpty()) return 0.0
        var pool = 0
        if (pw.any { it.isLowerCase() }) pool += 26
        if (pw.any { it.isUpperCase() }) pool += 26
        if (pw.any { it.isDigit() }) pool += 10
        if (pw.any { !it.isLetterOrDigit() }) pool += 32
        val distinctRatio = pw.toSet().size.toDouble() / pw.length
        return pw.length * log2(pool.toDouble()) * distinctRatio.coerceAtLeast(0.4)
    }

    enum class Strength(val label: String) { WEAK("Weak"), FAIR("Fair"), GOOD("Good"), STRONG("Strong") }

    fun strength(pw: String): Strength = when (entropyBits(pw)) {
        in 0.0..40.0 -> Strength.WEAK
        in 40.0..60.0 -> Strength.FAIR
        in 60.0..80.0 -> Strength.GOOD
        else -> Strength.STRONG
    }
}
