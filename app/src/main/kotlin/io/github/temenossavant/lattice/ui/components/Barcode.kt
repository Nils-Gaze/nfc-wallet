package io.github.temenossavant.lattice.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatWriter
import io.github.temenossavant.lattice.core.model.BarcodeFormat

private val TwoD = setOf(BarcodeFormat.QR_CODE, BarcodeFormat.AZTEC, BarcodeFormat.DATA_MATRIX)

fun BarcodeFormat.toZxing(): com.google.zxing.BarcodeFormat = com.google.zxing.BarcodeFormat.valueOf(name)

fun barcodeFormatFromZxing(name: String?): BarcodeFormat? = name?.let { n -> BarcodeFormat.entries.firstOrNull { it.name == n } }

/** Renders with ZXing at 1 module = 1 pixel, then scales with nearest-neighbour so edges stay crisp. */
private fun render(value: String, format: BarcodeFormat): ImageBitmap? = try {
    val square = format in TwoD
    val hints = mapOf(EncodeHintType.MARGIN to if (square) 1 else 4, EncodeHintType.CHARACTER_SET to "UTF-8")
    val m = MultiFormatWriter().encode(value, format.toZxing(), 0, 0, hints)
    val w = m.width
    val h = if (square || format == BarcodeFormat.PDF_417) m.height else 1
    val px = IntArray(w * h)
    for (y in 0 until h) for (x in 0 until w) px[y * w + x] = if (m.get(x, if (h == 1) 0 else y)) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
    Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888).asImageBitmap()
} catch (e: Exception) {
    null
}

/** Always black-on-white with a quiet zone, whatever the theme: scanners need the contrast. */
@Composable
fun BarcodeView(value: String, format: BarcodeFormat, modifier: Modifier = Modifier) {
    val bmp = remember(value, format) { render(value, format) }
    val square = format in TwoD
    Column(
        modifier.clip(RoundedCornerShape(16.dp)).background(Color.White).padding(18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (bmp == null) {
            Box(Modifier.fillMaxWidth().height(80.dp), contentAlignment = Alignment.Center) {
                Text("Can't draw this value as ${format.name.replace('_', ' ')}", color = Color(0xFF8A1C1C), textAlign = TextAlign.Center)
            }
        } else {
            val hidden = isHidden()
            Box(contentAlignment = Alignment.Center) {
                Image(
                    bmp, "Barcode", filterQuality = FilterQuality.None, contentScale = ContentScale.FillBounds,
                    alpha = if (hidden) 0f else 1f,
                    modifier = if (square) Modifier.size(230.dp) else Modifier.fillMaxWidth().height(if (format == BarcodeFormat.PDF_417) 110.dp else 120.dp),
                )
                if (hidden) Text("Hold to show", color = Color(0xFF666666), fontSize = 15.sp)
            }
        }
        Text(value.shown(), color = Color.Black, fontFamily = FontFamily.Monospace, fontSize = 14.sp, textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 10.dp), maxLines = 3)
    }
}
