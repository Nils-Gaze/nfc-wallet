package io.github.temenossavant.lattice

import android.app.Application
import io.github.temenossavant.lattice.core.vault.VaultRepository
import io.github.temenossavant.lattice.data.FileVaultStorage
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

    /** Set just before we launch our own helper screens (scanner, file picker) so leaving the app for them doesn't lock it. */
    @Volatile var suppressNextLock = false

    override fun onCreate() {
        super.onCreate()
        settings = SettingsStore(this)
        sealer = KeystoreSealer()
        vault = VaultManager(VaultRepository(FileVaultStorage(File(filesDir, "vault")), sealer), sealer)
    }
}
