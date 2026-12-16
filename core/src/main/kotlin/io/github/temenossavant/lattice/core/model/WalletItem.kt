package io.github.temenossavant.lattice.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Wallet categories, in the order they appear on the home screen. */
enum class Category(val title: String) {
    PAYMENT("Payment cards"),
    LOGIN("Passwords & 2FA"),
    LOYALTY("Membership & loyalty"),
    PASS("Tickets & passes"),
    ID("IDs & documents"),
    NOTE("Secure notes"),
    CRYPTO("Crypto addresses"),
}

/** Barcode symbologies we can render (and scan). Mirrors the common ZXing formats. */
@Serializable
enum class BarcodeFormat { QR_CODE, CODE_128, CODE_39, EAN_13, EAN_8, UPC_A, PDF_417, AZTEC, DATA_MATRIX, ITF }

/**
 * Everything stored in the vault. The whole list is serialized to JSON and then sealed as a
 * single [io.github.temenossavant.lattice.core.crypto.Envelope], so nothing (not even item
 * labels) is readable without unlocking.
 */
@Serializable
sealed class WalletItem {
    abstract val id: String
    abstract val label: String
    /** ARGB colour of the card face. */
    abstract val color: Long
    abstract val notes: String
    abstract val favorite: Boolean
    abstract val updatedAt: Long
    abstract val category: Category

    /**
     * A debit/credit card, kept for reference and display only.
     * CVV/CVC is deliberately NOT stored: it exists to prove you hold the physical card.
     */
    @Serializable
    @SerialName("payment")
    data class PaymentCard(
        override val id: String,
        override val label: String,
        val cardholder: String = "",
        val number: String = "",
        val expiryMonth: Int? = null,
        val expiryYear: Int? = null,
        val issuer: String = "",
        override val color: Long = 0xFF1F2A44,
        /** Optional photo of the card front, base64 JPEG (kept inside the encrypted vault). */
        val photo: String = "",
        override val notes: String = "",
        override val favorite: Boolean = false,
        override val updatedAt: Long = 0,
        /** Optional security code (CVV/CVC). Stored only if the user enters it. */
        val securityCode: String = "",
    ) : WalletItem() {
        override val category get() = Category.PAYMENT
    }

    @Serializable
    @SerialName("loyalty")
    data class LoyaltyCard(
        override val id: String,
        override val label: String,
        val memberName: String = "",
        val memberId: String = "",
        val barcodeValue: String = "",
        val barcodeFormat: BarcodeFormat? = BarcodeFormat.CODE_128,
        val balance: String = "",
        override val color: Long = 0xFF0F766E,
        val photo: String = "",
        override val notes: String = "",
        override val favorite: Boolean = false,
        override val updatedAt: Long = 0,
        /** Show the photo on the card face (otherwise it's only kept and shown on the detail screen). */
        val showPhoto: Boolean = false,
    ) : WalletItem() {
        override val category get() = Category.LOYALTY
    }

    @Serializable
    @SerialName("pass")
    data class Pass(
        override val id: String,
        override val label: String,
        val issuer: String = "",
        val holderName: String = "",
        val validFrom: String = "",
        val validUntil: String = "",
        val seat: String = "",
        val barcodeValue: String = "",
        val barcodeFormat: BarcodeFormat? = BarcodeFormat.QR_CODE,
        override val color: Long = 0xFF7C3AED,
        val photo: String = "",
        override val notes: String = "",
        override val favorite: Boolean = false,
        override val updatedAt: Long = 0,
        /** Show the photo on the card face (otherwise it's only kept and shown on the detail screen). */
        val showPhoto: Boolean = false,
    ) : WalletItem() {
        override val category get() = Category.PASS
    }

    @Serializable
    @SerialName("id")
    data class IdDocument(
        override val id: String,
        override val label: String,
        val documentType: String = "",
        val fullName: String = "",
        val documentNumber: String = "",
        val issuer: String = "",
        val dateOfBirth: String = "",
        val issueDate: String = "",
        val expiryDate: String = "",
        override val color: Long = 0xFF334155,
        val photo: String = "",
        override val notes: String = "",
        override val favorite: Boolean = false,
        override val updatedAt: Long = 0,
        val address: String = "",
        val vin: String = "",
        val vehicle: String = "",
        /** Show the photo on the card face (otherwise it's only kept and shown on the detail screen). */
        val showPhoto: Boolean = false,
    ) : WalletItem() {
        override val category get() = Category.ID
    }

