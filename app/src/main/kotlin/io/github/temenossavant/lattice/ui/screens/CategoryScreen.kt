package io.github.temenossavant.lattice.ui.screens

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.FilledTonalButton
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import io.github.temenossavant.lattice.ui.components.ItemBack
import io.github.temenossavant.lattice.ui.components.Peek
import io.github.temenossavant.lattice.ui.components.tapNotHold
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
    var flippedId by rememberSaveable { mutableStateOf<String?>(null) }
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
                    items(sorted, key = { it.id }) { item ->
                        FlipCard(
                            item,
                            flipped = flippedId == item.id,
                            // Tap flips this card (and turns any other one back over); tap again flips it back.
                            onTap = { flippedId = if (flippedId == item.id) null else item.id },
                            onOpen = { onOpenItem(item.id) },
                            // A flipped card sits on top of the stack so its back is fully visible.
                            modifier = Modifier.zIndex(if (flippedId == item.id) 1f else 0f),
                        )
                    }
                }
            }
        }
    }
}

/**
 * A card in the list. Tap flips it over to show its back (notes, or a note's text) with an Open
 * button; tap again flips it back. Double tap opens it. Holding does nothing here, because in
 * Public mode that's how you reveal the card.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun FlipCard(item: WalletItem, flipped: Boolean, onTap: () -> Unit, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val rotation by androidx.compose.animation.core.animateFloatAsState(
        if (flipped) 180f else 0f, androidx.compose.animation.core.tween(400), label = "flip",
    )
    Box(
        modifier
            .graphicsLayer { rotationY = rotation; cameraDistance = 14f * density }
            .tapNotHold(onDoubleTap = onOpen, onTap = onTap),
    ) {
        if (rotation <= 90f) {
            CardFace(item)
        } else {
            Box(Modifier.graphicsLayer { rotationY = 180f }) {
                Peek { if (item is WalletItem.PaymentCard) CardBack(item) else ItemBack(item) }
                FilledTonalButton(
                    onClick = onOpen,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 2.dp),
                    modifier = Modifier.align(Alignment.BottomEnd).padding(10.dp),
                ) {
                    Text("Open")
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(18.dp))
                }
            }
        }
    }
}
