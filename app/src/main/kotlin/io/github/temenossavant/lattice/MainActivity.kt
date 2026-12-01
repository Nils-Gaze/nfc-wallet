package io.github.temenossavant.lattice

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.temenossavant.lattice.data.ReminderScheduler
import io.github.temenossavant.lattice.nfc.NfcCardReader
import io.github.temenossavant.lattice.quick.QuickAccess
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
        // Test (debug) builds allow screenshots so store screenshots and bug reports are possible.
        if (!io.github.temenossavant.lattice.BuildConfig.DEBUG) {
            window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        }
        enableEdgeToEdge()
        nfc = NfcCardReader(this)
        handleIntent(intent)
        setContent {
            val theme by app.settings.theme.collectAsStateWithLifecycle()
            val accent by app.settings.accent.collectAsStateWithLifecycle()
            LatticeTheme(theme, accent) { LatticeRoot(app) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    /** Reminder notifications, the widget and the tile ask to open a specific item. */
    private fun handleIntent(i: Intent?) {
        i ?: return
        i.getStringExtra(ReminderScheduler.EXTRA_ITEM)?.let { app.pendingOpen.value = it }
        if (i.action == QuickAccess.ACTION_QUICK) app.pendingOpen.value = app.settings.quickItemId ?: ""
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
