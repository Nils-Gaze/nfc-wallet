package io.github.temenossavant.lattice.autofill

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.os.CancellationSignal
import android.service.autofill.AutofillService
import android.service.autofill.FillCallback
import android.service.autofill.FillRequest
import android.service.autofill.FillResponse
import android.service.autofill.SaveCallback
import android.service.autofill.SaveRequest
import io.github.temenossavant.lattice.LatticeApp
import io.github.temenossavant.lattice.core.model.WalletItem
import io.github.temenossavant.lattice.data.VaultState
import kotlinx.coroutines.launch

/**
 * Android Autofill service for payment-card forms in other apps and browsers.
 *
 * - Fill: if the wallet is unlocked, offers your saved cards directly. If it's locked, offers a
 *   single "Unlock Lattice Wallet" entry that asks for your fingerprint/PIN first.
 * - Save: when you type a new card into a form, Android asks "Save to Lattice Wallet?". If you
 *   say yes, the card is encrypted with the vault's public key straight away (no unlock needed)
 *   and appears in the wallet the next time you open it.
 *
 * Only card fields are touched; the security code is never filled or saved.
 */
class LatticeAutofillService : AutofillService() {
    private val app get() = application as LatticeApp

    override fun onFillRequest(request: FillRequest, cancellationSignal: CancellationSignal, callback: FillCallback) {
        val structure = request.fillContexts.lastOrNull()?.structure ?: return callback.onSuccess(null)
        val form = CardForm.parse(structure)
        if (!form.hasNumber || form.packageName == packageName || !app.vault.hasVault) return callback.onSuccess(null)

        val state = app.vault.state.value
        if (state is VaultState.Unlocked) {
            callback.onSuccess(form.responseWithCards(this, state.items.filterIsInstance<WalletItem.PaymentCard>()))
            return
        }
        // Locked: the user must authenticate before we decrypt anything.
        val intent = Intent(this, AutofillAuthActivity::class.java)
        val sender = PendingIntent.getActivity(
            this, request.id, intent,
            // Mutable: the system adds the screen structure to this intent when it launches it.
            PendingIntent.FLAG_CANCEL_CURRENT or
                (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0),
        ).intentSender
        @Suppress("DEPRECATION")
        val response = FillResponse.Builder()
            .setAuthentication(
                form.fillable.map { it.id }.toTypedArray(),
                sender,
                presentation(this, "Lattice Wallet", "Unlock to fill a saved card"),
            )
            .setSaveInfo(form.saveInfo())
            .build()
        callback.onSuccess(response)
    }

    override fun onSaveRequest(request: SaveRequest, callback: SaveCallback) {
        val structure = request.fillContexts.lastOrNull()?.structure ?: return callback.onSuccess()
        val card = CardForm.parse(structure).toCard() ?: return callback.onFailure("That card number doesn't look valid.")
        app.appScope.launch {
            try {
                app.vault.saveFromAutofill(card)
                callback.onSuccess()
            } catch (e: Exception) {
                callback.onFailure("Couldn't save the card.")
            }
        }
    }
}
