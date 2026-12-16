// Ported from the phone app (app/.../ui/components/ItemUi.kt).
package io.github.temenossavant.lattice.desktop.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.ConfirmationNumber
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Loyalty
import androidx.compose.material.icons.outlined.Toll
import androidx.compose.ui.graphics.vector.ImageVector
import io.github.temenossavant.lattice.core.autofill.LoginMatcher
import io.github.temenossavant.lattice.core.card.CardNetwork
import io.github.temenossavant.lattice.core.card.PaymentCards
import io.github.temenossavant.lattice.core.model.BarcodeFormat
import io.github.temenossavant.lattice.core.model.Category
import io.github.temenossavant.lattice.core.model.WalletItem

val Category.icon: ImageVector
    get() = when (this) {
        Category.PAYMENT -> Icons.Outlined.CreditCard
        Category.LOGIN -> Icons.Outlined.Key
        Category.NOTE -> Icons.Outlined.Description
        Category.LOYALTY -> Icons.Outlined.Loyalty
        Category.PASS -> Icons.Outlined.ConfirmationNumber
        Category.ID -> Icons.Outlined.Badge
        Category.CRYPTO -> Icons.Outlined.Toll
    }

val Category.singular: String
    get() = when (this) {
        Category.PAYMENT -> "Payment card"
        Category.LOGIN -> "Login or 2FA code"
        Category.NOTE -> "Secure note"
        Category.LOYALTY -> "Loyalty card"
        Category.PASS -> "Ticket or pass"
        Category.ID -> "ID or document"
        Category.CRYPTO -> "Crypto address"
    }

/** Short line shown on the card face and in lists. */
fun WalletItem.subtitle(): String = when (this) {
    is WalletItem.PaymentCard -> listOf(issuer.ifBlank { CardNetwork.detect(number).display }, PaymentCards.masked(number)).joinToString("  ")
    is WalletItem.LoyaltyCard -> memberId.ifBlank { barcodeValue }
    is WalletItem.Pass -> listOf(issuer, seat).filter { it.isNotBlank() }.joinToString(" · ")
    is WalletItem.IdDocument -> documentType.ifBlank { "Document" }
    is WalletItem.CryptoAddress -> chain
    is WalletItem.Login -> listOf(username, urls.firstOrNull()?.let { LoginMatcher.registrableDomain(it) }.orEmpty())
        .filter { it.isNotBlank() }.joinToString(" · ").ifBlank { if (totp.isNotBlank()) "2FA code" else "Login" }
    is WalletItem.Note -> text.lineSequence().firstOrNull { it.isNotBlank() }?.take(60).orEmpty()
}

/** (value, format) to render as a barcode, if any. */
fun WalletItem.barcode(): Pair<String, BarcodeFormat>? = when (this) {
    is WalletItem.LoyaltyCard -> barcodeValue.takeIf { it.isNotBlank() }?.let { it to (barcodeFormat ?: BarcodeFormat.CODE_128) }
    is WalletItem.Pass -> barcodeValue.takeIf { it.isNotBlank() }?.let { it to (barcodeFormat ?: BarcodeFormat.QR_CODE) }
    is WalletItem.CryptoAddress -> address.takeIf { it.isNotBlank() }?.let { qrPayload to BarcodeFormat.QR_CODE }
    else -> null
}

/** Card-face colour presets: original palette, no brand colours. */
val CardColors = listOf(
    0xFF1F2A44, 0xFF0F172A, 0xFF334155, 0xFF2F5BFF, 0xFF0F766E, 0xFF15803D,
    0xFF7C3AED, 0xFFBE185D, 0xFFB45309, 0xFFB91C1C, 0xFF0E7490, 0xFF111111,
)
