package io.github.temenossavant.lattice.core.sync

import io.github.temenossavant.lattice.core.crypto.CryptoFormatException
import io.github.temenossavant.lattice.core.crypto.HybridKem
import io.github.temenossavant.lattice.core.crypto.RecoveryKey
import io.github.temenossavant.lattice.core.crypto.wipe
import io.github.temenossavant.lattice.core.model.WalletItem
import io.github.temenossavant.lattice.core.vault.VaultRepository
import kotlinx.serialization.Serializable
import java.util.Base64
import java.util.UUID

/**
 * Serverless sync between your phone and your computer through a shared folder that something
 * else keeps in step (Syncthing, Nextcloud, a USB stick...). Lattice itself never talks to the
 * network.
 *
 * Every device writes ONE file of its own, `lattice-sync-<deviceId>.latticesync`, and only reads
 * the others. Because no two devices ever write the same file, the sync tool can never produce
 * a conflict copy. Each device merges what it reads into its own vault, item by item: the
 * newest edit wins, and deletions travel as markers ([MergeResult.deleted]).
 *
 * Encryption: a sync passphrase (same on every device) + a salt (stored in each file's header)
 * go through Argon2id to give a hybrid X25519 + ML-KEM-768 key pair, exactly like auto-backups
 * ([RecoveryKey]). Files are sealed to the public half, so they are post-quantum encrypted end to
 * end; the folder, the sync tool and anyone with access to the disk only ever see ciphertext.
 * Each device keeps the derived private key inside its own encrypted vault ([SyncSecrets]), so the
 * passphrase is typed once per device and never stored.
 *
 * A sync file is also a valid auto-backup file: "Restore or import" opens it with the passphrase.
 */
object VaultSync {
    const val FILE_PREFIX = "lattice-sync-"
    const val FILE_SUFFIX = ".latticesync"

    fun fileName(deviceId: String) = "$FILE_PREFIX$deviceId$FILE_SUFFIX"

    fun isSyncFile(name: String) = name.startsWith(FILE_PREFIX) && name.endsWith(FILE_SUFFIX)

    /** The device id a sync file belongs to, or null. */
    fun deviceIdOf(name: String): String? =
        if (isSyncFile(name)) name.removePrefix(FILE_PREFIX).removeSuffix(FILE_SUFFIX) else null

    /**
     * Sets up sync on this device. If the folder already holds another device's sync file, its
     * salt is reused and the passphrase is checked against it (throws [WrongPassphraseException]
     * if it can't open it). Otherwise a new sync group starts here.
     */
    fun setup(
        folder: SyncFolder,
        passphrase: CharArray,
        deviceName: String,
        memoryKiB: Int = 64 * 1024,
        iterations: Int = 3,
    ): SyncSecrets {
        val existing = folder.list().filter(::isSyncFile).mapNotNull { n -> folder.read(n)?.let { n to it } }
            .filter { RecoveryKey.isRecoveryBackup(it.second) }
        val kp = if (existing.isEmpty()) {
            val salt = io.github.temenossavant.lattice.core.crypto.secureRandomBytes(16)
            SaltedPair(salt, memoryKiB, iterations, RecoveryKey.derive(passphrase, salt, memoryKiB, iterations))
        } else {
            // Join the group of the most recently written file.
            val (_, blob) = existing.maxBy { (n, _) -> folder.modifiedAt(n) }
            val header = RecoveryKey.header(blob)
            val pair = RecoveryKey.derive(passphrase, header.salt, header.memoryKiB, header.iterations)
            try {
                val plain = RecoveryKey.openWith(pair, blob)
                plain.wipe()
            } catch (e: CryptoFormatException) {
                pair.private.wipe()
                throw WrongPassphraseException()
            }
            SaltedPair(header.salt, header.memoryKiB, header.iterations, pair)
        }
        val priv = kp.pair.private.encode()
        try {
            return SyncSecrets(
                deviceId = UUID.randomUUID().toString().replace("-", "").take(16),
                deviceName = deviceName.trim().ifEmpty { "Device" }.take(40),
                salt = b64e(kp.salt),
                memoryKiB = kp.memoryKiB,
                iterations = kp.iterations,
                x25519Public = b64e(kp.pair.public.x25519),
                mlKemPublic = b64e(kp.pair.public.mlKem),
                privateKey = b64e(priv),
            )
        } finally {
            priv.wipe()
            kp.pair.private.wipe()
        }
    }

