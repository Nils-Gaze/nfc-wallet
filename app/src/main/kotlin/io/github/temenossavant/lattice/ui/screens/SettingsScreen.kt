package io.github.temenossavant.lattice.ui.screens

import android.net.Uri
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
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Nfc
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import io.github.temenossavant.lattice.core.crypto.CryptoFormatException
import io.github.temenossavant.lattice.data.LockDelay
import io.github.temenossavant.lattice.data.ThemeMode
import io.github.temenossavant.lattice.ui.LocalApp
import io.github.temenossavant.lattice.ui.components.Panel
import io.github.temenossavant.lattice.ui.components.PanelRow
import io.github.temenossavant.lattice.ui.components.SectionLabel
import io.github.temenossavant.lattice.ui.components.WalletTopBar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

private enum class Dialog { NONE, EXPORT_PASS, IMPORT_PASS, ERASE, PAYMENTS, CRYPTO_INFO }

@Composable
fun SettingsScreen(onBack: () -> Unit) {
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
    var importUri by remember { mutableStateOf<Uri?>(null) }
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
    val openDoc = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) { importUri = uri; pass = ""; dialog = Dialog.IMPORT_PASS }
    }

    Scaffold(containerColor = Color.Transparent, contentColor = MaterialTheme.colorScheme.onBackground, topBar = { WalletTopBar("Settings", onBack) }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 40.dp)) {
            SectionLabel("Appearance")
            Panel {
                ThemeMode.entries.forEach { t ->
                    PanelRow(t.title, t.subtitle, onClick = { app.settings.setTheme(t) }, trailing = {
                        RadioButton(selected = theme == t, onClick = { app.settings.setTheme(t) })
                    })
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
                        "Card fields in other apps show your saved cards, and new cards you type get an offer to save them."
                    } else {
                        "Fill card details in other apps and browsers, and get asked to save new cards. Android allows one autofill service at a time, so this replaces your current one (for example a password manager)."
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
                PanelRow("No internet access", "The app doesn't request the internet permission. Nothing is synced or sent anywhere.", Icons.Outlined.WifiOff)
                PanelRow("Screen privacy", "Screenshots and screen recording are blocked, and the app is blank in Recents.", Icons.Outlined.Info)
            }

            SectionLabel("Backup")
            Panel {
                PanelRow("Export encrypted backup", "A .lattice file protected by a passphrase (Argon2id + AES-256)", Icons.Outlined.FileUpload,
                    onClick = { pass = ""; pass2 = ""; dialog = Dialog.EXPORT_PASS })
                PanelRow("Import backup", "Adds items from a .lattice file", Icons.Outlined.FileDownload, onClick = {
                    app.suppressNextLock = true
                    openDoc.launch(arrayOf("*/*"))
                })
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
        Dialog.IMPORT_PASS -> AlertDialog(
            onDismissRequest = { dialog = Dialog.NONE },
            title = { Text("Backup passphrase") },
            text = { PassField(pass, { pass = it }, "Passphrase") },
            confirmButton = {
                TextButton(onClick = {
                    val uri = importUri ?: return@TextButton
                    val p = pass.toCharArray()
                    pass = ""
                    dialog = Dialog.NONE
                    busy = true
                    scope.launch {
                        try {
                            val blob = withContext(Dispatchers.IO) {
                                context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: error("Can't open file")
                            }
                            val n = app.vault.importBackup(blob, p)
                            toast("Imported $n item${if (n == 1) "" else "s"}")
                        } catch (e: CryptoFormatException) {
                            toast("Wrong passphrase, or not a Lattice backup")
                        } catch (e: Exception) {
                            toast("Import failed: ${e.message}")
                        } finally {
                            p.fill('\u0000')
                            busy = false
                        }
                    }
                }) { Text("Import") }
            },
            dismissButton = { TextButton(onClick = { dialog = Dialog.NONE }) { Text("Cancel") } },
        )
        Dialog.ERASE -> AlertDialog(
            onDismissRequest = { dialog = Dialog.NONE },
            title = { Text("Erase the whole vault?") },
            text = {
                Column {
                    Text("Every card, pass and ID will be deleted along with the hardware key. Export a backup first if you might want them back. Type ERASE to confirm.")
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(pass, { pass = it }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                TextButton(enabled = pass == "ERASE", onClick = {
                    dialog = Dialog.NONE
                    scope.launch { app.vault.erase() }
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
private fun InfoDialog(title: String, body: String, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(body) },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Got it") } },
    )
}
