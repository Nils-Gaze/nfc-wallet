package io.github.temenossavant.lattice.ui.screens

import android.nfc.NdefMessage
import android.nfc.NdefRecord
import android.nfc.NfcAdapter
import android.nfc.tech.Ndef
import android.nfc.tech.NdefFormatable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Nfc
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.temenossavant.lattice.MainActivity
import io.github.temenossavant.lattice.core.model.WalletItem
import io.github.temenossavant.lattice.ui.components.WalletTopBar

/** Writes a loyalty number / ticket code to a blank NFC sticker as a plain text record. */
@Composable
fun NfcWriteScreen(item: WalletItem, onBack: () -> Unit) {
    val activity = LocalContext.current as MainActivity
    val value = when (item) {
        is WalletItem.LoyaltyCard -> item.memberId.ifBlank { item.barcodeValue }
        is WalletItem.Pass -> item.barcodeValue
        else -> ""
    }
    var status by remember { mutableStateOf<String?>(null) }
    var ok by remember { mutableStateOf(false) }

    LifecycleResumeEffect(value) {
        val adapter = NfcAdapter.getDefaultAdapter(activity)
        if (adapter == null || !adapter.isEnabled) {
            status = if (adapter == null) "This phone doesn't have NFC." else "Turn on NFC in Android settings first."
        } else if (value.isNotEmpty()) {
            adapter.enableReaderMode(activity, { tag ->
                val msg = NdefMessage(arrayOf(NdefRecord.createTextRecord("en", value)))
                val result = try {
                    val ndef = Ndef.get(tag)
                    if (ndef != null) {
                        ndef.connect()
                        try {
                            when {
                                !ndef.isWritable -> "This sticker is read-only."
                                ndef.maxSize < msg.byteArrayLength -> "This sticker is too small (${ndef.maxSize} bytes)."
                                else -> { ndef.writeNdefMessage(msg); null }
                            }
                        } finally { runCatching { ndef.close() } }
                    } else {
                        val f = NdefFormatable.get(tag) ?: return@enableReaderMode activity.runOnUiThread { status = "This tag can't store data." }
                        f.connect()
                        try { f.format(msg); null } finally { runCatching { f.close() } }
                    }
                } catch (e: Exception) {
                    "Lost contact with the sticker. Hold it still and try again."
                }
                activity.runOnUiThread {
                    ok = result == null
                    status = result ?: "Done! The sticker now holds \"$value\"."
                }
            }, NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_NFC_B or NfcAdapter.FLAG_READER_NFC_F or NfcAdapter.FLAG_READER_NFC_V, null)
        }
        onPauseOrDispose { runCatching { adapter?.disableReaderMode(activity) } }
    }

    Scaffold(containerColor = Color.Transparent, contentColor = MaterialTheme.colorScheme.onBackground, topBar = { WalletTopBar("Write NFC sticker", onBack) }) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
        ) {
            Icon(Icons.Outlined.Nfc, null, Modifier.size(72.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(20.dp))
            if (value.isEmpty()) {
                Text("This item has no member number or code to write.", textAlign = TextAlign.Center)
            } else {
                Text("Hold a blank NFC sticker or tag to the back of the phone", style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                Spacer(Modifier.height(8.dp))
                Text(
                    "It will store \"$value\" as plain text, for scanners or shortcuts that read NFC. Anyone with an NFC phone can read a sticker, so only do this for codes you'd show openly.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
                )
            }
            status?.let {
                Spacer(Modifier.height(18.dp))
                Text(it, color = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
            }
        }
    }
}
