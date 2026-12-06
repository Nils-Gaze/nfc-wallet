package io.github.temenossavant.lattice.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Nfc
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.temenossavant.lattice.core.model.Category
import io.github.temenossavant.lattice.core.model.WalletItem
import io.github.temenossavant.lattice.ui.LocalApp
import io.github.temenossavant.lattice.ui.components.CardFace
import io.github.temenossavant.lattice.ui.components.Panel
import io.github.temenossavant.lattice.ui.components.SectionLabel
import io.github.temenossavant.lattice.ui.components.icon
import io.github.temenossavant.lattice.ui.components.singular
import io.github.temenossavant.lattice.ui.components.subtitle
import io.github.temenossavant.lattice.ui.components.Peek
import io.github.temenossavant.lattice.ui.components.tapNotHold
import io.github.temenossavant.lattice.ui.components.shown
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.collectAsState
import io.github.temenossavant.lattice.ui.theme.LocalWalletStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    items: List<WalletItem>,
    decoy: Boolean,
    onOpenItem: (String) -> Unit,
    onOpenCategory: (Category) -> Unit,
    onAdd: (Category) -> Unit,
    onTapCard: () -> Unit,
    onImport: () -> Unit,
    onReceive: () -> Unit,
    onSettings: () -> Unit,
) {
    val app = LocalApp.current
    // A decoy wallet must look identical to the real one, so `decoy` changes nothing visible.
    @Suppress("UNUSED_VARIABLE") val isDecoy = decoy
    val style = LocalWalletStyle.current
    var showAdd by remember { mutableStateOf(false) }
    // Quick access: favourites first, then payment cards, like the top of a physical wallet.
    val quick = remember(items) {
        (items.filter { it.favorite } + items.filter { it.category == Category.PAYMENT && !it.favorite })
            .ifEmpty { items.sortedByDescending { it.updatedAt }.take(5) }
    }

    Scaffold(
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground,
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showAdd = true },
                icon = { Icon(Icons.Filled.Add, null) },
                text = { Text("Add") },
                shape = style.tileShape,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            )
        },
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = pad.calculateTopPadding() + 8.dp, bottom = 120.dp)) {
            item {
                Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(if (style.neon) "WALLET_" else "Wallet", style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.onBackground)
                        Text(
                            "${items.size} item${if (items.size == 1) "" else "s"} · encrypted on this device",
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    val public by app.settings.publicMode.collectAsState()
                    IconButton(onClick = { app.settings.setPublicMode(!public) }) {
                        Icon(
                            if (public) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                            if (public) "Public mode on: hold to reveal. Tap to turn off" else "Turn on public mode",
                            tint = if (public) MaterialTheme.colorScheme.primary else LocalContentColor.current,
                        )
                    }
                    IconButton(onClick = { app.vault.lock() }) { Icon(Icons.Outlined.Lock, "Lock now") }
                    IconButton(onClick = onSettings) { Icon(Icons.Outlined.Settings, "Settings") }
                }
            }
            item {
                Spacer(Modifier.height(16.dp))
                if (quick.isEmpty()) {
                    EmptyHero(onAdd = { showAdd = true })
                } else {
                    val pager = rememberPagerState { quick.size }
                    HorizontalPager(
                        state = pager,
                        contentPadding = PaddingValues(horizontal = 28.dp),
                        pageSpacing = 14.dp,
                    ) { page ->
                        val it = quick[page]
                        // Double tap opens; a single tap or a hold (to peek in Public mode) does nothing.
                        CardFace(it, Modifier.padding(vertical = 14.dp).tapNotHold(onDoubleTap = { onOpenItem(it.id) }) {})
                    }
                    if (quick.size > 1) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                            repeat(quick.size) { i ->
                                val on = i == pager.currentPage
                                Box(
                                    Modifier.padding(3.dp).size(if (on) 18.dp else 6.dp, 6.dp).clip(CircleShape)
                                        .background(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline),
                                )
                            }
                        }
                    }
                }
            }
            item {
                Column(Modifier.padding(horizontal = 20.dp)) {
                    SectionLabel("Categories")
                    Category.entries.chunked(2).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(bottom = 12.dp)) {
                            row.forEach { cat ->
                                CategoryTile(cat, items.count { it.category == cat }, Modifier.weight(1f)) { onOpenCategory(cat) }
                            }
                            if (row.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                    if (items.isNotEmpty()) SectionLabel("Recently updated")
                }
            }
            val recent = items.sortedByDescending { it.updatedAt }.take(6)
            if (recent.isNotEmpty()) item {
                // Same grouped-panel look as Settings.
                Panel(Modifier.padding(horizontal = 20.dp)) {
                    recent.forEach { ItemRow(it) { onOpenItem(it.id) } }
                }
            }
        }
    }

    if (showAdd) {
        val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(onDismissRequest = { showAdd = false }, sheetState = sheet, containerColor = MaterialTheme.colorScheme.surface) {
            Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 32.dp)) {
                Text("Add to wallet", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(8.dp))
                SheetRow(Icons.Outlined.Nfc, "Tap a contactless card", "Read the number and expiry from your physical card") {
                    showAdd = false; onTapCard()
                }
                SheetRow(Icons.Outlined.FileDownload, "Import from another app", "Bitwarden, KeePass, 1Password, Chrome, Aegis and more") {
                    showAdd = false; onImport()
                }
                SheetRow(Icons.Outlined.QrCodeScanner, "Receive from a Lattice user", "Post-quantum encrypted, by QR code") {
                    showAdd = false; onReceive()
                }
                Category.entries.forEach { cat ->
                    SheetRow(cat.icon, cat.singular, null) { showAdd = false; onAdd(cat) }
                }
            }
        }
    }
}

