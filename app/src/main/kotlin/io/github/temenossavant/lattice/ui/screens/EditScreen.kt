package io.github.temenossavant.lattice.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Nfc
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import io.github.temenossavant.lattice.core.card.CardNetwork
import io.github.temenossavant.lattice.core.card.PaymentCards
import io.github.temenossavant.lattice.core.emv.EmvCardData
import io.github.temenossavant.lattice.core.model.BarcodeFormat
import io.github.temenossavant.lattice.core.model.Category
import io.github.temenossavant.lattice.core.model.WalletItem
import io.github.temenossavant.lattice.ui.LocalApp
import io.github.temenossavant.lattice.ui.components.BarcodeView
import io.github.temenossavant.lattice.ui.components.CardColors
import io.github.temenossavant.lattice.ui.components.CardFace
import io.github.temenossavant.lattice.ui.components.SectionLabel
import io.github.temenossavant.lattice.ui.components.WalletTopBar
import io.github.temenossavant.lattice.ui.components.barcodeFormatFromZxing
import io.github.temenossavant.lattice.ui.components.singular
import kotlinx.coroutines.launch
import androidx.activity.compose.rememberLauncherForActivityResult
import java.util.UUID

private data class Field(
    val key: String,
    val label: String,
    val keyboard: KeyboardType = KeyboardType.Text,
    val caps: KeyboardCapitalization = KeyboardCapitalization.Sentences,
    val multiline: Boolean = false,
    val hint: String? = null,
)

private fun fieldsFor(cat: Category): List<Field> = when (cat) {
    Category.PAYMENT -> listOf(
        Field("label", "Name on this phone", hint = "e.g. Everyday debit"),
        Field("number", "Card number", KeyboardType.Number),
        Field("expiry", "Expiry (MM/YY)", KeyboardType.Number),
        Field("cardholder", "Cardholder name", caps = KeyboardCapitalization.Characters),
        Field("issuer", "Bank / issuer", caps = KeyboardCapitalization.Words),
        Field("notes", "Notes", multiline = true),
    )
    Category.LOYALTY -> listOf(
        Field("label", "Store or program", caps = KeyboardCapitalization.Words),
        Field("memberId", "Member number"),
        Field("barcode", "Barcode value", hint = "Scan it or type the digits under the bars"),
        Field("memberName", "Member name", caps = KeyboardCapitalization.Words),
        Field("balance", "Points / balance"),
        Field("notes", "Notes", multiline = true),
    )
    Category.PASS -> listOf(
        Field("label", "Event or pass", caps = KeyboardCapitalization.Words),
        Field("issuer", "Issuer / venue", caps = KeyboardCapitalization.Words),
        Field("barcode", "Barcode / QR value"),
        Field("holder", "Name on the pass", caps = KeyboardCapitalization.Words),
        Field("seat", "Seat / zone / gate"),
        Field("from", "Valid from", hint = "e.g. 2026-12-24 19:30"),
        Field("until", "Valid until"),
        Field("notes", "Notes", multiline = true),
    )
    Category.ID -> listOf(
        Field("label", "Label", hint = "e.g. Driver's licence", caps = KeyboardCapitalization.Words),
        Field("docType", "Document type", caps = KeyboardCapitalization.Words),
        Field("fullName", "Full name", caps = KeyboardCapitalization.Words),
        Field("docNumber", "Document number", caps = KeyboardCapitalization.Characters),
        Field("issuer", "Issued by", caps = KeyboardCapitalization.Words),
        Field("dob", "Date of birth"),
        Field("issued", "Issue date"),
        Field("expires", "Expiry date"),
        Field("notes", "Notes", multiline = true),
    )
    Category.CRYPTO -> listOf(
        Field("label", "Label", hint = "e.g. Cold storage"),
        Field("chain", "Network", caps = KeyboardCapitalization.Words, hint = "Bitcoin, Lightning, Monero…"),
        Field("address", "Receive address", caps = KeyboardCapitalization.None),
        Field("notes", "Notes", multiline = true),
    )
}

