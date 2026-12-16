package io.github.temenossavant.lattice.desktop.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import io.github.temenossavant.lattice.core.crypto.CryptoFormatException
import io.github.temenossavant.lattice.core.crypto.RecoveryKey
import io.github.temenossavant.lattice.core.importers.ImportException
import io.github.temenossavant.lattice.core.importers.Importer
import io.github.temenossavant.lattice.core.model.WalletItem
import io.github.temenossavant.lattice.core.sync.WrongPassphraseException
import io.github.temenossavant.lattice.desktop.APP_VERSION
import io.github.temenossavant.lattice.desktop.data.DesktopVault
import io.github.temenossavant.lattice.desktop.data.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.time.LocalDate
import java.util.Date

@Composable
fun SettingsScreen(vault: DesktopVault) {
    val scope = rememberCoroutineScope()
    val sync by vault.sync.collectAsState()
    var prefs by remember { mutableStateOf(vault.settings.prefs) }
    fun update(change: (io.github.temenossavant.lattice.desktop.data.Prefs) -> io.github.temenossavant.lattice.desktop.data.Prefs) {
        vault.settings.update(change); prefs = vault.settings.prefs
    }
    var toast by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(toast) { if (toast != null) { delay(3000); toast = null } }
    var dialog by remember { mutableStateOf<String?>(null) }
    var importBlob by remember { mutableStateOf<ByteArray?>(null) }
    var importPreview by remember { mutableStateOf<Pair<String, List<WalletItem>>?>(null) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp)) {
        Text("Settings", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(20.dp))

        // ---- Sync
        Panel("Sync with your phone") {
            if (sync.enabled) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Sync, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(10.dp))
                    Text("Sync is on for \"${sync.deviceName}\"", style = MaterialTheme.typography.titleMedium)
                }
                Spacer(Modifier.height(6.dp))
                Body("Folder: ${sync.folder}")
                Body(
                    if (sync.lastSyncAt > 0) "Last synced ${DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(sync.lastSyncAt))}" +
                        (if (sync.peers.isEmpty()) ". No other device has synced into this folder yet." else " with ${sync.peers.joinToString()}.")
                    else "Not synced yet.",
                )
                if (sync.unreadable > 0) Warn("${sync.unreadable} sync file(s) in this folder use a different sync passphrase and were skipped.")
                sync.lastError?.let { Warn("Last sync failed: $it") }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = { scope.launch { vault.syncNow() } }, enabled = !sync.running) { Text(if (sync.running) "Syncing…" else "Sync now") }
                    OutlinedButton(onClick = { dialog = "sync-off" }) { Text("Turn off") }
                }
            } else {
                Body(
                    "Keep this computer and your phone in step through a folder that both can see, for example a Syncthing folder. " +
                        "Lattice never goes online itself: each device writes one end-to-end encrypted file (X25519 + ML-KEM-768) into the folder " +
                        "and reads the others'. Use the same folder and the same sync passphrase on every device.",
                )
                Spacer(Modifier.height(10.dp))
                Button(onClick = { dialog = "sync-on" }) { Text("Set up sync") }
            }
        }

        // ---- Appearance
        Panel("Appearance") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemeMode.entries.forEach { m -> FilterChip(prefs.theme == m, onClick = { update { it.copy(theme = m) } }, label = { Text(m.title) }) }
            }
        }

        // ---- Security
        Panel("Security") {
            Text("Lock after inactivity", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(1, 5, 15, 30, 0).forEach { m ->
                    FilterChip(prefs.autoLockMinutes == m, onClick = { update { it.copy(autoLockMinutes = m) } }, label = { Text(if (m == 0) "Never" else "$m min") })
                }
            }
            Spacer(Modifier.height(8.dp))
            Text("Clear copied values from the clipboard after", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(15, 30, 60, 0).forEach { s ->
                    FilterChip(prefs.clipboardClearSeconds == s, onClick = { update { it.copy(clipboardClearSeconds = s) } }, label = { Text(if (s == 0) "Never" else "$s s") })
                }
            }
            Spacer(Modifier.height(10.dp))
            OutlinedButton(onClick = { dialog = "password" }) { Text("Change master password") }
        }

        // ---- Backup
        Panel("Backup and import") {
            Body("Export a one-off .lattice file protected by a passphrase, or bring in a backup from your phone (.lattice, auto-backups, sync files) or a CSV/JSON export from Bitwarden, KeePass, 1Password, Chrome, Aegis and others.")
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = { dialog = "export" }) { Text("Export encrypted backup") }
                OutlinedButton(onClick = {
                    val f = FilePickers.openFile("Restore or import") ?: return@OutlinedButton
                    val bytes = runCatching { f.readBytes() }.getOrElse { toast = "Couldn't read the file"; return@OutlinedButton }
                    val magic = bytes.take(4).toByteArray().decodeToString()
                    if (magic == "LTB1" || RecoveryKey.isRecoveryBackup(bytes)) {
                        importBlob = bytes
                    } else {
                        try {
                            val r = Importer.import(bytes.decodeToString())
                            importPreview = r.format to r.items
                        } catch (e: ImportException) { toast = e.message } catch (e: Exception) { toast = "Couldn't read that file: ${e.message}" }
                    }
                }) { Text("Restore or import") }
            }
        }

        // ---- About
        Panel("About") {
            Body("Lattice Wallet $APP_VERSION for computers. Free software (GPL-3.0-or-later).")
            Body("Your vault on this computer: ${vault.dataDir}")
            Spacer(Modifier.height(10.dp))
            TextButton(onClick = { dialog = "erase" }) { Text("Erase the vault on this computer", color = MaterialTheme.colorScheme.error) }
        }
    }
    toast?.let { CopiedToast(it) }

    when (dialog) {
        "sync-on" -> SyncSetupDialog(vault, onDone = { msg -> dialog = null; msg?.let { toast = it } })
        "sync-off" -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text("Turn off sync?") },
            text = { Text("This computer stops syncing and removes its own file from the folder. Your items stay here, and your phone keeps everything it has.") },
            confirmButton = { TextButton(onClick = { dialog = null; scope.launch { vault.disableSync(); toast = "Sync is off" } }) { Text("Turn off") } },
            dismissButton = { TextButton(onClick = { dialog = null }) { Text("Cancel") } },
        )
        "password" -> ChangePasswordDialog(vault, onDone = { msg -> dialog = null; msg?.let { toast = it } })
        "export" -> PassphraseDialog(
            "Backup passphrase", "The backup can only be opened with this passphrase. Use at least 12 characters.", confirm = true,
            onCancel = { dialog = null },
        ) { p ->
            dialog = null
            val f = FilePickers.saveFile("Save backup", "lattice-backup-${LocalDate.now()}.lattice")
            if (f == null) { p.fill('\u0000'); return@PassphraseDialog }
            scope.launch {
                runCatching { val blob = vault.exportBackup(p); withContext(Dispatchers.IO) { f.writeBytes(blob) } }
                    .onSuccess { toast = "Encrypted backup saved" }.onFailure { toast = "Export failed: ${it.message}" }
            }
        }
        "erase" -> EraseDialog(onCancel = { dialog = null }) { dialog = null; scope.launch { vault.erase() } }
    }

    importBlob?.let { blob ->
        PassphraseDialog("Backup passphrase", "Enter the passphrase of this backup or sync file.", confirm = false, onCancel = { importBlob = null }) { p ->
            importBlob = null
            scope.launch {
                try {
                    importPreview = "backup" to vault.readBackup(blob, p)
                } catch (e: CryptoFormatException) { toast = "Wrong passphrase, or the file is damaged." }
            }
        }
    }
    importPreview?.let { (fmt, items) ->
        AlertDialog(
            onDismissRequest = { importPreview = null },
            title = { Text("Import from $fmt") },
            text = { Text(if (items.isEmpty()) "Nothing to import in this file." else "${items.size} item(s) found. Items you already have are skipped.") },
            confirmButton = {
                TextButton(enabled = items.isNotEmpty(), onClick = {
                    importPreview = null
                    scope.launch { val n = vault.addAll(items); toast = "Added $n item(s)" }
                }) { Text("Import") }
            },
            dismissButton = { TextButton(onClick = { importPreview = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun Panel(title: String, content: @Composable () -> Unit) {
    Surface(shape = LocalWalletStyle.current.tileShape, color = MaterialTheme.colorScheme.surface, modifier = Modifier.widthIn(max = 760.dp).fillMaxWidth()) {
        Column(Modifier.padding(20.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(10.dp))
            content()
        }
    }
    Spacer(Modifier.height(16.dp))
}

@Composable
private fun Body(text: String) = Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun Warn(text: String) {
    Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.Warning, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.error)
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
    }
}

private fun hostName(): String =
    System.getenv("HOSTNAME")?.takeIf { it.isNotBlank() }
        ?: runCatching { File("/etc/hostname").readText().trim() }.getOrNull()?.takeIf { it.isNotBlank() }
        ?: System.getenv("COMPUTERNAME") ?: "Computer"

@Composable
private fun SyncSetupDialog(vault: DesktopVault, onDone: (String?) -> Unit) {
    val scope = rememberCoroutineScope()
    var folder by remember { mutableStateOf<File?>(null) }
    var pass by remember { mutableStateOf("") }
    var name by remember { mutableStateOf(hostName()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = { if (!busy) onDone(null) },
        title = { Text("Set up sync") },
        text = {
            Column(Modifier.width(500.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Body("1. Pick the folder you sync with your phone (in Syncthing, share one folder between both devices).")
                OutlinedButton(onClick = { FilePickers.chooseFolder("Sync folder")?.let { folder = it } }) {
                    Icon(Icons.Outlined.FolderOpen, null); Spacer(Modifier.width(6.dp)); Text(folder?.absolutePath ?: "Choose folder")
                }
                Body("2. Sync passphrase. If your phone already syncs into this folder, use the same passphrase you chose there. Otherwise pick a new one (at least 12 characters) and use it on the phone too.")
                OutlinedTextField(pass, { pass = it; error = null }, label = { Text("Sync passphrase") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(name, { name = it }, label = { Text("Name of this computer") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (busy) Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp); Spacer(Modifier.width(8.dp)); Body("Deriving keys and syncing…")
                }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy && folder != null && pass.length >= 12, onClick = {
                val p = pass.toCharArray(); busy = true
                scope.launch {
                    try {
                        vault.enableSync(folder!!, p, name)
                        onDone("Sync is on")
                    } catch (e: WrongPassphraseException) {
                        error = "That isn't the passphrase your other device uses for this folder."
                    } catch (e: Exception) {
                        error = "Couldn't set up sync: ${e.message}"
                    }
                    busy = false
                }
            }) { Text("Turn on") }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = { onDone(null) }) { Text("Cancel") } },
    )
}

@Composable
private fun ChangePasswordDialog(vault: DesktopVault, onDone: (String?) -> Unit) {
    val scope = rememberCoroutineScope()
    var old by remember { mutableStateOf("") }
    var new by remember { mutableStateOf("") }
    var new2 by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = { if (!busy) onDone(null) },
        title = { Text("Change master password") },
        text = {
            Column(Modifier.width(420.dp)) {
                OutlinedTextField(old, { old = it; error = null }, label = { Text("Current password") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(new, { new = it }, label = { Text("New password (10+ characters)") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(new2, { new2 = it }, label = { Text("New password again") }, singleLine = true, visualTransformation = PasswordVisualTransformation(),
                    isError = new2.isNotEmpty() && new2 != new, modifier = Modifier.fillMaxWidth())
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy && old.isNotEmpty() && new.length >= 10 && new == new2, onClick = {
                busy = true
                val o = old.toCharArray(); val n = new.toCharArray()
                scope.launch {
                    try { vault.changePassword(o, n); onDone("Master password changed") }
                    catch (e: CryptoFormatException) { error = "The current password is wrong." }
                    catch (e: Exception) { error = "Couldn't change it: ${e.message}" }
                    busy = false
                }
            }) { Text("Change") }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = { onDone(null) }) { Text("Cancel") } },
    )
}

@Composable
private fun PassphraseDialog(title: String, body: String, confirm: Boolean, onCancel: () -> Unit, onOk: (CharArray) -> Unit) {
    var p1 by remember { mutableStateOf("") }
    var p2 by remember { mutableStateOf("") }
    val ok = if (confirm) p1.length >= 12 && p1 == p2 else p1.isNotEmpty()
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(title) },
        text = {
            Column(Modifier.width(420.dp)) {
                Body(body)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(p1, { p1 = it }, label = { Text("Passphrase") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                if (confirm) OutlinedTextField(p2, { p2 = it }, label = { Text("Again") }, singleLine = true, visualTransformation = PasswordVisualTransformation(),
                    isError = p2.isNotEmpty() && p2 != p1, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = { TextButton(enabled = ok, onClick = { val c = p1.toCharArray(); p1 = ""; p2 = ""; onOk(c) }) { Text("OK") } },
        dismissButton = { TextButton(onClick = onCancel) { Text("Cancel") } },
    )
}

@Composable
private fun EraseDialog(onCancel: () -> Unit, onErase: () -> Unit) {
    var typed by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text("Erase this computer's vault?") },
        text = {
            Column(Modifier.width(420.dp)) {
                Text("Every item stored on this computer is deleted. Your phone, sync files and backups are not touched. Type ERASE to confirm.")
                OutlinedTextField(typed, { typed = it }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
            }
        },
        confirmButton = { TextButton(enabled = typed == "ERASE", onClick = onErase) { Text("Erase", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = onCancel) { Text("Cancel") } },
    )
}
