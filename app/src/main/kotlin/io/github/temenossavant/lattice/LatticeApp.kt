package io.github.temenossavant.lattice

import android.app.Application
import io.github.temenossavant.lattice.core.vault.VaultRepository
import io.github.temenossavant.lattice.data.AutoBackup
import io.github.temenossavant.lattice.data.FileVaultStorage
import io.github.temenossavant.lattice.data.ReminderScheduler
import io.github.temenossavant.lattice.quick.QuickAccess
import io.github.temenossavant.lattice.data.SettingsStore
import io.github.temenossavant.lattice.data.VaultManager
import io.github.temenossavant.lattice.security.KeystoreSealer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Dispatchers
import java.io.File

class LatticeApp : Application() {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    lateinit var sealer: KeystoreSealer
        private set
    lateinit var vault: VaultManager
        private set
    lateinit var settings: SettingsStore
        private set
    lateinit var autoBackup: AutoBackup
        private set
    lateinit var reminders: ReminderScheduler
        private set
    lateinit var phoneSync: io.github.temenossavant.lattice.data.PhoneSync
        private set

    /** Set just before we launch our own helper screens (scanner, file picker) so leaving the app for them doesn't lock it. */
    @Volatile var suppressNextLock = false

    /** Item to open once the wallet is unlocked (from a reminder, the widget or the tile). */
    val pendingOpen = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)

    /** Unsaved add/edit form, in memory only. See [io.github.temenossavant.lattice.data.EditDraft]. */
    @Volatile var editDraft: io.github.temenossavant.lattice.data.EditDraft? = null

    override fun onCreate() {
        super.onCreate()
        io.github.temenossavant.lattice.data.CrashLog.install(this)
        settings = SettingsStore(this)
        sealer = KeystoreSealer()
        val storage = FileVaultStorage(File(filesDir, "vault"))
        vault = VaultManager(VaultRepository(storage, sealer), VaultRepository(storage, sealer, prefix = "decoy-"), sealer)
        autoBackup = AutoBackup(this, settings)
        reminders = ReminderScheduler(this, settings)
        phoneSync = io.github.temenossavant.lattice.data.PhoneSync(this, settings, vault)
        vault.onRealVaultEdited = { phoneSync.schedule() }
        vault.onRealVaultChanged = { items ->
            autoBackup.schedule(items)
            reminders.reschedule(items)
            QuickAccess.refresh(this)
            settings.hasIdentity = io.github.temenossavant.lattice.core.autofill.IdentityProfile.fromItems(items).isNotEmpty()
        }
    }
}
