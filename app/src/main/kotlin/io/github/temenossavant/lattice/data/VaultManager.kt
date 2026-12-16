package io.github.temenossavant.lattice.data

import io.github.temenossavant.lattice.core.crypto.HybridKem
import io.github.temenossavant.lattice.core.model.VaultContents
import io.github.temenossavant.lattice.core.model.WalletItem
import io.github.temenossavant.lattice.core.model.touched
import io.github.temenossavant.lattice.core.sync.SyncFolder
import io.github.temenossavant.lattice.core.sync.SyncOutcome
import io.github.temenossavant.lattice.core.sync.SyncSecrets
import io.github.temenossavant.lattice.core.sync.VaultSync
import io.github.temenossavant.lattice.core.share.SecureShare
import io.github.temenossavant.lattice.core.vault.VaultRepository
import io.github.temenossavant.lattice.security.KeystoreSealer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface VaultState {
    data object NoVault : VaultState
    data object Locked : VaultState
    /** [decoy] is true when the panic PIN opened the decoy wallet. */
    data class Unlocked(val items: List<WalletItem>, val decoy: Boolean = false) : VaultState
}

/**
 * Holds the decrypted item list in memory only while unlocked. Every change is re-encrypted
 * to disk straight away with the vault's public key (no prompt needed).
 */
