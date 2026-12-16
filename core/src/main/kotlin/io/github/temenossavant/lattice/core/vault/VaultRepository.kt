package io.github.temenossavant.lattice.core.vault

import io.github.temenossavant.lattice.core.crypto.CryptoFormatException
import io.github.temenossavant.lattice.core.crypto.Envelope
import io.github.temenossavant.lattice.core.crypto.HybridKem
import io.github.temenossavant.lattice.core.crypto.PassphraseBackup
import io.github.temenossavant.lattice.core.crypto.SecretSealer
import io.github.temenossavant.lattice.core.crypto.wipe
import io.github.temenossavant.lattice.core.model.VaultContents
import io.github.temenossavant.lattice.core.model.WalletItem
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.Base64

/** Byte storage for the two vault files. Android uses AtomicFile in the app's private dir. */
interface VaultStorage {
    fun read(name: String): ByteArray?
    fun write(name: String, bytes: ByteArray)
    fun delete(name: String)
    fun list(): List<String>
}

class InMemoryStorage : VaultStorage {
    val files = mutableMapOf<String, ByteArray>()
    override fun read(name: String) = files[name]?.copyOf()
    override fun write(name: String, bytes: ByteArray) { files[name] = bytes.copyOf() }
    override fun delete(name: String) { files.remove(name) }
    override fun list() = files.keys.toList()
}

/** Public keys in the clear, private keys sealed by the hardware-backed [SecretSealer]. */
@Serializable
data class KeyBundle(
    val version: Int = 1,
    val kem: String = "X25519+ML-KEM-768",
    val x25519Public: String,
    val mlKemPublic: String,
    val sealedPrivate: String,
) {
    fun publicKey() = HybridKem.PublicKey(b64d(x25519Public), b64d(mlKemPublic))
}

private fun b64e(b: ByteArray): String = Base64.getEncoder().encodeToString(b)
private fun b64d(s: String): ByteArray = Base64.getDecoder().decode(s)

/**
 * How the layers fit together:
 *
 *   vault.bin  = Envelope(hybrid X25519+ML-KEM-768 -> AES-256-GCM) of the JSON item list
 *   keys.json  = public keys + private keys sealed by the Keystore AES key
 *   Keystore key = never leaves the secure hardware; usable only right after biometric/PIN
 *
 * Saving needs only the public key, so edits never prompt. Reading needs the private key,
 * which needs the Keystore, which needs the user.
 */
