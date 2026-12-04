package io.github.temenossavant.lattice.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import io.github.temenossavant.lattice.core.crypto.HybridKem
import io.github.temenossavant.lattice.core.crypto.RecoveryKey
import io.github.temenossavant.lattice.core.crypto.wipe
import io.github.temenossavant.lattice.core.model.VaultContents
import io.github.temenossavant.lattice.core.model.WalletItem
import io.github.temenossavant.lattice.core.vault.VaultRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

/**
 * Encrypted automatic backups into a folder the user picks (a Syncthing/Nextcloud folder, an SD
 * card...). Each backup is sealed to a recovery PUBLIC key derived from a backup passphrase, so
 * the app can write backups whenever the vault changes without ever storing the passphrase.
 * Keeps one file per day, the newest 7.
 */
class AutoBackup(private val context: Context, private val settings: SettingsStore) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var pending: Job? = null

    /** Debounced: many quick edits produce one backup. */
    fun schedule(items: List<WalletItem>) {
        if (!settings.autoBackupEnabled) return
        pending?.cancel()
        pending = scope.launch {
            delay(4000)
            runCatching { write(items) }.onFailure { CrashLog.record("auto-backup", it) }
        }
    }

    suspend fun enable(tree: Uri, passphrase: CharArray) = withContext(Dispatchers.Default) {
        runCatching {
            context.contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }
        val setup = RecoveryKey.create(passphrase)
        passphrase.fill('\u0000')
        settings.backupSalt = setup.salt
        settings.backupMemKiB = setup.memoryKiB
        settings.backupIterations = setup.iterations
        settings.backupPublicKey = setup.publicKey.x25519 + setup.publicKey.mlKem
        settings.backupTreeUri = tree.toString()
    }

    fun disable() {
        settings.backupTreeUri?.let { u ->
            runCatching {
                context.contentResolver.releasePersistableUriPermission(Uri.parse(u), Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            }
        }
        settings.disableAutoBackup()
    }

    fun folderName(): String? = settings.backupTreeUri?.let { DocumentFile.fromTreeUri(context, Uri.parse(it))?.name }

    suspend fun write(items: List<WalletItem>) = withContext(Dispatchers.IO) {
        val pub = settings.backupPublicKey ?: return@withContext
        val salt = settings.backupSalt ?: return@withContext
        val tree = settings.backupTreeUri?.let { DocumentFile.fromTreeUri(context, Uri.parse(it)) } ?: return@withContext
        val setup = RecoveryKey.Setup(
            salt, settings.backupMemKiB, settings.backupIterations,
            HybridKem.PublicKey(pub.copyOfRange(0, 32), pub.copyOfRange(32, pub.size)),
        )
        val plain = VaultRepository.json.encodeToString(VaultContents.serializer(), VaultContents(items = items)).toByteArray()
        val blob = try { RecoveryKey.seal(setup, plain) } finally { plain.wipe() }
        val name = "lattice-auto-${LocalDate.now()}.latticeauto"
        val file = tree.findFile(name) ?: tree.createFile("application/octet-stream", name) ?: return@withContext
        context.contentResolver.openOutputStream(file.uri, "wt")?.use { it.write(blob) }
        // Keep the newest 7 daily files.
        tree.listFiles().filter { it.name?.startsWith("lattice-auto-") == true }
            .sortedByDescending { it.name }.drop(7).forEach { runCatching { it.delete() } }
        settings.lastBackupAt = System.currentTimeMillis()
    }
}
