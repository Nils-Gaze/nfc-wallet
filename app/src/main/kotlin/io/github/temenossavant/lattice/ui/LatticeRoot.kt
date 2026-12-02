package io.github.temenossavant.lattice.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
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
import io.github.temenossavant.lattice.ui.components.GlitchOverlay
import io.github.temenossavant.lattice.ui.components.screenBackground
import io.github.temenossavant.lattice.ui.screens.CategoryScreen
import io.github.temenossavant.lattice.ui.screens.DetailScreen
import io.github.temenossavant.lattice.ui.screens.EditScreen
import io.github.temenossavant.lattice.ui.screens.HomeScreen
import io.github.temenossavant.lattice.ui.screens.ImportScreen
import io.github.temenossavant.lattice.ui.screens.NfcScreen
import io.github.temenossavant.lattice.ui.screens.NfcWriteScreen
import io.github.temenossavant.lattice.ui.screens.ReceiveScreen
import io.github.temenossavant.lattice.ui.screens.SettingsScreen
import io.github.temenossavant.lattice.ui.screens.ShareScreen
import io.github.temenossavant.lattice.ui.screens.UnlockScreen
import io.github.temenossavant.lattice.ui.theme.LocalWalletStyle
import io.github.temenossavant.lattice.ui.components.LocalPublicMode

val LocalApp = staticCompositionLocalOf<LatticeApp> { error("No app") }

@Composable
fun LatticeRoot(app: LatticeApp) {
    val state by app.vault.state.collectAsStateWithLifecycle()
    val publicMode by app.settings.publicMode.collectAsStateWithLifecycle()
    val style = LocalWalletStyle.current
    var glitch by remember { mutableStateOf(false) }
    var wasUnlocked by remember { mutableStateOf(false) }
    val unlocked = state is VaultState.Unlocked
    LaunchedEffect(unlocked) {
        if (unlocked && !wasUnlocked && style.neon) glitch = true
        wasUnlocked = unlocked
    }
    CompositionLocalProvider(LocalApp provides app, LocalPublicMode provides publicMode) {
        Box(Modifier.fillMaxSize().screenBackground(MaterialTheme.colorScheme.background, style.neon)) {
            // Text without an explicit colour follows the theme.
            CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
                when (val s = state) {
                    VaultState.NoVault -> UnlockScreen(hasVault = false)
                    VaultState.Locked -> UnlockScreen(hasVault = true)
                    is VaultState.Unlocked -> WalletNav(s)
                }
            }
            if (glitch) GlitchOverlay(style.glowA, style.glowB) { glitch = false }
        }
    }
}

private fun needsNotificationPermission(c: Context) =
    Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(c, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED

@Composable
private fun WalletNav(state: VaultState.Unlocked) {
    val nav = rememberNavController()
    val context = LocalContext.current
    val app = LocalApp.current
    val pendingNfc = remember { mutableStateOf<EmvCardData?>(null) }
    val items = state.items
    val pendingOpen by app.pendingOpen.collectAsStateWithLifecycle()

    // Reopen an unsaved add/edit form after the app was locked mid-way.
    LaunchedEffect(Unit) {
        val d = app.editDraft ?: return@LaunchedEffect
        if (d.fresh && d.decoy == state.decoy && (d.existingId == null || items.any { it.id == d.existingId })) {
            nav.navigate(d.route) { launchSingleTop = true }
        } else if (!d.fresh) {
            app.editDraft = null
        }
    }

    // Opened from a reminder, the widget or the quick-settings tile.
    LaunchedEffect(pendingOpen) {
        val id = pendingOpen ?: return@LaunchedEffect
        app.pendingOpen.value = null
        if (id.isNotEmpty() && items.any { it.id == id }) nav.navigate("item/$id") { launchSingleTop = true }
        else if (id.isEmpty()) Toast.makeText(context, "Pick a quick pass: open a card and tap \"Use as quick pass\"", Toast.LENGTH_LONG).show()
    }

    // Ask once for notification permission so expiry/event reminders can show.
    val notifPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        if (!state.decoy && app.settings.remindersEnabled && needsNotificationPermission(context) && !prefs.getBoolean("askedNotif", false)) {
            prefs.edit().putBoolean("askedNotif", true).apply()
            app.suppressNextLock = true
            notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    NavHost(nav, startDestination = "home") {
        composable("home") {
            HomeScreen(
                items = items,
                decoy = state.decoy,
                onOpenItem = { nav.navigate("item/$it") },
                onOpenCategory = { nav.navigate("category/${it.name}") },
                onAdd = { nav.navigate("edit?cat=${it.name}") },
                onTapCard = { nav.navigate("nfc?fromEdit=false") },
                onImport = { nav.navigate("import") },
                onReceive = { nav.navigate("receive") },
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
                LaunchedEffect(Unit) { nav.popBackStack() }
            } else {
                DetailScreen(
                    item,
                    onBack = { nav.popBackStack() },
                    onEdit = { nav.navigate("edit?id=${item.id}") },
                    onShare = { nav.navigate("share/${item.id}") },
                    onWriteNfc = { nav.navigate("nfcwrite/${item.id}") },
                )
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
                    if (fromEdit) nav.popBackStack() else nav.navigate("edit?cat=${Category.PAYMENT.name}") { popUpTo("home") }
                    Toast.makeText(context, "Card read. Check the details and save.", Toast.LENGTH_SHORT).show()
                },
            )
        }
        composable("share/{id}") { e ->
            items.firstOrNull { it.id == e.arguments?.getString("id") }?.let { ShareScreen(it, onBack = { nav.popBackStack() }) }
        }
        composable("nfcwrite/{id}") { e ->
            items.firstOrNull { it.id == e.arguments?.getString("id") }?.let { NfcWriteScreen(it, onBack = { nav.popBackStack() }) }
        }
        composable("receive") {
            ReceiveScreen(onBack = { nav.popBackStack() }, onReceived = { id -> nav.navigate("item/$id") { popUpTo("home") } })
        }
        composable("import") { ImportScreen(onBack = { nav.popBackStack() }) }
        composable("settings") { SettingsScreen(onBack = { nav.popBackStack() }, onImport = { nav.navigate("import") }) }
    }
}