    private class SaltedPair(val salt: ByteArray, val memoryKiB: Int, val iterations: Int, val pair: HybridKem.KeyPair)

    /**
     * One sync pass: reads every other device's file, merges it into [items]/[deleted], writes
     * this device's file with the result, and returns it. Never throws for a single bad file; those
     * are reported in [SyncOutcome.unreadable].
     */
    fun sync(
        folder: SyncFolder,
        secrets: SyncSecrets,
        items: List<WalletItem>,
        deleted: Map<String, Long>,
        now: Long = System.currentTimeMillis(),
    ): SyncOutcome {
        val pub = secrets.publicKey()
        val remotes = mutableListOf<SyncPayload>()
        val unreadable = mutableListOf<String>()
        secrets.withPrivateKey { priv ->
            for (name in folder.list()) {
                val id = deviceIdOf(name) ?: continue
                if (id == secrets.deviceId) continue
                val blob = folder.read(name) ?: continue
                val payload = runCatching {
                    if (!RecoveryKey.isRecoveryBackup(blob)) throw CryptoFormatException("not a sync file")
                    val plain = io.github.temenossavant.lattice.core.crypto.Envelope.open(priv, pub, blob.copyOfRange(RecoveryKey.HEADER_BYTES, blob.size))
                    try {
                        VaultRepository.json.decodeFromString(SyncPayload.serializer(), plain.decodeToString())
                    } finally { plain.wipe() }
                }.getOrNull()
                if (payload == null) unreadable += name else remotes += payload
            }
        }
        val merged = SyncMerge.merge(items, deleted, remotes.map { it.items to it.deleted })
        val payload = SyncPayload(
            deviceId = secrets.deviceId,
            deviceName = secrets.deviceName,
            writtenAt = now,
            items = merged.items,
            deleted = merged.deleted,
        )
        val plain = VaultRepository.json.encodeToString(SyncPayload.serializer(), payload).toByteArray()
        val blob = try { RecoveryKey.seal(secrets.recoverySetup(), plain) } finally { plain.wipe() }
        folder.write(fileName(secrets.deviceId), blob)
        return SyncOutcome(
            items = merged.items,
            deleted = merged.deleted,
            changed = merged.changedLocal,
            peers = remotes.map { Peer(it.deviceId, it.deviceName, it.writtenAt) },
            unreadable = unreadable,
        )
    }

    private fun b64e(b: ByteArray): String = Base64.getEncoder().encodeToString(b)
}

/** What [VaultSync.sync] did. */
class SyncOutcome(
    val items: List<WalletItem>,
    val deleted: Map<String, Long>,
    /** True if the merge changed this device's vault (so the caller should save it). */
    val changed: Boolean,
    val peers: List<Peer>,
    /** Sync files that couldn't be opened (a different sync passphrase, or damaged). */
    val unreadable: List<String>,
)

class Peer(val deviceId: String, val deviceName: String, val writtenAt: Long)

class WrongPassphraseException : Exception("That passphrase doesn't match the sync files already in this folder")

/** The folder the devices share. Android implements it over the Storage Access Framework. */
interface SyncFolder {
    fun list(): List<String>
    fun read(name: String): ByteArray?
    fun write(name: String, bytes: ByteArray)
    /** Last-modified time, or 0 if unknown. */
    fun modifiedAt(name: String): Long = 0
}

