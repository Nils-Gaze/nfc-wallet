package io.github.temenossavant.lattice.core.crypto

/**
 * Wraps small secrets (the hybrid private key) with a key the app can't export.
 *
 * On Android this is an AES-256-GCM key inside the Android Keystore (StrongBox / TEE),
 * usable only for a few seconds after biometric or screen-lock authentication.
 * Tests use [SoftwareSealer].
 */
interface SecretSealer {
    fun seal(secret: ByteArray): ByteArray
    fun unseal(sealed: ByteArray): ByteArray
}

/** In-memory sealer for tests and the JVM. Not for production use. */
class SoftwareSealer(private val key: ByteArray = randomBytes(32)) : SecretSealer {
    override fun seal(secret: ByteArray): ByteArray {
        val nonce = randomBytes(Aead.NONCE_BYTES)
        return nonce + Aead.encrypt(key, nonce, secret, AAD)
    }

    override fun unseal(sealed: ByteArray): ByteArray =
        Aead.decrypt(key, sealed.copyOfRange(0, Aead.NONCE_BYTES), sealed.copyOfRange(Aead.NONCE_BYTES, sealed.size), AAD)

    private companion object { val AAD = "LatticeWallet/sealer/v1".toByteArray() }
}
