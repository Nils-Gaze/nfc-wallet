package io.github.temenossavant.lattice.desktop

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import io.github.temenossavant.lattice.desktop.data.AppPaths
import io.github.temenossavant.lattice.desktop.data.DesktopSettings
import io.github.temenossavant.lattice.desktop.data.DesktopVault
import io.github.temenossavant.lattice.desktop.data.VaultState
import io.github.temenossavant.lattice.desktop.ui.FilePickers
import io.github.temenossavant.lattice.desktop.ui.LatticeTheme
import io.github.temenossavant.lattice.desktop.ui.SetupScreen
import io.github.temenossavant.lattice.desktop.ui.UnlockScreen
import io.github.temenossavant.lattice.desktop.ui.WalletScreen
import kotlinx.coroutines.delay
import java.awt.AWTEvent
import java.awt.Toolkit
import java.awt.Dimension

val APP_VERSION: String by lazy {
    Thread.currentThread().contextClassLoader?.getResourceAsStream("lattice-version.txt")?.use { it.readBytes().decodeToString().trim() } ?: "dev"
}

/** On Linux, name the window class so the dock/taskbar matches it to lattice-wallet.desktop. */
private fun setLinuxWindowClass() {
    if (!System.getProperty("os.name").lowercase().contains("linux")) return
    runCatching {
        val tk = Toolkit.getDefaultToolkit()
        val f = tk.javaClass.getDeclaredField("awtAppClassName")
        f.isAccessible = true
        f.set(tk, "lattice-wallet")
    }
}

fun main() {
    setLinuxWindowClass()
    // Native-looking file pickers (GTK on Linux).
    runCatching { javax.swing.UIManager.setLookAndFeel(javax.swing.UIManager.getSystemLookAndFeelClassName()) }
    val paths = AppPaths.default()
    val settings = DesktopSettings(paths.settingsFile)
    val vault = DesktopVault(paths, settings)

    // Any mouse or key activity resets the auto-lock timer.
    val lastActivity = java.util.concurrent.atomic.AtomicLong(System.currentTimeMillis())
    Toolkit.getDefaultToolkit().addAWTEventListener(
        { lastActivity.set(System.currentTimeMillis()) },
        AWTEvent.MOUSE_EVENT_MASK or AWTEvent.MOUSE_MOTION_EVENT_MASK or AWTEvent.KEY_EVENT_MASK or AWTEvent.MOUSE_WHEEL_EVENT_MASK,
    )

    application {
        val state by vault.state.collectAsState()
        var prefs by remember { mutableStateOf(settings.prefs) }
        DisposableEffect(Unit) {
            val l: (io.github.temenossavant.lattice.desktop.data.Prefs) -> Unit = { prefs = it }
            settings.listeners += l
            onDispose { settings.listeners -= l }
        }
        LaunchedEffect(state is VaultState.Unlocked, prefs.autoLockMinutes) {
            if (state !is VaultState.Unlocked || prefs.autoLockMinutes <= 0) return@LaunchedEffect
            lastActivity.set(System.currentTimeMillis())
            while (true) {
                delay(5_000)
                if (System.currentTimeMillis() - lastActivity.get() > prefs.autoLockMinutes * 60_000L) vault.lock()
            }
        }
        Window(
            onCloseRequest = { vault.lock(); exitApplication() },
            title = "Lattice Wallet",
            icon = painterResource("lattice.png"),
            state = rememberWindowState(size = DpSize(1280.dp, 820.dp)),
        ) {
            LaunchedEffect(Unit) {
                window.minimumSize = Dimension(900, 600)
                FilePickers.owner = window
            }
            LatticeTheme(prefs.theme) {
                when (val s = state) {
                    VaultState.NoVault -> SetupScreen(vault)
                    VaultState.Locked -> UnlockScreen(vault)
                    is VaultState.Unlocked -> WalletScreen(vault, s.items)
                }
            }
        }
    }
}
