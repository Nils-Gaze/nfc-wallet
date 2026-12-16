package io.github.temenossavant.lattice.desktop.data

import io.github.temenossavant.lattice.core.crypto.CryptoFormatException
import io.github.temenossavant.lattice.core.crypto.PasswordSealer
import io.github.temenossavant.lattice.core.crypto.RecoveryKey
import io.github.temenossavant.lattice.core.crypto.wipe
import io.github.temenossavant.lattice.core.model.VaultContents
import io.github.temenossavant.lattice.core.model.WalletItem
import io.github.temenossavant.lattice.core.model.touched
import io.github.temenossavant.lattice.core.sync.SyncOutcome
import io.github.temenossavant.lattice.core.sync.VaultSync
import io.github.temenossavant.lattice.core.vault.VaultRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

sealed interface VaultState {
    data object NoVault : VaultState
    data object Locked : VaultState
    data class Unlocked(val items: List<WalletItem>) : VaultState
}

/** Shown in Settings > Sync. */
data class SyncStatus(
    val enabled: Boolean = false,
    val folder: String? = null,
    val deviceName: String = "",
    val running: Boolean = false,
    val lastSyncAt: Long = 0,
    val lastError: String? = null,
    val peers: List<String> = emptyList(),
    val unreadable: Int = 0,
)

/**
 * The computer's vault. Same files and format as on the phone (keys.json + vault.bin, hybrid
 * X25519 + ML-KEM-768), but the private keys are wrapped by a master password
 * ([PasswordSealer]) instead of the Android Keystore.
 */
class DesktopVault(private val paths: AppPaths, val settings: DesktopSettings) {
    private val storage = DirVaultStorage(paths.vaultDir)
    private val paramsFile = File(paths.vaultDir, "password.json")

    private val _state = MutableStateFlow(if (exists()) VaultState.Locked else VaultState.NoVault)
    val state: StateFlow<VaultState> = _state.asStateFlow()

    private val _sync = MutableStateFlow(SyncStatus())
    val sync: StateFlow<SyncStatus> = _sync.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()

    // Only while unlocked.
    private var repo: VaultRepository? = null
    private var sealer: PasswordSealer? = null
    private var contents: VaultContents? = null
    private var syncJob: Job? = null
    private var pollJob: Job? = null
    private var seenRemote: Map<String, Long> = emptyMap()

    val dataDir: String get() = paths.root.absolutePath

    fun exists() = paramsFile.exists() && File(paths.vaultDir, VaultRepository.KEYS_FILE).exists()

    suspend fun create(password: CharArray) = withContext(Dispatchers.Default) {
        mutex.withLock {
            check(!exists()) { "A vault already exists" }
            val params = PasswordSealer.newParams()
            val s = PasswordSealer.derive(password, params)
            password.fill('\u0000')
            val r = VaultRepository(storage, s)
            // Leftovers from an earlier, half-finished setup.
            storage.list().forEach { storage.delete(it) }
            r.create()
            AtomicFiles.write(paramsFile, VaultRepository.json.encodeToString(PasswordSealer.Params.serializer(), params).toByteArray())
            opened(r, s, VaultContents())
        }
    }

    /** Throws [CryptoFormatException] on a wrong password. */
    suspend fun unlock(password: CharArray) = withContext(Dispatchers.Default) {
        mutex.withLock {
            val params = VaultRepository.json.decodeFromString(PasswordSealer.Params.serializer(), paramsFile.readText())
            val s = PasswordSealer.derive(password, params)
            password.fill('\u0000')
            val r = VaultRepository(storage, s)
            val c = try { r.unlock() } catch (e: Exception) { s.wipe(); throw e }
            opened(r, s, c)
        }
    }

    private fun opened(r: VaultRepository, s: PasswordSealer, c: VaultContents) {
        repo = r; sealer = s; contents = c
        _state.value = VaultState.Unlocked(c.items)
        refreshSyncStatus()
        if (c.sync != null && settings.syncFolder != null) {
            requestSync(0)
            startPolling()
        }
    }

    fun lock() {
        syncJob?.cancel(); pollJob?.cancel()
        sealer?.wipe()
        repo = null; sealer = null; contents = null; seenRemote = emptyMap()
        if (_state.value is VaultState.Unlocked) _state.value = VaultState.Locked
    }

    private fun current(): VaultContents = contents ?: throw IllegalStateException("Vault is locked")

    private fun commit(c: VaultContents, sync: Boolean = true) {
        repo!!.save(c)
        contents = c
        _state.value = VaultState.Unlocked(c.items)
        if (sync && c.sync != null) requestSync(1500)
    }

