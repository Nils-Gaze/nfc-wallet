package io.github.temenossavant.lattice.core.crypto

import java.security.SecureRandom

internal val secureRandom: SecureRandom by lazy { SecureRandom() }

internal fun randomBytes(n: Int): ByteArray = ByteArray(n).also { secureRandom.nextBytes(it) }

/** Cryptographically secure random bytes. */
fun secureRandomBytes(n: Int): ByteArray = randomBytes(n)

/** Best-effort wipe of sensitive buffers. The JVM can still hold copies; this just shortens their life. */
fun ByteArray.wipe() = fill(0)

internal fun ByteArray.putIntBE(offset: Int, v: Int) {
    this[offset] = (v ushr 24).toByte()
    this[offset + 1] = (v ushr 16).toByte()
    this[offset + 2] = (v ushr 8).toByte()
    this[offset + 3] = v.toByte()
}

internal fun ByteArray.getIntBE(offset: Int): Int =
    ((this[offset].toInt() and 0xFF) shl 24) or
        ((this[offset + 1].toInt() and 0xFF) shl 16) or
        ((this[offset + 2].toInt() and 0xFF) shl 8) or
        (this[offset + 3].toInt() and 0xFF)

class CryptoFormatException(message: String, cause: Throwable? = null) : Exception(message, cause)
