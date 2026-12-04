package io.github.temenossavant.lattice.autofill

import android.app.Activity
import android.app.assist.AssistStructure
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.view.autofill.AutofillManager
import android.widget.Toast
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import io.github.temenossavant.lattice.LatticeApp
import io.github.temenossavant.lattice.core.model.WalletItem
import io.github.temenossavant.lattice.security.AuthResult
import io.github.temenossavant.lattice.security.Biometrics
import kotlinx.coroutines.launch

/** Invisible screen the autofill framework opens when you pick "Unlock to fill" on a locked wallet. */
class AutofillAuthActivity : FragmentActivity() {
    companion object {
        const val EXTRA_MODE = "mode"
        const val MODE_CARD = "card"
        const val MODE_LOGIN = "login"
        const val MODE_IDENTITY = "identity"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        if (savedInstanceState != null) return // prompt already showing after a rotation
        val structure: AssistStructure? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(AutofillManager.EXTRA_ASSIST_STRUCTURE, AssistStructure::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(AutofillManager.EXTRA_ASSIST_STRUCTURE)
        }
        if (structure == null) return cancel()
        val mode = intent.getStringExtra(EXTRA_MODE)
        val login = mode == MODE_LOGIN
        val app = application as LatticeApp

        lifecycleScope.launch {
            when (val r = Biometrics.authenticate(this@AutofillAuthActivity, when (mode) { MODE_LOGIN -> "Fill a password"; MODE_IDENTITY -> "Fill your details"; else -> "Fill a card" }, "Unlock Lattice Wallet")) {
                AuthResult.Success -> {}
                is AuthResult.Error -> { Toast.makeText(this@AutofillAuthActivity, r.message, Toast.LENGTH_SHORT).show(); return@launch cancel() }
                AuthResult.Cancelled -> return@launch cancel()
            }
            val items = try {
                app.vault.readItemsOnce()
            } catch (e: Exception) {
                Toast.makeText(this@AutofillAuthActivity, "Couldn't open the vault", Toast.LENGTH_SHORT).show()
                return@launch cancel()
            }
            val response = if (mode == MODE_IDENTITY) {
                IdentityForm.parse(structure).response(this@AutofillAuthActivity, items) ?: run {
                    Toast.makeText(this@AutofillAuthActivity, "No licence, ID or passport with your details yet", Toast.LENGTH_SHORT).show()
                    return@launch cancel()
                }
            } else if (login) {
                val form = LoginForm.parse(structure)
                if (form.matches(items).isEmpty()) {
                    Toast.makeText(this@AutofillAuthActivity, "No saved login for this app or site", Toast.LENGTH_SHORT).show()
                }
                form.response(this@AutofillAuthActivity, items) ?: return@launch cancel()
            } else {
                val cards = items.filterIsInstance<WalletItem.PaymentCard>()
                if (cards.isEmpty()) {
                    Toast.makeText(this@AutofillAuthActivity, "No payment cards in Lattice Wallet yet", Toast.LENGTH_SHORT).show()
                }
                CardForm.parse(structure).responseWithCards(this@AutofillAuthActivity, cards)
            }
            val reply = Intent().putExtra(AutofillManager.EXTRA_AUTHENTICATION_RESULT, response)
            setResult(Activity.RESULT_OK, reply)
            finish()
        }
    }

    private fun cancel() {
        setResult(Activity.RESULT_CANCELED)
        finish()
    }
}
