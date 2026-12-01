package io.github.temenossavant.lattice.core.crypto

/**
 * Self-contained encrypted blob addressed to a [HybridKem.PublicKey].
 *
 * Layout (all fixed sizes, big-endian):
 *   magic "LTV1"             4
 *   ephemeral X25519 pub    32
 *   ML-KEM-768 ciphertext 1088
 *   AES-GCM nonce           12
 *   ciphertext || tag       n + 16
 *
 * Everything before the ciphertext is the header and is authenticated as AES-GCM AAD,
 * so swapping any header byte makes decryption fail. Each write uses a fresh
 * encapsulation, so every save gets a brand-new AES key.
 */
object Envelope {
    private val MAGIC = byteArrayOf('L'.code.toByte(), 'T'.code.toByte(), 'V'.code.toByte(), '1'.code.toByte())
    private const val HEADER = 4 + HybridKem.X25519_BYTES + HybridKem.MLKEM_CT_BYTES + Aead.NONCE_BYTES

    fun seal(recipient: HybridKem.PublicKey, plaintext: ByteArray): ByteArray {
        val enc = HybridKem.encapsulate(recipient)
        val nonce = randomBytes(Aead.NONCE_BYTES)
        val header = MAGIC + enc.ephemeralX25519 + enc.mlKemCiphertext + nonce
        val ct = Aead.encrypt(enc.sharedKey, nonce, plaintext, header)
        enc.sharedKey.wipe()
        return header + ct
    }

    fun open(priv: HybridKem.PrivateKey, recipientPub: HybridKem.PublicKey, blob: ByteArray): ByteArray {
        if (blob.size < HEADER + 16 || !blob.copyOfRange(0, 4).contentEquals(MAGIC)) {
            throw CryptoFormatException("Not a Lattice vault envelope")
        }
        var o = 4
        val eph = blob.copyOfRange(o, o + HybridKem.X25519_BYTES); o += HybridKem.X25519_BYTES
        val ct = blob.copyOfRange(o, o + HybridKem.MLKEM_CT_BYTES); o += HybridKem.MLKEM_CT_BYTES
        val nonce = blob.copyOfRange(o, o + Aead.NONCE_BYTES); o += Aead.NONCE_BYTES
        val header = blob.copyOfRange(0, HEADER)
        val key = HybridKem.decapsulate(priv, recipientPub.x25519, eph, ct)
        try {
            return Aead.decrypt(key, nonce, blob.copyOfRange(HEADER, blob.size), header)
        } finally {
            key.wipe()
        }
    }
}
