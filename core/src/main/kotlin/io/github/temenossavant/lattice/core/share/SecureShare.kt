package io.github.temenossavant.lattice.core.share

import io.github.temenossavant.lattice.core.crypto.CryptoFormatException
import io.github.temenossavant.lattice.core.crypto.Envelope
import io.github.temenossavant.lattice.core.crypto.HybridKem
import io.github.temenossavant.lattice.core.model.WalletItem
import io.github.temenossavant.lattice.core.vault.VaultRepository
import java.security.MessageDigest
import java.util.Base64

/**
 * Sends a wallet item to another Lattice user, encrypted so only their phone can open it.
 *
 * 1. The receiver shows their sharing key ("lattice-key:1:..."), as a QR or text.
 * 2. The sender scans it, checks the 12-character safety code matches on both phones, and
 *    produces a share ("lattice-share:1:...") sealed with hybrid X25519 + ML-KEM-768.
 * 3. The receiver scans/opens the share and decrypts it with their vault's private key.
 *
 * Because it's post-quantum, a recording of the share can't be decrypted later by a quantum
 * computer either.
 */
object SecureShare {
    private const val KEY_PREFIX = "lattice-key:1:"
    private const val SHARE_PREFIX = "lattice-share:1:"
    private val b64 = Base64.getUrlEncoder().withoutPadding()
    private val b64d = Base64.getUrlDecoder()

    fun encodeKey(pub: HybridKem.PublicKey): String = KEY_PREFIX + b64.encodeToString(pub.x25519 + pub.mlKem)

    fun decodeKey(text: String): HybridKem.PublicKey {
        val t = text.trim()
        if (!t.startsWith(KEY_PREFIX)) throw CryptoFormatException("That isn't a Lattice sharing key")
        val raw = try { b64d.decode(t.removePrefix(KEY_PREFIX)) } catch (e: IllegalArgumentException) { throw CryptoFormatException("Damaged sharing key") }
        if (raw.size != HybridKem.X25519_BYTES + HybridKem.MLKEM_PUB_BYTES) throw CryptoFormatException("Damaged sharing key")
        return HybridKem.PublicKey(raw.copyOfRange(0, 32), raw.copyOfRange(32, raw.size))
    }

    /** Short code both people compare out loud to be sure the key wasn't swapped. */
    fun safetyCode(pub: HybridKem.PublicKey): String {
        val h = MessageDigest.getInstance("SHA-256").digest(pub.x25519 + pub.mlKem)
        val alphabet = "23456789ABCDEFGHJKMNPQRSTUVWXYZ"
        val chars = (0 until 12).map { alphabet[(h[it].toInt() and 0xFF) % alphabet.length] }.joinToString("")
        return chars.chunked(4).joinToString("-")
    }

    fun isShare(text: String) = text.trim().startsWith(SHARE_PREFIX)
    fun isKey(text: String) = text.trim().startsWith(KEY_PREFIX)

    fun seal(item: WalletItem, recipient: HybridKem.PublicKey): String {
        val plain = VaultRepository.json.encodeToString(WalletItem.serializer(), item).toByteArray()
        return SHARE_PREFIX + b64.encodeToString(Envelope.seal(recipient, compress(plain)))
    }

    fun open(text: String, priv: HybridKem.PrivateKey, pub: HybridKem.PublicKey): WalletItem {
        val t = text.trim()
        if (!t.startsWith(SHARE_PREFIX)) throw CryptoFormatException("That isn't a Lattice share")
        val blob = try { b64d.decode(t.removePrefix(SHARE_PREFIX)) } catch (e: IllegalArgumentException) { throw CryptoFormatException("Damaged share") }
        val plain = decompress(Envelope.open(priv, pub, blob))
        return VaultRepository.json.decodeFromString(WalletItem.serializer(), plain.decodeToString())
    }

    private fun compress(b: ByteArray): ByteArray {
        val d = java.util.zip.Deflater(9)
        d.setInput(b); d.finish()
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(4096)
        while (!d.finished()) out.write(buf, 0, d.deflate(buf))
        d.end()
        return out.toByteArray()
    }

    private fun decompress(b: ByteArray): ByteArray {
        val inf = java.util.zip.Inflater()
        inf.setInput(b)
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(4096)
        while (!inf.finished()) {
            val n = inf.inflate(buf)
            if (n == 0 && (inf.needsInput() || inf.needsDictionary())) break
            out.write(buf, 0, n)
            if (out.size() > 4 * 1024 * 1024) throw CryptoFormatException("Share too large")
        }
        inf.end()
        return out.toByteArray()
    }
}
