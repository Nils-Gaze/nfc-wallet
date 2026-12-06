package io.github.temenossavant.lattice.ui.screens

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle
import android.widget.Toast
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Flip
import androidx.compose.material.icons.outlined.Nfc
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.temenossavant.lattice.core.card.CardNetwork
import io.github.temenossavant.lattice.core.card.PaymentCards
import io.github.temenossavant.lattice.core.model.WalletItem
import io.github.temenossavant.lattice.core.model.withMeta
import io.github.temenossavant.lattice.core.model.photo
import io.github.temenossavant.lattice.core.otp.Totp
import io.github.temenossavant.lattice.core.passwords.PasswordGenerator
import io.github.temenossavant.lattice.ui.LocalApp
import io.github.temenossavant.lattice.ui.components.BarcodeView
import io.github.temenossavant.lattice.ui.components.CARD_RATIO
import io.github.temenossavant.lattice.ui.components.CardFace
import io.github.temenossavant.lattice.ui.components.Panel
import io.github.temenossavant.lattice.ui.components.PanelRow
import io.github.temenossavant.lattice.ui.components.SectionLabel
import io.github.temenossavant.lattice.ui.components.Peek
import io.github.temenossavant.lattice.ui.components.tapNotHold
import io.github.temenossavant.lattice.ui.components.shown
import io.github.temenossavant.lattice.ui.components.WalletTopBar
import io.github.temenossavant.lattice.ui.components.barcode
import io.github.temenossavant.lattice.ui.components.singular
import io.github.temenossavant.lattice.ui.theme.LocalWalletStyle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Copies with Android 13's "sensitive" flag so the clipboard preview hides the value, and
 * clears the clipboard after 60 seconds if it still holds what we put there.
 */
fun copySensitive(context: Context, label: String, text: String) {
    val cm = context.getSystemService(ClipboardManager::class.java) ?: return
    val clip = ClipData.newPlainText(label, text)
    clip.description.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
    cm.setPrimaryClip(clip)
    Toast.makeText(context, "$label copied (clears in 1 min)", Toast.LENGTH_SHORT).show()
    Handler(Looper.getMainLooper()).postDelayed({
        runCatching {
            val now = cm.primaryClip
            if (now != null && now.itemCount > 0 && now.getItemAt(0).text?.toString() == text) cm.clearPrimaryClip()
        }
    }, 60_000)
}

private fun fields(item: WalletItem): List<Pair<String, String>> = when (item) {
    is WalletItem.PaymentCard -> listOf(
        "Card number" to PaymentCards.format(item.number),
        "Network" to CardNetwork.detect(item.number).display,
        "Cardholder" to item.cardholder,
        "Expires" to PaymentCards.formatExpiry(item.expiryMonth, item.expiryYear),
        "Security code" to item.securityCode,
        "Issuer" to item.issuer,
    )
    is WalletItem.LoyaltyCard -> listOf("Member" to item.memberName, "Member ID" to item.memberId, "Balance / points" to item.balance)
    is WalletItem.Pass -> listOf(
        "Issuer" to item.issuer, "Holder" to item.holderName, "Seat / zone" to item.seat,
        "Valid from" to item.validFrom, "Valid until" to item.validUntil,
    )
    is WalletItem.IdDocument -> {
        val k = io.github.temenossavant.lattice.core.id.IdKind.of(item.documentType)
        fun l(key: String, fallback: String) = k.fieldLabel(key) ?: fallback
        listOf(
            "Type" to item.documentType, l("fullName", "Name") to item.fullName, l("docNumber", "Number") to item.documentNumber,
            l("issuer", "Issued by") to item.issuer, l("vehicle", "Vehicle") to item.vehicle, l("vin", "VIN") to item.vin,
            l("dob", "Date of birth") to item.dateOfBirth, l("issued", "Issued") to item.issueDate, l("expires", "Expires") to item.expiryDate,
            l("address", "Address") to item.address,
        )
    }
    is WalletItem.CryptoAddress -> listOf("Chain" to item.chain, "Address" to item.address)
    is WalletItem.Login -> emptyList() // shown by LoginPanel
    is WalletItem.Note -> emptyList()
}.filter { it.second.isNotBlank() }