class VaultManager(
    private val real: VaultRepository,
    private val decoyRepo: VaultRepository,
    private val sealer: KeystoreSealer,
) {
    private val _state = MutableStateFlow(initial())
    val state: StateFlow<VaultState> = _state.asStateFlow()
    private val writeLock = Mutex()

    /** Called (on a background thread) after every change and unlock of the REAL vault. */
    var onRealVaultChanged: ((List<WalletItem>) -> Unit)? = null

    /** Called after a local change or unlock of the REAL vault (not after a sync merge), to schedule a sync. */
    var onRealVaultEdited: (() -> Unit)? = null

    /**
     * The real vault's sync data (deletion markers and this phone's sync keys). Only held while
     * the real vault is unlocked; the decoy vault never syncs.
     */
    @Volatile private var realMeta: VaultContents = VaultContents()

    private val decoy get() = (_state.value as? VaultState.Unlocked)?.decoy == true
    private val repo get() = if (decoy) decoyRepo else real

    private fun initial(): VaultState = if (real.exists() && sealer.hasKey()) VaultState.Locked else VaultState.NoVault

    val hasVault: Boolean get() = real.exists() && sealer.hasKey()
    val isDecoy: Boolean get() = decoy

    suspend fun prepareKey() = withContext(Dispatchers.IO) { sealer.ensureKey() }

    suspend fun create() = withContext(Dispatchers.IO) {
        writeLock.withLock {
            if (real.exists()) real.destroy()
            if (decoyRepo.exists()) decoyRepo.destroy()
            real.create()
            _state.value = VaultState.Unlocked(emptyList())
        }
    }

    /** Call right after a successful auth prompt. [asDecoy] opens the decoy wallet (created empty on first use). */
    suspend fun unlock(asDecoy: Boolean = false) = withContext(Dispatchers.IO) {
        writeLock.withLock {
            if (asDecoy) {
                if (!decoyRepo.exists()) decoyRepo.create()
                _state.value = VaultState.Unlocked(decoyRepo.unlock().items, decoy = true)
            } else {
                val contents = real.unlock()
                realMeta = contents.copy(items = emptyList())
                _state.value = VaultState.Unlocked(contents.items)
                onRealVaultChanged?.invoke(contents.items)
                onRealVaultEdited?.invoke()
            }
        }
    }

    fun lock() {
        if (_state.value is VaultState.Unlocked) _state.value = VaultState.Locked
        // Forget the sync keys too, but only once any save in progress has finished with them.
        cleanup.launch { writeLock.withLock { if (_state.value !is VaultState.Unlocked) realMeta = VaultContents() } }
    }

    private val cleanup = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)

    /** Autofill / quick actions: items of the real vault without changing the lock state. */
    suspend fun readItemsOnce(): List<WalletItem> {
        (_state.value as? VaultState.Unlocked)?.let { if (!it.decoy) return it.items }
        return withContext(Dispatchers.IO) { writeLock.withLock { real.unlock().items } }
    }

    suspend fun saveFromAutofill(item: WalletItem): Boolean = withContext(Dispatchers.IO) {
        writeLock.withLock {
            val unlocked = _state.value as? VaultState.Unlocked
            if (unlocked != null && !unlocked.decoy) {
                if (unlocked.items.any { real.isDuplicate(it, item) || sameLogin(it, item) }) return@withLock false
                commit(unlocked.items + item.touched())
            } else {
                real.addToInbox(item)
            }
            true
        }
    }

    private fun sameLogin(a: WalletItem, b: WalletItem) =
        a is WalletItem.Login && b is WalletItem.Login && a.username == b.username && a.password == b.password &&
            a.urls.toSet() == b.urls.toSet()

    private fun current(): List<WalletItem> =
        (_state.value as? VaultState.Unlocked)?.items ?: throw IllegalStateException("Vault is locked")

    /**
     * Saves [items]. For the real vault, [deletedIds] are remembered (so the deletion reaches the
     * other synced devices) and ids that are back in [items] lose their deletion marker.
     */
    private suspend fun commit(items: List<WalletItem>, deletedIds: Set<String> = emptySet(), fromSync: Boolean = false) = withContext(Dispatchers.IO) {
        val d = decoy
        if (d) {
            repo.save(VaultContents(items = items))
        } else {
            val now = System.currentTimeMillis()
            val live = items.mapTo(HashSet()) { it.id }
            val deleted = (realMeta.deleted + deletedIds.associateWith { now }).filterKeys { it !in live }
            realMeta = realMeta.copy(deleted = deleted)
            real.save(realMeta.copy(items = items))
        }
        _state.value = VaultState.Unlocked(items, d)
        if (!d) {
            onRealVaultChanged?.invoke(items)
            if (!fromSync) onRealVaultEdited?.invoke()
        }
    }

    suspend fun upsert(item: WalletItem) = writeLock.withLock {
        val items = current()
        val stamped = item.touched()
        val idx = items.indexOfFirst { it.id == item.id }
        commit(if (idx >= 0) items.toMutableList().also { it[idx] = stamped } else items + stamped)
    }

    suspend fun delete(id: String) = writeLock.withLock { commit(current().filterNot { it.id == id }, deletedIds = setOf(id)) }

    /** Adds many items, skipping exact duplicates. Returns how many were added. */
    suspend fun addAll(incoming: List<WalletItem>): Int = writeLock.withLock {
        val items = current()
        val fresh = incoming.filter { n -> items.none { real.isDuplicate(it, n) || sameLogin(it, n) } }.map { it.touched() }
        if (fresh.isNotEmpty()) commit(items + fresh)
        fresh.size
    }

    // ---- Sync with a computer (see core VaultSync) -------------------------------------------

    /** This phone's sync identity, if sync is set up and the real vault is unlocked. */
    val syncSecrets: SyncSecrets? get() = if (decoy) null else realMeta.sync

    /** Stores (or with null, forgets) this phone's sync keys inside the encrypted vault. */
    suspend fun setSyncSecrets(secrets: SyncSecrets?) = writeLock.withLock {
        check(_state.value is VaultState.Unlocked && !decoy) { "Unlock your wallet first" }
        realMeta = realMeta.copy(sync = secrets)
        withContext(Dispatchers.IO) { real.save(realMeta.copy(items = current())) }
    }

    /** One sync pass with [folder]. Returns null if the real vault isn't unlocked or sync isn't set up. */
    suspend fun syncWith(folder: SyncFolder): SyncOutcome? = withContext(Dispatchers.IO) {
        writeLock.withLock {
            val unlocked = _state.value as? VaultState.Unlocked ?: return@withLock null
            if (unlocked.decoy) return@withLock null
            val secrets = realMeta.sync ?: return@withLock null
            val out = VaultSync.sync(folder, secrets, unlocked.items, realMeta.deleted)
            if (out.changed) {
                realMeta = realMeta.copy(deleted = out.deleted)
                commit(out.items, fromSync = true)
            }
            out
        }
    }

    suspend fun exportBackup(passphrase: CharArray): ByteArray = withContext(Dispatchers.Default) {
        repo.exportBackup(VaultContents(items = current()), passphrase)
    }

    suspend fun readBackup(blob: ByteArray, passphrase: CharArray): List<WalletItem> =
        withContext(Dispatchers.Default) { repo.readBackup(blob, passphrase).items }

    /** This vault's public sharing key. */
    fun sharingKey(): HybridKem.PublicKey = repo.publicKey()

    /** Opens a received share. Needs a fresh authentication (uses the private key). */
    suspend fun openShare(text: String): WalletItem = withContext(Dispatchers.Default) {
        repo.withPrivateKey { priv, pub -> SecureShare.open(text, priv, pub) }
    }

    suspend fun erase() = withContext(Dispatchers.IO) {
        writeLock.withLock {
            real.destroy()
            decoyRepo.destroy()
            sealer.deleteKey()
            _state.value = VaultState.NoVault
        }
    }

    /** Wipes only the decoy wallet (e.g. when the panic PIN is removed). */
    suspend fun eraseDecoy() = withContext(Dispatchers.IO) { writeLock.withLock { decoyRepo.destroy() } }
}
