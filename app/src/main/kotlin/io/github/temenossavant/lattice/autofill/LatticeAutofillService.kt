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
import io.github.temenossavant.lattice.data.CrashLog
import kotlinx.coroutines.launch

/**
 * Android Autofill service for payment-card and login forms in other apps and browsers.
 *
 * - Fill: if the wallet is unlocked, offers your saved cards directly. If it's locked, offers a
 *   single "Unlock Lattice Wallet" entry that asks for your fingerprint/PIN first.
 * - Save: when you type a new card into a form, Android asks "Save to Lattice Wallet?". If you
 *   say yes, the card is encrypted with the vault's public key straight away (no unlock needed)
 *   and appears in the wallet the next time you open it.
 *
 * Logins work the same way, matched by website (in browsers) or app. Card security codes are
 * never filled or saved.
 */
class LatticeAutofillService : AutofillService() {
    private val app get() = application as LatticeApp

    /**
     * Autofill runs on every form in every app, so an unexpected screen must never be able to
     * crash Lattice: any error is recorded and the request is simply left unanswered.
     */
    override fun onFillRequest(request: FillRequest, cancellationSignal: CancellationSignal, callback: FillCallback) {
        try {
            fill(request, callback)
        } catch (e: Exception) {
            CrashLog.record("autofill (fill)", e)
            runCatching { callback.onSuccess(null) }
        }
    }

    private fun fill(request: FillRequest, callback: FillCallback) {
        val structure = request.fillContexts.lastOrNull()?.structure ?: return callback.onSuccess(null)
        if (structure.activityComponent?.packageName == packageName || !app.vault.hasVault) return callback.onSuccess(null)
        val form = CardForm.parse(structure)
        if (form.hasNumber) return fillCards(request, form, callback)
        val login = LoginForm.parse(structure)
        // Sign-in forms win; otherwise name/address/birthday forms are filled from your IDs.
        if (!login.hasPassword) {
            val identity = IdentityForm.parse(structure)
            if (!identity.isEmpty) return fillIdentity(request, identity, callback)
        }
        if (login.isEmpty) return callback.onSuccess(null)

        val state = app.vault.state.value
        // The decoy wallet must never be what autofill reads from or writes to.
        if (state is VaultState.Unlocked && !state.decoy) {
            callback.onSuccess(login.response(this, state.items))
            return
        }
        @Suppress("DEPRECATION")
        val response = FillResponse.Builder()
            .setAuthentication(
                login.fields.map { it.id }.toTypedArray(),
                authSender(request.id, AutofillAuthActivity.MODE_LOGIN),
                presentation(this, "Lattice Wallet", "Unlock to fill a password"),
            )
            .apply { login.saveInfo()?.let { setSaveInfo(it) } }
            .build()
        callback.onSuccess(response)
    }

    private fun authSender(requestId: Int, mode: String) = PendingIntent.getActivity(
        this, requestId, Intent(this, AutofillAuthActivity::class.java).putExtra(AutofillAuthActivity.EXTRA_MODE, mode),
        // Mutable: the system adds the screen structure to this intent when it launches it.
        PendingIntent.FLAG_CANCEL_CURRENT or
            (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0),
    ).intentSender

    private fun fillCards(request: FillRequest, form: CardForm, callback: FillCallback) {
        val state = app.vault.state.value
        if (state is VaultState.Unlocked && !state.decoy) {
            callback.onSuccess(form.responseWithCards(this, state.items.filterIsInstance<WalletItem.PaymentCard>()))
            return
        }
        // Locked: the user must authenticate before we decrypt anything.
        @Suppress("DEPRECATION")
        val response = FillResponse.Builder()
            .setAuthentication(
                form.fillable.map { it.id }.toTypedArray(),
                authSender(request.id, AutofillAuthActivity.MODE_CARD),
                presentation(this, "Lattice Wallet", "Unlock to fill a saved card"),
            )
            .setSaveInfo(form.saveInfo())
            .build()
        callback.onSuccess(response)
    }

    private fun fillIdentity(request: FillRequest, form: IdentityForm, callback: FillCallback) {
        val state = app.vault.state.value
        if (state is VaultState.Unlocked && !state.decoy) {
            callback.onSuccess(form.response(this, state.items))
            return
        }
        // Only offer "unlock" if the wallet actually holds an ID with your details (a yes/no flag
        // saved while unlocked), so address forms aren't cluttered for people who don't use this.
        if (!app.settings.hasIdentity) return callback.onSuccess(null)
        @Suppress("DEPRECATION")
        val response = FillResponse.Builder()
            .setAuthentication(
                form.fields.map { it.id }.toTypedArray(),
                authSender(request.id, AutofillAuthActivity.MODE_IDENTITY),
                presentation(this, "Lattice Wallet", "Unlock to fill your name and address"),
            )
            .build()
        callback.onSuccess(response)
    }

    override fun onSaveRequest(request: SaveRequest, callback: SaveCallback) {
        try {
            save(request, callback)
        } catch (e: Exception) {
            CrashLog.record("autofill (save)", e)
            runCatching { callback.onFailure("Couldn't save to Lattice Wallet.") }
        }
    }

    private fun save(request: SaveRequest, callback: SaveCallback) {
        val structure = request.fillContexts.lastOrNull()?.structure ?: return callback.onSuccess()
        val form = CardForm.parse(structure)
        val item: WalletItem = if (form.hasNumber) {
            form.toCard() ?: return callback.onFailure("That card number doesn't look valid.")
        } else {
            LoginForm.parse(structure).toLogin() ?: return callback.onSuccess()
        }
        app.appScope.launch {
            try {
                app.vault.saveFromAutofill(item)
                callback.onSuccess()
            } catch (e: Exception) {
                CrashLog.record("autofill (saving item)", e)
                runCatching { callback.onFailure("Couldn't save to Lattice Wallet.") }
            }
        }
    }
}
