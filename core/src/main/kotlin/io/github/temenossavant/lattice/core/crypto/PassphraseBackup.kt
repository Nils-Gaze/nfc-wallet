package io.github.temenossavant.lattice.core.crypto

import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters

/**
 * Portable, passphrase-protected backup file (".lattice" export).
 *
 * Argon2id(passphrase, salt) -> AES-256-GCM. A 256-bit symmetric key is already
 * considered quantum-resistant (Grover's algorithm only halves its effective strength),
 * so the backup's strength rests on the passphrase. Use a long one.
 *
 * Layout: "LTB1" | memKiB(4) | iterations(4) | parallelism(4) | salt(16) | nonce(12) | ct||tag
 */
object PassphraseBackup {
    private val MAGIC = "LTB1".toByteArray()

    data class Params(val memoryKiB: Int = 64 * 1024, val iterations: Int = 3, val parallelism: Int = 1)

    fun encrypt(passphrase: CharArray, plaintext: ByteArray, params: Params = Params()): ByteArray {
        val salt = randomBytes(16)
        val nonce = randomBytes(Aead.NONCE_BYTES)
        val header = ByteArray(4 + 12 + 16 + Aead.NONCE_BYTES)
        MAGIC.copyInto(header, 0)
        header.putIntBE(4, params.memoryKiB)
        header.putIntBE(8, params.iterations)
        header.putIntBE(12, params.parallelism)
        salt.copyInto(header, 16)
        nonce.copyInto(header, 32)
        val key = derive(passphrase, salt, params)
        try {
            return header + Aead.encrypt(key, nonce, plaintext, header)
        } finally {
            key.wipe()
        }
    }

    fun decrypt(passphrase: CharArray, blob: ByteArray): ByteArray {
        if (blob.size < 44 + 16 || !blob.copyOfRange(0, 4).contentEquals(MAGIC)) {
            throw CryptoFormatException("Not a Lattice backup file")
        }
        val params = Params(blob.getIntBE(4), blob.getIntBE(8), blob.getIntBE(12))
        if (params.memoryKiB !in 8..(1 shl 21) || params.iterations !in 1..64 || params.parallelism !in 1..16) {
            throw CryptoFormatException("Unreasonable KDF parameters in backup header")
        }
        val header = blob.copyOfRange(0, 44)
        val key = derive(passphrase, blob.copyOfRange(16, 32), params)
        try {
            return Aead.decrypt(key, blob.copyOfRange(32, 44), blob.copyOfRange(44, blob.size), header)
        } finally {
            key.wipe()
        }
    }

    private fun derive(passphrase: CharArray, salt: ByteArray, p: Params): ByteArray {
        val gen = Argon2BytesGenerator()
        gen.init(
            Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
                .withVersion(Argon2Parameters.ARGON2_VERSION_13)
                .withMemoryAsKB(p.memoryKiB)
                .withIterations(p.iterations)
                .withParallelism(p.parallelism)
                .withSalt(salt)
                .build(),
        )
        val out = ByteArray(32)
        gen.generateBytes(passphrase, out)
        return out
    }
}
