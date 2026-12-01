package io.github.temenossavant.lattice.core.crypto

import org.bouncycastle.crypto.agreement.X25519Agreement
import org.bouncycastle.crypto.digests.SHA256Digest
import org.bouncycastle.crypto.generators.HKDFBytesGenerator
import org.bouncycastle.crypto.generators.X25519KeyPairGenerator
import org.bouncycastle.crypto.params.HKDFParameters
import org.bouncycastle.crypto.params.X25519KeyGenerationParameters
import org.bouncycastle.crypto.params.X25519PrivateKeyParameters
import org.bouncycastle.crypto.params.X25519PublicKeyParameters
import org.bouncycastle.pqc.crypto.mlkem.MLKEMExtractor
import org.bouncycastle.pqc.crypto.mlkem.MLKEMGenerator
import org.bouncycastle.pqc.crypto.mlkem.MLKEMKeyGenerationParameters
import org.bouncycastle.pqc.crypto.mlkem.MLKEMKeyPairGenerator
import org.bouncycastle.pqc.crypto.mlkem.MLKEMParameters
import org.bouncycastle.pqc.crypto.mlkem.MLKEMPrivateKeyParameters
import org.bouncycastle.pqc.crypto.mlkem.MLKEMPublicKeyParameters

/**
 * Hybrid key encapsulation: X25519 (classical) + ML-KEM-768 (FIPS 203, post-quantum).
 *
 * The derived key stays secret as long as EITHER primitive holds. If a future quantum
 * computer breaks X25519, ML-KEM still protects the data; if ML-KEM turns out to have a
 * flaw, X25519 still does. This is the same idea as the X-Wing / TLS hybrid key exchanges.
 *
 * Combiner: HKDF-SHA256(ikm = ss_mlkem || ss_x25519,
 *                       info = LABEL || ephemeral_x25519_pub || recipient_x25519_pub)
 * ML-KEM is IND-CCA2 on its own, so its ciphertext need not be bound into the combiner;
 * the X25519 public values are bound in, as X-Wing does. The whole envelope header,
 * including the ML-KEM ciphertext, is additionally bound as AES-GCM associated data.
 */
object HybridKem {
    private val LABEL = "LatticeWallet/hybrid-kem/v1".toByteArray()
    val ML_KEM_PARAMS: MLKEMParameters = MLKEMParameters.ml_kem_768

    const val X25519_BYTES = 32
    /** ML-KEM-768 ciphertext size. */
    const val MLKEM_CT_BYTES = 1088
    const val MLKEM_PUB_BYTES = 1184

    class PublicKey(val x25519: ByteArray, val mlKem: ByteArray) {
        init {
            require(x25519.size == X25519_BYTES) { "bad X25519 public key" }
            require(mlKem.size == MLKEM_PUB_BYTES) { "bad ML-KEM-768 public key" }
        }
    }

    /** Private halves. Call [wipe] as soon as you're done with them. */
    class PrivateKey(val x25519: ByteArray, val mlKem: ByteArray) {
        fun wipe() { x25519.wipe(); mlKem.wipe() }

        /** Length-prefixed encoding so it can be sealed by a hardware key as one blob. */
        fun encode(): ByteArray {
            val out = ByteArray(8 + x25519.size + mlKem.size)
            out.putIntBE(0, x25519.size)
            x25519.copyInto(out, 4)
            out.putIntBE(4 + x25519.size, mlKem.size)
            mlKem.copyInto(out, 8 + x25519.size)
            return out
        }

        companion object {
            fun decode(b: ByteArray): PrivateKey {
                try {
                    val xl = b.getIntBE(0)
                    require(xl == X25519_BYTES)
                    val x = b.copyOfRange(4, 4 + xl)
                    val ml = b.getIntBE(4 + xl)
                    require(8 + xl + ml == b.size)
                    return PrivateKey(x, b.copyOfRange(8 + xl, 8 + xl + ml))
                } catch (e: Exception) {
                    throw CryptoFormatException("Corrupt private key blob", e)
                }
            }
        }
    }

    class KeyPair(val public: PublicKey, val private: PrivateKey)

    class Encapsulation(val ephemeralX25519: ByteArray, val mlKemCiphertext: ByteArray, val sharedKey: ByteArray)

    fun generateKeyPair(): KeyPair {
        val xg = X25519KeyPairGenerator().apply { init(X25519KeyGenerationParameters(secureRandom)) }
        val xkp = xg.generateKeyPair()
        val mg = MLKEMKeyPairGenerator().apply { init(MLKEMKeyGenerationParameters(secureRandom, ML_KEM_PARAMS)) }
        val mkp = mg.generateKeyPair()
        val pub = PublicKey(
            (xkp.public as X25519PublicKeyParameters).encoded,
            (mkp.public as MLKEMPublicKeyParameters).encoded,
        )
        val priv = PrivateKey(
            (xkp.private as X25519PrivateKeyParameters).encoded,
            (mkp.private as MLKEMPrivateKeyParameters).encoded,
        )
        return KeyPair(pub, priv)
    }

    /** Sender side: needs only the public key, so saving the vault never needs the user to authenticate. */
    fun encapsulate(recipient: PublicKey): Encapsulation {
        // Classical half: ephemeral-static X25519.
        val eg = X25519KeyPairGenerator().apply { init(X25519KeyGenerationParameters(secureRandom)) }
        val eph = eg.generateKeyPair()
        val ephPub = (eph.public as X25519PublicKeyParameters).encoded
        val ssX = ByteArray(32)
        X25519Agreement().apply { init(eph.private) }
            .calculateAgreement(X25519PublicKeyParameters(recipient.x25519, 0), ssX, 0)
        // Post-quantum half: ML-KEM-768.
        val enc = MLKEMGenerator(secureRandom)
            .generateEncapsulated(MLKEMPublicKeyParameters(ML_KEM_PARAMS, recipient.mlKem))
        val ssM = enc.secret
        val key = combine(ssM, ssX, ephPub, recipient.x25519)
        ssX.wipe(); ssM.wipe()
        return Encapsulation(ephPub, enc.encapsulation, key)
    }

    fun decapsulate(priv: PrivateKey, recipientX25519Pub: ByteArray, ephemeralX25519: ByteArray, mlKemCiphertext: ByteArray): ByteArray {
        if (ephemeralX25519.size != X25519_BYTES || mlKemCiphertext.size != MLKEM_CT_BYTES) {
            throw CryptoFormatException("Bad encapsulation sizes")
        }
        val ssX = ByteArray(32)
        X25519Agreement().apply { init(X25519PrivateKeyParameters(priv.x25519, 0)) }
            .calculateAgreement(X25519PublicKeyParameters(ephemeralX25519, 0), ssX, 0)
        // ML-KEM decapsulation never fails outright (implicit rejection); a wrong key yields a
        // random secret and AES-GCM authentication then fails.
        val ssM = MLKEMExtractor(MLKEMPrivateKeyParameters(ML_KEM_PARAMS, priv.mlKem)).extractSecret(mlKemCiphertext)
        val key = combine(ssM, ssX, ephemeralX25519, recipientX25519Pub)
        ssX.wipe(); ssM.wipe()
        return key
    }

    private fun combine(ssM: ByteArray, ssX: ByteArray, ephPub: ByteArray, rcptPub: ByteArray): ByteArray {
        val ikm = ssM + ssX
        val info = LABEL + ephPub + rcptPub
        val out = ByteArray(32)
        HKDFBytesGenerator(SHA256Digest()).apply { init(HKDFParameters(ikm, null, info)) }.generateBytes(out, 0, 32)
        ikm.wipe()
        return out
    }
}
