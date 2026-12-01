package io.github.temenossavant.lattice.core.crypto

import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters
import java.security.MessageDigest

/** Argon2id hashing for the optional in-app PIN and panic PIN. */
object PinHasher {
    fun newSalt(): ByteArray = randomBytes(16)

    fun hash(pin: CharArray, salt: ByteArray, memoryKiB: Int = 19 * 1024, iterations: Int = 2): ByteArray {
        val out = ByteArray(32)
        Argon2BytesGenerator().apply {
            init(
                Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
                    .withVersion(Argon2Parameters.ARGON2_VERSION_13)
                    .withMemoryAsKB(memoryKiB).withIterations(iterations).withParallelism(1)
                    .withSalt(salt).build(),
            )
        }.generateBytes(pin, out)
        return out
    }

    /** Constant-time comparison. */
    fun matches(pin: CharArray, salt: ByteArray, expected: ByteArray, memoryKiB: Int = 19 * 1024, iterations: Int = 2): Boolean {
        val h = hash(pin, salt, memoryKiB, iterations)
        try { return MessageDigest.isEqual(h, expected) } finally { h.wipe() }
    }
}
