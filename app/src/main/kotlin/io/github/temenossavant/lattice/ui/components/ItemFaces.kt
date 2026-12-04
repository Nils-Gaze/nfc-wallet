package io.github.temenossavant.lattice.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.temenossavant.lattice.core.autofill.LoginMatcher
import io.github.temenossavant.lattice.core.model.WalletItem
import io.github.temenossavant.lattice.ui.theme.LocalWalletStyle

/** One labelled line on a non-card item face. */
private data class FaceLine(val key: String, val value: String)

/** What a non-card item shows on its face: a command/heading and a few labelled lines. */
private fun faceLines(item: WalletItem, revealed: Boolean): Pair<String, List<FaceLine>> = when (item) {
    is WalletItem.Login -> "login" to listOf(
        FaceLine("USER", item.username.ifBlank { "—" }),
        FaceLine("PASS", if (item.password.isEmpty()) "—" else if (revealed) item.password else "•".repeat(minOf(12, maxOf(8, item.password.length)))),
        FaceLine("HOST", item.urls.firstOrNull()?.let { LoginMatcher.registrableDomain(it) ?: it }.orEmpty()),
        FaceLine("2FA", if (item.totp.isNotBlank()) "ON" else ""),
    )
    is WalletItem.Note -> "cat note" to item.text.lines().filter { it.isNotBlank() }.take(3).map { FaceLine("", it) }
    is WalletItem.CryptoAddress -> "wallet" to listOf(FaceLine("CHAIN", item.chain), FaceLine("ADDR", item.address))
    is WalletItem.LoyaltyCard -> "member" to listOf(
        FaceLine("NAME", item.memberName), FaceLine("ID", item.memberId.ifBlank { item.barcodeValue }), FaceLine("PTS", item.balance),
    )
    is WalletItem.Pass -> "pass" to listOf(
        FaceLine("FROM", item.issuer), FaceLine("NAME", item.holderName), FaceLine("SEAT", item.seat),
        FaceLine("DATE", item.validFrom.ifBlank { item.validUntil }),
    )
    is WalletItem.IdDocument -> when (io.github.temenossavant.lattice.core.id.IdKind.of(item.documentType)) {
        io.github.temenossavant.lattice.core.id.IdKind.INSURANCE -> "insurance" to listOf(
            FaceLine("CO", item.issuer), FaceLine("POLICY", item.documentNumber), FaceLine("VEH", item.vehicle), FaceLine("EXP", item.expiryDate),
        )
        io.github.temenossavant.lattice.core.id.IdKind.REGISTRATION -> "registration" to listOf(
            FaceLine("PLATE", item.documentNumber), FaceLine("VEH", item.vehicle), FaceLine("OWNER", item.fullName), FaceLine("EXP", item.expiryDate),
        )
        io.github.temenossavant.lattice.core.id.IdKind.SSN -> "ssn" to listOf(
            FaceLine("NAME", item.fullName), FaceLine("SSN", item.documentNumber),
        )
        else -> "id" to listOf(
            FaceLine("TYPE", item.documentType), FaceLine("NAME", item.fullName), FaceLine("NO.", item.documentNumber), FaceLine("EXP", item.expiryDate),
        )
    }
    is WalletItem.PaymentCard -> "card" to emptyList()
}.let { (cmd, lines) -> cmd to lines.filter { it.value.isNotBlank() }.take(4) }

/** The back of an item: its notes. */
private fun backLines(item: WalletItem): Pair<String, List<FaceLine>> =
    if (item is WalletItem.Note) "cat note" to item.text.lines().filter { it.isNotBlank() }.take(5).map { FaceLine("", it) }.ifEmpty { listOf(FaceLine("", "(empty note)")) }
    else "cat notes" to item.notes.lines().filter { it.isNotBlank() }.take(4).map { FaceLine("", it) }
        .ifEmpty { listOf(FaceLine("", "No notes yet. Tap Edit to add some.")) }

/** Back of a non-card item, in the same style as its front. */
@Composable
fun ItemBack(item: WalletItem) {
    if (LocalWalletStyle.current.neon) TerminalFace(item, revealed = false, back = true) else DocumentFace(item, revealed = false, back = true)
}

/**
 * Neon theme, everything that isn't a payment card: an old green-phosphor terminal screen with
 * a title bar, labelled lines and a blinking block cursor. Original design.
 */