    /** A website/app login, optionally with a 2FA (TOTP) secret. */
    @Serializable
    @SerialName("login")
    data class Login(
        override val id: String,
        override val label: String,
        val username: String = "",
        val password: String = "",
        val urls: List<String> = emptyList(),
        /** otpauth:// URI or bare base32 secret; empty if no 2FA. */
        val totp: String = "",
        override val color: Long = 0xFF2F5BFF,
        override val notes: String = "",
        override val favorite: Boolean = false,
        override val updatedAt: Long = 0,
        /** Previous passwords, newest first (max 5), so a bad change can be undone. */
        val passwordHistory: List<String> = emptyList(),
    ) : WalletItem() {
        override val category get() = Category.LOGIN
    }

    @Serializable
    @SerialName("note")
    data class Note(
        override val id: String,
        override val label: String,
        val text: String = "",
        override val color: Long = 0xFF475569,
        override val notes: String = "",
        override val favorite: Boolean = false,
        override val updatedAt: Long = 0,
    ) : WalletItem() {
        override val category get() = Category.NOTE
    }

    /**
     * Watch-only receive address (no private keys). A first step toward the optional
     * crypto support; see [io.github.temenossavant.lattice.core.assets.AssetProvider].
     */
    @Serializable
    @SerialName("crypto")
    data class CryptoAddress(
        override val id: String,
        override val label: String,
        val chain: String = "Bitcoin",
        val address: String = "",
        override val color: Long = 0xFFB45309,
        override val notes: String = "",
        override val favorite: Boolean = false,
        override val updatedAt: Long = 0,
    ) : WalletItem() {
        override val category get() = Category.CRYPTO

        /** BIP-21 style URI for the QR code when the chain is Bitcoin. */
        val qrPayload: String
            get() = if (chain.equals("bitcoin", true) && !address.startsWith("bitcoin:", true)) "bitcoin:$address" else address
    }
}

/** Generic copy that works across all item types. */
fun WalletItem.withMeta(favorite: Boolean = this.favorite, updatedAt: Long = this.updatedAt, color: Long = this.color): WalletItem = when (this) {
    is WalletItem.PaymentCard -> copy(favorite = favorite, updatedAt = updatedAt, color = color)
    is WalletItem.LoyaltyCard -> copy(favorite = favorite, updatedAt = updatedAt, color = color)
    is WalletItem.Pass -> copy(favorite = favorite, updatedAt = updatedAt, color = color)
    is WalletItem.IdDocument -> copy(favorite = favorite, updatedAt = updatedAt, color = color)
    is WalletItem.Login -> copy(favorite = favorite, updatedAt = updatedAt, color = color)
    is WalletItem.Note -> copy(favorite = favorite, updatedAt = updatedAt, color = color)
    is WalletItem.CryptoAddress -> copy(favorite = favorite, updatedAt = updatedAt, color = color)
}

/** Whether the item's face should be its photo rather than the terminal/document look. */
val WalletItem.showsPhotoOnFace: Boolean
    get() = when (this) {
        is WalletItem.LoyaltyCard -> showPhoto && photo.isNotEmpty()
        is WalletItem.Pass -> showPhoto && photo.isNotEmpty()
        is WalletItem.IdDocument -> showPhoto && photo.isNotEmpty()
        else -> false
    }

/** Base64 JPEG photo of the physical item, if the type supports one and it's set. */
val WalletItem.photo: String
    get() = when (this) {
        is WalletItem.PaymentCard -> photo
        is WalletItem.LoyaltyCard -> photo
        is WalletItem.Pass -> photo
        is WalletItem.IdDocument -> photo
        else -> ""
    }

@Serializable
data class VaultContents(
    val version: Int = 1,
    val items: List<WalletItem> = emptyList(),
    /**
     * Deletion markers for sync: item id -> when it was deleted (epoch millis). Without these a
     * card deleted on one device would come back from the other one at the next sync.
     */
    val deleted: Map<String, Long> = emptyMap(),
    /** This device's sync keys, if sync is set up. Kept inside the encrypted vault, never exported. */
    val sync: io.github.temenossavant.lattice.core.sync.SyncSecrets? = null,
)

/** Same item with a new [WalletItem.updatedAt]. */
fun WalletItem.touched(now: Long = System.currentTimeMillis()): WalletItem = withMeta(updatedAt = now)
