package io.github.temenossavant.lattice.desktop.ui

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
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatWriter
import io.github.temenossavant.lattice.core.model.BarcodeFormat
import java.awt.RenderingHints
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Base64
import javax.imageio.ImageIO

/** The phone hides values in Public mode; the computer shows them as they are. */
@Suppress("NOTHING_TO_INLINE")
inline fun String.shown(): String = this

/** Card photos are stored inside the encrypted vault as small base64 JPEGs, same as on the phone. */
object Photos {
    private const val MAX_WIDTH = 720

    fun decode(b64: String): ImageBitmap? = if (b64.isEmpty()) null else runCatching {
        org.jetbrains.skia.Image.makeFromEncoded(Base64.getDecoder().decode(b64)).toComposeImageBitmap()
    }.getOrNull()

    /** Reads an image file and shrinks it to the size the phone uses. */
    fun encodeFile(f: File): String? {
        val src = ImageIO.read(f) ?: return null
        val scale = minOf(1.0, MAX_WIDTH.toDouble() / src.width)
        val w = (src.width * scale).toInt().coerceAtLeast(1)
        val h = (src.height * scale).toInt().coerceAtLeast(1)
        val out = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB)
        out.createGraphics().apply {
            setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
            drawImage(src, 0, 0, w, h, null)
            dispose()
        }
        val bytes = ByteArrayOutputStream().also { ImageIO.write(out, "jpg", it) }.toByteArray()
        return Base64.getEncoder().encodeToString(bytes)
    }
}

private val TwoD = setOf(BarcodeFormat.QR_CODE, BarcodeFormat.AZTEC, BarcodeFormat.DATA_MATRIX)

private fun renderBarcode(value: String, format: BarcodeFormat): ImageBitmap? = try {
    val square = format in TwoD
    val hints = mapOf(EncodeHintType.MARGIN to if (square) 1 else 4, EncodeHintType.CHARACTER_SET to "UTF-8")
    val m = MultiFormatWriter().encode(value, com.google.zxing.BarcodeFormat.valueOf(format.name), 0, 0, hints)
    val w = m.width
    val h = if (square || format == BarcodeFormat.PDF_417) m.height else 1
    val img = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
    for (y in 0 until h) for (x in 0 until w) img.setRGB(x, y, if (m.get(x, if (h == 1) 0 else y)) 0xFF000000.toInt() else 0xFFFFFFFF.toInt())
    img.toComposeImageBitmap()
} catch (e: Exception) {
    null
}

/** Always black-on-white with a quiet zone, whatever the theme: scanners need the contrast. */
@Composable
fun BarcodeView(value: String, format: BarcodeFormat, modifier: Modifier = Modifier) {
    val bmp = remember(value, format) { renderBarcode(value, format) }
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
            Image(
                bmp, "Barcode", filterQuality = FilterQuality.None, contentScale = ContentScale.FillBounds,
                modifier = if (square) Modifier.size(220.dp) else Modifier.fillMaxWidth().height(if (format == BarcodeFormat.PDF_417) 110.dp else 110.dp),
            )
        }
        Text(value, color = Color.Black, fontFamily = FontFamily.Monospace, fontSize = 14.sp, textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 10.dp), maxLines = 3)
    }
}

/** Copies text and wipes it from the clipboard after [clearAfterSeconds] if it's still there. */
object Clip {
    private var timer: java.util.Timer? = null

    fun copy(text: String, clearAfterSeconds: Int) {
        val cb = Toolkit.getDefaultToolkit().systemClipboard
        cb.setContents(StringSelection(text), null)
        timer?.cancel()
        if (clearAfterSeconds <= 0) return
        timer = java.util.Timer(true).apply {
            schedule(object : java.util.TimerTask() {
                override fun run() {
                    runCatching {
                        val now = cb.getData(java.awt.datatransfer.DataFlavor.stringFlavor) as? String
                        if (now == text) cb.setContents(StringSelection(""), null)
                    }
                }
            }, clearAfterSeconds * 1000L)
        }
    }
}
