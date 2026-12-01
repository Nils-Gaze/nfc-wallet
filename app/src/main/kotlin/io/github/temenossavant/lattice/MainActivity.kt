package io.github.temenossavant.lattice

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.temenossavant.lattice.nfc.NfcCardReader
import io.github.temenossavant.lattice.ui.LatticeRoot
import io.github.temenossavant.lattice.ui.theme.LatticeTheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * FragmentActivity (not plain ComponentActivity) because androidx.biometric's prompt needs it.
 */
class MainActivity : FragmentActivity() {
    private val app get() = application as LatticeApp
    private var lockJob: Job? = null
    lateinit var nfc: NfcCardReader
        private set

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // No screenshots, no screen recording, and a blank thumbnail in the recent-apps view.
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        enableEdgeToEdge()
        nfc = NfcCardReader(this)
        setContent {
            val theme by app.settings.theme.collectAsStateWithLifecycle()
            LatticeTheme(theme) { LatticeRoot(app) }
        }
    }

    override fun onStart() {
        super.onStart()
        lockJob?.cancel()
        lockJob = null
    }

    override fun onStop() {
        super.onStop()
        if (isChangingConfigurations) return
        if (app.suppressNextLock) {
            app.suppressNextLock = false
            return
        }
        val delayMs = app.settings.lockDelay.value.millis
        if (delayMs == 0L) {
            app.vault.lock()
        } else {
            lockJob = app.appScope.launch {
                delay(delayMs)
                app.vault.lock()
            }
        }
    }
}
