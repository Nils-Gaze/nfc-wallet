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
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.PhotoCamera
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
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.IconButton
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import com.journeyapps.barcodescanner.ScanContract
import io.github.temenossavant.lattice.core.model.photo
import io.github.temenossavant.lattice.core.id.IdKind
import io.github.temenossavant.lattice.core.otp.Totp
import io.github.temenossavant.lattice.core.passwords.PasswordGenerator
import io.github.temenossavant.lattice.ui.components.Photos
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
import io.github.temenossavant.lattice.data.EditDraft

private data class Field(
    val key: String,
    val label: String,
    val keyboard: KeyboardType = KeyboardType.Text,
    val caps: KeyboardCapitalization = KeyboardCapitalization.Sentences,
    val multiline: Boolean = false,
    val hint: String? = null,
)

private fun fieldsFor(cat: Category, kind: IdKind = IdKind.OTHER): List<Field> = when (cat) {
    Category.PAYMENT -> listOf(
        Field("label", "Name on this phone", hint = "e.g. Everyday debit"),
        Field("number", "Card number", KeyboardType.Number),
        Field("expiry", "Expiry (MM/YY)", KeyboardType.Number),
        Field("cvv", "Security code (optional)", KeyboardType.NumberPassword, KeyboardCapitalization.None, hint = "3 or 4 digits on the back"),
        Field("cardholder", "Cardholder name", caps = KeyboardCapitalization.Words),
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
    Category.ID -> buildList {
        add(Field("label", "Label", hint = "e.g. ${kind.label}", caps = KeyboardCapitalization.Words))
        if (kind == IdKind.OTHER) add(Field("docType", "Document type", caps = KeyboardCapitalization.Words, hint = "e.g. Library card, work badge"))
        val specs = listOf(
            Field("fullName", "", caps = KeyboardCapitalization.Words),
            Field("docNumber", "", caps = KeyboardCapitalization.Characters,
                keyboard = if (kind == IdKind.SSN) KeyboardType.Number else KeyboardType.Text),
            Field("issuer", "", caps = KeyboardCapitalization.Words),
            Field("vehicle", "", caps = KeyboardCapitalization.Words, hint = "e.g. 2019 Toyota Corolla"),
            Field("vin", "", caps = KeyboardCapitalization.Characters),
            Field("dob", "", hint = "YYYY-MM-DD"),
            Field("issued", "", hint = "YYYY-MM-DD"),
            Field("expires", "", hint = "YYYY-MM-DD"),
            Field("address", "", caps = KeyboardCapitalization.Words, multiline = true),
        )
        specs.forEach { f -> kind.fieldLabel(f.key)?.let { add(f.copy(label = it)) } }
        add(Field("notes", "Notes", multiline = true))
    }
    Category.LOGIN -> listOf(
        Field("label", "Name", hint = "e.g. Email", caps = KeyboardCapitalization.Words),
        Field("username", "Username or email", KeyboardType.Email, KeyboardCapitalization.None),
        Field("password", "Password", KeyboardType.Password, KeyboardCapitalization.None),
        Field("urls", "Website(s)", KeyboardType.Uri, KeyboardCapitalization.None, hint = "example.com, one per line", multiline = true),
        Field("totp", "2FA secret (optional)", caps = KeyboardCapitalization.None, hint = "Scan the QR or paste the setup key"),
        Field("notes", "Notes", multiline = true),
    )
    Category.NOTE -> listOf(
        Field("label", "Title", caps = KeyboardCapitalization.Sentences),
        Field("text", "Note", multiline = true),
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
        "cardholder" to item.cardholder, "issuer" to item.issuer, "notes" to item.notes, "cvv" to item.securityCode,
    )
    is WalletItem.LoyaltyCard -> mapOf(
        "label" to item.label, "memberId" to item.memberId, "barcode" to item.barcodeValue,
        "memberName" to item.memberName, "balance" to item.balance, "notes" to item.notes, "showPhoto" to if (item.showPhoto) "1" else "",
    )
    is WalletItem.Pass -> mapOf(
        "label" to item.label, "issuer" to item.issuer, "barcode" to item.barcodeValue, "holder" to item.holderName,
        "seat" to item.seat, "from" to item.validFrom, "until" to item.validUntil, "notes" to item.notes, "showPhoto" to if (item.showPhoto) "1" else "",
    )
    is WalletItem.IdDocument -> mapOf(
        "label" to item.label, "docType" to item.documentType, "fullName" to item.fullName, "docNumber" to item.documentNumber,
        "issuer" to item.issuer, "dob" to item.dateOfBirth, "issued" to item.issueDate, "expires" to item.expiryDate, "address" to item.address, "vin" to item.vin, "vehicle" to item.vehicle, "notes" to item.notes, "showPhoto" to if (item.showPhoto) "1" else "",
    )
    is WalletItem.CryptoAddress -> mapOf("label" to item.label, "chain" to item.chain, "address" to item.address, "notes" to item.notes)
    is WalletItem.Login -> mapOf(
        "label" to item.label, "username" to item.username, "password" to item.password,
        "urls" to item.urls.joinToString("\n"), "totp" to item.totp, "notes" to item.notes,
    )
    is WalletItem.Note -> mapOf("label" to item.label, "text" to item.text)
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
    photo: String = "", existing: WalletItem? = null,
): WalletItem {
    fun f(k: String) = v[k].orEmpty().trim()
    val now = System.currentTimeMillis()
    return when (cat) {
        Category.PAYMENT -> {
            val exp = parseExpiry(f("expiry"))
            val number = f("number").filter(Char::isDigit)
            WalletItem.PaymentCard(
                id, f("label").ifBlank { f("issuer").ifBlank { CardNetwork.detect(number).display } },
                f("cardholder"), number, exp?.first, exp?.second, f("issuer"), color, photo, f("notes"), favorite, now,
                securityCode = f("cvv").filter(Char::isDigit).take(4),
            )
        }
        Category.LOYALTY -> WalletItem.LoyaltyCard(
            id, f("label").ifBlank { "Loyalty card" }, f("memberName"), f("memberId"), f("barcode"), format, f("balance"),
            color, photo, f("notes"), favorite, now, showPhoto = v["showPhoto"] == "1",
        )
        Category.PASS -> WalletItem.Pass(
            id, f("label").ifBlank { "Pass" }, f("issuer"), f("holder"), f("from"), f("until"), f("seat"), f("barcode"), format,
            color, photo, f("notes"), favorite, now, showPhoto = v["showPhoto"] == "1",
        )
        Category.ID -> WalletItem.IdDocument(
            id, f("label").ifBlank { f("docType").ifBlank { "Document" } }, f("docType"), f("fullName"), f("docNumber"),
            f("issuer"), f("dob"), f("issued"), f("expires"), color, photo, f("notes"), favorite, now,
            address = f("address"), showPhoto = v["showPhoto"] == "1",
            vin = f("vin").uppercase().filter { it.isLetterOrDigit() }, vehicle = f("vehicle"),
        )
        Category.LOGIN -> {
            val old = existing as? WalletItem.Login
            val pw = v["password"].orEmpty() // passwords are not trimmed: spaces can be part of them
            val history = if (old != null && old.password.isNotEmpty() && old.password != pw) (listOf(old.password) + old.passwordHistory).take(5) else old?.passwordHistory.orEmpty()
            val urls = f("urls").split('\n', ',').map { it.trim() }.filter { it.isNotEmpty() }
                .map { if ("://" in it) it else "https://$it" }
            WalletItem.Login(
                id, f("label").ifBlank { urls.firstOrNull()?.let { io.github.temenossavant.lattice.core.autofill.LoginMatcher.registrableDomain(it) } ?: f("username").ifBlank { "Login" } },
                f("username"), pw, urls, f("totp"), color, f("notes"), favorite, now, history,
            )
        }
        Category.NOTE -> WalletItem.Note(id, f("label").ifBlank { f("text").lineSequence().firstOrNull()?.take(40) ?: "Note" }, v["text"].orEmpty(), color, "", favorite, now)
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
    Category.LOGIN -> 0xFF2F5BFF
    Category.NOTE -> 0xFF475569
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
    // Pick up where you left off if the app was closed, locked, or you went to the NFC screen.
    val draft = remember { app.editDraft?.takeIf { it.matches(existing?.id, category, app.vault.isDecoy) } }
    val id = remember { draft?.id ?: existing?.id ?: UUID.randomUUID().toString() }
    val values = remember {
        mutableStateMapOf<String, String>().apply {
            when {
                draft != null -> putAll(draft.values)
                existing != null -> putAll(toValues(existing))
                category == Category.CRYPTO -> put("chain", "Bitcoin")
            }
        }
    }
    val idKind = IdKind.of(values["docType"].orEmpty())
    // Fields filled from a scan ("barcode" or "photo"), marked for checking until the user edits them.
    val scannedFrom = remember { androidx.compose.runtime.mutableStateMapOf<String, String>() }
    // How many scans have filled this form, so the camera button can offer the other side.
    var scansDone by remember { mutableStateOf(0) }
    var color by remember { mutableLongStateOf(draft?.color ?: existing?.color ?: defaultColor(category)) }
    var format by remember {
        mutableStateOf(
            if (draft != null) draft.format else when (existing) {
                is WalletItem.LoyaltyCard -> existing.barcodeFormat
                is WalletItem.Pass -> existing.barcodeFormat
                else -> if (category == Category.PASS) BarcodeFormat.QR_CODE else BarcodeFormat.CODE_128
            },
        )
    }
    var saving by remember { mutableStateOf(false) }
    var photo by remember { mutableStateOf(draft?.photo ?: existing?.photo.orEmpty()) }
    var finished by remember { mutableStateOf(false) }
    val leavingForNfc = remember { mutableStateOf(false) }
    fun saveDraft() {
        if (!finished) app.editDraft = EditDraft(existing?.id, category, id, values.toMap(), color, photo, format, decoy = app.vault.isDecoy)
    }
    // Keep the draft whenever the app goes to the background (auto-lock follows) or this
    // screen is replaced by the NFC reader; drop it when you leave with Back or Save.
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    androidx.compose.runtime.DisposableEffect(lifecycle) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e -> if (e == androidx.lifecycle.Lifecycle.Event.ON_STOP) saveDraft() }
        lifecycle.addObserver(obs)
        onDispose {
            lifecycle.removeObserver(obs)
            val inBackground = !lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)
            if (finished) app.editDraft = null else if (inBackground || leavingForNfc.value) saveDraft() else app.editDraft = null
        }
    }
    var scanTarget by remember { mutableStateOf("barcode") }
    var showGenerator by remember { mutableStateOf(false) }
    var showPassword by remember { mutableStateOf(false) }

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

    /**
     * Merges a scan into the form, so you can scan the front and then the back. A field is filled
     * when it's empty; a value from an earlier photo is replaced only by a barcode (which is exact);
     * anything you typed or corrected yourself is never touched.
     */
    fun applyScanned(id: io.github.temenossavant.lattice.core.id.ScannedId, message: String, source: String) {
        var filled = 0
        fun put(k: String, v: String) {
            if (v.isBlank()) return
            val cur = values[k].orEmpty()
            val prev = scannedFrom[k]
            val replace = cur.isBlank() || (prev == "photo" && source == "barcode")
            if (!replace || cur == v) return
            values[k] = v
            scannedFrom[k] = source
            filled++
        }
        // Keep the type the user picked; only fill it in if they hadn't chosen one.
        if (IdKind.of(values["docType"].orEmpty()) == IdKind.OTHER && values["docType"].isNullOrBlank()) put("docType", id.documentType)
        put("vin", id.vin)
        put("vehicle", id.vehicle)
        put("fullName", id.fullName)
        put("docNumber", id.documentNumber)
        put("issuer", id.issuer)
        put("dob", id.dateOfBirth)
        put("issued", id.issueDate)
        put("expires", id.expiryDate)
        put("address", id.address)
        if (values["label"].isNullOrBlank() && id.documentType.isNotBlank()) values["label"] = id.documentType
        val notes = values["notes"].orEmpty()
        val extra = id.extras.filter { it !in notes }
        if (extra.isNotEmpty()) values["notes"] = (listOf(notes).filter { it.isNotBlank() } + extra).joinToString("\n")
        scansDone++
        val text = when {
            filled == 0 && scansDone > 1 -> "Nothing new on that side. Fields you'd already filled were kept."
            scansDone > 1 -> "Added $filled more field(s). $message"
            else -> message
        }
        Toast.makeText(context, text, Toast.LENGTH_LONG).show()
    }

    // Reading an ID from a photo (offline OCR).
    var ocrBusy by remember { mutableStateOf(false) }
    var showIdCamera by remember { mutableStateOf(false) }
    val ocrFile = remember { java.io.File(context.cacheDir, "ocr/id.jpg") }
    fun runOcrOn(source: suspend () -> android.graphics.Bitmap?) {
        ocrBusy = true
        scope.launch {
            try {
                val bmp = source()?.let { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { io.github.temenossavant.lattice.ocr.IdOcr.prepare(it) } }
                    ?: error("Couldn't open the photo")
                val texts = io.github.temenossavant.lattice.ocr.IdOcr.readAll(context, bmp, passport = idKind == IdKind.PASSPORT || idKind == IdKind.OTHER)
                val id = io.github.temenossavant.lattice.core.id.IdText.parseBest(texts, idKind.takeIf { it != IdKind.OTHER })
                if (id == null) {
                    Toast.makeText(context, "Couldn't find ID details in that photo. Try again flat, close up and in good light.", Toast.LENGTH_LONG).show()
                } else {
                    applyScanned(id, "Filled from the photo. Text reading isn't perfect, so check every field before saving.", "photo")
                }
            } catch (e: Exception) {
                io.github.temenossavant.lattice.data.CrashLog.record("reading ID photo", e)
                Toast.makeText(context, "Couldn't read the photo: ${e.message}", Toast.LENGTH_LONG).show()
            } finally {
                ocrBusy = false
                ocrFile.delete()
            }
        }
    }
    fun runOcr(uri: android.net.Uri) = runOcrOn {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { io.github.temenossavant.lattice.ocr.IdOcr.load(context, uri) }
    }
    val takeIdPhoto = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if (ok) runOcr(android.net.Uri.fromFile(ocrFile)) else ocrFile.delete()
    }
    val pickIdPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) runOcr(uri) }

    // The app declares the CAMERA permission (for the barcode scanner), so Android requires it to be
    // granted before we can ask the camera app for a photo too.
    var afterCameraGrant by remember { mutableStateOf<(() -> Unit)?>(null) }
    val cameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val next = afterCameraGrant
        afterCameraGrant = null
        if (granted) next?.invoke() else Toast.makeText(context, "Allow camera access to take a photo", Toast.LENGTH_LONG).show()
    }
    fun withCamera(action: () -> Unit) {
        if (androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.CAMERA) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            action()
        } else {
            afterCameraGrant = action
            app.suppressNextLock = true
            cameraPermission.launch(android.Manifest.permission.CAMERA)
        }
    }
    fun launchIdPhoto() = withCamera { showIdCamera = true }

    val scanner = rememberLauncherForActivityResult(ScanContract()) { result ->
        val text = result.contents ?: return@rememberLauncherForActivityResult
        if (scanTarget == "id") {
            val id = io.github.temenossavant.lattice.core.id.Aamva.parse(text)
            if (id == null) {
                Toast.makeText(context, "That isn't a driver's licence or ID barcode. Try the big barcode on the back.", Toast.LENGTH_LONG).show()
            } else {
                applyScanned(id, "Filled from the barcode. Check the details, then save.", "barcode")
            }
        } else if (scanTarget == "vehicle") {
            val id = io.github.temenossavant.lattice.core.id.VehicleBarcode.parse(text, insurance = idKind == IdKind.INSURANCE)
            if (id == null) {
                Toast.makeText(context, "Couldn't find card details in that code. Try taking a photo of the card instead.", Toast.LENGTH_LONG).show()
            } else {
                applyScanned(id, "Filled from the code on the card. Check the details, then save.", "barcode")
            }
        } else if (scanTarget == "totp") {
            if (Totp.parse(text) != null) {
                values["totp"] = text
                Totp.parse(text)?.let { spec ->
                    if (values["label"].isNullOrBlank() && spec.issuer.isNotBlank()) values["label"] = spec.issuer
                    if (values["username"].isNullOrBlank() && spec.account.isNotBlank()) values["username"] = spec.account
                }
            } else {
                Toast.makeText(context, "That QR isn't a 2FA setup code", Toast.LENGTH_LONG).show()
            }
        } else if (category == Category.CRYPTO) {
            // Accept "bitcoin:addr?amount=..." URIs.
            values["address"] = text.substringAfter(':', text).substringBefore('?')
        } else {
            values["barcode"] = text
            if (values["memberId"].isNullOrBlank() && category == Category.LOYALTY) values["memberId"] = text
            barcodeFormatFromZxing(result.formatName)?.let { format = it }
        }
    }

    val photoBitmapLoaded: (android.graphics.Bitmap?) -> Unit = { bmp ->
        if (bmp != null) {
            photo = Photos.encode(bmp)
            color = Photos.dominantColor(bmp)
        }
    }
    val takePhoto = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { photoBitmapLoaded(it) }
    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) photoBitmapLoaded(
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it) }
            }.getOrNull(),
        )
    }

    fun launchScan(target: String = "barcode") {
        scanTarget = target
        app.suppressNextLock = true
        scanner.launch(
            ScanOptions()
                .setDesiredBarcodeFormats(if (target == "id") listOf(ScanOptions.PDF_417) else ScanOptions.ALL_CODE_TYPES)
                .setPrompt(
                    when (target) {
                        "id" -> "Line up the big barcode on the back of the licence"
                        "vehicle" -> "Line up the QR code or barcode on the card"
                        else -> "Line up the barcode inside the frame"
                    },
                )
                .setBeepEnabled(false)
                .setOrientationLocked(false),
        )
    }

    val preview = build(category, id, values, color, format, existing?.favorite ?: false, photo, existing)
    val numberDigits = values["number"].orEmpty().filter(Char::isDigit)

    if (showIdCamera) {
        io.github.temenossavant.lattice.ocr.IdCameraDialog(
            passport = idKind == IdKind.PASSPORT,
            onCaptured = { bmp -> showIdCamera = false; runOcrOn { bmp } },
            onDismiss = { showIdCamera = false },
        )
    }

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
                            finished = true
                            app.editDraft = null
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
                OutlinedButton(onClick = { leavingForNfc.value = true; onReadCard() }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Outlined.Nfc, null)
                    Spacer(Modifier.size(8.dp))
                    Text("Fill in by tapping the card on your phone")
                }
            }
            if (category == Category.ID) {
                SectionLabel("Type")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(IdKind.entries) { k ->
                        FilterChip(
                            selected = idKind == k,
                            onClick = {
                                val oldLabel = idKind.label
                                values["docType"] = if (k == IdKind.OTHER) "" else k.label
                                if (values["label"].isNullOrBlank() || values["label"] == oldLabel) values["label"] = if (k == IdKind.OTHER) "" else k.label
                            },
                            label = { Text(k.label) },
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                if (idKind in setOf(IdKind.LICENCE, IdKind.ID_CARD, IdKind.OTHER)) OutlinedButton(onClick = { launchScan("id") }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Outlined.QrCodeScanner, null)
                    Spacer(Modifier.size(8.dp))
                    Text("Fill in by scanning the licence barcode")
                }
                if (idKind == IdKind.INSURANCE || idKind == IdKind.REGISTRATION) OutlinedButton(onClick = { launchScan("vehicle") }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Outlined.QrCodeScanner, null)
                    Spacer(Modifier.size(8.dp))
                    Text("Fill in from the card's QR code or barcode")
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(enabled = !ocrBusy, onClick = { launchIdPhoto() }, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Outlined.PhotoCamera, null)
                        Spacer(Modifier.size(8.dp))
                        Text(if (scansDone > 0) "Scan other side" else "Scan with camera")
                    }
                    OutlinedButton(enabled = !ocrBusy, onClick = {
                        app.suppressNextLock = true
                        pickIdPhoto.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Outlined.Image, null)
                        Spacer(Modifier.size(8.dp))
                        Text("From gallery")
                    }
                }
                if (ocrBusy) {
                    Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.material3.CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.size(10.dp))
                        Text("Reading the photo…", style = MaterialTheme.typography.bodySmall)
                    }
                }
                Text(
                    "Driver's licences and state IDs (US/Canada): scan the barcode on the back for exact details. Many insurance cards and registrations have a QR code or barcode too. Otherwise, take a photo and the text is read for you. You can scan both sides: the second scan only fills fields that are still empty, and never changes what you've typed. Best results: card flat on a dark surface, filling the photo, no glare. Everything happens on your phone; nothing is sent anywhere.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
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
            fieldsFor(category, idKind).forEach { fld ->
                val err = when {
                    fld.key == "number" && numberDigits.length >= 12 && !PaymentCards.luhnValid(numberDigits) ->
                        "This number fails the card checksum. Double-check it."
                    fld.key == "expiry" && values["expiry"].orEmpty().isNotBlank() && parseExpiry(values["expiry"].orEmpty()) == null ->
                        "Use MM/YY"
                    fld.key == "totp" && values["totp"].orEmpty().isNotBlank() && Totp.parse(values["totp"].orEmpty()) == null ->
                        "That isn't a valid 2FA secret"
                    else -> null
                }
                OutlinedTextField(
                    value = values[fld.key].orEmpty(),
                    onValueChange = { values[fld.key] = if (fld.key == "cvv") it.filter(Char::isDigit).take(4) else it; scannedFrom.remove(fld.key) },
                    visualTransformation = if ((fld.key == "password" || fld.key == "cvv") && !showPassword) PasswordVisualTransformation() else VisualTransformation.None,
                    trailingIcon = when (fld.key) {
                        "cvv" -> ({
                            IconButton(onClick = { showPassword = !showPassword }) {
                                Icon(if (showPassword) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, "Show security code")
                            }
                        })
                        "password" -> ({
                            Row {
                                IconButton(onClick = { showPassword = !showPassword }) {
                                    Icon(if (showPassword) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, "Show password")
                                }
                                IconButton(onClick = { showGenerator = true }) { Icon(Icons.Outlined.AutoAwesome, "Generate a password") }
                            }
                        })
                        "totp" -> ({ IconButton(onClick = { launchScan("totp") }) { Icon(Icons.Outlined.QrCodeScanner, "Scan 2FA QR code") } })
                        else -> null
                    },
                    label = { Text(fld.label) },
                    placeholder = fld.hint?.let { h -> { Text(h) } },
                    singleLine = !fld.multiline,
                    minLines = if (fld.multiline) 3 else 1,
                    isError = err != null,
                    supportingText = when {
                        err != null -> { { Text(err) } }
                        fld.key in scannedFrom -> { { Text("Filled from scan. Check it.", color = MaterialTheme.colorScheme.primary) } }
                        else -> null
                    },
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

            if (category == Category.LOGIN && values["password"].orEmpty().isNotEmpty()) {
                val st = PasswordGenerator.strength(values["password"].orEmpty())
                Text("Password strength: ${st.label}", style = MaterialTheme.typography.bodySmall,
                    color = if (st == PasswordGenerator.Strength.WEAK) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
            }

            if (category in setOf(Category.PAYMENT, Category.LOYALTY, Category.PASS, Category.ID)) {
                SectionLabel("Card photo")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { withCamera { app.suppressNextLock = true; takePhoto.launch(null) } }) { Text("Take photo") }
                    OutlinedButton(onClick = {
                        app.suppressNextLock = true
                        pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }) { Text("Choose") }
                    if (photo.isNotEmpty()) TextButton(onClick = { photo = "" }) { Text("Remove") }
                }
                if (photo.isNotEmpty() && category != Category.PAYMENT) {
                    Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Show photo on the card", style = MaterialTheme.typography.bodyLarge)
                            Text("Off: the photo is saved and shown only when you open this item.",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        androidx.compose.material3.Switch(
                            checked = values["showPhoto"] == "1",
                            onCheckedChange = { values["showPhoto"] = if (it) "1" else "" },
                        )
                    }
                }
                Text("The card colour is picked from the photo automatically. Photos stay inside the encrypted vault.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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

    if (showGenerator) {
        GeneratorDialog(onDismiss = { showGenerator = false }, onUse = { values["password"] = it; showPassword = true; showGenerator = false })
    }
}

@Composable
private fun GeneratorDialog(onDismiss: () -> Unit, onUse: (String) -> Unit) {
    var length by remember { mutableStateOf(20f) }
    var symbols by remember { mutableStateOf(true) }
    var memorable by remember { mutableStateOf(false) }
    var seed by remember { mutableStateOf(0) }
    val pw = remember(length, symbols, memorable, seed) {
        if (memorable) PasswordGenerator.memorable(4)
        else PasswordGenerator.random(PasswordGenerator.Options(length = length.toInt(), symbols = symbols))
    }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Generate password") },
        text = {
            Column {
                Text(pw, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.fillMaxWidth().clickable { seed++ }.padding(vertical = 8.dp))
                Text("Strength: ${PasswordGenerator.strength(pw).label} · tap to regenerate", style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FilterChip(selected = !memorable, onClick = { memorable = false }, label = { Text("Random") })
                    Spacer(Modifier.size(8.dp))
                    FilterChip(selected = memorable, onClick = { memorable = true }, label = { Text("Memorable") })
                }
                if (!memorable) {
                    Text("Length: ${length.toInt()}")
                    androidx.compose.material3.Slider(value = length, onValueChange = { length = it }, valueRange = 12f..64f)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.material3.Checkbox(checked = symbols, onCheckedChange = { symbols = it })
                        Text("Symbols (!@#…)")
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onUse(pw) }) { Text("Use it") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
