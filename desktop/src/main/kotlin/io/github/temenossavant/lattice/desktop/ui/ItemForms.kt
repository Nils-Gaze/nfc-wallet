package io.github.temenossavant.lattice.desktop.ui

import io.github.temenossavant.lattice.core.model.BarcodeFormat
import io.github.temenossavant.lattice.core.model.Category
import io.github.temenossavant.lattice.core.model.WalletItem
import java.util.UUID

/** One editable field of an item. */
data class FieldSpec(
    val key: String,
    val label: String,
    val secret: Boolean = false,
    val multiline: Boolean = false,
    val mono: Boolean = false,
    val hint: String = "",
)

private val notes = FieldSpec("notes", "Notes", multiline = true)

fun fieldSpecs(cat: Category): List<FieldSpec> = when (cat) {
    Category.PAYMENT -> listOf(
        FieldSpec("label", "Name", hint = "Everyday debit"),
        FieldSpec("cardholder", "Cardholder"),
        FieldSpec("number", "Card number", mono = true, secret = true),
        FieldSpec("expiry", "Expiry", hint = "MM/YY"),
        FieldSpec("securityCode", "Security code (optional)", secret = true, mono = true),
        FieldSpec("issuer", "Bank or issuer"),
        notes,
    )
    Category.LOYALTY -> listOf(
        FieldSpec("label", "Name", hint = "Coffee club"),
        FieldSpec("memberName", "Member name"),
        FieldSpec("memberId", "Member number", mono = true),
        FieldSpec("barcodeValue", "Barcode value", mono = true),
        FieldSpec("balance", "Points or balance"),
        notes,
    )
    Category.PASS -> listOf(
        FieldSpec("label", "Name", hint = "Concert"),
        FieldSpec("issuer", "Issuer"),
        FieldSpec("holderName", "Name on pass"),
        FieldSpec("validFrom", "Valid from"),
        FieldSpec("validUntil", "Valid until"),
        FieldSpec("seat", "Seat"),
        FieldSpec("barcodeValue", "Barcode value", mono = true),
        notes,
    )
    Category.ID -> listOf(
        FieldSpec("label", "Name", hint = "Driver's licence"),
        FieldSpec("documentType", "Type", hint = "Driver's licence, passport, insurance..."),
        FieldSpec("fullName", "Full name"),
        FieldSpec("documentNumber", "Number", mono = true, secret = true),
        FieldSpec("issuer", "Issued by"),
        FieldSpec("dateOfBirth", "Date of birth"),
        FieldSpec("issueDate", "Issued"),
        FieldSpec("expiryDate", "Expires"),
        FieldSpec("address", "Address", multiline = true),
        FieldSpec("vehicle", "Vehicle"),
        FieldSpec("vin", "VIN", mono = true),
        notes,
    )
    Category.LOGIN -> listOf(
        FieldSpec("label", "Name", hint = "Email"),
        FieldSpec("username", "Username or email"),
        FieldSpec("password", "Password", secret = true, mono = true),
        FieldSpec("urls", "Websites (one per line)", multiline = true),
        FieldSpec("totp", "2FA secret or otpauth:// link", secret = true, mono = true),
        notes,
    )
    Category.NOTE -> listOf(
        FieldSpec("label", "Title"),
        FieldSpec("text", "Note", multiline = true),
    )
    Category.CRYPTO -> listOf(
        FieldSpec("label", "Name", hint = "Savings"),
        FieldSpec("chain", "Network", hint = "Bitcoin"),
        FieldSpec("address", "Receive address", mono = true),
        notes,
    )
}

fun hasBarcodeFormat(cat: Category) = cat == Category.LOYALTY || cat == Category.PASS

fun fieldsOf(item: WalletItem): Map<String, String> = when (item) {
    is WalletItem.PaymentCard -> mapOf(
        "label" to item.label, "cardholder" to item.cardholder, "number" to item.number,
        "expiry" to listOfNotNull(item.expiryMonth?.toString()?.padStart(2, '0'), item.expiryYear?.let { (it % 100).toString().padStart(2, '0') }).joinToString("/"),
        "securityCode" to item.securityCode, "issuer" to item.issuer, "notes" to item.notes,
    )
    is WalletItem.LoyaltyCard -> mapOf(
        "label" to item.label, "memberName" to item.memberName, "memberId" to item.memberId,
        "barcodeValue" to item.barcodeValue, "balance" to item.balance, "notes" to item.notes,
    )
    is WalletItem.Pass -> mapOf(
        "label" to item.label, "issuer" to item.issuer, "holderName" to item.holderName, "validFrom" to item.validFrom,
        "validUntil" to item.validUntil, "seat" to item.seat, "barcodeValue" to item.barcodeValue, "notes" to item.notes,
    )
    is WalletItem.IdDocument -> mapOf(
        "label" to item.label, "documentType" to item.documentType, "fullName" to item.fullName,
        "documentNumber" to item.documentNumber, "issuer" to item.issuer, "dateOfBirth" to item.dateOfBirth,
        "issueDate" to item.issueDate, "expiryDate" to item.expiryDate, "address" to item.address,
        "vehicle" to item.vehicle, "vin" to item.vin, "notes" to item.notes,
    )
    is WalletItem.Login -> mapOf(
        "label" to item.label, "username" to item.username, "password" to item.password,
        "urls" to item.urls.joinToString("\n"), "totp" to item.totp, "notes" to item.notes,
    )
    is WalletItem.Note -> mapOf("label" to item.label, "text" to item.text)
    is WalletItem.CryptoAddress -> mapOf("label" to item.label, "chain" to item.chain, "address" to item.address, "notes" to item.notes)
}

