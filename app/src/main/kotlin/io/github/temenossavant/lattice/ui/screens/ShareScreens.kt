package io.github.temenossavant.lattice.ui.screens

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import io.github.temenossavant.lattice.core.crypto.CryptoFormatException
import io.github.temenossavant.lattice.core.crypto.HybridKem
import io.github.temenossavant.lattice.core.model.BarcodeFormat
import io.github.temenossavant.lattice.core.model.WalletItem
import io.github.temenossavant.lattice.core.share.SecureShare
import io.github.temenossavant.lattice.security.AuthResult
import io.github.temenossavant.lattice.security.Biometrics
import io.github.temenossavant.lattice.ui.LocalApp
import io.github.temenossavant.lattice.ui.components.BarcodeView
import io.github.temenossavant.lattice.ui.components.Panel
import io.github.temenossavant.lattice.ui.components.SectionLabel
import io.github.temenossavant.lattice.ui.components.WalletTopBar
import kotlinx.coroutines.launch

private fun scanOptions(prompt: String) =
    ScanOptions().setDesiredBarcodeFormats(ScanOptions.QR_CODE).setPrompt(prompt).setBeepEnabled(false).setOrientationLocked(false)

/** Photos are too big for a QR code and aren't needed by the recipient. */
private fun WalletItem.forSharing(): WalletItem = when (this) {
    is WalletItem.PaymentCard -> copy(photo = "")
    is WalletItem.LoyaltyCard -> copy(photo = "")
    is WalletItem.Pass -> copy(photo = "")
    is WalletItem.IdDocument -> copy(photo = "")
    else -> this
}

@Composable
private fun SafetyCode(code: String) {
    Text(code, fontFamily = FontFamily.Monospace, fontSize = 26.sp, color = MaterialTheme.colorScheme.primary,
        textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp))
}

/** Send one item to another Lattice user. */
@Composable
fun ShareScreen(item: WalletItem, onBack: () -> Unit) {
    val app = LocalApp.current
    val context = LocalContext.current
    var keyText by remember { mutableStateOf("") }
    var recipient by remember { mutableStateOf<HybridKem.PublicKey?>(null) }
    var confirmed by remember { mutableStateOf(false) }
    var share by remember { mutableStateOf<String?>(null) }
    var errorText by remember { mutableStateOf<String?>(null) }

    fun accept(text: String) {
        try {
            recipient = SecureShare.decodeKey(text)
            errorText = null
        } catch (e: CryptoFormatException) {
            errorText = e.message
        }
    }
    val scan = rememberLauncherForActivityResult(ScanContract()) { r -> r.contents?.let(::accept) }

    Scaffold(containerColor = Color.Transparent, contentColor = MaterialTheme.colorScheme.onBackground, topBar = { WalletTopBar("Share securely", onBack) }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 40.dp)) {
            val r = recipient
            when {
                r == null -> {
                    Text(
                        "Sharing \"${item.label}\". Ask the other person to open Lattice › Add › Receive from a Lattice user, then scan the key they show you.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = { app.suppressNextLock = true; scan.launch(scanOptions("Scan their Lattice key")) }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Outlined.QrCodeScanner, null); Spacer(Modifier.padding(4.dp)); Text("Scan their key")
                    }
                    SectionLabel("Or paste it")
                    OutlinedTextField(keyText, { keyText = it }, Modifier.fillMaxWidth(), label = { Text("lattice-key:1:…") }, maxLines = 4)
                    OutlinedButton(onClick = { accept(keyText) }, enabled = keyText.isNotBlank()) { Text("Use this key") }
                }
                !confirmed -> {
                    Text("Check that this code matches the one on their screen:", style = MaterialTheme.typography.bodyMedium)
                    SafetyCode(SecureShare.safetyCode(r))
                    Text("If it doesn't match, stop: someone may have swapped the key.", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(onClick = {
                            confirmed = true
                            share = SecureShare.seal(item.forSharing(), r)
                        }) { Text("Codes match") }
                        OutlinedButton(onClick = { recipient = null }) { Text("They don't") }
                    }
                }
                else -> share?.let { s ->
                    Text("Let them scan this with Lattice › Receive. Only their phone can open it.", style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(12.dp))
                    BarcodeView(s, BarcodeFormat.QR_CODE, Modifier.fillMaxWidth())
                    Spacer(Modifier.height(12.dp))
                    OutlinedButton(onClick = {
                        app.suppressNextLock = true
                        context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, s), "Send encrypted item"))
                    }, modifier = Modifier.fillMaxWidth()) { Text("Send as a message instead") }
                    Text("The message is encrypted with post-quantum cryptography, so it's safe to send over any chat app.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
                }
            }
            errorText?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 12.dp)) }
        }
    }
}

/** Show my sharing key and receive items from another Lattice user. */
@Composable
fun ReceiveScreen(onBack: () -> Unit, onReceived: (String) -> Unit) {
    val app = LocalApp.current
    val context = LocalContext.current
    val activity = context as FragmentActivity
    val scope = rememberCoroutineScope()
    val myKey = remember { app.vault.sharingKey() }
    val keyText = remember(myKey) { SecureShare.encodeKey(myKey) }
    var pasted by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }

    fun open(text: String) {
        if (!SecureShare.isShare(text)) { errorText = "That isn't a Lattice share"; return }
        scope.launch {
            when (val r = Biometrics.authenticate(activity, "Open shared item", "Decrypt with your vault key")) {
                AuthResult.Success -> try {
                    val item = app.vault.openShare(text)
                    app.vault.upsert(item)
                    Toast.makeText(context, "Received \"${item.label}\"", Toast.LENGTH_SHORT).show()
                    onReceived(item.id)
                } catch (e: CryptoFormatException) {
                    errorText = "This share wasn't made for this wallet, or it's damaged."
                } catch (e: Exception) {
                    errorText = e.message ?: "Couldn't open the share"
                }
                is AuthResult.Error -> errorText = r.message
                AuthResult.Cancelled -> {}
            }
        }
    }
    val scan = rememberLauncherForActivityResult(ScanContract()) { r -> r.contents?.let(::open) }

    Scaffold(containerColor = Color.Transparent, contentColor = MaterialTheme.colorScheme.onBackground, topBar = { WalletTopBar("Receive", onBack) }) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 40.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("1. Let the sender scan your key", style = MaterialTheme.typography.titleMedium, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            BarcodeView(keyText, BarcodeFormat.QR_CODE, Modifier.fillMaxWidth())
            Text("Your safety code (they should see the same):", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 12.dp))
            SafetyCode(SecureShare.safetyCode(myKey))
            OutlinedButton(onClick = {
                app.suppressNextLock = true
                context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, keyText), "Send my Lattice key"))
            }) { Text("Send my key as a message") }
            SectionLabel("2. Receive the item", Modifier.fillMaxWidth())
            Button(onClick = { app.suppressNextLock = true; scan.launch(scanOptions("Scan the shared item")) }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Outlined.QrCodeScanner, null); Spacer(Modifier.padding(4.dp)); Text("Scan their share")
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(pasted, { pasted = it }, Modifier.fillMaxWidth(), label = { Text("Or paste lattice-share:1:…") }, maxLines = 4)
            OutlinedButton(onClick = { open(pasted.trim()) }, enabled = pasted.isNotBlank()) { Text("Open") }
            errorText?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 12.dp)) }
            Spacer(Modifier.height(16.dp))
            Panel {
                Text(
                    "Your key is public: it can only be used to encrypt things for you. Shares use hybrid X25519 + ML-KEM-768, so even a recording of the QR code can't be cracked later by a quantum computer.",
                    Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}
