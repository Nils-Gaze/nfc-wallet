package io.github.temenossavant.lattice.core.crypto

import kotlinx.serialization.Serializable
import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters
import java.util.Base64

/**
 * [SecretSealer] for computers, which have no Android Keystore: the vault's private keys are
 * wrapped with AES-256-GCM under a key derived from a master password with Argon2id.
 *
 * Only the private keys depend on the password. The vault itself is still sealed with the hybrid
 * X25519 + ML-KEM-768 [Envelope], so saving never needs the password and the vault file format is
 * exactly the one the phone uses.
 */
class PasswordSealer private constructor(private val key: ByteArray) : SecretSealer {

    /** KDF settings, stored next to the vault in the clear (they aren't secret). */
    @Serializable
    data class Params(
        val version: Int = 1,
        val salt: String,
        val memoryKiB: Int = 128 * 1024,
        val iterations: Int = 3,
        val parallelism: Int = 2,
    ) {
        fun check() {
            if (memoryKiB !in 8..(1 shl 21) || iterations !in 1..64 || parallelism !in 1..16) {
                throw CryptoFormatException("Unreasonable password KDF parameters")
            }
        }
    }

    override fun seal(secret: ByteArray): ByteArray {
        val nonce = randomBytes(Aead.NONCE_BYTES)
        return nonce + Aead.encrypt(key, nonce, secret, AAD)
    }

    override fun unseal(sealed: ByteArray): ByteArray {
        if (sealed.size < Aead.NONCE_BYTES + 16) throw CryptoFormatException("Sealed key too short")
        return Aead.decrypt(key, sealed.copyOfRange(0, Aead.NONCE_BYTES), sealed.copyOfRange(Aead.NONCE_BYTES, sealed.size), AAD)
    }

    /** Forget the derived key (on lock). The sealer can't be used afterwards. */
    fun wipe() = key.wipe()

    companion object {
        private val AAD = "LatticeWallet/password-sealer/v1".toByteArray()

        fun newParams(memoryKiB: Int = 128 * 1024, iterations: Int = 3, parallelism: Int = 2) =
            Params(salt = Base64.getEncoder().encodeToString(randomBytes(16)), memoryKiB = memoryKiB, iterations = iterations, parallelism = parallelism)

        /** Slow on purpose (Argon2id, 128 MiB by default). Call off the UI thread. */
        fun derive(password: CharArray, params: Params): PasswordSealer {
            params.check()
            val out = ByteArray(32)
            Argon2BytesGenerator().apply {
                init(
                    Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
                        .withVersion(Argon2Parameters.ARGON2_VERSION_13)
                        .withMemoryAsKB(params.memoryKiB).withIterations(params.iterations).withParallelism(params.parallelism)
                        .withSalt(Base64.getDecoder().decode(params.salt))
                        .withAdditional("LatticeWallet/desktop-master/v1".toByteArray())
                        .build(),
                )
            }.generateBytes(password, out)
            return PasswordSealer(out)
        }
    }
}
