package io.github.temenossavant.lattice.ui.screens

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.PersistableBundle
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import io.github.temenossavant.lattice.core.card.CardNetwork
import io.github.temenossavant.lattice.core.card.PaymentCards
import io.github.temenossavant.lattice.core.model.WalletItem
import io.github.temenossavant.lattice.ui.LocalApp
import io.github.temenossavant.lattice.ui.components.BarcodeView
import io.github.temenossavant.lattice.ui.components.CardFace
import io.github.temenossavant.lattice.ui.components.Panel
import io.github.temenossavant.lattice.ui.components.PanelRow
import io.github.temenossavant.lattice.ui.components.SectionLabel
import io.github.temenossavant.lattice.ui.components.WalletTopBar
import io.github.temenossavant.lattice.ui.components.barcode
import io.github.temenossavant.lattice.ui.components.singular
import kotlinx.coroutines.launch

/** Copies with Android 13's "sensitive" flag so the clipboard preview hides the value. */
fun copySensitive(context: Context, label: String, text: String) {
    val cm = context.getSystemService(ClipboardManager::class.java) ?: return
    val clip = ClipData.newPlainText(label, text)
    clip.description.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
    cm.setPrimaryClip(clip)
    Toast.makeText(context, "$label copied", Toast.LENGTH_SHORT).show()
}

private fun fields(item: WalletItem): List<Pair<String, String>> = when (item) {
    is WalletItem.PaymentCard -> listOf(
        "Card number" to PaymentCards.format(item.number),
        "Network" to CardNetwork.detect(item.number).display,
        "Cardholder" to item.cardholder,
        "Expires" to PaymentCards.formatExpiry(item.expiryMonth, item.expiryYear),
        "Issuer" to item.issuer,
    )
    is WalletItem.LoyaltyCard -> listOf(
        "Member" to item.memberName, "Member ID" to item.memberId, "Balance / points" to item.balance,
    )
    is WalletItem.Pass -> listOf(
        "Issuer" to item.issuer, "Holder" to item.holderName, "Seat / zone" to item.seat,
        "Valid from" to item.validFrom, "Valid until" to item.validUntil,
    )
    is WalletItem.IdDocument -> listOf(
        "Type" to item.documentType, "Name" to item.fullName, "Number" to item.documentNumber,
        "Issued by" to item.issuer, "Date of birth" to item.dateOfBirth, "Issued" to item.issueDate, "Expires" to item.expiryDate,
    )
    is WalletItem.CryptoAddress -> listOf("Chain" to item.chain, "Address" to item.address)
}.filter { it.second.isNotBlank() }

@Composable
fun DetailScreen(item: WalletItem, onBack: () -> Unit, onEdit: () -> Unit) {
    val app = LocalApp.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var revealed by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val code = item.barcode()

    // Full brightness while a barcode is on screen, so scanners read it first time.
    if (code != null) {
        DisposableEffect(Unit) {
            val window = (context as Activity).window
            val old = window.attributes.screenBrightness
            window.attributes = window.attributes.also { it.screenBrightness = 1f }
            onDispose { window.attributes = window.attributes.also { it.screenBrightness = old } }
        }
    }

    fun toggleFavorite() = scope.launch {
        val now = System.currentTimeMillis()
        app.vault.upsert(
            when (item) {
                is WalletItem.PaymentCard -> item.copy(favorite = !item.favorite, updatedAt = now)
                is WalletItem.LoyaltyCard -> item.copy(favorite = !item.favorite, updatedAt = now)
                is WalletItem.Pass -> item.copy(favorite = !item.favorite, updatedAt = now)
                is WalletItem.IdDocument -> item.copy(favorite = !item.favorite, updatedAt = now)
                is WalletItem.CryptoAddress -> item.copy(favorite = !item.favorite, updatedAt = now)
            },
        )
    }

    Scaffold(
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground,
        topBar = {
            WalletTopBar(item.category.singular, onBack) {
                IconButton(onClick = { toggleFavorite() }) {
                    Icon(if (item.favorite) Icons.Filled.Star else Icons.Outlined.StarBorder, if (item.favorite) "Remove from quick access" else "Add to quick access")
                }
                IconButton(onClick = onEdit) { Icon(Icons.Outlined.Edit, "Edit") }
                IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Outlined.Delete, "Delete") }
            }
        },
    ) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 40.dp),
        ) {
            Spacer(Modifier.height(8.dp))
            CardFace(item, Modifier.clickable(enabled = item is WalletItem.PaymentCard) { revealed = !revealed }, revealed = revealed)
            if (item is WalletItem.PaymentCard) {
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FilledTonalButton(onClick = { revealed = !revealed }) {
                        Icon(if (revealed) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, null, Modifier.size(18.dp))
                        Spacer(Modifier.size(8.dp))
                        Text(if (revealed) "Hide number" else "Show number")
                    }
                    FilledTonalButton(onClick = { copySensitive(context, "Card number", item.number.filter(Char::isDigit)) }) {
                        Icon(Icons.Outlined.ContentCopy, null, Modifier.size(18.dp))
                        Spacer(Modifier.size(8.dp))
                        Text("Copy")
                    }
                }
            }
            if (code != null) {
                SectionLabel(if (item is WalletItem.CryptoAddress) "Receive" else "Show at the counter")
                BarcodeView(code.first, code.second, Modifier.fillMaxWidth())
            }
            val rows = fields(item)
            if (rows.isNotEmpty()) {
                SectionLabel("Details")
                Panel {
                    rows.forEach { (k, v) ->
                        val shown = if (item is WalletItem.PaymentCard && k == "Card number" && !revealed) PaymentCards.masked(item.number) else v
                        PanelRow(title = shown, subtitle = k, trailing = {
                            IconButton(onClick = { copySensitive(context, k, v) }) { Icon(Icons.Outlined.ContentCopy, "Copy $k") }
                        })
                    }
                }
            }
            if (item.notes.isNotBlank()) {
                SectionLabel("Notes")
                Panel { Text(item.notes, Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium) }
            }
            if (item is WalletItem.PaymentCard) {
                Spacer(Modifier.height(18.dp))
                Text(
                    "Stored for reference only. Tap-to-pay isn't available yet (see Settings › Contactless payments). " +
                        "The security code is never stored.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (item is WalletItem.CryptoAddress) {
                Spacer(Modifier.height(18.dp))
                Text("Watch-only: Lattice stores the address, never private keys.", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, fontFamily = FontFamily.Default)
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete \"${item.label}\"?") },
            text = { Text("It will be removed from the vault. This can't be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    scope.launch { app.vault.delete(item.id) } // the nav host leaves this screen once the item is gone
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}
