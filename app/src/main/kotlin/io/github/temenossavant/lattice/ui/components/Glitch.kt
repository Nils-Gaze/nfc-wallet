package io.github.temenossavant.lattice.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.delay
import kotlin.random.Random

/** Short neon "glitch" burst played over the screen when the vault unlocks. */
@Composable
fun GlitchOverlay(a: Color, b: Color, onDone: () -> Unit) {
    var frame by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        repeat(12) { frame = it; delay(38) }
        onDone()
    }
    Canvas(Modifier.fillMaxSize()) {
        val rnd = Random(frame * 7919)
        val fade = 1f - frame / 12f
        drawRect(Color.Black.copy(alpha = 0.55f * fade))
        repeat(9) {
            val h = size.height * (0.01f + rnd.nextFloat() * 0.06f)
            val y = rnd.nextFloat() * size.height
            val shift = (rnd.nextFloat() - 0.5f) * size.width * 0.25f
            val c = if (rnd.nextBoolean()) a else b
            drawRect(c.copy(alpha = 0.55f * fade), Offset(shift, y), Size(size.width, h))
        }
        repeat(3) {
            val y = rnd.nextFloat() * size.height
            drawRect(Color.White.copy(alpha = 0.35f * fade), Offset(0f, y), Size(size.width, 2f))
        }
    }
}
