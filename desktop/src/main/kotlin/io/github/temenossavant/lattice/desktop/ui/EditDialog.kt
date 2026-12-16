package io.github.temenossavant.lattice.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Casino
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import io.github.temenossavant.lattice.core.model.BarcodeFormat
import io.github.temenossavant.lattice.core.model.Category
import io.github.temenossavant.lattice.core.model.WalletItem
import io.github.temenossavant.lattice.core.model.photo
import io.github.temenossavant.lattice.core.passwords.PasswordGenerator
import io.github.temenossavant.lattice.desktop.data.DesktopVault
import kotlinx.coroutines.launch

private fun WalletItem.withPhoto(p: String): WalletItem = when (this) {
    is WalletItem.PaymentCard -> copy(photo = p)
    is WalletItem.LoyaltyCard -> copy(photo = p)
    is WalletItem.Pass -> copy(photo = p)
    is WalletItem.IdDocument -> copy(photo = p)
    else -> this
}

private fun Category.hasPhoto() = this == Category.PAYMENT || this == Category.LOYALTY || this == Category.PASS || this == Category.ID

/** Add or edit an item. [onDone] gets the saved item's id, or null if cancelled. */
@Composable
fun EditDialog(vault: DesktopVault, cat: Category, item: WalletItem?, onDone: (String?) -> Unit) {
    val scope = rememberCoroutineScope()
    val values = remember { mutableStateMapOf<String, String>().apply { item?.let { putAll(fieldsOf(it)) } } }
    var color by remember { mutableStateOf(item?.color ?: defaultColor(cat)) }
    var format by remember { mutableStateOf(item?.let { formatOf(it) } ?: defaultFormat(cat)) }
    var photo by remember { mutableStateOf(item?.photo.orEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { onDone(null) },
        title = { Text(if (item == null) "Add ${cat.singular.lowercase()}" else "Edit ${item.label.ifBlank { cat.singular.lowercase() }}") },
        text = {
            Column(Modifier.width(520.dp).heightIn(max = 620.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                fieldSpecs(cat).forEach { s ->
                    FieldInput(s, values[s.key].orEmpty(), { values[s.key] = it }, generator = cat == Category.LOGIN && s.key == "password")
                }
                if (hasBarcodeFormat(cat)) FormatPicker(format) { format = it }
                Spacer(Modifier.height(6.dp))
                Text("Colour", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CardColors.forEach { c ->
                        Box(
                            Modifier.size(28.dp).clip(CircleShape).background(Color(c))
                                .border(if (c == color) 3.dp else 0.dp, MaterialTheme.colorScheme.primary, CircleShape)
                                .clickable { color = c },
                        )
                    }
                }
                if (cat.hasPhoto()) {
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(onClick = {
                            FilePickers.openFile("Choose a photo", listOf("jpg", "jpeg", "png"))?.let { f ->
                                Photos.encodeFile(f)?.let { photo = it } ?: run { error = "Couldn't read that image." }
                            }
                        }) { Icon(Icons.Outlined.Image, null); Spacer(Modifier.width(6.dp)); Text(if (photo.isEmpty()) "Add photo" else "Replace photo") }
                        if (photo.isNotEmpty()) TextButton(onClick = { photo = "" }) { Text("Remove photo") }
                    }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val built = buildItem(cat, item, values, color, format).withPhoto(photo)
                if (built.label.isBlank()) { error = "Give it a name."; return@TextButton }
                if (built is WalletItem.Login && built.totp.isNotBlank() && io.github.temenossavant.lattice.core.otp.Totp.parse(built.totp) == null) {
                    error = "That 2FA secret doesn't look right."; return@TextButton
                }
                scope.launch { vault.upsert(built); onDone(built.id) }
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = { onDone(null) }) { Text("Cancel") } },
    )
}

@Composable
private fun FieldInput(s: FieldSpec, value: String, onChange: (String) -> Unit, generator: Boolean) {
    var show by remember { mutableStateOf(!s.secret) }
    OutlinedTextField(
        value, onChange, label = { Text(s.label) },
        placeholder = if (s.hint.isNotEmpty()) ({ Text(s.hint) }) else null,
        singleLine = !s.multiline, minLines = if (s.multiline) 3 else 1,
        textStyle = if (s.mono) TextStyle(fontFamily = FontFamily.Monospace) else MaterialTheme.typography.bodyLarge,
        visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
        trailingIcon = if (s.secret || generator) ({
            Row {
                if (generator) IconButton(onClick = { onChange(PasswordGenerator.random()); show = true }) { Icon(Icons.Outlined.Casino, "Generate") }
                if (s.secret) IconButton(onClick = { show = !show }) { Icon(if (show) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, "Show") }
            }
        }) else null,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun FormatPicker(format: BarcodeFormat?, onPick: (BarcodeFormat) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { open = true }, modifier = Modifier.padding(top = 4.dp)) {
            Text("Barcode type: ${format?.name?.replace('_', ' ') ?: "none"}")
        }
        DropdownMenu(open, { open = false }) {
            BarcodeFormat.entries.forEach { f ->
                DropdownMenuItem(text = { Text(f.name.replace('_', ' ')) }, onClick = { open = false; onPick(f) })
            }
        }
    }
}