@Composable
internal fun TerminalFace(item: WalletItem, revealed: Boolean, back: Boolean = false) {
    val style = LocalWalletStyle.current
    val green = Color(0xFF3DFF7E)
    val accent = Color(item.color)
    val shape = style.cardShape
    val blink = rememberInfiniteTransition(label = "cursor").animateFloat(
        0f, 1f, infiniteRepeatable(tween(1100, easing = LinearEasing)), label = "blink",
    ).value
    val glow = TextStyle(fontFamily = FontFamily.Monospace, color = green, shadow = Shadow(green.copy(alpha = .75f), blurRadius = 10f))
    val (cmd, lines) = if (back) backLines(item) else faceLines(item, revealed)
    Box(
        Modifier
            .shadow(18.dp, shape, ambientColor = green, spotColor = green)
            .border(1.5.dp, Brush.linearGradient(listOf(green.copy(alpha = .8f), lerp(accent, green, .3f))), shape)
            .fillMaxWidth()
            .aspectRatio(CARD_RATIO)
            .clip(shape)
            .background(Brush.radialGradient(listOf(Color(0xFF0C2E18), Color(0xFF030B06))))
            .drawWithContent {
                drawContent()
                // Scanlines, then a dark vignette like the edge of a curved tube.
                val step = 3.dp.toPx()
                var y = 0f
                while (y < size.height) {
                    drawLine(Color.Black.copy(alpha = 0.28f), Offset(0f, y), Offset(size.width, y), 1.2f)
                    y += step
                }
                drawRect(Brush.radialGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .45f)), radius = size.maxDimension * 0.75f))
            },
    ) {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 14.dp)) {
            // Title bar: inverted text, like a highlighted terminal header.
            Row(
                Modifier.fillMaxWidth().background(green.copy(alpha = .9f)).padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    item.label.ifBlank { "UNTITLED" }.uppercase().shown(), Modifier.weight(1f),
                    style = TextStyle(fontFamily = FontFamily.Monospace, color = Color(0xFF031207), fontWeight = FontWeight.Bold, fontSize = 14.sp),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Icon(item.category.icon, null, tint = Color(0xFF031207), modifier = Modifier.size(16.dp))
            }
            Spacer(Modifier.size(8.dp))
            Text("> $cmd", style = glow.copy(color = green.copy(alpha = .6f), fontSize = 12.sp), maxLines = 1)
            Spacer(Modifier.size(2.dp))
            lines.forEach { l ->
                Row {
                    if (l.key.isNotEmpty()) Text(l.key.padEnd(6), style = glow.copy(color = green.copy(alpha = .6f), fontSize = 14.sp))
                    Text(
                        l.value.shown(), style = glow.copy(fontSize = 14.sp), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("> ", style = glow.copy(fontSize = 14.sp))
                Box(Modifier.size(8.dp, 15.dp).background(if (blink < .5f) green else Color.Transparent))
            }
        }
    }
}

/**
 * Clean theme, everything that isn't a payment card: a sheet of paper with a folded corner, a
 * coloured margin stripe and labelled fields, so it reads as a document rather than a card.
 */
@Composable
internal fun DocumentFace(item: WalletItem, revealed: Boolean, back: Boolean = false) {
    val style = LocalWalletStyle.current
    val accent = Color(item.color)
    val paper = Color(0xFFFCFBF8)
    val ink = Color(0xFF1B1F27)
    val faint = Color(0xFF7A808C)
    val shape = style.cardShape
    val (_, lines) = if (back) backLines(item) else faceLines(item, revealed)
    val isNote = item is WalletItem.Note || back
    Box(
        Modifier
            .shadow(10.dp, shape, ambientColor = Color.Black.copy(alpha = .2f), spotColor = Color.Black.copy(alpha = .3f))
            .fillMaxWidth()
            .aspectRatio(CARD_RATIO)
            .clip(shape)
            .background(paper)
            .drawBehind {
                // Ruled lines, faint, below the header.
                val gap = 22.dp.toPx()
                var y = 62.dp.toPx()
                while (y < size.height - 8.dp.toPx()) {
                    drawLine(Color(0xFFE4E7EE), Offset(22.dp.toPx(), y), Offset(size.width - 14.dp.toPx(), y), 1.dp.toPx())
                    y += gap
                }
                // Folded top-right corner.
                val f = 26.dp.toPx()
                drawPath(Path().apply { moveTo(size.width - f, 0f); lineTo(size.width, f); lineTo(size.width, 0f); close() }, Color(0xFFE9EBEF))
                drawPath(Path().apply { moveTo(size.width - f, 0f); lineTo(size.width - f, f); lineTo(size.width, f); close() }, lerp(paper, accent, .18f))
            },
    ) {
        // Coloured margin stripe.
        Box(Modifier.width(6.dp).fillMaxSize().background(accent))
        Column(Modifier.fillMaxSize().padding(start = 22.dp, end = 34.dp, top = 16.dp, bottom = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(26.dp).clip(androidx.compose.foundation.shape.CircleShape).background(accent.copy(alpha = .14f)), contentAlignment = Alignment.Center) {
                    Icon(item.category.icon, null, tint = accent, modifier = Modifier.size(16.dp))
                }
                Spacer(Modifier.size(10.dp))
                Text(
                    item.label.ifBlank { "Untitled" }.shown(), color = ink, fontWeight = FontWeight.SemiBold, fontSize = 17.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.size(10.dp))
            lines.forEach { l ->
                Row(Modifier.padding(vertical = 2.dp), verticalAlignment = Alignment.Bottom) {
                    if (l.key.isNotEmpty() && !isNote) {
                        Text(l.key, color = faint, fontSize = 10.sp, fontWeight = FontWeight.Medium, letterSpacing = 1.sp, modifier = Modifier.width(52.dp))
                    }
                    Text(
                        l.value.shown(), color = ink, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        fontFamily = if (l.key in setOf("PASS", "ADDR", "NO.", "SSN", "POLICY", "PLATE")) FontFamily.Monospace else FontFamily.Default,
                    )
                }
            }
        }
    }
}
