package io.github.temenossavant.lattice.desktop.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.temenossavant.lattice.core.crypto.CryptoFormatException
import io.github.temenossavant.lattice.core.passwords.PasswordGenerator
import io.github.temenossavant.lattice.desktop.data.DesktopVault
import kotlinx.coroutines.launch

@Composable
private fun LockFrame(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background), contentAlignment = Alignment.Center) {
        Surface(
            shape = LocalWalletStyle.current.tileShape,
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp, shadowElevation = 8.dp,
            modifier = Modifier.width(440.dp),
        ) {
            Column(Modifier.padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Image(painterResource("lattice.png"), null, Modifier.size(72.dp).clip(RoundedCornerShape(18.dp)))
                Spacer(Modifier.height(14.dp))
                content()
            }
        }
    }
}

private fun Modifier.onEnter(action: () -> Unit) = onPreviewKeyEvent {
    if (it.type == KeyEventType.KeyDown && (it.key == Key.Enter || it.key == Key.NumPadEnter)) { action(); true } else false
}

@Composable
fun UnlockScreen(vault: DesktopVault) {
    var pw by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    fun go() {
        if (pw.isEmpty() || busy) return
        val p = pw.toCharArray(); pw = ""; busy = true; error = null
        scope.launch {
            try { vault.unlock(p) } catch (e: CryptoFormatException) { error = "Wrong master password." } catch (e: Exception) { error = "Couldn't open the vault: ${e.message}" }
            busy = false
        }
    }
    LockFrame {
        Text("Lattice is locked", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(18.dp))
        OutlinedTextField(
            pw, { pw = it; error = null }, label = { Text("Master password") }, singleLine = true,
            visualTransformation = PasswordVisualTransformation(), isError = error != null, enabled = !busy,
            supportingText = error?.let { { Text(it) } },
            modifier = Modifier.fillMaxWidth().focusRequester(focus).onEnter(::go),
        )
        Spacer(Modifier.height(12.dp))
        Button(onClick = ::go, enabled = pw.isNotEmpty() && !busy, modifier = Modifier.fillMaxWidth().height(46.dp)) {
            if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) else Text("Unlock")
        }
    }
}

@Composable
fun SetupScreen(vault: DesktopVault) {
    var pw by remember { mutableStateOf("") }
    var pw2 by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val strength = remember(pw) { if (pw.isEmpty()) null else PasswordGenerator.strength(pw) }
    val ok = pw.length >= 10 && pw == pw2
    fun go() {
        if (!ok || busy) return
        val p = pw.toCharArray(); pw = ""; pw2 = ""; busy = true
        scope.launch {
            try { vault.create(p) } catch (e: Exception) { error = "Couldn't create the vault: ${e.message}" }
            busy = false
        }
    }
    LockFrame {
        Text("Welcome to Lattice", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(8.dp))
        Text(
            "Computers don't have your phone's secure chip, so your vault here is protected by a master password. " +
                "It never leaves this computer and can't be recovered, so pick one you'll remember. Four or five random words work well.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(18.dp))
        OutlinedTextField(
            pw, { pw = it }, label = { Text("Master password") }, singleLine = true, enabled = !busy,
            visualTransformation = PasswordVisualTransformation(),
            supportingText = { Text(if (pw.isNotEmpty() && pw.length < 10) "At least 10 characters" else strength?.let { "Strength: ${it.label}" } ?: " ") },
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            pw2, { pw2 = it }, label = { Text("Type it again") }, singleLine = true, enabled = !busy,
            visualTransformation = PasswordVisualTransformation(), isError = pw2.isNotEmpty() && pw2 != pw,
            supportingText = { Text(if (pw2.isNotEmpty() && pw2 != pw) "Doesn't match" else " ") },
            modifier = Modifier.fillMaxWidth().onEnter(::go),
        )
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Spacer(Modifier.height(8.dp))
        Button(onClick = ::go, enabled = ok && !busy, modifier = Modifier.fillMaxWidth().height(46.dp)) {
            if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) else Text("Create vault")
        }
        Spacer(Modifier.height(12.dp))
        Text(
            "Already use Lattice on your phone? Create the vault, then open Settings > Sync with phone.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
        )
    }
}
