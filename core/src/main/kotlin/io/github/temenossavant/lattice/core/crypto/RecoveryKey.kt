package io.github.temenossavant.lattice.core.crypto

import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters
import org.bouncycastle.crypto.params.X25519PrivateKeyParameters
import org.bouncycastle.pqc.crypto.mlkem.MLKEMPrivateKeyParameters

/**
 * A hybrid key pair derived from a passphrase. Its PUBLIC half is stored on the phone, so
 * automatic backups can be encrypted at any time without asking for (or storing) the
 * passphrase. Only someone who knows the passphrase can re-derive the PRIVATE half and restore.
 *
 * Argon2id(passphrase, salt) -> 96 bytes: X25519 private key (32) || ML-KEM-768 seed d||z (64).
 *
 * Auto-backup file: "LTA1" | memKiB(4) | iterations(4) | salt(16) | Envelope (see [Envelope]).
 */
object RecoveryKey {
    private val MAGIC = "LTA1".toByteArray()
    const val HEADER_BYTES = 28

    class Header(val memoryKiB: Int, val iterations: Int, val salt: ByteArray)

    /** Reads (and sanity-checks) the KDF settings from a file's cleartext header. */
    fun header(blob: ByteArray): Header {
        if (!isRecoveryBackup(blob)) throw CryptoFormatException("Not a Lattice auto-backup")
        val mem = blob.getIntBE(4)
        val it = blob.getIntBE(8)
        if (mem !in 8..(1 shl 21) || it !in 1..64) throw CryptoFormatException("Unreasonable KDF parameters")
        return Header(mem, it, blob.copyOfRange(12, 28))
    }

    /** Opens [blob] with an already-derived key pair (does not wipe it). */
    fun openWith(kp: HybridKem.KeyPair, blob: ByteArray): ByteArray {
        if (!isRecoveryBackup(blob)) throw CryptoFormatException("Not a Lattice auto-backup")
        return Envelope.open(kp.private, kp.public, blob.copyOfRange(HEADER_BYTES, blob.size))
    }

    class Setup(val salt: ByteArray, val memoryKiB: Int, val iterations: Int, val publicKey: HybridKem.PublicKey)

    fun derive(passphrase: CharArray, salt: ByteArray, memoryKiB: Int = 64 * 1024, iterations: Int = 3): HybridKem.KeyPair {
        val seed = ByteArray(96)
        Argon2BytesGenerator().apply {
            init(
                Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
                    .withVersion(Argon2Parameters.ARGON2_VERSION_13)
                    .withMemoryAsKB(memoryKiB).withIterations(iterations).withParallelism(1)
                    .withSalt(salt).withAdditional("LatticeWallet/recovery/v1".toByteArray())
                    .build(),
            )
        }.generateBytes(passphrase, seed)
        try {
            val x = X25519PrivateKeyParameters(seed, 0)
            val m = MLKEMPrivateKeyParameters(HybridKem.ML_KEM_PARAMS, seed.copyOfRange(32, 96))
            val pub = HybridKem.PublicKey(x.generatePublicKey().encoded, m.getPublicKeyParameters().encoded)
            return HybridKem.KeyPair(pub, HybridKem.PrivateKey(x.encoded, m.encoded))
        } finally {
            seed.wipe()
        }
    }

    fun create(passphrase: CharArray, memoryKiB: Int = 64 * 1024, iterations: Int = 3): Setup {
        val salt = randomBytes(16)
        val kp = derive(passphrase, salt, memoryKiB, iterations)
        kp.private.wipe()
        return Setup(salt, memoryKiB, iterations, kp.public)
    }

    fun seal(setup: Setup, plaintext: ByteArray): ByteArray {
        val header = ByteArray(4 + 8 + 16)
        MAGIC.copyInto(header, 0)
        header.putIntBE(4, setup.memoryKiB)
        header.putIntBE(8, setup.iterations)
        setup.salt.copyInto(header, 12)
        return header + Envelope.seal(setup.publicKey, plaintext)
    }

    fun isRecoveryBackup(blob: ByteArray) = blob.size > 28 && blob.copyOfRange(0, 4).contentEquals(MAGIC)

    fun open(passphrase: CharArray, blob: ByteArray): ByteArray {
        val h = header(blob)
        val kp = derive(passphrase, h.salt, h.memoryKiB, h.iterations)
        try {
            return openWith(kp, blob)
        } finally {
            kp.private.wipe()
        }
    }
}
