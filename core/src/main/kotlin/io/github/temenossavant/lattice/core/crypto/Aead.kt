package io.github.temenossavant.lattice.core.crypto

import org.bouncycastle.crypto.InvalidCipherTextException
import org.bouncycastle.crypto.engines.AESEngine
import org.bouncycastle.crypto.modes.GCMBlockCipher
import org.bouncycastle.crypto.params.AEADParameters
import org.bouncycastle.crypto.params.KeyParameter

/** AES-256-GCM with a 96-bit nonce and 128-bit tag (Bouncy Castle lightweight API). */
object Aead {
    const val KEY_BYTES = 32
    const val NONCE_BYTES = 12
    const val TAG_BITS = 128

    fun encrypt(key: ByteArray, nonce: ByteArray, plaintext: ByteArray, aad: ByteArray): ByteArray {
        require(key.size == KEY_BYTES) { "AES-256 key required" }
        require(nonce.size == NONCE_BYTES) { "96-bit nonce required" }
        val gcm = GCMBlockCipher.newInstance(AESEngine.newInstance())
        gcm.init(true, AEADParameters(KeyParameter(key), TAG_BITS, nonce, aad))
        val out = ByteArray(gcm.getOutputSize(plaintext.size))
        val n = gcm.processBytes(plaintext, 0, plaintext.size, out, 0)
        gcm.doFinal(out, n)
        return out
    }

    fun decrypt(key: ByteArray, nonce: ByteArray, ciphertext: ByteArray, aad: ByteArray): ByteArray {
        require(key.size == KEY_BYTES) { "AES-256 key required" }
        val gcm = GCMBlockCipher.newInstance(AESEngine.newInstance())
        gcm.init(false, AEADParameters(KeyParameter(key), TAG_BITS, nonce, aad))
        val out = ByteArray(gcm.getOutputSize(ciphertext.size))
        try {
            val n = gcm.processBytes(ciphertext, 0, ciphertext.size, out, 0)
            gcm.doFinal(out, n)
        } catch (e: InvalidCipherTextException) {
            throw CryptoFormatException("Authentication failed: wrong key or tampered data", e)
        }
        return out
    }
}
