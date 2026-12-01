package io.github.temenossavant.lattice.data

import io.github.temenossavant.lattice.core.model.VaultContents
import io.github.temenossavant.lattice.core.model.WalletItem
import io.github.temenossavant.lattice.core.vault.VaultRepository
import io.github.temenossavant.lattice.security.KeystoreSealer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

sealed interface VaultState {
    data object NoVault : VaultState
    data object Locked : VaultState
    data class Unlocked(val items: List<WalletItem>) : VaultState
}

/**
 * Holds the decrypted item list in memory only while unlocked. Every change is re-encrypted
 * to disk straight away with the vault's public key (no prompt needed).
 */
class VaultManager(private val repo: VaultRepository, private val sealer: KeystoreSealer) {
    private val _state = MutableStateFlow(initial())
    val state: StateFlow<VaultState> = _state.asStateFlow()
    private val writeLock = Mutex()

    private fun initial(): VaultState = if (repo.exists() && sealer.hasKey()) VaultState.Locked else VaultState.NoVault

    /** Step 1 of setup: make the Keystore key (before the auth prompt). */
    suspend fun prepareKey() = withContext(Dispatchers.IO) { sealer.ensureKey() }

    /** Step 2 of setup, right after the user authenticated. */
    suspend fun create() = withContext(Dispatchers.IO) {
        writeLock.withLock {
            if (repo.exists()) repo.destroy() // leftovers from a vault whose key is gone
            repo.create()
            _state.value = VaultState.Unlocked(emptyList())
        }
    }

    /** Call right after a successful auth prompt. */
    suspend fun unlock() = withContext(Dispatchers.IO) {
        _state.value = VaultState.Unlocked(repo.unlock().items)
    }

    val hasVault: Boolean get() = repo.exists() && sealer.hasKey()

    /**
     * For autofill: decrypts and returns the items without changing the app's lock state, so
     * filling a form in another app doesn't leave this app unlocked. Call right after auth.
     */
    suspend fun readItemsOnce(): List<WalletItem> {
        (_state.value as? VaultState.Unlocked)?.let { return it.items }
        return withContext(Dispatchers.IO) { writeLock.withLock { repo.unlock().items } }
    }

    /** Saves a card offered by autofill. Works while locked, using the public key only. Returns false if it's a duplicate. */
    suspend fun saveFromAutofill(item: WalletItem): Boolean = withContext(Dispatchers.IO) {
        writeLock.withLock {
            val unlocked = _state.value as? VaultState.Unlocked
            if (unlocked != null) {
                if (unlocked.items.any { repo.isDuplicate(it, item) }) return@withLock false
                commit(unlocked.items + item)
            } else {
                repo.addToInbox(item)
            }
            true
        }
    }

    fun lock() {
        if (_state.value is VaultState.Unlocked) _state.value = VaultState.Locked
    }

    private fun current(): List<WalletItem> =
        (_state.value as? VaultState.Unlocked)?.items ?: throw IllegalStateException("Vault is locked")

    private suspend fun commit(items: List<WalletItem>) = withContext(Dispatchers.IO) {
        repo.save(VaultContents(items = items))
        _state.value = VaultState.Unlocked(items)
    }

    suspend fun upsert(item: WalletItem) = writeLock.withLock {
        val items = current()
        val idx = items.indexOfFirst { it.id == item.id }
        commit(if (idx >= 0) items.toMutableList().also { it[idx] = item } else items + item)
    }

    suspend fun delete(id: String) = writeLock.withLock {
        commit(current().filterNot { it.id == id })
    }

    suspend fun exportBackup(passphrase: CharArray): ByteArray = withContext(Dispatchers.Default) {
        repo.exportBackup(VaultContents(items = current()), passphrase)
    }

    /** Adds the backup's items; items with the same id are replaced. Returns how many were imported. */
    suspend fun importBackup(blob: ByteArray, passphrase: CharArray): Int {
        val incoming = withContext(Dispatchers.Default) { repo.readBackup(blob, passphrase).items }
        writeLock.withLock {
            val ids = incoming.map { it.id }.toSet()
            commit(current().filterNot { it.id in ids } + incoming)
        }
        return incoming.size
    }

    /** Erases the vault files and the Keystore key. Irreversible. */
    suspend fun erase() = withContext(Dispatchers.IO) {
        writeLock.withLock {
            repo.destroy()
            sealer.deleteKey()
            _state.value = VaultState.NoVault
        }
    }
}