private fun toValues(item: WalletItem): Map<String, String> = when (item) {
    is WalletItem.PaymentCard -> mapOf(
        "label" to item.label, "number" to PaymentCards.format(item.number),
        "expiry" to PaymentCards.formatExpiry(item.expiryMonth, item.expiryYear),
        "cardholder" to item.cardholder, "issuer" to item.issuer, "notes" to item.notes,
    )
    is WalletItem.LoyaltyCard -> mapOf(
        "label" to item.label, "memberId" to item.memberId, "barcode" to item.barcodeValue,
        "memberName" to item.memberName, "balance" to item.balance, "notes" to item.notes,
    )
    is WalletItem.Pass -> mapOf(
        "label" to item.label, "issuer" to item.issuer, "barcode" to item.barcodeValue, "holder" to item.holderName,
        "seat" to item.seat, "from" to item.validFrom, "until" to item.validUntil, "notes" to item.notes,
    )
    is WalletItem.IdDocument -> mapOf(
        "label" to item.label, "docType" to item.documentType, "fullName" to item.fullName, "docNumber" to item.documentNumber,
        "issuer" to item.issuer, "dob" to item.dateOfBirth, "issued" to item.issueDate, "expires" to item.expiryDate, "notes" to item.notes,
    )
    is WalletItem.CryptoAddress -> mapOf("label" to item.label, "chain" to item.chain, "address" to item.address, "notes" to item.notes)
}

private fun parseExpiry(s: String): Pair<Int, Int>? {
    val d = s.filter(Char::isDigit)
    if (d.length != 4 && d.length != 6) return null
    val m = d.substring(0, 2).toInt()
    val y = if (d.length == 4) 2000 + d.substring(2).toInt() else d.substring(2).toInt()
    return if (m in 1..12) m to y else null
}

private fun build(
    cat: Category, id: String, v: Map<String, String>, color: Long, format: BarcodeFormat?, favorite: Boolean,
): WalletItem {
    fun f(k: String) = v[k].orEmpty().trim()
    val now = System.currentTimeMillis()
    return when (cat) {
        Category.PAYMENT -> {
            val exp = parseExpiry(f("expiry"))
            val number = f("number").filter(Char::isDigit)
            WalletItem.PaymentCard(
                id, f("label").ifBlank { f("issuer").ifBlank { CardNetwork.detect(number).display } },
                f("cardholder"), number, exp?.first, exp?.second, f("issuer"), color, f("notes"), favorite, now,
            )
        }
        Category.LOYALTY -> WalletItem.LoyaltyCard(
            id, f("label").ifBlank { "Loyalty card" }, f("memberName"), f("memberId"), f("barcode"), format, f("balance"),
            color, f("notes"), favorite, now,
        )
        Category.PASS -> WalletItem.Pass(
            id, f("label").ifBlank { "Pass" }, f("issuer"), f("holder"), f("from"), f("until"), f("seat"), f("barcode"), format,
            color, f("notes"), favorite, now,
        )
        Category.ID -> WalletItem.IdDocument(
            id, f("label").ifBlank { f("docType").ifBlank { "Document" } }, f("docType"), f("fullName"), f("docNumber"),
            f("issuer"), f("dob"), f("issued"), f("expires"), color, f("notes"), favorite, now,
        )
        Category.CRYPTO -> WalletItem.CryptoAddress(
            id, f("label").ifBlank { f("chain") }, f("chain").ifBlank { "Bitcoin" }, f("address"), color, f("notes"), favorite, now,
        )
    }
}

private fun defaultColor(cat: Category) = when (cat) {
    Category.PAYMENT -> 0xFF1F2A44
    Category.LOYALTY -> 0xFF0F766E
    Category.PASS -> 0xFF7C3AED
    Category.ID -> 0xFF334155
    Category.CRYPTO -> 0xFFB45309
}

