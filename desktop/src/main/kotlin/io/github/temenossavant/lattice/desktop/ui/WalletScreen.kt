package io.github.temenossavant.lattice.desktop.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.temenossavant.lattice.core.card.PaymentCards
import io.github.temenossavant.lattice.core.model.Category
import io.github.temenossavant.lattice.core.model.WalletItem
import io.github.temenossavant.lattice.core.model.photo
import io.github.temenossavant.lattice.core.model.withMeta
import io.github.temenossavant.lattice.core.otp.Totp
import io.github.temenossavant.lattice.desktop.data.DesktopVault
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Left-hand sections. */
sealed interface Section {
    data object All : Section
    data object Favorites : Section
    data class Of(val category: Category) : Section
    data object Settings : Section
}

@Composable
fun WalletScreen(vault: DesktopVault, items: List<WalletItem>, initialSection: Section = Section.All, initialSelected: String? = null) {
    var section by remember { mutableStateOf(initialSection) }
    var query by remember { mutableStateOf("") }
    var selectedId by remember { mutableStateOf(initialSelected) }
    var editing by remember { mutableStateOf<Pair<Category, WalletItem?>?>(null) }
    val sync by vault.sync.collectAsState()

    // Surface sets the default text colour for the theme (otherwise titles stay black in Dark/Neon).
    Surface(color = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onBackground) {
    Row(Modifier.fillMaxSize()) {
        Sidebar(section, items, sync.enabled, sync.running, onSelect = { section = it; selectedId = null }, onLock = { vault.lock() })
        Box(Modifier.weight(1f).fillMaxHeight()) {
            if (section == Section.Settings) {
                SettingsScreen(vault)
            } else {
                val shown = items.filter { item ->
                    when (val s = section) {
                        Section.All -> true
                        Section.Favorites -> item.favorite
                        is Section.Of -> item.category == s.category
                        Section.Settings -> false
                    }
                }.filter { q -> query.isBlank() || matches(q, query) }
                    .sortedWith(compareByDescending<WalletItem> { it.favorite }.thenBy { it.category.ordinal }.thenBy { it.label.lowercase() })
                Column(Modifier.fillMaxSize()) {
                    TopBar(section, query, { query = it }, onAdd = { cat -> editing = cat to null })
                    if (shown.isEmpty()) {
                        EmptyState(if (items.isEmpty()) "Your wallet is empty" else "Nothing here", if (items.isEmpty())
                            "Add a card with the + button, import a backup in Settings, or turn on sync to bring in everything from your phone." else "Try another section or search.")
                    } else {
                        LazyVerticalGrid(
                            GridCells.Adaptive(270.dp), Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = 24.dp, end = 24.dp, bottom = 24.dp),
                            horizontalArrangement = Arrangement.spacedBy(20.dp), verticalArrangement = Arrangement.spacedBy(20.dp),
                        ) {
                            items(shown, key = { it.id }) { item ->
                                Box(Modifier.clip(LocalWalletStyle.current.cardShape).clickable { selectedId = item.id }) {
                                    CardFace(item)
                                }
                            }
                        }
                    }
                }
            }
        }
        val selected = items.firstOrNull { it.id == selectedId }
        if (selected != null && section != Section.Settings) {
            DetailPane(vault, selected, onClose = { selectedId = null }, onEdit = { editing = selected.category to selected })
        }
    }
    }
    editing?.let { (cat, item) ->
        EditDialog(vault, cat, item, onDone = { saved -> editing = null; if (saved != null) selectedId = saved })
    }
}

private fun matches(item: WalletItem, q: String): Boolean {
    val n = q.trim().lowercase()
    return item.label.lowercase().contains(n) || item.subtitle().lowercase().contains(n) || item.notes.lowercase().contains(n)
}