class VaultRepository(
    private val storage: VaultStorage,
    private val sealer: SecretSealer,
    /** File-name prefix; lets a second, independent vault (the decoy) live alongside the real one. */
    private val prefix: String = "",
) {
    companion object {
        const val KEYS_FILE = "keys.json"
        const val VAULT_FILE = "vault.bin"
        const val INBOX_PREFIX = "inbox-"
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; classDiscriminator = "type" }
    }

    private val keysFile = prefix + KEYS_FILE
    private val vaultFile = prefix + VAULT_FILE
    private val inboxPrefix = prefix + INBOX_PREFIX

    fun exists(): Boolean = storage.read(keysFile) != null

    fun publicKey(): HybridKem.PublicKey = loadBundle().publicKey()

    /** Runs [block] with the private key (needs the [SecretSealer] to be usable), wiping it afterwards. */
    fun <T> withPrivateKey(block: (HybridKem.PrivateKey, HybridKem.PublicKey) -> T): T {
        val bundle = loadBundle()
        val blob = sealer.unseal(b64d(bundle.sealedPrivate))
        val priv = try { HybridKem.PrivateKey.decode(blob) } finally { blob.wipe() }
        try { return block(priv, bundle.publicKey()) } finally { priv.wipe() }
    }

    /** Creates a fresh, empty vault. Overwrites nothing: fails if one exists. */
    fun create(): VaultContents {
        check(!exists()) { "Vault already exists" }
        val kp = HybridKem.generateKeyPair()
        val privBlob = kp.private.encode()
        val sealed = try { sealer.seal(privBlob) } finally { privBlob.wipe(); kp.private.wipe() }
        val bundle = KeyBundle(
            x25519Public = b64e(kp.public.x25519),
            mlKemPublic = b64e(kp.public.mlKem),
            sealedPrivate = b64e(sealed),
        )
        val empty = VaultContents()
        storage.write(vaultFile, Envelope.seal(kp.public, encode(empty)))
        storage.write(keysFile, json.encodeToString(KeyBundle.serializer(), bundle).toByteArray())
        return empty
    }

    /** Must be called while the [SecretSealer] key is usable (right after the user authenticates). */
    fun unlock(): VaultContents {
        val bundle = loadBundle()
        val privBlob = sealer.unseal(b64d(bundle.sealedPrivate))
        val priv = try { HybridKem.PrivateKey.decode(privBlob) } finally { privBlob.wipe() }
        try {
            val pub = bundle.publicKey()
            val blob = storage.read(vaultFile)
            var contents = if (blob == null) VaultContents() else {
                val plain = Envelope.open(priv, pub, blob)
                try { decode(plain) } finally { plain.wipe() }
            }
            // Merge cards that were saved (e.g. by autofill) while the vault was locked.
            val inbox = storage.list().filter { it.startsWith(inboxPrefix) }.sorted()
            if (inbox.isNotEmpty()) {
                val merged = contents.items.toMutableList()
                for (name in inbox) {
                    val raw = storage.read(name) ?: continue
                    val item = runCatching {
                        val plain = Envelope.open(priv, pub, raw)
                        try { json.decodeFromString(WalletItem.serializer(), plain.decodeToString()) } finally { plain.wipe() }
                    }.getOrNull() ?: continue
                    if (merged.none { isDuplicate(it, item) }) merged += item
                }
                contents = contents.copy(items = merged)
                save(contents)
                inbox.forEach { storage.delete(it) }
            }
            return contents
        } finally {
            priv.wipe()
        }
    }

    fun save(contents: VaultContents) {
        val plain = encode(contents)
        try {
            storage.write(vaultFile, Envelope.seal(loadBundle().publicKey(), plain))
        } finally {
            plain.wipe()
        }
    }

    /**
     * Adds an item without unlocking: it's sealed to the public key in its own small file and
     * merged into the vault at the next [unlock]. This is what lets autofill save a new card
     * without asking you to authenticate first.
     */
    fun addToInbox(item: WalletItem) {
        val plain = json.encodeToString(WalletItem.serializer(), item).toByteArray()
        try {
            storage.write(inboxPrefix + item.id, Envelope.seal(loadBundle().publicKey(), plain))
        } finally {
            plain.wipe()
        }
    }

    fun exportBackup(contents: VaultContents, passphrase: CharArray, params: PassphraseBackup.Params = PassphraseBackup.Params()): ByteArray {
        val plain = encode(contents)
        try { return PassphraseBackup.encrypt(passphrase, plain, params) } finally { plain.wipe() }
    }

    fun readBackup(blob: ByteArray, passphrase: CharArray): VaultContents {
        val plain = PassphraseBackup.decrypt(passphrase, blob)
        try { return decode(plain) } finally { plain.wipe() }
    }

    /**
     * Re-wraps the private keys with [newSealer] (for example after a master-password change).
     * Needs the current sealer to be usable. The vault file itself is untouched.
     */
    fun reseal(newSealer: SecretSealer) {
        val bundle = loadBundle()
        val blob = sealer.unseal(b64d(bundle.sealedPrivate))
        val resealed = try { newSealer.seal(blob) } finally { blob.wipe() }
        storage.write(keysFile, json.encodeToString(KeyBundle.serializer(), bundle.copy(sealedPrivate = b64e(resealed))).toByteArray())
    }

    /** Irreversibly deletes the vault files. The caller should also delete the Keystore key. */
    fun destroy() {
        storage.list().filter { it.startsWith(inboxPrefix) }.forEach { storage.delete(it) }
        storage.delete(vaultFile)
        storage.delete(keysFile)
    }

    private fun loadBundle(): KeyBundle {
        val raw = storage.read(keysFile) ?: throw IllegalStateException("No vault")
        return try {
            json.decodeFromString(KeyBundle.serializer(), raw.decodeToString())
        } catch (e: Exception) {
            throw CryptoFormatException("Corrupt key bundle", e)
        }
    }

    private fun encode(c: VaultContents) = json.encodeToString(VaultContents.serializer(), c).toByteArray()
    private fun decode(b: ByteArray) = json.decodeFromString(VaultContents.serializer(), b.decodeToString())

    /** Same payment card number counts as the same card. */
    fun isDuplicate(a: WalletItem, b: WalletItem): Boolean =
        a.id == b.id || (a is WalletItem.PaymentCard && b is WalletItem.PaymentCard && a.number.isNotEmpty() && a.number == b.number)
}
