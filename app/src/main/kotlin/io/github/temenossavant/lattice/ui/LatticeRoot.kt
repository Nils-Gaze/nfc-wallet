package io.github.temenossavant.lattice.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import io.github.temenossavant.lattice.LatticeApp
import io.github.temenossavant.lattice.core.emv.EmvCardData
import io.github.temenossavant.lattice.core.model.Category
import io.github.temenossavant.lattice.data.VaultState
import io.github.temenossavant.lattice.ui.components.screenBackground
import io.github.temenossavant.lattice.ui.screens.CategoryScreen
import io.github.temenossavant.lattice.ui.screens.DetailScreen
import io.github.temenossavant.lattice.ui.screens.EditScreen
import io.github.temenossavant.lattice.ui.screens.HomeScreen
import io.github.temenossavant.lattice.ui.screens.NfcScreen
import io.github.temenossavant.lattice.ui.screens.SettingsScreen
import io.github.temenossavant.lattice.ui.screens.UnlockScreen
import io.github.temenossavant.lattice.ui.theme.LocalWalletStyle

val LocalApp = staticCompositionLocalOf<LatticeApp> { error("No app") }

@Composable
fun LatticeRoot(app: LatticeApp) {
    val state by app.vault.state.collectAsStateWithLifecycle()
    val style = LocalWalletStyle.current
    CompositionLocalProvider(LocalApp provides app) {
        Box(Modifier.fillMaxSize().screenBackground(MaterialTheme.colorScheme.background, style.neon)) {
            // Text without an explicit colour follows the theme (it defaulted to black before).
            CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
                when (val s = state) {
                    VaultState.NoVault -> UnlockScreen(hasVault = false)
                    VaultState.Locked -> UnlockScreen(hasVault = true)
                    is VaultState.Unlocked -> WalletNav(s)
                }
            }
        }
    }
}

@Composable
private fun WalletNav(state: VaultState.Unlocked) {
    val nav = rememberNavController()
    val context = LocalContext.current
    // Card data read over NFC, waiting to be dropped into the edit form.
    val pendingNfc = remember { mutableStateOf<EmvCardData?>(null) }
    val items = state.items

    NavHost(nav, startDestination = "home") {
        composable("home") {
            HomeScreen(
                items = items,
                onOpenItem = { nav.navigate("item/$it") },
                onOpenCategory = { nav.navigate("category/${it.name}") },
                onAdd = { nav.navigate("edit?cat=${it.name}") },
                onTapCard = { nav.navigate("nfc?fromEdit=false") },
                onSettings = { nav.navigate("settings") },
            )
        }
        composable("category/{cat}") { e ->
            val cat = Category.valueOf(e.arguments?.getString("cat") ?: Category.PAYMENT.name)
            CategoryScreen(
                category = cat,
                items = items.filter { it.category == cat },
                onBack = { nav.popBackStack() },
                onOpenItem = { nav.navigate("item/$it") },
                onAdd = { nav.navigate("edit?cat=${cat.name}") },
            )
        }
        composable("item/{id}") { e ->
            val item = items.firstOrNull { it.id == e.arguments?.getString("id") }
            if (item == null) {
                // Deleted: leave.
                androidx.compose.runtime.LaunchedEffect(Unit) { nav.popBackStack() }
            } else {
                DetailScreen(item, onBack = { nav.popBackStack() }, onEdit = { nav.navigate("edit?id=${item.id}") })
            }
        }
        composable(
            "edit?id={id}&cat={cat}",
            arguments = listOf(
                navArgument("id") { type = NavType.StringType; nullable = true; defaultValue = null },
                navArgument("cat") { type = NavType.StringType; nullable = true; defaultValue = null },
            ),
        ) { e ->
            val existing = e.arguments?.getString("id")?.let { id -> items.firstOrNull { it.id == id } }
            val cat = existing?.category ?: Category.valueOf(e.arguments?.getString("cat") ?: Category.PAYMENT.name)
            EditScreen(
                existing = existing,
                category = cat,
                pendingNfc = pendingNfc,
                onReadCard = { nav.navigate("nfc?fromEdit=true") },
                onBack = { nav.popBackStack() },
                onSaved = { id ->
                    nav.popBackStack()
                    if (existing == null) nav.navigate("item/$id")
                },
            )
        }
        composable(
            "nfc?fromEdit={fromEdit}",
            arguments = listOf(navArgument("fromEdit") { type = NavType.BoolType; defaultValue = false }),
        ) { e ->
            val fromEdit = e.arguments?.getBoolean("fromEdit") ?: false
            NfcScreen(
                onBack = { nav.popBackStack() },
                onCard = { data ->
                    pendingNfc.value = data
                    if (fromEdit) {
                        nav.popBackStack()
                    } else {
                        nav.navigate("edit?cat=${Category.PAYMENT.name}") {
                            popUpTo("home")
                        }
                    }
                    Toast.makeText(context, "Card read. Check the details and save.", Toast.LENGTH_SHORT).show()
                },
            )
        }
        composable("settings") { SettingsScreen(onBack = { nav.popBackStack() }) }
    }
}
