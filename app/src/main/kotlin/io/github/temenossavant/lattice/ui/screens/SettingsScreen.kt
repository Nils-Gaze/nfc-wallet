package io.github.temenossavant.lattice.ui.screens

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.Dialpad
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Nfc
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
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
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.temenossavant.lattice.core.crypto.PinHasher
import io.github.temenossavant.lattice.data.Accent
import io.github.temenossavant.lattice.data.RecoveryKit
import io.github.temenossavant.lattice.data.VaultState
import io.github.temenossavant.lattice.data.LockDelay
import io.github.temenossavant.lattice.data.ThemeMode
import io.github.temenossavant.lattice.ui.LocalApp
import io.github.temenossavant.lattice.ui.components.Panel
import io.github.temenossavant.lattice.ui.components.PanelRow
import io.github.temenossavant.lattice.ui.components.SectionLabel
import androidx.compose.material.icons.outlined.VisibilityOff
import io.github.temenossavant.lattice.ui.components.WalletTopBar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.time.LocalDate
import java.util.Date

private enum class Dialog { NONE, EXPORT_PASS, AUTO_PASS, SYNC_PASS, SYNC_OFF, SET_PIN, SET_DURESS, ERASE, PAYMENTS, CRYPTO_INFO }

@Composable
fun SettingsScreen(onBack: () -> Unit, onImport: () -> Unit) {
    val app = LocalApp.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val theme by app.settings.theme.collectAsStateWithLifecycle()
    val lockDelay by app.settings.lockDelay.collectAsStateWithLifecycle()
    val keyStatus = remember { app.sealer.status() }
    var dialog by remember { mutableStateOf(Dialog.NONE) }
    var pass by remember { mutableStateOf("") }
    var pass2 by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val accent by app.settings.accent.collectAsStateWithLifecycle()
    val vaultState by app.vault.state.collectAsStateWithLifecycle()
    val decoy = (vaultState as? VaultState.Unlocked)?.decoy == true
    val items = (vaultState as? VaultState.Unlocked)?.items.orEmpty()
    // Settings are plain prefs, so bump this to re-read them after a change.
    var rev by remember { mutableStateOf(0) }
    var treeUri by remember { mutableStateOf<Uri?>(null) }
    var exportPass by remember { mutableStateOf<CharArray?>(null) }

    fun toast(s: String) = Toast.makeText(context, s, Toast.LENGTH_LONG).show()

    val createDoc = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val p = exportPass
        exportPass = null
        if (uri == null || p == null) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            try {
                val blob = app.vault.exportBackup(p)
                withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(uri)?.use { it.write(blob) } }
                toast("Encrypted backup saved")
            } catch (e: Exception) {
                toast("Export failed: ${e.message}")
            } finally {
                p.fill('\u0000')
                busy = false
            }
        }
    }
    val pickTree = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) { treeUri = uri; pass = ""; pass2 = ""; dialog = Dialog.AUTO_PASS }
    }
    val syncStatus by app.phoneSync.status.collectAsStateWithLifecycle()
    var syncTree by remember { mutableStateOf<Uri?>(null) }
    var deviceName by remember { mutableStateOf(io.github.temenossavant.lattice.data.PhoneSync.defaultDeviceName()) }
    var syncError by remember { mutableStateOf<String?>(null) }
    val pickSyncTree = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) { syncTree = uri; pass = ""; syncError = null; dialog = Dialog.SYNC_PASS }
    }
    val savePdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { RecoveryKit.write(it, app.autoBackup.folderName()) }
                }
            }.onSuccess { toast("Recovery kit saved. Print it, write your passphrase on it, and keep it somewhere safe.") }
                .onFailure { toast("Couldn't save: ${it.message}") }
        }
    }
    val askNotif = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    Scaffold(containerColor = Color.Transparent, contentColor = MaterialTheme.colorScheme.onBackground, topBar = { WalletTopBar("Settings", onBack) }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 40.dp)) {
            SectionLabel("Appearance")
            Panel {
                ThemeMode.entries.forEach { t ->
                    PanelRow(t.title, t.subtitle, onClick = { app.settings.setTheme(t) }, trailing = {
                        RadioButton(selected = theme == t, onClick = { app.settings.setTheme(t) })
                    })
                }
                PanelRow("Accent colour", accent.title, Icons.Outlined.Palette)
                Row(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Accent.entries.forEach { a ->
                        val c = if (a == Accent.DEFAULT) MaterialTheme.colorScheme.surfaceVariant else Color(a.primary)
                        val ring = if (a == accent) MaterialTheme.colorScheme.onSurface else Color.Transparent
                        Box(
                            Modifier.size(34.dp).clip(CircleShape).border(2.dp, ring, CircleShape).padding(4.dp)
                                .clip(CircleShape).background(c).clickable { app.settings.setAccent(a) },
                        )
                    }
                }
            }

            SectionLabel("Autofill")
            Panel {
                val afm = remember { context.getSystemService(android.view.autofill.AutofillManager::class.java) }
                var enabled by remember { mutableStateOf(afm?.hasEnabledAutofillServices() == true) }
                LifecycleResumeEffect(Unit) {
                    enabled = afm?.hasEnabledAutofillServices() == true
                    onPauseOrDispose { }
                }
                PanelRow(
                    if (enabled) "Lattice is your autofill service" else "Use Lattice for autofill",
                    if (enabled) {
                        "Login and card fields in other apps and browsers show your saved items, and new ones you type get an offer to save them."
                    } else {
                        "Fill passwords, 2FA codes and card details in other apps and browsers, and get asked to save new ones. Android allows one autofill service at a time, so this replaces your current one."
                    },
                    Icons.Outlined.CreditCard,
                    onClick = if (enabled || afm?.isAutofillSupported != true) null else ({
                        app.suppressNextLock = true
                        runCatching {
                            context.startActivity(
                                android.content.Intent(android.provider.Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE)
                                    .setData(Uri.parse("package:${context.packageName}")),
                            )
                        }.onFailure { app.suppressNextLock = false; toast("Open Android Settings › Passwords & accounts › Autofill service") }
                    }),
                )
                PanelRow(
                    "In Chrome",
                    "Chrome › Settings › Autofill services › \"Autofill using another service\", then restart Chrome.",
                    Icons.Outlined.Info,
                )
            }

            SectionLabel("Auto-lock")
            Panel {
                LockDelay.entries.forEach { d ->
                    PanelRow(d.title, null, onClick = { app.settings.setLockDelay(d) }, trailing = {
                        RadioButton(selected = lockDelay == d, onClick = { app.settings.setLockDelay(d) })
                    })
                }
                PanelRow("Lock now", null, Icons.Outlined.Lock, onClick = { app.vault.lock() })
            }

            SectionLabel("Security")
            Panel {
                PanelRow(
                    "Vault key",
                    when {
                        keyStatus.strongBox -> "In the phone's StrongBox secure chip. Unlocks only with your fingerprint/face or screen lock."
                        keyStatus.hardwareBacked -> "In the phone's trusted execution environment (TEE). Unlocks only with your fingerprint/face or screen lock."
                        else -> "Software-backed on this device (no secure hardware reported). Still tied to your screen lock."
                    },
                    Icons.Outlined.Memory,
                )
                PanelRow(
                    "Encryption",
                    "AES-256-GCM, with each save's key set up through a hybrid X25519 + ML-KEM-768 exchange (ML-KEM is the NIST post-quantum standard, FIPS 203).",
                    Icons.Outlined.Shield,
                )
                val publicMode by app.settings.publicMode.collectAsStateWithLifecycle()
                PanelRow(
                    "Public mode",
                    "Turns everything in your wallet into random characters. Press and hold a card or line to read it; it scrambles again the moment you let go, and holding never opens anything. Double tap a card to open it. Also on the eye button on the home screen.",
                    Icons.Outlined.VisibilityOff,
                    onClick = { app.settings.setPublicMode(!publicMode) },
                    trailing = { Switch(checked = publicMode, onCheckedChange = { app.settings.setPublicMode(it) }) },
                )
                PanelRow("No internet access", "The app doesn't request the internet permission. Nothing is synced or sent anywhere.", Icons.Outlined.WifiOff)
                PanelRow("Screen privacy", "Screenshots and screen recording are blocked, and the app is blank in Recents.", Icons.Outlined.Info)
            }

            SectionLabel("App PIN")
            Panel {
                rev.let { }
                val pinOn = app.settings.pinEnabled
                if (decoy) {
                    PanelRow("App PIN is on", "Asked before your fingerprint, face or screen lock.", Icons.Outlined.Dialpad)
                } else {
                    PanelRow(
                        if (pinOn) "Change app PIN" else "Set an app PIN",
                        "Asked before your fingerprint, face or screen lock. 4 to 12 digits. 5 wrong tries add a wait.",
                        Icons.Outlined.Dialpad,
                        onClick = { pass = ""; pass2 = ""; dialog = Dialog.SET_PIN },
                    )
                    if (pinOn) {
                        val duressOn = app.settings.duressHash != null
                        PanelRow(
                            if (duressOn) "Change panic PIN" else "Set a panic PIN",
                            "If someone forces you to unlock, enter this PIN instead. It opens a separate decoy wallet that looks normal. Put a few harmless cards in it.",
                            Icons.Outlined.Warning,
                            onClick = { pass = ""; pass2 = ""; dialog = Dialog.SET_DURESS },
                        )
                        if (duressOn) PanelRow("Remove panic PIN", "Also deletes the decoy wallet", onClick = {
                            app.settings.duressHash = null
                            scope.launch { app.vault.eraseDecoy() }
                            rev++
                        })
                        PanelRow("Turn off app PIN", "Also removes the panic PIN and decoy wallet", onClick = {
                            app.settings.pinSalt = null; app.settings.pinHash = null; app.settings.duressHash = null
                            scope.launch { app.vault.eraseDecoy() }
                            rev++
                            toast("App PIN turned off")
                        })
                    }
                }
            }

            if (!decoy) {
                SectionLabel("Sync with your computer")
                Panel {
                    rev.let { }
                    if (app.phoneSync.enabled && app.vault.syncSecrets != null) {
                        val last = syncStatus.lastSyncAt.takeIf { it > 0 } ?: app.settings.lastSyncAt
                        PanelRow(
                            if (syncStatus.running) "Syncing…" else "Sync is on",
                            "Folder: ${app.phoneSync.folderName() ?: "?"}. " +
                                (if (last > 0) "Last synced ${DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(last))}" else "Not synced yet") +
                                (if (syncStatus.peers.isNotEmpty()) " with ${syncStatus.peers.joinToString()}." else ".") +
                                (if (syncStatus.unreadable > 0) " ${syncStatus.unreadable} file(s) in the folder use a different sync passphrase and were skipped." else "") +
                                (syncStatus.lastError?.let { " Last attempt failed: $it" } ?: ""),
                            Icons.Outlined.Sync,
                        )
                        PanelRow("Sync now", null, Icons.Outlined.Sync, onClick = { scope.launch { app.phoneSync.syncNow(); rev++ } })
                        PanelRow("Turn off sync", "This phone stops syncing. Nothing is deleted from either device.", onClick = { dialog = Dialog.SYNC_OFF })
                    } else {
                        PanelRow(
                            "Set up sync",
                            "Use Lattice on your computer too. Pick a folder that a sync app such as Syncthing shares with the computer. " +
                                "Each device writes one end-to-end encrypted file there (X25519 + ML-KEM-768); Lattice itself never goes online.",
                            Icons.Outlined.Sync,
                            onClick = { app.suppressNextLock = true; pickSyncTree.launch(null) },
                        )
                    }
                }
            }

            SectionLabel("Backup")
            Panel {
                rev.let { }
                val autoOn = app.settings.autoBackupEnabled
                if (autoOn && !decoy) {
                    val last = app.settings.lastBackupAt
                    PanelRow(
                        "Auto-backup is on",
                        "Folder: ${app.autoBackup.folderName() ?: "?"}. " +
                            (if (last > 0) "Last backup ${DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(last))}." else "No backup yet.") +
                            " A new encrypted copy is written after every change, keeping the last 7 days.",
                        Icons.Outlined.Backup,
                    )
                    PanelRow("Back up now", null, Icons.Outlined.FileUpload, onClick = {
                        scope.launch {
                            runCatching { app.autoBackup.write(items) }
                                .onSuccess { rev++; toast("Backed up") }.onFailure { toast("Backup failed: ${it.message}") }
                        }
                    })
                    PanelRow("Turn off auto-backup", "Existing backup files stay in the folder", onClick = { app.autoBackup.disable(); rev++ })
                } else if (!decoy) {
                    PanelRow(
                        "Turn on auto-backup",
                        "Pick a folder (for example one Syncthing or Nextcloud syncs) and a backup passphrase. Lattice writes a post-quantum encrypted copy there after every change and never stores the passphrase.",
                        Icons.Outlined.Backup,
                        onClick = { app.suppressNextLock = true; pickTree.launch(null) },
                    )
                }
                PanelRow("Recovery kit (PDF)", "A printable sheet with restore steps and space to write your backup passphrase", Icons.Outlined.PictureAsPdf, onClick = {
                    app.suppressNextLock = true
                    savePdf.launch("lattice-recovery-kit.pdf")
                })
                PanelRow("Export encrypted backup", "A one-off .lattice file protected by a passphrase (Argon2id + AES-256)", Icons.Outlined.FileUpload,
                    onClick = { pass = ""; pass2 = ""; dialog = Dialog.EXPORT_PASS })
                PanelRow("Restore or import", "From a Lattice backup or another app (Bitwarden, KeePass, 1Password, Chrome, Aegis...)", Icons.Outlined.FileDownload, onClick = onImport)
            }

            SectionLabel("Reminders")
            Panel {
                rev.let { }
                val on = app.settings.remindersEnabled
                PanelRow(
                    "Expiry and event reminders",
                    "A notification 30 days before a card or ID expires, and on the morning of an event with a button that opens the ticket.",
                    Icons.Outlined.Notifications,
                    trailing = {
                        Switch(checked = on, onCheckedChange = {
                            app.settings.remindersEnabled = it
                            if (it && android.os.Build.VERSION.SDK_INT >= 33) askNotif.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                            if (!decoy) app.reminders.reschedule(items)
                            rev++
                        })
                    },
                )
                if (on) PanelRow(
                    "Show item names",
                    "Off: notifications just say \"A card expires soon\". On: they name it, which anyone glancing at your lock screen could see.",
                    trailing = {
                        Switch(checked = app.settings.remindersShowNames, onCheckedChange = {
                            app.settings.remindersShowNames = it
                            if (!decoy) app.reminders.reschedule(items)
                            rev++
                        })
                    },
                )
            }

            SectionLabel("Quick access")
            Panel {
                rev.let { }
                val quick = app.settings.quickItemId?.let { id -> items.firstOrNull { it.id == id } }
                PanelRow(
                    if (quick != null) "Quick pass: ${quick.label}" else "No quick pass chosen",
                    "Open any pass or card and tap \"Quick pass\". The home-screen widget and the Quick Settings tile then open straight to it after you unlock.",
                    Icons.Outlined.Bolt,
                )
            }

            SectionLabel("Payments & crypto")
            Panel {
                PanelRow("Contactless payments", "Not available in this version. Tap to see why.", Icons.Outlined.Nfc, onClick = { dialog = Dialog.PAYMENTS })
                PanelRow("Crypto", "Watch-only addresses for now. Tap for details.", Icons.Outlined.Info, onClick = { dialog = Dialog.CRYPTO_INFO })
            }

            SectionLabel("Danger zone")
            Panel {
                PanelRow("Erase vault", "Deletes everything and the hardware key", Icons.Outlined.DeleteForever, onClick = { pass = ""; dialog = Dialog.ERASE })
            }

            SectionLabel("About")
            Panel {
                val version = remember {
                    runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "?"
                }
                PanelRow("Lattice Wallet $version", "Free software under the GNU GPL v3 or later. No ads, no trackers, no Google services.")
                var crashes by remember { mutableStateOf(io.github.temenossavant.lattice.data.CrashLog.count()) }
                PanelRow(
                    "Crash reports",
                    if (crashes == 0) "None saved. If the app ever crashes, the details are kept here (on this phone only) so you can send them in a bug report."
                    else "$crashes saved. Tap to copy them for a bug report. They hold the error and where it happened in the code, not your wallet data.",
                    Icons.Outlined.BugReport,
                    onClick = if (crashes == 0) null else ({
                        val cm = context.getSystemService(android.content.ClipboardManager::class.java)
                        cm?.setPrimaryClip(android.content.ClipData.newPlainText("Lattice crash reports", io.github.temenossavant.lattice.data.CrashLog.all()))
                        Toast.makeText(context, "Crash reports copied", Toast.LENGTH_SHORT).show()
                    }),
                    trailing = if (crashes == 0) null else ({
                        TextButton(onClick = { io.github.temenossavant.lattice.data.CrashLog.clear(); crashes = 0 }) { Text("Clear") }
                    }),
                )
            }
            if (busy) Text("Working…", Modifier.padding(16.dp), color = MaterialTheme.colorScheme.primary)
        }
    }

    when (dialog) {
        Dialog.EXPORT_PASS -> {
            val tooShort = pass.length < 10
            val mismatch = pass2.isNotEmpty() && pass != pass2
            AlertDialog(
                onDismissRequest = { dialog = Dialog.NONE },
                title = { Text("Backup passphrase") },
                text = {
                    Column {
                        Text("Anyone with the file and this passphrase can read your vault. Use at least 10 characters; a few random words is best. It can't be recovered if you forget it.",
                            style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.height(12.dp))
                        PassField(pass, { pass = it }, "Passphrase")
                        PassField(pass2, { pass2 = it }, "Repeat passphrase", isError = mismatch)
                    }
                },
                confirmButton = {
                    TextButton(enabled = !tooShort && pass == pass2, onClick = {
                        exportPass = pass.toCharArray()
                        pass = ""; pass2 = ""
                        dialog = Dialog.NONE
                        app.suppressNextLock = true
                        createDoc.launch("lattice-backup-${LocalDate.now()}.lattice")
                    }) { Text("Choose where to save") }
                },
                dismissButton = { TextButton(onClick = { dialog = Dialog.NONE }) { Text("Cancel") } },
            )
        }
        Dialog.AUTO_PASS -> {
            val tooShort = pass.length < 12
            val mismatch = pass2.isNotEmpty() && pass != pass2
            AlertDialog(
                onDismissRequest = { dialog = Dialog.NONE },
                title = { Text("Backup passphrase") },
                text = {
                    Column {
                        Text("Auto-backups can only be opened with this passphrase. Lattice doesn't keep it, so write it down (the recovery kit has a space for it). Use at least 12 characters; four or five random words is ideal.",
                            style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.height(12.dp))
                        PassField(pass, { pass = it }, "Passphrase")
                        PassField(pass2, { pass2 = it }, "Repeat passphrase", isError = mismatch)
                    }
                },
                confirmButton = {
                    TextButton(enabled = !tooShort && pass == pass2 && !busy, onClick = {
                        val tree = treeUri ?: return@TextButton
                        val p = pass.toCharArray()
                        pass = ""; pass2 = ""
                        dialog = Dialog.NONE
                        busy = true
                        scope.launch {
                            try {
                                app.autoBackup.enable(tree, p)
                                app.autoBackup.write(items)
                                toast("Auto-backup is on")
                            } catch (e: Exception) {
                                toast("Couldn't turn on auto-backup: ${e.message}")
                            } finally {
                                p.fill('\u0000'); busy = false; rev++
                            }
                        }
                    }) { Text("Turn on") }
                },
                dismissButton = { TextButton(onClick = { dialog = Dialog.NONE }) { Text("Cancel") } },
            )
        }
        Dialog.SYNC_PASS -> {
            AlertDialog(
                onDismissRequest = { if (!busy) dialog = Dialog.NONE },
                title = { Text("Sync passphrase") },
                text = {
                    Column {
                        Text("Use the same passphrase on every device. If your computer already syncs into this folder, enter the passphrase you chose there; otherwise pick a new one (at least 12 characters) and use it on the computer too. Lattice keeps the keys made from it inside your encrypted wallet, never the passphrase itself.",
                            style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.height(12.dp))
                        PassField(pass, { pass = it; syncError = null }, "Sync passphrase", isError = syncError != null)
                        OutlinedTextField(deviceName, { deviceName = it }, label = { Text("Name of this phone") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        syncError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                        if (busy) Text("Setting up…", color = MaterialTheme.colorScheme.primary)
                    }
                },
                confirmButton = {
                    TextButton(enabled = pass.length >= 12 && !busy, onClick = {
                        val tree = syncTree ?: return@TextButton
                        val p = pass.toCharArray()
                        busy = true
                        scope.launch {
                            try {
                                app.phoneSync.enable(tree, p, deviceName)
                                pass = ""
                                dialog = Dialog.NONE
                                toast("Sync is on")
                            } catch (e: io.github.temenossavant.lattice.core.sync.WrongPassphraseException) {
                                syncError = "That isn't the passphrase your other device uses for this folder."
                            } catch (e: Exception) {
                                syncError = "Couldn't set up sync: ${e.message}"
                            } finally {
                                busy = false; rev++
                            }
                        }
                    }) { Text("Turn on") }
                },
                dismissButton = { TextButton(enabled = !busy, onClick = { pass = ""; dialog = Dialog.NONE }) { Text("Cancel") } },
            )
        }
        Dialog.SYNC_OFF -> AlertDialog(
            onDismissRequest = { dialog = Dialog.NONE },
            title = { Text("Turn off sync?") },
            text = { Text("This phone stops syncing and removes its own file from the folder. Your items stay on this phone, and your computer keeps everything it has.") },
            confirmButton = {
                TextButton(onClick = {
                    dialog = Dialog.NONE
                    scope.launch { app.phoneSync.disable(); rev++; toast("Sync is off") }
                }) { Text("Turn off") }
            },
            dismissButton = { TextButton(onClick = { dialog = Dialog.NONE }) { Text("Cancel") } },
        )
        Dialog.SET_PIN, Dialog.SET_DURESS -> {
            val duress = dialog == Dialog.SET_DURESS
            val valid = pass.length in 4..12 && pass.all { it.isDigit() }
            val mismatch = pass2.isNotEmpty() && pass != pass2
            var clash by remember { mutableStateOf(false) }
            AlertDialog(
                onDismissRequest = { dialog = Dialog.NONE },
                title = { Text(if (duress) "Panic PIN" else "App PIN") },
                text = {
                    Column {
                        Text(
                            if (duress) "Must be different from your app PIN. Entering it opens the decoy wallet, which you can fill with a few harmless cards. Nothing on screen says it's a decoy."
                            else "4 to 12 digits, asked each time before biometrics or your screen lock.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Spacer(Modifier.height(12.dp))
                        PinField(pass, { pass = it; clash = false }, "PIN")
                        PinField(pass2, { pass2 = it }, "Repeat PIN", isError = mismatch)
                        if (clash) Text("That's your app PIN. Choose a different one.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                },
                confirmButton = {
                    TextButton(enabled = valid && pass == pass2 && !busy, onClick = {
                        val p = pass.toCharArray()
                        busy = true
                        scope.launch {
                            try {
                                withContext(Dispatchers.Default) {
                                    val s = app.settings
                                    if (duress) {
                                        val salt = s.pinSalt ?: return@withContext
                                        val main = s.pinHash ?: return@withContext
                                        if (PinHasher.matches(p, salt, main)) { clash = true; return@withContext }
                                        s.duressHash = PinHasher.hash(p, salt)
                                    } else {
                                        // A new salt invalidates the old panic PIN, so re-hash both only when no panic PIN exists.
                                        val salt = s.pinSalt ?: PinHasher.newSalt()
                                        val d = s.duressHash
                                        if (d != null && PinHasher.matches(p, salt, d)) { clash = true; return@withContext }
                                        s.pinSalt = salt
                                        s.pinHash = PinHasher.hash(p, salt)
                                    }
                                    Unit
                                }
                                if (!clash) {
                                    pass = ""; pass2 = ""
                                    dialog = Dialog.NONE
                                    toast(if (duress) "Panic PIN set" else "App PIN set")
                                }
                            } finally {
                                p.fill('\u0000'); busy = false; rev++
                            }
                        }
                    }) { Text("Save") }
                },
                dismissButton = { TextButton(onClick = { dialog = Dialog.NONE; pass = ""; pass2 = "" }) { Text("Cancel") } },
            )
        }
        Dialog.ERASE -> AlertDialog(
            onDismissRequest = { dialog = Dialog.NONE },
            title = { Text("Erase the whole vault?") },
            text = {
                Column {
                    Text("Every card, password, pass and ID will be deleted along with the hardware key. Export a backup first if you might want them back. Type ERASE to confirm.")
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(pass, { pass = it }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                TextButton(enabled = pass == "ERASE", onClick = {
                    dialog = Dialog.NONE
                    app.editDraft = null
                    scope.launch {
                        if (decoy) { app.vault.eraseDecoy(); app.vault.lock() } else {
                            app.autoBackup.disable()
                            app.settings.syncTreeUri = null
                            app.reminders.cancelAll()
                            app.settings.pinSalt = null; app.settings.pinHash = null; app.settings.duressHash = null
                            app.vault.erase()
                        }
                    }
                }) { Text("Erase", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { dialog = Dialog.NONE }) { Text("Cancel") } },
        )
        Dialog.PAYMENTS -> InfoDialog(
            "Why can't it pay yet?",
            "Tapping a phone to pay doesn't send your card number. The terminal expects a one-time cryptogram signed with keys that only your " +
                "bank's chip (or a phone token approved by Visa/Mastercard) holds. Getting those tokens requires a commercial agreement with a card " +
                "network's token service and their proprietary SDKs, which an independent open-source app can't ship on F-Droid.\n\n" +
                "Lattice is built so a payment provider can plug in later (see docs/PAYMENTS.md in the source). Until then, use it to keep " +
                "your card details organised and encrypted, and pay with the physical card.",
        ) { dialog = Dialog.NONE }
        Dialog.CRYPTO_INFO -> InfoDialog(
            "Crypto support",
            "For now you can save watch-only receive addresses and show them as QR codes. Lattice never stores private keys or seed phrases. " +
                "Full Bitcoin wallet support is planned as an optional module.",
        ) { dialog = Dialog.NONE }
        Dialog.NONE -> {}
    }
}

@Composable
private fun PassField(value: String, onChange: (String) -> Unit, label: String, isError: Boolean = false) {
    OutlinedTextField(
        value, onChange, label = { Text(label) }, singleLine = true, isError = isError,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
    )
}

@Composable
private fun PinField(value: String, onChange: (String) -> Unit, label: String, isError: Boolean = false) {
    OutlinedTextField(
        value, { v -> onChange(v.filter { it.isDigit() }.take(12)) }, label = { Text(label) }, singleLine = true, isError = isError,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, autoCorrectEnabled = false),
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
    )
}

@Composable
private fun InfoDialog(title: String, body: String, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(body) },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Got it") } },
    )
}
