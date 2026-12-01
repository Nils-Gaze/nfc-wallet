package io.github.temenossavant.lattice.ui.screens

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.ViewAgenda
import androidx.compose.material3.IconButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import io.github.temenossavant.lattice.ui.components.CARD_RATIO
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.temenossavant.lattice.core.model.Category
import io.github.temenossavant.lattice.core.model.WalletItem
import io.github.temenossavant.lattice.ui.components.CardFace
import io.github.temenossavant.lattice.ui.components.WalletTopBar
import io.github.temenossavant.lattice.ui.components.singular
import io.github.temenossavant.lattice.ui.theme.LocalWalletStyle

@Composable
fun CategoryScreen(
    category: Category,
    items: List<WalletItem>,
    onBack: () -> Unit,
    onOpenItem: (String) -> Unit,
    onAdd: () -> Unit,
) {
    val style = LocalWalletStyle.current
    val sorted = items.sortedWith(compareByDescending<WalletItem> { it.favorite }.thenBy { it.label.lowercase() })
    // Wallet stack: cards overlap like a physical wallet; "fan out" spreads them into a list.
    var fanned by rememberSaveable { mutableStateOf(sorted.size <= 2) }
    Scaffold(
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground,
        topBar = {
            WalletTopBar(category.title, onBack) {
                if (sorted.size > 1) IconButton(onClick = { fanned = !fanned }) {
                    Icon(if (fanned) Icons.Outlined.Layers else Icons.Outlined.ViewAgenda, if (fanned) "Stack cards" else "Fan out cards")
                }
            }
        },
        floatingActionButton = {
            FloatingActionButton(onClick = onAdd, shape = style.tileShape, containerColor = MaterialTheme.colorScheme.primary) {
                Icon(Icons.Filled.Add, "Add ${category.singular}")
            }
        },
    ) { pad ->
        if (sorted.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(pad).padding(32.dp), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Nothing here yet", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Tap + to add a ${category.singular.lowercase()}.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        } else {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val cardHeight = (maxWidth - 48.dp) / CARD_RATIO
                val spacing by animateDpAsState(
                    if (fanned) 18.dp else -(cardHeight - 64.dp),
                    spring(dampingRatio = 0.75f, stiffness = 300f), label = "fan",
                )
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = pad.calculateTopPadding() + 8.dp, bottom = 120.dp),
                    verticalArrangement = Arrangement.spacedBy(spacing),
                ) {
                    items(sorted, key = { it.id }) { CardFace(it, Modifier.clickable { onOpenItem(it.id) }) }
                }
            }
        }
    }
}