    suspend fun upsert(item: WalletItem) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val c = current()
            val stamped = item.touched()
            val idx = c.items.indexOfFirst { it.id == item.id }
            val items = if (idx >= 0) c.items.toMutableList().also { it[idx] = stamped } else c.items + stamped
            commit(c.copy(items = items, deleted = c.deleted - item.id))
        }
    }

    suspend fun delete(id: String) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val c = current()
            commit(c.copy(items = c.items.filterNot { it.id == id }, deleted = c.deleted + (id to System.currentTimeMillis())))
        }
    }

    /** Adds items that aren't already there. Returns how many were added. */
    suspend fun addAll(incoming: List<WalletItem>): Int = withContext(Dispatchers.IO) {
        mutex.withLock {
            val c = current()
            val r = repo!!
            val fresh = incoming.filter { n -> c.items.none { r.isDuplicate(it, n) } }.map { it.touched() }
            if (fresh.isNotEmpty()) commit(c.copy(items = c.items + fresh, deleted = c.deleted - fresh.map { it.id }.toSet()))
            fresh.size
        }
    }

    suspend fun exportBackup(passphrase: CharArray): ByteArray = withContext(Dispatchers.Default) {
        val c = mutex.withLock { current() }
        try { repo!!.exportBackup(VaultContents(items = c.items), passphrase) } finally { passphrase.fill('\u0000') }
    }

    /** Reads a .lattice backup, an auto-backup or a sync file. Throws [CryptoFormatException] on a wrong passphrase. */
    suspend fun readBackup(blob: ByteArray, passphrase: CharArray): List<WalletItem> = withContext(Dispatchers.Default) {
        try {
            if (RecoveryKey.isRecoveryBackup(blob)) {
                val plain = RecoveryKey.open(passphrase, blob)
                try { VaultRepository.json.decodeFromString(VaultContents.serializer(), plain.decodeToString()).items } finally { plain.wipe() }
            } else {
                repo!!.readBackup(blob, passphrase).items
            }
        } finally { passphrase.fill('\u0000') }
    }

    /** Checks [old] and re-wraps the keys with [new]. Throws [CryptoFormatException] if [old] is wrong. */
    suspend fun changePassword(old: CharArray, new: CharArray) = withContext(Dispatchers.Default) {
        mutex.withLock {
            val params = VaultRepository.json.decodeFromString(PasswordSealer.Params.serializer(), paramsFile.readText())
            val oldSealer = PasswordSealer.derive(old, params)
            old.fill('\u0000')
            val check = VaultRepository(storage, oldSealer)
            try { check.withPrivateKey { _, _ -> } } catch (e: Exception) { oldSealer.wipe(); throw e }
            val newParams = PasswordSealer.newParams()
            val newSealer = PasswordSealer.derive(new, newParams)
            new.fill('\u0000')
            check.reseal(newSealer)
            AtomicFiles.write(paramsFile, VaultRepository.json.encodeToString(PasswordSealer.Params.serializer(), newParams).toByteArray())
            oldSealer.wipe()
            sealer?.wipe()
            sealer = newSealer
            repo = VaultRepository(storage, newSealer)
        }
    }

    /** Deletes the vault on this computer. Sync files and backups elsewhere are left alone. */
    suspend fun erase() = withContext(Dispatchers.IO) {
        mutex.withLock {
            lock()
            storage.list().forEach { storage.delete(it) }
            paramsFile.delete()
            settings.update { it.copy(syncFolder = null) }
            _sync.value = SyncStatus()
            _state.value = VaultState.NoVault
        }
    }

    // ---- Sync -------------------------------------------------------------------------------

    /** Joins (or starts) a sync group in [folder]. Throws WrongPassphraseException. */
    suspend fun enableSync(folder: File, passphrase: CharArray, deviceName: String) = withContext(Dispatchers.Default) {
        val secrets = try { VaultSync.setup(DirSyncFolder(folder), passphrase, deviceName) } finally { passphrase.fill('\u0000') }
        mutex.withLock {
            val c = current()
            commit(c.copy(sync = secrets), sync = false)
            settings.update { it.copy(syncFolder = folder.absolutePath) }
        }
        refreshSyncStatus()
        syncNow()
        startPolling()
    }

    suspend fun disableSync() = withContext(Dispatchers.IO) {
        pollJob?.cancel(); syncJob?.cancel()
        mutex.withLock {
            val c = current()
            // This device's own file is removed so the others stop waiting on it; theirs stay.
            settings.syncFolder?.let { f -> c.sync?.let { File(f, VaultSync.fileName(it.deviceId)).delete() } }
            commit(c.copy(sync = null), sync = false)
            settings.update { it.copy(syncFolder = null) }
        }
        _sync.value = SyncStatus()
    }

    fun requestSync(delayMs: Long) {
        syncJob?.cancel()
        syncJob = scope.launch {
            delay(delayMs)
            runCatching { syncNow() }
        }
    }

    suspend fun syncNow(): SyncOutcome? = withContext(Dispatchers.IO) {
        val folderPath = settings.syncFolder ?: return@withContext null
        _sync.value = _sync.value.copy(running = true)
        try {
            val folder = DirSyncFolder(File(folderPath))
            if (!folder.dir.isDirectory) throw IllegalStateException("Sync folder not found: $folderPath")
            val out = mutex.withLock {
                val c = contents ?: return@withLock null
                val secrets = c.sync ?: return@withLock null
                val o = VaultSync.sync(folder, secrets, c.items, c.deleted)
                if (o.changed) commit(c.copy(items = o.items, deleted = o.deleted), sync = false)
                seenRemote = folder.remoteStamps(secrets.deviceId)
                o
            }
            if (out != null) {
                _sync.value = _sync.value.copy(
                    running = false, lastSyncAt = System.currentTimeMillis(), lastError = null,
                    peers = out.peers.map { it.deviceName }, unreadable = out.unreadable.size,
                )
            } else {
                _sync.value = _sync.value.copy(running = false)
            }
            out
        } catch (e: Exception) {
            _sync.value = _sync.value.copy(running = false, lastError = e.message ?: e.toString())
            null
        }
    }

    /** Watches the folder for new files from the phone while unlocked. */
    private fun startPolling() {
        pollJob?.cancel()
        pollJob = scope.launch {
            while (isActive) {
                delay(10_000)
                val folderPath = settings.syncFolder ?: continue
                val me = contents?.sync?.deviceId ?: continue
                val now = DirSyncFolder(File(folderPath)).remoteStamps(me)
                if (now != seenRemote) runCatching { syncNow() }
            }
        }
    }

    private fun refreshSyncStatus() {
        val c = contents
        _sync.value = _sync.value.copy(
            enabled = c?.sync != null && settings.syncFolder != null,
            folder = settings.syncFolder,
            deviceName = c?.sync?.deviceName.orEmpty(),
        )
    }
}