@Composable
fun DetailScreen(
    item: WalletItem,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onShare: () -> Unit,
    onWriteNfc: () -> Unit,
) {
    val app = LocalApp.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val style = LocalWalletStyle.current
    var revealed by remember { mutableStateOf(false) }
    var flipped by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var quickId by remember { mutableStateOf(app.settings.quickItemId) }
    val code = item.barcode()
    val decoy = app.vault.isDecoy

    if (code != null) {
        DisposableEffect(Unit) {
            val window = (context as Activity).window
            val old = window.attributes.screenBrightness
            window.attributes = window.attributes.also { it.screenBrightness = 1f }
            onDispose { window.attributes = window.attributes.also { it.screenBrightness = old } }
        }
    }

    val rotation by animateFloatAsState(if (flipped) 180f else 0f, tween(450), label = "flip")

    Scaffold(
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground,
        topBar = {
            WalletTopBar(item.category.singular, onBack) {
                IconButton(onClick = {
                    scope.launch { runCatching { app.vault.upsert(item.withMeta(favorite = !item.favorite, updatedAt = System.currentTimeMillis())) }.onFailure { io.github.temenossavant.lattice.data.CrashLog.record("favourite", it) } }
                }) {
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
            // Tap the card to flip it over; the back shows your notes.
            Box(
                Modifier.fillMaxWidth()
                    .graphicsLayer { rotationY = rotation; cameraDistance = 14f * density }
                    // A note's text is already shown below, so it has no back to flip to.
                    .let { if (item is WalletItem.Note) it else it.tapNotHold { flipped = !flipped } },
            ) {
                if (rotation <= 90f) {
                    CardFace(item, revealed = revealed)
                } else {
                    Peek {
                        if (item is WalletItem.PaymentCard) CardBack(item, Modifier.graphicsLayer { rotationY = 180f })
                        else Box(Modifier.graphicsLayer { rotationY = 180f }) { io.github.temenossavant.lattice.ui.components.ItemBack(item) }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (item !is WalletItem.Note) this.item { AssistChip(onClick = { flipped = !flipped }, label = { Text("Flip") }, leadingIcon = { Icon(Icons.Outlined.Flip, null, Modifier.size(18.dp)) }) }
                if (item is WalletItem.PaymentCard || item is WalletItem.Login) this.item {
                    AssistChip(
                        onClick = { revealed = !revealed },
                        label = { Text(if (revealed) "Hide" else "Reveal") },
                        leadingIcon = { Icon(if (revealed) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, null, Modifier.size(18.dp)) },
                    )
                }
                if (item is WalletItem.PaymentCard) this.item {
                    AssistChip(onClick = { copySensitive(context, "Card number", item.number) }, label = { Text("Copy number") },
                        leadingIcon = { Icon(Icons.Outlined.ContentCopy, null, Modifier.size(18.dp)) })
                }
                if (!decoy) this.item {
                    AssistChip(onClick = onShare, label = { Text("Share securely") }, leadingIcon = { Icon(Icons.Outlined.Share, null, Modifier.size(18.dp)) })
                }
                if (item is WalletItem.LoyaltyCard || item is WalletItem.Pass) this.item {
                    AssistChip(onClick = onWriteNfc, label = { Text("Write NFC sticker") }, leadingIcon = { Icon(Icons.Outlined.Nfc, null, Modifier.size(18.dp)) })
                }
                if (code != null && !decoy) this.item {
                    val isQuick = quickId == item.id
                    AssistChip(
                        onClick = {
                            app.settings.quickItemId = if (isQuick) null else item.id
                            quickId = app.settings.quickItemId
                            io.github.temenossavant.lattice.quick.QuickAccess.refresh(context)
                            Toast.makeText(context, if (isQuick) "Removed from widget & tile" else "Widget & tile now open this", Toast.LENGTH_SHORT).show()
                        },
                        label = { Text(if (isQuick) "Quick pass ✓" else "Use as quick pass") },
                        leadingIcon = { Icon(Icons.Outlined.Bolt, null, Modifier.size(18.dp)) },
                    )
                }
            }
            if (code != null) {
                SectionLabel(if (item is WalletItem.CryptoAddress) "Receive" else "Show at the counter")
                Peek { BarcodeView(code.first, code.second, Modifier.fillMaxWidth()) }
            }
            if (item !is WalletItem.PaymentCard && item.photo.isNotEmpty()) {
                SectionLabel("Photo")
                val img = remember(item.photo) { io.github.temenossavant.lattice.ui.components.Photos.decode(item.photo) }
                if (img != null) Peek {
                    val hidden = io.github.temenossavant.lattice.ui.components.isHidden()
                    Box(Modifier.fillMaxWidth().clip(style.tileShape), contentAlignment = Alignment.Center) {
                        androidx.compose.foundation.Image(
                            img, "Photo of ${item.label}", Modifier.fillMaxWidth(),
                            contentScale = androidx.compose.ui.layout.ContentScale.FillWidth, alpha = if (hidden) 0f else 1f,
                        )
                        if (hidden) Text("Hold to show", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            if (item is WalletItem.Login) LoginPanel(item, revealed)
            if (item is WalletItem.Note) {
                SectionLabel("Note")
                Panel {
                    Peek { Text(item.text.shown(), Modifier.fillMaxWidth().padding(16.dp), style = MaterialTheme.typography.bodyLarge) }
                    Row(Modifier.fillMaxWidth().padding(end = 8.dp), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { copySensitive(context, "Note", item.text) }) { Text("Copy") }
                    }
                }
            }
            val rows = fields(item)
            if (rows.isNotEmpty()) {
                SectionLabel("Details")
                Panel {
                    rows.forEach { (k, v) ->
                        val display = when {
                            item is WalletItem.PaymentCard && k == "Card number" && !revealed -> PaymentCards.masked(item.number)
                            k == "Security code" && !revealed -> "•".repeat(v.length)
                            else -> v
                        }
                        Peek {
                            PanelRow(title = display.shown(), subtitle = k, trailing = {
                                IconButton(onClick = { copySensitive(context, k, v) }) { Icon(Icons.Outlined.ContentCopy, "Copy $k") }
                            })
                        }
                    }
                }
            }
            if (item.notes.isNotBlank()) {
                SectionLabel("Notes")
                Panel { Peek { Text(item.notes.shown(), Modifier.fillMaxWidth().padding(16.dp), style = MaterialTheme.typography.bodyMedium) } }
            }
            if (item is WalletItem.PaymentCard) {
                Spacer(Modifier.height(18.dp))
                Text(
                    "Stored for reference only. Tap-to-pay isn't available (see Settings › Contactless payments).",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (item is WalletItem.CryptoAddress) {
                Spacer(Modifier.height(18.dp))
                Text("Watch-only: Lattice stores the address, never private keys.", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (style.neon) Spacer(Modifier.height(8.dp))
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
                    if (app.settings.quickItemId == item.id) app.settings.quickItemId = null
                    scope.launch { runCatching { app.vault.delete(item.id) }.onFailure { io.github.temenossavant.lattice.data.CrashLog.record("delete", it) } } // the nav host leaves this screen once the item is gone
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

/** Back of the card: notes and a few key facts, in the card's colour. */
@Composable
internal fun CardBack(item: WalletItem, modifier: Modifier = Modifier) {
    val style = LocalWalletStyle.current
    val base = Color(item.color)
    Column(
        modifier.fillMaxWidth().aspectRatio(CARD_RATIO).clip(style.cardShape)
            .background(lerp(base, Color.Black, 0.55f)).padding(18.dp),
    ) {
        Box(Modifier.fillMaxWidth().height(34.dp).background(Color.Black.copy(alpha = 0.55f))) // magnetic stripe look
        Spacer(Modifier.height(12.dp))
        Text(item.label.shown(), color = Color.White, fontWeight = FontWeight.SemiBold, fontFamily = if (style.neon) FontFamily.Monospace else FontFamily.Default)
        Spacer(Modifier.height(6.dp))
        Text(
            item.notes.shown().ifBlank { "No notes yet. Tap Edit to add some." },
            color = Color.White.copy(alpha = .85f), fontSize = 13.sp, maxLines = 5,
        )
    }
}

@Composable
private fun LoginPanel(item: WalletItem.Login, revealed: Boolean) {
    val context = LocalContext.current
    val uri = LocalUriHandler.current
    var showPw by remember(revealed) { mutableStateOf(revealed) }
    var showHistory by remember { mutableStateOf(false) }
    val totp = remember(item.totp) { Totp.parse(item.totp) }
    if (totp != null) {
        var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
        LaunchedEffect(totp) { while (true) { now = System.currentTimeMillis(); delay(500) } }
        val codeNow = totp.code(now)
        val left = totp.secondsLeft(now)
        SectionLabel("2FA code")
        Panel { Peek {
            Row(
                Modifier.fillMaxWidth().tapNotHold { copySensitive(context, "2FA code", codeNow) }.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    codeNow.chunked(3).joinToString(" ").shown(), Modifier.weight(1f),
                    fontFamily = FontFamily.Monospace, fontSize = 34.sp, fontWeight = FontWeight.Bold,
                    color = if (left <= 5) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                )
                Box(contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(progress = { left / totp.period.toFloat() }, modifier = Modifier.size(40.dp))
                    Text("$left", style = MaterialTheme.typography.labelMedium)
                }
            }
            } // Peek
            Text("Tap the code to copy it", Modifier.padding(start = 16.dp, bottom = 10.dp), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (item.username.isNotBlank() || item.password.isNotBlank()) {
        SectionLabel("Sign-in")
        Panel {
            if (item.username.isNotBlank()) Peek {
                PanelRow(item.username.shown(), "Username", trailing = {
                    IconButton(onClick = { copySensitive(context, "Username", item.username) }) { Icon(Icons.Outlined.ContentCopy, "Copy username") }
                })
            }
            if (item.password.isNotBlank()) {
                val strength = PasswordGenerator.strength(item.password)
                Peek { PanelRow(
                    (if (showPw) item.password else "•".repeat(12)).shown(),
                    "Password · ${strength.label}",
                    trailing = {
                        Row {
                            IconButton(onClick = { showPw = !showPw }) {
                                Icon(if (showPw) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, if (showPw) "Hide password" else "Show password")
                            }
                            IconButton(onClick = { copySensitive(context, "Password", item.password) }) { Icon(Icons.Outlined.ContentCopy, "Copy password") }
                        }
                    },
                ) }
            }
            item.urls.forEach { u ->
                Peek {
                    PanelRow(u.shown(), "Website", trailing = {
                        if (u.startsWith("http")) IconButton(onClick = { runCatching { uri.openUri(u) } }) { Icon(Icons.AutoMirrored.Outlined.OpenInNew, "Open site") }
                    })
                }
            }
        }
    }
    if (item.passwordHistory.isNotEmpty()) {
        TextButton(onClick = { showHistory = !showHistory }) { Text(if (showHistory) "Hide old passwords" else "Show ${item.passwordHistory.size} old password(s)") }
        if (showHistory) Panel {
            item.passwordHistory.forEach { old ->
                Peek {
                    PanelRow(old.shown(), null, trailing = {
                        IconButton(onClick = { copySensitive(context, "Old password", old) }) { Icon(Icons.Outlined.ContentCopy, "Copy") }
                    })
                }
            }
        }
    }
}
