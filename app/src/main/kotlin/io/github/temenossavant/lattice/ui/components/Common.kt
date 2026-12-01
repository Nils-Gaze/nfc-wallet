package io.github.temenossavant.lattice.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import io.github.temenossavant.lattice.ui.theme.LocalWalletStyle

/** Screen background. Neon draws a faint perspective grid; clean is plain. */
fun Modifier.screenBackground(color: Color, neon: Boolean): Modifier =
    background(color).let {
        if (!neon) it else it.drawWithContent {
            drawContent()
            val grid = Color(0xFF00E5FF).copy(alpha = 0.05f)
            val step = 28.dp.toPx()
            var x = 0f
            while (x < size.width) { drawLine(grid, Offset(x, 0f), Offset(x, size.height), 1f); x += step }
            var y = 0f
            while (y < size.height) { drawLine(grid, Offset(0f, y), Offset(size.width, y), 1f); y += step }
        }
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WalletTopBar(title: String, onBack: (() -> Unit)?, actions: @Composable () -> Unit = {}) {
    val style = LocalWalletStyle.current
    TopAppBar(
        title = { Text(if (style.neon) title.uppercase() else title, style = MaterialTheme.typography.titleLarge) },
        navigationIcon = {
            if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
        },
        actions = { actions() },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
    )
}

/** A grouped settings/details panel. */
@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val style = LocalWalletStyle.current
    val shape = style.tileShape
    var m = modifier.fillMaxWidth().clip(shape).background(MaterialTheme.colorScheme.surface)
    if (style.neon) m = modifier.fillMaxWidth()
        .border(1.dp, Brush.linearGradient(listOf(style.glowA.copy(alpha = .6f), style.glowB.copy(alpha = .6f))), shape)
        .clip(shape).background(MaterialTheme.colorScheme.surface)
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
        Column(m.padding(vertical = 6.dp), content = content)
    }
}

@Composable
fun PanelRow(
    title: String,
    subtitle: String? = null,
    icon: ImageVector? = null,
    onClick: (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = null,
) {
    Row(
        Modifier.fillMaxWidth().let { if (onClick != null) it.clickable(onClick = onClick) else it }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (icon != null) Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            if (!subtitle.isNullOrBlank()) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (trailing != null) Box { trailing() }
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    val style = LocalWalletStyle.current
    Text(
        if (style.neon) "// ${text.uppercase()}" else text,
        style = MaterialTheme.typography.labelLarge,
        color = if (style.neon) style.glowB else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(start = 4.dp, top = 18.dp, bottom = 8.dp),
    )
}
