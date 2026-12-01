package io.github.temenossavant.lattice.ui.screens

import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.UserNotAuthenticatedException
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import io.github.temenossavant.lattice.security.AuthResult
import io.github.temenossavant.lattice.security.Biometrics
import io.github.temenossavant.lattice.ui.LocalApp
import io.github.temenossavant.lattice.ui.theme.LocalWalletStyle
import kotlinx.coroutines.launch

@Composable
fun UnlockScreen(hasVault: Boolean) {
    val app = LocalApp.current
    val activity = LocalContext.current as FragmentActivity
    val scope = rememberCoroutineScope()
    val style = LocalWalletStyle.current
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var offerErase by remember { mutableStateOf(false) }
    var confirmErase by remember { mutableStateOf(false) }
    // With an app PIN set, the PIN comes first (it decides real vs decoy wallet), then the fingerprint/screen lock.
    val pinEnabled = hasVault && app.settings.pinEnabled
    var pinChoice by remember { mutableStateOf<Boolean?>(null) } // null = PIN not entered yet; true = decoy
    var pinAttempts by remember { mutableStateOf(0) }

    fun go() {
        if (busy) return
        if (pinEnabled && pinChoice == null) return
        scope.launch {
            error = null
            Biometrics.unavailableReason(activity)?.let { error = it; return@launch }
            busy = true
            try {
                if (!hasVault) app.vault.prepareKey()
                val r = Biometrics.authenticate(
                    activity,
                    if (hasVault) "Unlock your wallet" else "Create your vault",
                    if (hasVault) "Confirm it's you" else "This ties the vault key to your screen lock",
                )
                when (r) {
                    AuthResult.Success -> if (hasVault) app.vault.unlock(asDecoy = pinChoice == true) else app.vault.create()
                    AuthResult.Cancelled -> pinChoice = null
                    is AuthResult.Error -> { error = r.message; pinChoice = null }
                }
            } catch (e: KeyPermanentlyInvalidatedException) {
                error = "The hardware key for this vault was invalidated (usually because the screen lock was removed). " +
                    "The data can't be decrypted on this phone any more. Erase it and restore from a backup."
                offerErase = true
            } catch (e: UserNotAuthenticatedException) {
                error = "Authentication timed out. Try again."
            } catch (e: Exception) {
                error = e.message ?: "Something went wrong."
                if (hasVault) offerErase = true
            } finally {
                busy = false
            }
        }
    }

    LaunchedEffect(hasVault, pinChoice) { if (hasVault && (!pinEnabled || pinChoice != null)) go() }

    if (pinEnabled && pinChoice == null) {
        PinPad(
            attemptsLeft = 5 - pinAttempts,
            onPin = { pin ->
                scope.launch {
                    val s = app.settings
                    val salt = s.pinSalt ?: return@launch
                    val result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                        val arr = pin.toCharArray()
                        // Check both hashes every time so timing doesn't reveal which PIN was used.
                        val real = io.github.temenossavant.lattice.core.crypto.PinHasher.matches(arr, salt, s.pinHash ?: ByteArray(32))
                        val duress = io.github.temenossavant.lattice.core.crypto.PinHasher.matches(arr, salt, s.duressHash ?: ByteArray(32))
                        arr.fill('0')
                        when { real -> false; duress -> true; else -> null }
                    }
                    if (result == null) {
                        pinAttempts++
                        if (pinAttempts >= 5) { pinAttempts = 0; error = "Too many wrong PINs. Wait a moment and try again." ; kotlinx.coroutines.delay(30_000); error = null }
                    } else {
                        pinChoice = result
                    }
                }
            },
            message = error,
        )
        return
    }

    Column(
        Modifier.fillMaxSize().systemBarsPadding().padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        LatticeLogo(Modifier.size(132.dp))
        Spacer(Modifier.height(28.dp))
        Text(if (style.neon) "LATTICE" else "Lattice", style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.onBackground)
        Spacer(Modifier.height(8.dp))
        Text(
            if (hasVault) "Locked" else "Encrypted, offline, yours.\nCards, passes and IDs in one vault.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(36.dp))
        if (busy) {
            CircularProgressIndicator()
        } else {
            Button(onClick = { go() }, modifier = Modifier.fillMaxWidth().height(52.dp), shape = style.tileShape) {
                Icon(Icons.Outlined.Fingerprint, null)
                Spacer(Modifier.size(10.dp))
                Text(if (hasVault) "Unlock" else "Create vault")
            }
        }
        error?.let {
            Spacer(Modifier.height(18.dp))
            Text(it, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
        }
        if (offerErase) {
            TextButton(onClick = { confirmErase = true }) { Text("Erase vault and start over") }
        }
        if (!hasVault) {
            Spacer(Modifier.height(24.dp))
            Text(
                "Protected by your phone's secure hardware plus post-quantum (ML-KEM) encryption. No internet permission.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }

    if (confirmErase) {
        AlertDialog(
            onDismissRequest = { confirmErase = false },
            title = { Text("Erase everything?") },
            text = { Text("This deletes every card, pass and ID in the vault. It can't be undone. You can restore from an exported backup afterwards.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmErase = false
                    offerErase = false
                    error = null
                    scope.launch { app.vault.erase() }
                }) { Text("Erase", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmErase = false }) { Text("Cancel") } },
        )
    }
}

/** Original mark: a small lattice of nodes. Glows and pulses in the neon theme. */
@Composable
fun LatticeLogo(modifier: Modifier = Modifier) {
    val style = LocalWalletStyle.current
    val a = if (style.neon) style.glowA else MaterialTheme.colorScheme.primary
    val b = if (style.neon) style.glowB else MaterialTheme.colorScheme.onBackground
    val pulse by rememberInfiniteTransition(label = "logo").animateFloat(
        0.35f, 1f, infiniteRepeatable(tween(1800), RepeatMode.Reverse), label = "pulse",
    )
    Canvas(modifier) {
        val w = size.width
        val nodes = listOf(
            Offset(.18f, .3f), Offset(.5f, .14f), Offset(.82f, .3f),
            Offset(.18f, .7f), Offset(.5f, .5f), Offset(.82f, .7f), Offset(.5f, .86f),
        ).map { Offset(it.x * w, it.y * w) }
        val edges = listOf(0 to 1, 1 to 2, 0 to 4, 2 to 4, 3 to 4, 5 to 4, 3 to 6, 5 to 6, 1 to 4, 0 to 3, 2 to 5)
        edges.forEach { (i, j) -> drawLine(a.copy(alpha = .55f), nodes[i], nodes[j], strokeWidth = w * .018f) }
        nodes.forEachIndexed { i, p ->
            val c = if (i == 4) b else a
            if (style.neon) drawCircle(c.copy(alpha = .25f * pulse), radius = w * .085f, center = p)
            drawCircle(c, radius = w * (if (i == 4) .055f else .04f), center = p)
        }
    }
}


/** Numeric keypad for the optional app PIN / panic PIN. */
@Composable
fun PinPad(attemptsLeft: Int, onPin: (String) -> Unit, message: String?, title: String = "Enter your PIN") {
    val style = LocalWalletStyle.current
    var pin by remember { mutableStateOf("") }
    Column(
        Modifier.fillMaxSize().systemBarsPadding().padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        LatticeLogo(Modifier.size(72.dp))
        Spacer(Modifier.height(16.dp))
        Text(if (style.neon) title.uppercase() else title, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground)
        Spacer(Modifier.height(16.dp))
        Text(if (pin.isEmpty()) " " else "●".repeat(pin.length), style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
        if (attemptsLeft < 5) Text("$attemptsLeft attempts left", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        message?.let { Text(it, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center) }
        Spacer(Modifier.height(20.dp))
        val keys = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "⌫", "0", "OK")
        keys.chunked(3).forEach { row ->
            androidx.compose.foundation.layout.Row(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(bottom = 14.dp)) {
                row.forEach { k ->
                    androidx.compose.material3.FilledTonalButton(
                        onClick = {
                            when (k) {
                                "⌫" -> pin = pin.dropLast(1)
                                "OK" -> if (pin.length >= 4) { onPin(pin); pin = "" }
                                else -> if (pin.length < 12) pin += k
                            }
                        },
                        shape = style.tileShape,
                        modifier = Modifier.size(76.dp, 60.dp),
                    ) { Text(k, style = MaterialTheme.typography.titleLarge) }
                }
            }
        }
    }
}
