package io.github.temenossavant.lattice.core

import io.github.temenossavant.lattice.core.crypto.CryptoFormatException
import io.github.temenossavant.lattice.core.crypto.Envelope
import io.github.temenossavant.lattice.core.crypto.HybridKem
import io.github.temenossavant.lattice.core.crypto.PassphraseBackup
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class CryptoTest {
    @Test fun hybridKemRoundTrip() {
        val kp = HybridKem.generateKeyPair()
        val enc = HybridKem.encapsulate(kp.public)
        assertEquals(HybridKem.MLKEM_CT_BYTES, enc.mlKemCiphertext.size)
        val k = HybridKem.decapsulate(kp.private, kp.public.x25519, enc.ephemeralX25519, enc.mlKemCiphertext)
        assertArrayEquals(enc.sharedKey, k)
    }

    @Test fun envelopeRoundTripAndFreshKeys() {
        val kp = HybridKem.generateKeyPair()
        val msg = "card vault".toByteArray()
        val a = Envelope.seal(kp.public, msg)
        val b = Envelope.seal(kp.public, msg)
        assertFalse(a.contentEquals(b))
        assertArrayEquals(msg, Envelope.open(kp.private, kp.public, a))
    }

    @Test(expected = CryptoFormatException::class) fun tamperedHeaderFails() {
        val kp = HybridKem.generateKeyPair()
        val blob = Envelope.seal(kp.public, "x".toByteArray())
        blob[100] = (blob[100].toInt() xor 1).toByte() // inside the ML-KEM ciphertext
        Envelope.open(kp.private, kp.public, blob)
    }

    @Test(expected = CryptoFormatException::class) fun wrongKeyFails() {
        val kp = HybridKem.generateKeyPair()
        val other = HybridKem.generateKeyPair()
        Envelope.open(other.private, other.public, Envelope.seal(kp.public, "x".toByteArray()))
    }

    @Test fun privateKeyEncoding() {
        val kp = HybridKem.generateKeyPair()
        val d = HybridKem.PrivateKey.decode(kp.private.encode())
        assertArrayEquals(kp.private.x25519, d.x25519)
        assertArrayEquals(kp.private.mlKem, d.mlKem)
    }

    private val fast = PassphraseBackup.Params(memoryKiB = 1024, iterations = 1)

    @Test fun backupRoundTrip() {
        val blob = PassphraseBackup.encrypt("correct horse".toCharArray(), "data".toByteArray(), fast)
        assertArrayEquals("data".toByteArray(), PassphraseBackup.decrypt("correct horse".toCharArray(), blob))
    }

    @Test(expected = CryptoFormatException::class) fun backupWrongPassphrase() {
        val blob = PassphraseBackup.encrypt("correct horse".toCharArray(), "data".toByteArray(), fast)
        PassphraseBackup.decrypt("wrong".toCharArray(), blob)
    }
}