@Composable
fun EditScreen(
    existing: WalletItem?,
    category: Category,
    pendingNfc: MutableState<EmvCardData?>,
    onReadCard: () -> Unit,
    onBack: () -> Unit,
    onSaved: (String) -> Unit,
) {
    val app = LocalApp.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val id = remember { existing?.id ?: UUID.randomUUID().toString() }
    val values = remember {
        mutableStateMapOf<String, String>().apply {
            if (existing != null) putAll(toValues(existing)) else if (category == Category.CRYPTO) put("chain", "Bitcoin")
        }
    }
    var color by remember { mutableLongStateOf(existing?.color ?: defaultColor(category)) }
    var format by remember {
        mutableStateOf(
            when (existing) {
                is WalletItem.LoyaltyCard -> existing.barcodeFormat
                is WalletItem.Pass -> existing.barcodeFormat
                else -> if (category == Category.PASS) BarcodeFormat.QR_CODE else BarcodeFormat.CODE_128
            },
        )
    }
    var saving by remember { mutableStateOf(false) }

    // Data that just came in from a contactless card read.
    LaunchedEffect(pendingNfc.value) {
        val d = pendingNfc.value ?: return@LaunchedEffect
        if (category == Category.PAYMENT) {
            values["number"] = PaymentCards.format(d.pan)
            values["expiry"] = PaymentCards.formatExpiry(d.expiryMonth, d.expiryYear)
            d.cardholderName?.let { values["cardholder"] = it }
            if (values["label"].isNullOrBlank()) values["label"] = d.applicationLabel ?: CardNetwork.detect(d.pan).display
        }
        pendingNfc.value = null
    }

    val scanner = rememberLauncherForActivityResult(ScanContract()) { result ->
        val text = result.contents ?: return@rememberLauncherForActivityResult
        if (category == Category.CRYPTO) {
            // Accept "bitcoin:addr?amount=..." URIs.
            values["address"] = text.substringAfter(':', text).substringBefore('?')
        } else {
            values["barcode"] = text
            if (values["memberId"].isNullOrBlank() && category == Category.LOYALTY) values["memberId"] = text
            barcodeFormatFromZxing(result.formatName)?.let { format = it }
        }
    }

    fun launchScan() {
        app.suppressNextLock = true
        scanner.launch(
            ScanOptions()
                .setDesiredBarcodeFormats(ScanOptions.ALL_CODE_TYPES)
                .setPrompt("Line up the barcode inside the frame")
                .setBeepEnabled(false)
                .setOrientationLocked(false),
        )
    }

    val preview = build(category, id, values, color, format, existing?.favorite ?: false)
    val numberDigits = values["number"].orEmpty().filter(Char::isDigit)

    Scaffold(
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground,
        topBar = {
            WalletTopBar(if (existing == null) "New ${category.singular.lowercase()}" else "Edit", onBack) {
                TextButton(enabled = !saving, onClick = {
                    saving = true
                    scope.launch {
                        try {
                            app.vault.upsert(preview)
                            onSaved(id)
                        } catch (e: Exception) {
                            Toast.makeText(context, "Couldn't save: ${e.message}", Toast.LENGTH_LONG).show()
                            saving = false
                        }
                    }
                }) {
                    Icon(Icons.Outlined.Check, null)
                    Spacer(Modifier.size(6.dp))
                    Text("Save")
                }
            }
        },
    ) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 48.dp),
        ) {
            CardFace(preview, Modifier.padding(vertical = 8.dp))

            if (category == Category.PAYMENT) {
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = onReadCard, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Outlined.Nfc, null)
                    Spacer(Modifier.size(8.dp))
                    Text("Fill in by tapping the card on your phone")
                }
            }
            if (category == Category.LOYALTY || category == Category.PASS || category == Category.CRYPTO) {
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { launchScan() }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Outlined.QrCodeScanner, null)
                    Spacer(Modifier.size(8.dp))
                    Text(if (category == Category.CRYPTO) "Scan address QR" else "Scan barcode")
                }
            }

            SectionLabel("Details")
            fieldsFor(category).forEach { fld ->
                val err = when {
                    fld.key == "number" && numberDigits.length >= 12 && !PaymentCards.luhnValid(numberDigits) ->
                        "This number fails the card checksum. Double-check it."
                    fld.key == "expiry" && values["expiry"].orEmpty().isNotBlank() && parseExpiry(values["expiry"].orEmpty()) == null ->
                        "Use MM/YY"
                    else -> null
                }
                OutlinedTextField(
                    value = values[fld.key].orEmpty(),
                    onValueChange = { values[fld.key] = it },
                    label = { Text(fld.label) },
                    placeholder = fld.hint?.let { h -> { Text(h) } },
                    singleLine = !fld.multiline,
                    minLines = if (fld.multiline) 3 else 1,
                    isError = err != null,
                    supportingText = err?.let { e -> { Text(e) } },
                    keyboardOptions = KeyboardOptions(capitalization = fld.caps, keyboardType = fld.keyboard, autoCorrectEnabled = false),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                )
            }

            if (category == Category.LOYALTY || category == Category.PASS) {
                SectionLabel("Barcode type")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(BarcodeFormat.entries) { bf ->
                        FilterChip(selected = format == bf, onClick = { format = bf }, label = { Text(bf.name.replace('_', ' ')) })
                    }
                }
                val code = values["barcode"].orEmpty()
                if (code.isNotBlank()) {
                    Spacer(Modifier.height(12.dp))
                    BarcodeView(code, format ?: BarcodeFormat.CODE_128, Modifier.fillMaxWidth())
                }
            }

            SectionLabel("Colour")
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(CardColors) { c ->
                    val selected = c == color
                    Row(
                        Modifier.size(40.dp).clip(CircleShape).background(Color(c))
                            .let { if (selected) it.border(3.dp, MaterialTheme.colorScheme.primary, CircleShape) else it }
                            .clickable { color = c },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) { if (selected) Icon(Icons.Outlined.Check, null, tint = Color.White, modifier = Modifier.size(18.dp)) }
                }
            }
            if (category == Category.PAYMENT) {
                Spacer(Modifier.height(20.dp))
                Text(
                    "There's no field for the 3–4 digit security code on purpose: it only exists to prove you have the physical card, so it shouldn't be stored anywhere.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
