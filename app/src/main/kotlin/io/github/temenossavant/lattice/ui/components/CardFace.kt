package io.github.temenossavant.lattice.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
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
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.temenossavant.lattice.core.card.CardNetwork
import io.github.temenossavant.lattice.core.card.PaymentCards
import io.github.temenossavant.lattice.core.model.WalletItem
import io.github.temenossavant.lattice.core.model.photo
import io.github.temenossavant.lattice.core.model.showsPhotoOnFace
import io.github.temenossavant.lattice.ui.theme.LocalWalletStyle

/** ID-1 card ratio (85.60 × 53.98 mm). */
const val CARD_RATIO = 1.586f

/**
 * The card face. Clean theme: soft gradient + gloss. Neon theme: cut corners, cyan→magenta
 * edge, coloured glow and scanlines.
 */
@Composable
fun CardFace(item: WalletItem, modifier: Modifier = Modifier, revealed: Boolean = false) {
    // In Public mode the whole card is one hold-to-reveal area.
    Peek(modifier) { CardFaceBody(item, revealed) }
}

@Composable
private fun CardFaceBody(item: WalletItem, revealed: Boolean) {
    val style = LocalWalletStyle.current
    // Only payment cards look like cards; everything else is a terminal screen (Neon) or a document (Clean).
    if (item !is WalletItem.PaymentCard && !item.showsPhotoOnFace) {
        if (style.neon) TerminalFace(item, revealed) else DocumentFace(item, revealed)
        return
    }
    val photo = remember(item.photo) { Photos.decode(item.photo) }
    // Neon: a slow diagonal light sweep across the card.
    val sweep = if (style.neon) {
        rememberInfiniteTransition(label = "shimmer").animateFloat(
            -0.6f, 1.6f, infiniteRepeatable(tween(3600, delayMillis = 1400, easing = LinearEasing)), label = "sweep",
        ).value
    } else 0f
    val base = Color(item.color)
    val deep = lerp(base, Color.Black, if (style.neon) 0.65f else 0.35f)
    val shape = style.cardShape
    val outer = if (style.neon) {
        Modifier
            .shadow(18.dp, shape, ambientColor = style.glowA, spotColor = style.glowB)
            .border(1.5.dp, Brush.linearGradient(listOf(style.glowA, style.glowB)), shape)
    } else {
        Modifier.shadow(10.dp, shape, ambientColor = Color.Black.copy(alpha = .25f), spotColor = Color.Black.copy(alpha = .35f))
    }
    Box(
        outer
            .fillMaxWidth()
            .aspectRatio(CARD_RATIO)
            .clip(shape)
            .background(Brush.linearGradient(listOf(lerp(base, Color.White, 0.08f), deep), Offset.Zero, Offset.Infinite))
            .drawWithContent {
                drawContent()
                if (style.neon) {
                    val w = size.width
                    drawRect(
                        Brush.linearGradient(
                            listOf(Color.Transparent, style.glowA.copy(alpha = 0.16f), Color.White.copy(alpha = 0.10f), Color.Transparent),
                            start = Offset(w * sweep - w * 0.3f, 0f), end = Offset(w * sweep + w * 0.3f, size.height),
                        ),
                    )
                }
                if (style.scanlines) {
                    val step = 3.dp.toPx()
                    var y = 0f
                    while (y < size.height) {
                        drawLine(Color.White.copy(alpha = 0.05f), Offset(0f, y), Offset(size.width, y), 1f)
                        y += step
                    }
                } else {
                    // Gloss highlight in the top-left.
                    drawCircle(
                        Brush.radialGradient(listOf(Color.White.copy(alpha = 0.18f), Color.Transparent), Offset(0f, 0f), size.width * 0.8f),
                        radius = size.width * 0.8f, center = Offset(0f, 0f),
                    )
                }
            },
    ) {
        // A photo of the card would give it away, so Public mode hides it too.
        if (photo != null && !isHidden()) {
            Image(photo, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            // Darken the bottom so the text on top stays readable.
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = .15f), Color.Black.copy(alpha = .65f)))))
        }
        val mono = if (style.neon) FontFamily.Monospace else FontFamily.Default
        Column(Modifier.fillMaxSize().padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    item.label.ifBlank { "Untitled" }.let { if (style.neon) it.uppercase() else it }.shown(),
                    color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, fontFamily = mono,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                )
                Icon(item.category.icon, null, tint = if (style.neon) style.glowA else Color.White.copy(alpha = .85f), modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.weight(1f))
            when (item) {
                is WalletItem.PaymentCard -> {
                    Chip()
                    Spacer(Modifier.size(10.dp))
                    Text(
                        (if (revealed) PaymentCards.format(item.number) else "••••  ••••  ••••  ${item.number.filter(Char::isDigit).takeLast(4)}").shown(),
                        color = Color.White, fontFamily = FontFamily.Monospace, fontSize = 18.sp, letterSpacing = 1.sp, maxLines = 1,
                    )
                    Spacer(Modifier.size(6.dp))
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(item.cardholder.shown(), color = Color.White.copy(alpha = .85f), fontSize = 12.sp, fontFamily = mono,
                            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        val exp = PaymentCards.formatExpiry(item.expiryMonth, item.expiryYear)
                        if (exp.isNotEmpty()) Text(exp.shown(), color = Color.White.copy(alpha = .85f), fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                        Spacer(Modifier.size(12.dp))
                        Text(CardNetwork.detect(item.number).display.uppercase().shown(), color = Color.White, fontWeight = FontWeight.Bold,
                            fontSize = 13.sp, fontFamily = mono)
                    }
                }
                is WalletItem.Login -> {
                    Text(item.username.ifBlank { "—" }.shown(), color = Color.White, fontFamily = mono, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        (if (revealed) item.password else "•".repeat(minOf(12, maxOf(8, item.password.length)))).shown(),
                        color = Color.White.copy(alpha = .85f), fontFamily = FontFamily.Monospace, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Text(item.subtitle().shown(), color = Color.White.copy(alpha = .7f), fontFamily = mono, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                else -> {
                    Text(item.subtitle().shown(), color = Color.White.copy(alpha = .9f), fontFamily = mono, fontSize = 15.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** A plain, original EMV-chip-like contact plate. */
@Composable
private fun Chip() {
    Box(
        Modifier.size(38.dp, 28.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(5.dp))
            .background(Brush.linearGradient(listOf(Color(0xFFE9D8A6), Color(0xFFB9975B))))
            .drawWithContent {
                drawContent()
                val c = Color(0x55000000)
                drawLine(c, Offset(size.width / 3, 0f), Offset(size.width / 3, size.height), 1.5f)
                drawLine(c, Offset(size.width * 2 / 3, 0f), Offset(size.width * 2 / 3, size.height), 1.5f)
                drawLine(c, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 1.5f)
            },
    )
}
