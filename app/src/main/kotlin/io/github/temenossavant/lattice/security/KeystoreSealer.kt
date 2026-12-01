package io.github.temenossavant.lattice.security

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyInfo
import android.security.keystore.KeyProperties
import android.security.keystore.StrongBoxUnavailableException
import io.github.temenossavant.lattice.core.crypto.SecretSealer
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec

/**
 * AES-256-GCM key that lives in the Android Keystore (StrongBox secure element when the phone
 * has one, otherwise the TEE). The key material never enters app memory, and the key can only
 * be used for [AUTH_WINDOW_SECONDS] seconds after a biometric or screen-lock check.
 */
class KeystoreSealer : SecretSealer {
    companion object {
        private const val PROVIDER = "AndroidKeyStore"
        private const val ALIAS = "lattice_vault_key_v1"
        const val AUTH_WINDOW_SECONDS = 15
    }

    data class Status(val exists: Boolean, val hardwareBacked: Boolean, val strongBox: Boolean)

    private val ks: KeyStore by lazy { KeyStore.getInstance(PROVIDER).apply { load(null) } }

    fun hasKey(): Boolean = ks.containsAlias(ALIAS)

    @Synchronized
    fun ensureKey() {
        if (hasKey()) return
        try {
            generate(strongBox = true)
        } catch (e: StrongBoxUnavailableException) {
            generate(strongBox = false)
        } catch (e: java.security.ProviderException) {
            // Some devices throw a generic ProviderException when StrongBox can't do AES-256.
            generate(strongBox = false)
        }
    }

    private fun generate(strongBox: Boolean) {
        val spec = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setKeySize(256)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setUserAuthenticationRequired(true)
            .setUserAuthenticationParameters(
                AUTH_WINDOW_SECONDS,
                KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL,
            )
            // Adding a new fingerprint must not destroy the vault; the screen lock still guards it.
            .setInvalidatedByBiometricEnrollment(false)
            .setUnlockedDeviceRequired(true)
            .setIsStrongBoxBacked(strongBox)
            .build()
        KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER).apply { init(spec) }.generateKey()
    }

    private fun key(): SecretKey = ks.getKey(ALIAS, null) as? SecretKey
        ?: throw IllegalStateException("Vault key missing from the Keystore")

    override fun seal(secret: ByteArray): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key())
        val iv = c.iv
        val ct = c.doFinal(secret)
        return byteArrayOf(iv.size.toByte()) + iv + ct
    }

    override fun unseal(sealed: ByteArray): ByteArray {
        val ivLen = sealed[0].toInt()
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, sealed, 1, ivLen))
        return c.doFinal(sealed, 1 + ivLen, sealed.size - 1 - ivLen)
    }

    fun deleteKey() {
        if (hasKey()) ks.deleteEntry(ALIAS)
    }

    @Suppress("DEPRECATION")
    fun status(): Status {
        if (!hasKey()) return Status(false, false, false)
        return try {
            val k = key()
            val info = SecretKeyFactory.getInstance(k.algorithm, PROVIDER).getKeySpec(k, KeyInfo::class.java) as KeyInfo
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val level = info.securityLevel
                Status(
                    true,
                    level == KeyProperties.SECURITY_LEVEL_TRUSTED_ENVIRONMENT || level == KeyProperties.SECURITY_LEVEL_STRONGBOX,
                    level == KeyProperties.SECURITY_LEVEL_STRONGBOX,
                )
            } else {
                Status(true, info.isInsideSecureHardware, false)
            }
        } catch (e: Exception) {
            Status(true, false, false)
        }
    }
}