@Composable
private fun Sidebar(section: Section, items: List<WalletItem>, syncOn: Boolean, syncing: Boolean, onSelect: (Section) -> Unit, onLock: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.width(248.dp).fillMaxHeight()) {
        Column(Modifier.padding(vertical = 18.dp, horizontal = 12.dp)) {
            Row(Modifier.padding(start = 8.dp, bottom = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                Image(androidx.compose.ui.res.painterResource("lattice.png"), null, Modifier.size(30.dp).clip(RoundedCornerShape(8.dp)))
                Spacer(Modifier.width(10.dp))
                Text(if (LocalWalletStyle.current.neon) "LATTICE" else "Lattice", style = MaterialTheme.typography.titleLarge)
            }
            NavRow("All items", Icons.Outlined.Apps, items.size, section == Section.All) { onSelect(Section.All) }
            NavRow("Favourites", Icons.Outlined.Star, items.count { it.favorite }, section == Section.Favorites) { onSelect(Section.Favorites) }
            Spacer(Modifier.height(10.dp))
            Category.entries.forEach { c ->
                NavRow(c.title, c.icon, items.count { it.category == c }, section == Section.Of(c)) { onSelect(Section.Of(c)) }
            }
            Spacer(Modifier.weight(1f))
            if (syncOn) {
                Row(Modifier.padding(start = 12.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Sync, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(8.dp))
                    Text(if (syncing) "Syncing…" else "Sync on", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            NavRow("Settings", Icons.Outlined.Settings, null, section == Section.Settings) { onSelect(Section.Settings) }
            NavRow("Lock", Icons.Outlined.Lock, null, false, onLock)
        }
    }
}

@Composable
private fun NavRow(title: String, icon: ImageVector, count: Int?, selected: Boolean, onClick: () -> Unit) {
    val bg = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
    val fg = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
    Row(
        Modifier.fillMaxWidth().clip(LocalWalletStyle.current.tileShape).background(bg).clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(20.dp), tint = fg)
        Spacer(Modifier.width(12.dp))
        Text(title, color = fg, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (count != null && count > 0) Text("$count", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun TopBar(section: Section, query: String, onQuery: (String) -> Unit, onAdd: (Category) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(24.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            when (section) {
                Section.All -> "All items"; Section.Favorites -> "Favourites"; is Section.Of -> section.category.title; Section.Settings -> "Settings"
            },
            style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f).padding(end = 12.dp),
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        OutlinedTextField(
            query, onQuery, placeholder = { Text("Search") }, singleLine = true,
            leadingIcon = { Icon(Icons.Outlined.Search, null) },
            trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { onQuery("") }) { Icon(Icons.Outlined.Close, "Clear") } },
            modifier = Modifier.width(240.dp),
        )
        Spacer(Modifier.width(12.dp))
        Box {
            FilledTonalButton(onClick = {
                if (section is Section.Of) onAdd(section.category) else menu = true
            }, modifier = Modifier.height(52.dp)) {
                Icon(Icons.Outlined.Add, null); Spacer(Modifier.width(6.dp)); Text("Add")
            }
            DropdownMenu(menu, { menu = false }) {
                Category.entries.forEach { c ->
                    DropdownMenuItem(text = { Text(c.singular) }, leadingIcon = { Icon(c.icon, null) }, onClick = { menu = false; onAdd(c) })
                }
            }
        }
    }
}

@Composable
fun EmptyState(title: String, body: String) {
    Box(Modifier.fillMaxSize().padding(48.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(8.dp))
            Text(body, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(420.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
    }
}

// ---- Detail ---------------------------------------------------------------------------------

@Composable
private fun DetailPane(vault: DesktopVault, item: WalletItem, onClose: () -> Unit, onEdit: () -> Unit) {
    val scope = rememberCoroutineScope()
    var revealed by remember(item.id) { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val clipSecs = vault.settings.prefs.clipboardClearSeconds
    var copied by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(copied) { if (copied != null) { delay(2000); copied = null } }
    fun copy(label: String, value: String) { Clip.copy(value, clipSecs); copied = label }

    Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.width(420.dp).fillMaxHeight()) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(item.category.singular, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                IconButton(onClick = { scope.launch { vault.upsert(item.withMeta(favorite = !item.favorite)) } }) {
                    Icon(if (item.favorite) Icons.Outlined.Star else Icons.Outlined.StarBorder, "Favourite")
                }
                IconButton(onClick = { revealed = !revealed }) { Icon(if (revealed) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, "Show or hide") }
                IconButton(onClick = onEdit) { Icon(Icons.Outlined.Edit, "Edit") }
                IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Outlined.Delete, "Delete") }
                IconButton(onClick = onClose) { Icon(Icons.Outlined.Close, "Close") }
            }
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
                CardFace(item, revealed = revealed)
                Spacer(Modifier.height(20.dp))
                if (item is WalletItem.Login && item.totp.isNotBlank()) TotpRow(item.totp) { copy("2FA code", it) }
                item.barcode()?.let { (v, f) -> BarcodeView(v, f, Modifier.fillMaxWidth()); Spacer(Modifier.height(16.dp)) }
                val spec = fieldSpecs(item.category)
                val values = fieldsOf(item)
                spec.filter { it.key != "label" }.forEach { s ->
                    val v = values[s.key].orEmpty()
                    if (v.isNotBlank()) {
                        val display = when {
                            s.key == "number" && item is WalletItem.PaymentCard -> if (revealed) PaymentCards.format(v) else PaymentCards.masked(v)
                            s.secret && !revealed -> "•".repeat(minOf(14, maxOf(6, v.length)))
                            else -> v
                        }
                        FieldRow(s.label.substringBefore(" (").trim(), display, s.mono) { copy(s.label, v) }
                    }
                }
                val photo = remember(item.photo) { Photos.decode(item.photo) }
                if (photo != null) {
                    Spacer(Modifier.height(12.dp))
                    Text("Photo", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(6.dp))
                    Image(photo, null, Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.FillWidth)
                }
                if (item.updatedAt > 0) {
                    Spacer(Modifier.height(16.dp))
                    Text("Last changed ${java.text.DateFormat.getDateTimeInstance().format(java.util.Date(item.updatedAt))}",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
    copied?.let { CopiedToast("$it copied. Clears in ${clipSecs}s.") }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete \"${item.label.ifBlank { "Untitled" }}\"?") },
            text = { Text("It's also removed from your other devices at the next sync.") },
            confirmButton = { TextButton(onClick = { confirmDelete = false; onClose(); scope.launch { vault.delete(item.id) } }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

@Composable
fun CopiedToast(text: String) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.BottomCenter) {
        Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.inverseSurface, shadowElevation = 6.dp) {
            Text(text, color = MaterialTheme.colorScheme.inverseOnSurface, modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp))
        }
    }
}

@Composable
private fun FieldRow(label: String, value: String, mono: Boolean, onCopy: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClick = onCopy).padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.bodyLarge, fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default)
        }
        Icon(Icons.Outlined.ContentCopy, "Copy", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
private fun TotpRow(secret: String, onCopy: (String) -> Unit) {
    val spec = remember(secret) { Totp.parse(secret) } ?: return
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(spec) { while (true) { now = System.currentTimeMillis(); delay(500) } }
    val code = spec.code(now)
    val left = spec.secondsLeft(now)
    Surface(shape = LocalWalletStyle.current.tileShape, color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.fillMaxWidth().clickable { onCopy(code) }) {
        Column(Modifier.padding(16.dp)) {
            Text("2FA code", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(code.chunked(3).joinToString(" "), style = MaterialTheme.typography.headlineMedium, fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.weight(1f))
                Text("${left}s", color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
            LinearProgressIndicator(progress = { left / spec.period.toFloat() }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
        }
    }
    Spacer(Modifier.height(16.dp))
}
