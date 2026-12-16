package io.github.temenossavant.lattice.desktop

import androidx.compose.runtime.Composable
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import androidx.compose.ui.use
import io.github.temenossavant.lattice.core.model.WalletItem
import io.github.temenossavant.lattice.desktop.data.AppPaths
import io.github.temenossavant.lattice.desktop.data.DesktopSettings
import io.github.temenossavant.lattice.desktop.data.DesktopVault
import io.github.temenossavant.lattice.desktop.data.ThemeMode
import io.github.temenossavant.lattice.desktop.data.VaultState
import io.github.temenossavant.lattice.desktop.ui.LatticeTheme
import io.github.temenossavant.lattice.desktop.ui.SetupScreen
import io.github.temenossavant.lattice.desktop.ui.UnlockScreen
import io.github.temenossavant.lattice.desktop.ui.WalletScreen
import io.github.temenossavant.lattice.desktop.ui.Section
import io.github.temenossavant.lattice.core.model.Category
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.EncodedImageFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * Renders every screen off-screen (no window needed) so a broken layout or a crash in a
 * composable fails the build. Set LATTICE_SHOTS=/some/dir to also save pictures of them.
 */
class RenderTest {
    private val shots = System.getenv("LATTICE_SHOTS")?.let { File(it).apply { mkdirs() } }

    private fun render(name: String, content: @Composable () -> Unit) {
        ImageComposeScene(1280, 820, Density(1f)) { content() }.use { scene ->
            scene.render(0)
            val img = scene.render(500_000_000)
            assertTrue(img.width == 1280)
            shots?.let { File(it, "$name.jpg").writeBytes(img.encodeToData(EncodedImageFormat.JPEG, 82)!!.bytes) }
        }
    }

    private val sample = listOf(
        WalletItem.PaymentCard("1", "Everyday debit", "A PERSON", "4111111111111111", 4, 2029, issuer = "Credit Union", favorite = true),
        WalletItem.PaymentCard("2", "Travel credit", "A PERSON", "5555555555554444", 11, 2027, color = 0xFF7C3AED),
        WalletItem.LoyaltyCard("3", "Coffee club", memberName = "A Person", memberId = "C-42", barcodeValue = "123456789012"),
        WalletItem.Login("4", "Email", username = "me@example.org", password = "hunter2hunter2", urls = listOf("https://mail.example.org"), totp = "JBSWY3DPEHPK3PXP"),
        WalletItem.IdDocument("5", "Driver's licence", documentType = "Driver's licence", fullName = "A Person", documentNumber = "D1234567", expiryDate = "2030-01-01"),
        WalletItem.Note("6", "Wi-Fi", text = "Network: home\nPassword: correct-horse"),
        WalletItem.CryptoAddress("7", "Savings", address = "bc1qexampleexampleexample"),
    )

    @Test fun screensRender(): Unit = runBlocking {
        val dir = Files.createTempDirectory("lattice-test").toFile()
        val paths = AppPaths(dir)
        val vault = DesktopVault(paths, DesktopSettings(paths.settingsFile))
        render("setup") { LatticeTheme(ThemeMode.LIGHT) { SetupScreen(vault) } }
        vault.create("a long master password".toCharArray())
        assertEquals(0, vault.addAll(emptyList()))
        assertEquals(sample.size, vault.addAll(sample))
        val items = (vault.state.value as VaultState.Unlocked).items
        render("wallet-light") { LatticeTheme(ThemeMode.LIGHT) { WalletScreen(vault, items) } }
        render("wallet-neon") { LatticeTheme(ThemeMode.NEON) { WalletScreen(vault, items) } }
        render("wallet-dark") { LatticeTheme(ThemeMode.DARK) { WalletScreen(vault, items) } }
        render("detail-card") { LatticeTheme(ThemeMode.LIGHT) { WalletScreen(vault, items, initialSelected = "1") } }
        render("detail-login-neon") { LatticeTheme(ThemeMode.NEON) { WalletScreen(vault, items, initialSelected = "4") } }
        render("detail-loyalty") { LatticeTheme(ThemeMode.DARK) { WalletScreen(vault, items, Section.Of(Category.LOYALTY), initialSelected = "3") } }
        render("settings") { LatticeTheme(ThemeMode.LIGHT) { WalletScreen(vault, items, Section.Settings) } }
        vault.lock()
        render("unlock") { LatticeTheme(ThemeMode.NEON) { UnlockScreen(vault) } }
        vault.unlock("a long master password".toCharArray())
        assertEquals(sample.size, (vault.state.value as VaultState.Unlocked).items.size)
        dir.deleteRecursively()
    }
}
