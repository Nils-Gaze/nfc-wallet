package io.github.temenossavant.lattice.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.documentfile.provider.DocumentFile
import io.github.temenossavant.lattice.core.sync.SyncFolder
import io.github.temenossavant.lattice.core.sync.VaultSync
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
import kotlinx.coroutines.withContext

/** What Settings shows about sync. */
data class PhoneSyncStatus(
    val running: Boolean = false,
    val lastSyncAt: Long = 0,
    val lastError: String? = null,
    val peers: List<String> = emptyList(),
    val unreadable: Int = 0,
)

/**
 * Keeps the phone and a computer in step through a folder that a sync app (Syncthing, Nextcloud...)
 * shares between them. Lattice has no network permission: it only reads and writes files in the
 * folder the user picked. See core's VaultSync for the format.
 *
 * Syncs when the wallet is unlocked, a few seconds after each change, and every 20 seconds while
 * the wallet stays open (only reading files that changed).
 */
class PhoneSync(private val context: Context, private val settings: SettingsStore, private val vault: VaultManager) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var pending: Job? = null
    private var poll: Job? = null
    private var seen: Map<String, Long> = emptyMap()

    private val _status = MutableStateFlow(PhoneSyncStatus())
    val status: StateFlow<PhoneSyncStatus> = _status.asStateFlow()

    /** True once a folder is chosen; the keys themselves live in the vault. */
    val enabled: Boolean get() = settings.syncTreeUri != null

    fun folderName(): String? = settings.syncTreeUri?.let { DocumentFile.fromTreeUri(context, Uri.parse(it))?.name }

    /** Debounced sync after a change, plus the 20-second watch while unlocked. */
    fun schedule(delayMs: Long = 3000) {
        if (!enabled) return
        pending?.cancel()
        pending = scope.launch {
            delay(delayMs)
            syncNow()
        }
        if (poll?.isActive != true) {
            poll = scope.launch {
                while (isActive) {
                    delay(20_000)
                    if (vault.syncSecrets == null) break // locked, or sync was turned off
                    val f = folder() ?: break
                    val now = f.remoteStamps(vault.syncSecrets?.deviceId ?: break)
                    if (now != seen) syncNow()
                }
            }
        }
    }

    /** Chooses the folder and joins (or starts) the sync group. Throws WrongPassphraseException. */
    suspend fun enable(tree: Uri, passphrase: CharArray, deviceName: String) = withContext(Dispatchers.Default) {
        runCatching {
            context.contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }
        val folder = SafSyncFolder(context, DocumentFile.fromTreeUri(context, tree) ?: throw IllegalStateException("Can't open that folder"))
        val secrets = try { VaultSync.setup(folder, passphrase, deviceName) } finally { passphrase.fill('\u0000') }
        vault.setSyncSecrets(secrets)
        settings.syncTreeUri = tree.toString()
        syncNow()
    }

    suspend fun disable() = withContext(Dispatchers.IO) {
        pending?.cancel(); poll?.cancel()
        val secrets = vault.syncSecrets
        folder()?.let { f -> secrets?.let { runCatching { f.delete(VaultSync.fileName(it.deviceId)) } } }
        runCatching { vault.setSyncSecrets(null) }
        settings.syncTreeUri?.let { u ->
            // Keep the permission if auto-backup uses the same folder.
            if (u != settings.backupTreeUri) runCatching {
                context.contentResolver.releasePersistableUriPermission(Uri.parse(u), Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            }
        }
        settings.syncTreeUri = null
        _status.value = PhoneSyncStatus()
    }

    private fun folder(): SafSyncFolder? = settings.syncTreeUri
        ?.let { DocumentFile.fromTreeUri(context, Uri.parse(it)) }
        ?.takeIf { it.canRead() }
        ?.let { SafSyncFolder(context, it) }

    suspend fun syncNow() = withContext(Dispatchers.IO) {
        if (!enabled) return@withContext
        _status.value = _status.value.copy(running = true)
        try {
            val f = folder() ?: throw IllegalStateException("Lattice lost access to the sync folder. Turn sync off and on again.")
            val out = vault.syncWith(f)
            if (out != null) {
                seen = f.remoteStamps(vault.syncSecrets?.deviceId.orEmpty())
                settings.lastSyncAt = System.currentTimeMillis()
                _status.value = PhoneSyncStatus(
                    lastSyncAt = settings.lastSyncAt, peers = out.peers.map { it.deviceName }, unreadable = out.unreadable.size,
                )
            } else {
                _status.value = _status.value.copy(running = false)
            }
        } catch (e: Exception) {
            CrashLog.record("sync", e)
            _status.value = _status.value.copy(running = false, lastError = e.message ?: e.toString())
        }
    }

    companion object {
        fun defaultDeviceName(): String = listOf(Build.MANUFACTURER.replaceFirstChar { it.uppercase() }, Build.MODEL)
            .filter { it.isNotBlank() }.distinct().joinToString(" ").ifBlank { "Phone" }.take(40)
    }
}

/** A Storage Access Framework folder as a [SyncFolder]. */
class SafSyncFolder(private val context: Context, private val dir: DocumentFile) : SyncFolder {
    private fun files() = dir.listFiles().filter { it.isFile && it.name?.let(VaultSync::isSyncFile) == true }

    override fun list(): List<String> = files().mapNotNull { it.name }

    override fun read(name: String): ByteArray? = dir.findFile(name)?.let { f ->
        runCatching { context.contentResolver.openInputStream(f.uri)?.use { it.readBytes() } }.getOrNull()
    }

    /** Writes a temp file first and swaps it in, so the sync app never ships half a file. */
    override fun write(name: String, bytes: ByteArray) {
        val tmpName = ".$name.tmp"
        dir.findFile(tmpName)?.delete()
        val tmp = dir.createFile("application/octet-stream", tmpName)
        if (tmp != null) {
            context.contentResolver.openOutputStream(tmp.uri, "wt")?.use { it.write(bytes) }
            dir.findFile(name)?.delete()
            if (tmp.renameTo(name) && dir.findFile(name) != null) return
            tmp.delete()
        }
        // Fallback: overwrite in place.
        val f = dir.findFile(name) ?: dir.createFile("application/octet-stream", name) ?: throw IllegalStateException("Can't write to the sync folder")
        context.contentResolver.openOutputStream(f.uri, "wt")?.use { it.write(bytes) } ?: throw IllegalStateException("Can't write to the sync folder")
    }

    override fun modifiedAt(name: String): Long = dir.findFile(name)?.lastModified() ?: 0

    fun delete(name: String) { dir.findFile(name)?.delete() }

    fun remoteStamps(myId: String): Map<String, Long> =
        files().filter { VaultSync.deviceIdOf(it.name.orEmpty()) != myId }.associate { it.name.orEmpty() to (it.lastModified() xor (it.length() shl 40)) }
}