/** "04/29", "4/2029", "0429" -> (4, 2029). */
fun parseExpiry(s: String): Pair<Int?, Int?> {
    val d = s.trim()
    if (d.isEmpty()) return null to null
    val parts = d.split('/', '-', ' ').filter { it.isNotBlank() }
    val (m, y) = when {
        parts.size >= 2 -> parts[0] to parts[1]
        d.length == 4 && d.all(Char::isDigit) -> d.take(2) to d.takeLast(2)
        else -> return null to null
    }
    val month = m.toIntOrNull()?.takeIf { it in 1..12 }
    val year = y.toIntOrNull()?.let { if (it < 100) 2000 + it else it }
    return month to year
}

/**
 * Builds the item from the form. Keeps everything the form doesn't show (photos, password history,
 * flags) from [base], so editing on the computer never drops what the phone added.
 */
fun buildItem(cat: Category, base: WalletItem?, f: Map<String, String>, color: Long, format: BarcodeFormat?): WalletItem {
    fun g(k: String) = f[k].orEmpty().trim()
    val id = base?.id ?: UUID.randomUUID().toString()
    val fav = base?.favorite ?: false
    return when (cat) {
        Category.PAYMENT -> {
            val (m, y) = parseExpiry(g("expiry"))
            val b = base as? WalletItem.PaymentCard ?: WalletItem.PaymentCard(id, "")
            b.copy(label = g("label"), cardholder = g("cardholder"), number = g("number").filter { it.isDigit() || it == ' ' }.replace(" ", ""),
                expiryMonth = m, expiryYear = y, securityCode = g("securityCode"), issuer = g("issuer"), notes = f["notes"].orEmpty(),
                color = color, favorite = fav)
        }
        Category.LOYALTY -> (base as? WalletItem.LoyaltyCard ?: WalletItem.LoyaltyCard(id, "")).copy(
            label = g("label"), memberName = g("memberName"), memberId = g("memberId"), barcodeValue = g("barcodeValue"),
            barcodeFormat = format, balance = g("balance"), notes = f["notes"].orEmpty(), color = color, favorite = fav,
        )
        Category.PASS -> (base as? WalletItem.Pass ?: WalletItem.Pass(id, "")).copy(
            label = g("label"), issuer = g("issuer"), holderName = g("holderName"), validFrom = g("validFrom"),
            validUntil = g("validUntil"), seat = g("seat"), barcodeValue = g("barcodeValue"), barcodeFormat = format,
            notes = f["notes"].orEmpty(), color = color, favorite = fav,
        )
        Category.ID -> (base as? WalletItem.IdDocument ?: WalletItem.IdDocument(id, "")).copy(
            label = g("label"), documentType = g("documentType"), fullName = g("fullName"), documentNumber = g("documentNumber"),
            issuer = g("issuer"), dateOfBirth = g("dateOfBirth"), issueDate = g("issueDate"), expiryDate = g("expiryDate"),
            address = f["address"].orEmpty().trim(), vehicle = g("vehicle"), vin = g("vin"), notes = f["notes"].orEmpty(),
            color = color, favorite = fav,
        )
        Category.LOGIN -> {
            val b = base as? WalletItem.Login ?: WalletItem.Login(id, "")
            val pw = f["password"].orEmpty()
            val history = if (b.password.isNotEmpty() && b.password != pw) (listOf(b.password) + b.passwordHistory).distinct().take(5) else b.passwordHistory
            b.copy(label = g("label"), username = g("username"), password = pw,
                urls = f["urls"].orEmpty().lines().map { it.trim() }.filter { it.isNotEmpty() },
                totp = g("totp"), notes = f["notes"].orEmpty(), color = color, favorite = fav, passwordHistory = history)
        }
        Category.NOTE -> (base as? WalletItem.Note ?: WalletItem.Note(id, "")).copy(
            label = g("label"), text = f["text"].orEmpty(), color = color, favorite = fav,
        )
        Category.CRYPTO -> (base as? WalletItem.CryptoAddress ?: WalletItem.CryptoAddress(id, "")).copy(
            label = g("label"), chain = g("chain").ifEmpty { "Bitcoin" }, address = g("address"), notes = f["notes"].orEmpty(),
            color = color, favorite = fav,
        )
    }
}

fun defaultColor(cat: Category): Long = when (cat) {
    Category.PAYMENT -> 0xFF1F2A44
    Category.LOYALTY -> 0xFF0F766E
    Category.PASS -> 0xFF7C3AED
    Category.ID -> 0xFF334155
    Category.LOGIN -> 0xFF2F5BFF
    Category.NOTE -> 0xFF475569
    Category.CRYPTO -> 0xFFB45309
}

fun defaultFormat(cat: Category): BarcodeFormat? = when (cat) {
    Category.LOYALTY -> BarcodeFormat.CODE_128
    Category.PASS -> BarcodeFormat.QR_CODE
    else -> null
}

fun formatOf(item: WalletItem): BarcodeFormat? = when (item) {
    is WalletItem.LoyaltyCard -> item.barcodeFormat
    is WalletItem.Pass -> item.barcodeFormat
    else -> null
}
