package io.github.temenossavant.lattice.core.payments

import io.github.temenossavant.lattice.core.model.WalletItem

/**
 * Extension point for real tap-to-pay. NOT IMPLEMENTED, on purpose.
 *
 * Why the app can't pay by itself: a phone can't simply replay your card number over NFC.
 * Contactless payments use per-transaction cryptograms generated from keys that live in the
 * card's secure chip (or, for phones, in a network token issued by Visa/Mastercard after
 * the bank approves the device). Getting those tokens requires a commercial agreement with a
 * card network's token service (VTS, MDES) or a bank's own SDK, and those SDKs are
 * proprietary, which F-Droid would not accept in the main build.
 *
 * What a provider would do, if one is ever written (for example in a separate, non-F-Droid
 * build flavor, or for an open banking scheme that allows it):
 *  1. [provision] a stored card: talk to the issuer/token service, receive a token + keys.
 *  2. Register a HostApduService (Android Host Card Emulation) for the payment AIDs and
 *     answer the terminal's APDUs via [ContactlessSession].
 *  3. Keep token keys in the same Keystore-sealed vault.
 */
interface ContactlessPaymentProvider {
    val id: String
    val displayName: String

    suspend fun isAvailable(): Boolean

    suspend fun provision(card: WalletItem.PaymentCard): ProvisioningResult

    /** Called by a HostApduService once the user has authenticated and chosen a card. */
    fun openSession(tokenId: String): ContactlessSession
}

sealed interface ProvisioningResult {
    data class Success(val tokenId: String, val lastFour: String) : ProvisioningResult
    data class NeedsIssuerVerification(val method: String) : ProvisioningResult
    data class Failed(val reason: String) : ProvisioningResult
}

interface ContactlessSession : AutoCloseable {
    /** Answer one command APDU from the payment terminal. */
    fun processApdu(command: ByteArray): ByteArray
}

/** The only provider shipped: reports that payments aren't available. */
object NoPaymentProvider : ContactlessPaymentProvider {
    override val id = "none"
    override val displayName = "Not available"
    override suspend fun isAvailable() = false
    override suspend fun provision(card: WalletItem.PaymentCard) =
        ProvisioningResult.Failed("Tap-to-pay needs a card network token service; see docs/PAYMENTS.md")
    override fun openSession(tokenId: String): ContactlessSession =
        throw UnsupportedOperationException("No payment provider installed")
}
