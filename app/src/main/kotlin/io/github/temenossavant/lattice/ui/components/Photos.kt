package io.github.temenossavant.lattice.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color as AColor
import android.util.Base64
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.ByteArrayOutputStream

/** Card photos are stored inside the encrypted vault as small JPEGs. */
object Photos {
    private const val MAX_WIDTH = 720

    fun encode(src: Bitmap): String {
        val scale = minOf(1f, MAX_WIDTH.toFloat() / src.width)
        val bmp = if (scale < 1f) Bitmap.createScaledBitmap(src, (src.width * scale).toInt(), (src.height * scale).toInt(), true) else src
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 80, out)
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }

    fun decode(b64: String): ImageBitmap? = if (b64.isEmpty()) null else runCatching {
        val bytes = Base64.decode(b64, Base64.NO_WRAP)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
    }.getOrNull()

    /**
     * Picks a card colour from a photo: the most common saturated hue bucket, falling back to the
     * average. Darkened a little so white text stays readable on the card face.
     */
    fun dominantColor(src: Bitmap): Long {
        val small = Bitmap.createScaledBitmap(src, 32, 20, true)
        val buckets = HashMap<Int, MutableList<FloatArray>>()
        val hsv = FloatArray(3)
        var r = 0L; var g = 0L; var b = 0L; var n = 0
        for (y in 0 until small.height) for (x in 0 until small.width) {
            val c = small.getPixel(x, y)
            r += AColor.red(c); g += AColor.green(c); b += AColor.blue(c); n++
            AColor.colorToHSV(c, hsv)
            if (hsv[1] > 0.35f && hsv[2] > 0.2f) buckets.getOrPut((hsv[0] / 20).toInt()) { mutableListOf() }.add(hsv.copyOf())
        }
        val best = buckets.maxByOrNull { it.value.size }?.value
        val color = if (best != null && best.size > n / 8) {
            val h = best.map { it[0] }.average().toFloat()
            val s = best.map { it[1] }.average().toFloat()
            val v = best.map { it[2] }.average().toFloat().coerceAtMost(0.72f)
            AColor.HSVToColor(floatArrayOf(h, s, v))
        } else {
            AColor.rgb((r / n * 0.7).toInt(), (g / n * 0.7).toInt(), (b / n * 0.7).toInt())
        }
        return color.toLong() and 0xFFFFFFFFL or 0xFF000000L
    }
}
