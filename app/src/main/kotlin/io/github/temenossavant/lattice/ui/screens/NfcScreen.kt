package io.github.temenossavant.lattice.ui.screens

import android.content.Intent
import android.provider.Settings
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Nfc
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.temenossavant.lattice.MainActivity
import io.github.temenossavant.lattice.core.emv.EmvCardData
import io.github.temenossavant.lattice.nfc.NfcReadResult
import io.github.temenossavant.lattice.ui.components.WalletTopBar
import io.github.temenossavant.lattice.ui.theme.LocalWalletStyle

@Composable
fun NfcScreen(onBack: () -> Unit, onCard: (EmvCardData) -> Unit) {
    val activity = LocalContext.current as MainActivity
    val style = LocalWalletStyle.current
    var message by remember { mutableStateOf<String?>(null) }
    var done by remember { mutableStateOf(false) }

    // Reader mode only while this screen is in the foreground.
    LifecycleResumeEffect(Unit) {
        activity.nfc.start { r ->
            when (r) {
                is NfcReadResult.Card -> if (!done) { done = true; onCard(r.data) }
                is NfcReadResult.Failed -> message = r.message
            }
        }
        onPauseOrDispose { activity.nfc.stop() }
    }

    val ring = if (style.neon) style.glowA else MaterialTheme.colorScheme.primary
    val ring2 = if (style.neon) style.glowB else MaterialTheme.colorScheme.primary
    val t by rememberInfiniteTransition(label = "nfc").animateFloat(
        0f, 1f, infiniteRepeatable(tween(1800, easing = LinearEasing), RepeatMode.Restart), label = "ring",
    )

    Scaffold(containerColor = Color.Transparent, contentColor = MaterialTheme.colorScheme.onBackground, topBar = { WalletTopBar("Read a card", onBack) }) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Canvas(Modifier.size(220.dp)) {
                val maxR = size.minDimension / 2
                for (k in 0 until 3) {
                    val p = (t + k / 3f) % 1f
                    drawCircle(if (k % 2 == 0) ring else ring2, radius = maxR * (0.25f + 0.75f * p), alpha = (1f - p) * 0.8f, style = Stroke(width = 3.dp.toPx()))
                }
            }
            Icon(Icons.Outlined.Nfc, null, Modifier.size(40.dp).padding(top = 0.dp), tint = ring)
            Spacer(Modifier.height(24.dp))
            Text("Hold your card flat against the back of the phone", style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Text(
                "Keep it still for a second or two. Only the card number, expiry and (sometimes) the name are read: the same things a shop terminal sees. " +
                    "Nothing is charged, and the card's secret keys and security code can't be read.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            message?.let {
                Spacer(Modifier.height(18.dp))
                Text(it, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
                if (!activity.nfc.isEnabled && activity.nfc.isSupported) {
                    OutlinedButton(onClick = { activity.startActivity(Intent(Settings.ACTION_NFC_SETTINGS)) }) { Text("Open NFC settings") }
                }
            }
        }
    }
}
