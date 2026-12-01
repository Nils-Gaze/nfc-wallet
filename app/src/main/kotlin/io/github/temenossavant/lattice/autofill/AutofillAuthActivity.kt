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
        val form = CardForm.parse(structure)
        val app = application as LatticeApp

        lifecycleScope.launch {
            when (val r = Biometrics.authenticate(this@AutofillAuthActivity, "Fill a card", "Unlock Lattice Wallet")) {
                AuthResult.Success -> {}
                is AuthResult.Error -> { Toast.makeText(this@AutofillAuthActivity, r.message, Toast.LENGTH_SHORT).show(); return@launch cancel() }
                AuthResult.Cancelled -> return@launch cancel()
            }
            val cards = try {
                app.vault.readItemsOnce().filterIsInstance<WalletItem.PaymentCard>()
            } catch (e: Exception) {
                Toast.makeText(this@AutofillAuthActivity, "Couldn't open the vault", Toast.LENGTH_SHORT).show()
                return@launch cancel()
            }
            if (cards.isEmpty()) {
                Toast.makeText(this@AutofillAuthActivity, "No payment cards in Lattice Wallet yet", Toast.LENGTH_SHORT).show()
            }
            val reply = Intent().putExtra(AutofillManager.EXTRA_AUTHENTICATION_RESULT, form.responseWithCards(this@AutofillAuthActivity, cards))
            setResult(Activity.RESULT_OK, reply)
            finish()
        }
    }

    private fun cancel() {
        setResult(Activity.RESULT_CANCELED)
        finish()
    }
}