@Composable
private fun SheetRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, subtitle: String?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
        }
        Spacer(Modifier.width(14.dp))
        Column {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun CategoryTile(cat: Category, count: Int, modifier: Modifier, onClick: () -> Unit) {
    val style = LocalWalletStyle.current
    val shape = style.tileShape
    var m = modifier.clip(shape).background(MaterialTheme.colorScheme.surface)
    if (style.neon) m = modifier.border(1.dp, Brush.linearGradient(listOf(style.glowA.copy(alpha = .7f), style.glowB.copy(alpha = .5f))), shape)
        .clip(shape).background(MaterialTheme.colorScheme.surface)
    Column(m.clickable(onClick = onClick).padding(16.dp)) {
        Box(
            Modifier.size(38.dp).clip(if (style.neon) shape else CircleShape)
                .background(if (style.neon) style.glowA.copy(alpha = .12f) else MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) { Icon(cat.icon, null, tint = if (style.neon) style.glowA else MaterialTheme.colorScheme.onPrimaryContainer) }
        Spacer(Modifier.height(12.dp))
        Text(cat.title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis)
        Text(if (count == 0) "Empty" else "$count", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun ItemRow(item: WalletItem, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val style = LocalWalletStyle.current
    Peek(modifier) { Row(
        Modifier.fillMaxWidth().tapNotHold(onTap = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(52.dp, 34.dp).clip(RoundedCornerShape(6.dp)).background(Color(item.color)),
            contentAlignment = Alignment.Center,
        ) { Icon(item.category.icon, null, tint = Color.White, modifier = Modifier.size(18.dp)) }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(item.label.shown(), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(item.subtitle().shown(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    } }
}

@Composable
private fun EmptyHero(onAdd: () -> Unit) {
    val style = LocalWalletStyle.current
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 28.dp).clip(style.cardShape)
            .background(MaterialTheme.colorScheme.surfaceVariant).clickable(onClick = onAdd).padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        LatticeLogo(Modifier.size(72.dp))
        Spacer(Modifier.height(12.dp))
        Text("Your wallet is empty", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        Text(
            "Add a payment card, a loyalty card, a ticket or an ID. Everything stays encrypted on this phone.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}
