package io.github.temenossavant.lattice.ui.screens

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import io.github.temenossavant.lattice.core.crypto.CryptoFormatException
import io.github.temenossavant.lattice.core.crypto.RecoveryKey
import io.github.temenossavant.lattice.core.importers.ImportException
import io.github.temenossavant.lattice.core.importers.ImportResult
import io.github.temenossavant.lattice.core.importers.Importer
import io.github.temenossavant.lattice.core.model.Category
import io.github.temenossavant.lattice.core.model.VaultContents
import io.github.temenossavant.lattice.core.model.WalletItem
import io.github.temenossavant.lattice.core.vault.VaultRepository
import io.github.temenossavant.lattice.ui.LocalApp
import io.github.temenossavant.lattice.ui.components.Panel
import io.github.temenossavant.lattice.ui.components.PanelRow
import io.github.temenossavant.lattice.ui.components.SectionLabel
import io.github.temenossavant.lattice.ui.components.WalletTopBar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Import from other password managers / authenticators, and restore Lattice backups. */
@Composable
fun ImportScreen(onBack: () -> Unit) {
    val app = LocalApp.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var preview by remember { mutableStateOf<ImportResult?>(null) }
    var backupBlob by remember { mutableStateOf<ByteArray?>(null) }
    var pass by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }

    fun toast(s: String) = Toast.makeText(context, s, Toast.LENGTH_LONG).show()

    fun commit(items: List<WalletItem>, what: String) {
        busy = true
        scope.launch {
            try {
                val n = app.vault.addAll(items)
                val dup = items.size - n
                toast("Imported $n item${if (n == 1) "" else "s"} from $what" + if (dup > 0) " ($dup already here)" else "")
                onBack()
            } catch (e: Exception) {
                toast("Import failed: ${e.message}")
            } finally { busy = false }
        }
    }

    val openFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            try {
                val bytes = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: error("Can't open the file")
                }
                if (bytes.size > 30 * 1024 * 1024) error("That file is too large")
                val magic = if (bytes.size >= 4) bytes.copyOfRange(0, 4).decodeToString() else ""
                if (magic == "LTB1" || magic == "LTA1") {
                    pass = ""; backupBlob = bytes
                } else {
                    preview = withContext(Dispatchers.Default) { Importer.import(bytes.decodeToString()) }
                }
                errorText = null
            } catch (e: ImportException) {
                errorText = e.message
            } catch (e: Exception) {
                errorText = e.message ?: "Couldn't read that file"
            } finally { busy = false }
        }
    }

    val scan = rememberLauncherForActivityResult(ScanContract()) { r ->
        val text = r.contents ?: return@rememberLauncherForActivityResult
        try {
            val res = Importer.import(text)
            if (res.items.isEmpty()) errorText = "That QR code didn't contain any 2FA accounts" else preview = res
        } catch (e: ImportException) {
            errorText = "That QR code isn't a 2FA setup or transfer code"
        }
    }

    Scaffold(containerColor = Color.Transparent, contentColor = MaterialTheme.colorScheme.onBackground, topBar = { WalletTopBar("Import", onBack) }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 40.dp)) {
            SectionLabel("From another app")
            Panel {
                PanelRow(
                    "Choose an export file",
                    "Bitwarden, KeePass/KeePassXC, Chrome, Edge, Brave, Firefox, 1Password, LastPass, Proton Pass, Aegis, or a list of otpauth:// links",
                    Icons.Outlined.FileOpen,
                    onClick = { app.suppressNextLock = true; openFile.launch(arrayOf("*/*")) },
                )
                PanelRow(
                    "Scan a 2FA QR code",
                    "A site's 2FA setup code, or Google Authenticator's \"Transfer accounts\" code",
                    Icons.Outlined.QrCodeScanner,
                    onClick = {
                        app.suppressNextLock = true
                        scan.launch(ScanOptions().setDesiredBarcodeFormats(ScanOptions.QR_CODE).setPrompt("Scan the 2FA QR code").setBeepEnabled(false).setOrientationLocked(false))
                    },
                )
            }
            SectionLabel("Lattice backups")
            Panel {
                PanelRow(
                    "Restore a backup",
                    "A .lattice export or a .latticeauto automatic backup. Items are added to this wallet.",
                    Icons.Outlined.Restore,
                    onClick = { app.suppressNextLock = true; openFile.launch(arrayOf("*/*")) },
                )
            }
            errorText?.let {
                Spacer(Modifier.height(16.dp))
                Text(it, color = MaterialTheme.colorScheme.error)
            }
            SectionLabel("How to export")
            Panel {
                Text(
                    "• Bitwarden: Tools › Export vault › .json (not the encrypted kind)\n" +
                        "• KeePass: File › Export › KeePass XML (2.x). KeePassXC: Database › Export › CSV\n" +
                        "• Chrome / Edge / Brave: Settings › Passwords › Export passwords\n" +
                        "• Firefox: Passwords › ⋯ › Export passwords\n" +
                        "• 1Password, LastPass, Proton Pass: export as CSV\n" +
                        "• Aegis: Settings › Import & export › Export, choose without encryption\n" +
                        "• Google Authenticator: Transfer accounts › Export, then scan the QR here\n\n" +
                        "Export files are not encrypted. Delete them once the import is done.",
                    Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall,
                )
            }
            if (busy) Text("Working…", Modifier.padding(16.dp), color = MaterialTheme.colorScheme.primary)
        }
    }

    preview?.let { r ->
        val counts = r.items.groupingBy { it.category }.eachCount()
        AlertDialog(
            onDismissRequest = { preview = null },
            title = { Text("Import from ${r.format}?") },
            text = {
                Column {
                    Text(counts.entries.sortedBy { it.key.ordinal }.joinToString("\n") { (c, n) -> "$n × ${c.title}" }.ifBlank { "Nothing to import" })
                    if (r.skipped > 0) Text("${r.skipped} entr${if (r.skipped == 1) "y" else "ies"} of unsupported types will be skipped.", style = MaterialTheme.typography.bodySmall)
                    if (counts.containsKey(Category.LOGIN)) Text("Remember to delete the export file afterwards.", style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                TextButton(enabled = r.items.isNotEmpty() && !busy, onClick = { preview = null; commit(r.items, r.format) }) { Text("Import ${r.items.size}") }
            },
            dismissButton = { TextButton(onClick = { preview = null }) { Text("Cancel") } },
        )
    }

    backupBlob?.let { blob ->
        val auto = RecoveryKey.isRecoveryBackup(blob)
        AlertDialog(
            onDismissRequest = { backupBlob = null },
            title = { Text(if (auto) "Automatic backup" else "Lattice backup") },
            text = {
                Column {
                    Text("Enter the ${if (auto) "auto-backup" else "backup"} passphrase.", style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        pass, { pass = it }, singleLine = true, label = { Text("Passphrase") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(enabled = pass.isNotEmpty() && !busy, onClick = {
                    val p = pass.toCharArray()
                    pass = ""
                    backupBlob = null
                    busy = true
                    scope.launch {
                        try {
                            val items = withContext(Dispatchers.Default) {
                                if (auto) {
                                    val plain = RecoveryKey.open(p, blob)
                                    VaultRepository.json.decodeFromString(VaultContents.serializer(), plain.decodeToString()).items
                                } else {
                                    app.vault.readBackup(blob, p)
                                }
                            }
                            busy = false
                            commit(items, "backup")
                        } catch (e: CryptoFormatException) {
                            busy = false
                            errorText = "Wrong passphrase, or the file is damaged."
                        } finally {
                            p.fill('\u0000')
                        }
                    }
                }) { Text("Restore") }
            },
            dismissButton = { TextButton(onClick = { backupBlob = null }) { Text("Cancel") } },
        )
    }
}