/**
 * What a device writes into its sync file. Decodes as [io.github.temenossavant.lattice.core.model.VaultContents]
 * too (same `version` and `items` fields), which is what lets the import screen restore it.
 */
@Serializable
data class SyncPayload(
    val version: Int = 1,
    val format: String = "lattice-sync",
    val deviceId: String,
    val deviceName: String = "",
    val writtenAt: Long = 0,
    val items: List<WalletItem> = emptyList(),
    val deleted: Map<String, Long> = emptyMap(),
)

/** This device's sync identity and key pair. Stored only inside the encrypted vault. */
@Serializable
data class SyncSecrets(
    val deviceId: String,
    val deviceName: String,
    val salt: String,
    val memoryKiB: Int,
    val iterations: Int,
    val x25519Public: String,
    val mlKemPublic: String,
    /** Encoded [HybridKem.PrivateKey]. */
    val privateKey: String,
) {
    fun publicKey() = HybridKem.PublicKey(b64d(x25519Public), b64d(mlKemPublic))

    fun recoverySetup() = RecoveryKey.Setup(b64d(salt), memoryKiB, iterations, publicKey())

    fun <T> withPrivateKey(block: (HybridKem.PrivateKey) -> T): T {
        val raw = b64d(privateKey)
        val priv = try { HybridKem.PrivateKey.decode(raw) } finally { raw.wipe() }
        try { return block(priv) } finally { priv.wipe() }
    }

    private fun b64d(s: String): ByteArray = Base64.getDecoder().decode(s)
}

/**
 * Last-writer-wins merge, per item id. Pure and deterministic, so every device that has seen the
 * same set of changes ends up with exactly the same vault, whatever order it saw them in.
 */
object SyncMerge {
    class Result(val items: List<WalletItem>, val deleted: Map<String, Long>, val changedLocal: Boolean)

    fun merge(
        localItems: List<WalletItem>,
        localDeleted: Map<String, Long>,
        remotes: List<Pair<List<WalletItem>, Map<String, Long>>>,
    ): Result {
        val best = LinkedHashMap<String, WalletItem>()
        localItems.forEach { best.merge(it) }
        val deleted = HashMap(localDeleted)
        for ((items, del) in remotes) {
            items.forEach { best.merge(it) }
            del.forEach { (id, at) -> if (at > (deleted[id] ?: Long.MIN_VALUE)) deleted[id] = at }
        }
        // A deletion beats any version of the item that is not newer than it.
        val survivors = best.values.filter { item -> (deleted[item.id] ?: return@filter true) < item.updatedAt }
        // Markers for items that were re-created (edited after the delete) are no longer needed.
        val liveIds = survivors.mapTo(HashSet()) { it.id }
        val finalDeleted = deleted.filterKeys { it !in liveIds }

        // Keep the local order for local items, then add new ones in a stable order.
        val localIds = localItems.map { it.id }
        val byId = survivors.associateBy { it.id }
        val ordered = localIds.mapNotNull { byId[it] } + survivors.filter { it.id !in localIds.toSet() }.sortedBy { it.id }
        val changed = ordered != localItems || finalDeleted != localDeleted
        return Result(ordered, finalDeleted, changed)
    }

    private fun LinkedHashMap<String, WalletItem>.merge(item: WalletItem) {
        val cur = this[item.id]
        if (cur == null || newer(item, cur)) this[item.id] = item
    }

    /** Newer [WalletItem.updatedAt] wins; ties are broken by content so every device picks the same one. */
    private fun newer(a: WalletItem, b: WalletItem): Boolean {
        if (a.updatedAt != b.updatedAt) return a.updatedAt > b.updatedAt
        if (a == b) return false
        val ja = VaultRepository.json.encodeToString(WalletItem.serializer(), a)
        val jb = VaultRepository.json.encodeToString(WalletItem.serializer(), b)
        return ja > jb
    }
}
