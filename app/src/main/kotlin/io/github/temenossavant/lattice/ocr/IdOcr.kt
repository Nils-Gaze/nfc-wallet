package io.github.temenossavant.lattice.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import com.googlecode.tesseract.android.TessBaseAPI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Reads the text on a photo of an ID with Tesseract, entirely on the phone. The English model
 * ships inside the APK and is copied to private storage on first use.
 */
object IdOcr {
    /** Which model the APK bundles; see fetchTessdata in app/build.gradle.kts. */
    private const val MODEL_ID = "tessdata_best-4.1.0"

    private fun dataDir(context: Context): File {
        val dir = File(context.noBackupFilesDir, "tess")
        val model = File(dir, "tessdata/eng.traineddata")
        // Re-copy when the bundled model changes (an update swapped in a bigger, more accurate one).
        val marker = File(dir, "model.id")
        val current = runCatching { marker.readText() }.getOrNull() == MODEL_ID
        if (!model.exists() || model.length() == 0L || !current) {
            model.parentFile?.mkdirs()
            val tmp = File(model.parentFile, "eng.part")
            context.assets.open("tessdata/eng.traineddata").use { i -> tmp.outputStream().use { i.copyTo(it) } }
            model.delete()
            tmp.renameTo(model)
            marker.writeText(MODEL_ID)
        }
        return dir
    }

    /** Loads a photo, upright and scaled to a size OCR handles well. */
    fun load(context: Context, uri: Uri, maxSide: Int = 2400): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
        val bmp = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: return null
        val rotation = runCatching {
            context.contentResolver.openInputStream(uri)?.use { ExifInterface(it).rotationDegrees } ?: 0
        }.getOrDefault(0)
        return if (rotation == 0) bmp
        else Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(rotation.toFloat()) }, true)
    }

    /**
     * Cleans a photo up for text reading: grey, higher contrast, and scaled so text is big enough
     * (Tesseract works best with letters roughly 20-40 px tall).
     */
    fun prepare(src: Bitmap): Bitmap {
        val longSide = maxOf(src.width, src.height)
        val scale = when {
            longSide < 1600 -> 1600f / longSide
            longSide > 2600 -> 2600f / longSide
            else -> 1f
        }
        val w = (src.width * scale).toInt().coerceAtLeast(1)
        val h = (src.height * scale).toInt().coerceAtLeast(1)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(out)
        val contrast = 1.35f
        val shift = (-0.5f * contrast + 0.5f) * 255f
        val grey = android.graphics.ColorMatrix().apply { setSaturation(0f) }
        grey.postConcat(android.graphics.ColorMatrix(floatArrayOf(
            contrast, 0f, 0f, 0f, shift,
            0f, contrast, 0f, 0f, shift,
            0f, 0f, contrast, 0f, shift,
            0f, 0f, 0f, 1f, 0f,
        )))
        val paint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG).apply { colorFilter = android.graphics.ColorMatrixColorFilter(grey) }
        canvas.drawBitmap(src, null, android.graphics.Rect(0, 0, w, h), paint)
        return out
    }

    /** Black-and-white version (Otsu threshold): helps with glare, patterned backgrounds and faint print. */
    fun binarize(grey: Bitmap): Bitmap {
        val w = grey.width; val h = grey.height
        val px = IntArray(w * h)
        grey.getPixels(px, 0, w, 0, 0, w, h)
        val hist = IntArray(256)
        for (p in px) hist[p and 0xFF]++
        val total = px.size
        var sum = 0.0
        for (i in 0..255) sum += i * hist[i].toDouble()
        var sumB = 0.0; var wB = 0; var best = 0.0; var threshold = 128
        for (t in 0..255) {
            wB += hist[t]; if (wB == 0) continue
            val wF = total - wB; if (wF == 0) break
            sumB += t * hist[t].toDouble()
            val mB = sumB / wB; val mF = (sum - sumB) / wF
            val between = wB.toDouble() * wF * (mB - mF) * (mB - mF)
            if (between > best) { best = between; threshold = t }
        }
        for (i in px.indices) px[i] = if ((px[i] and 0xFF) > threshold) -1 else -0x1000000
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }

    /**
     * Reads the photo several ways (cleaned-up and black-and-white images; whole-page and
     * scattered-text layouts, which suits cards; and the bottom strip on its own for passports)
     * and returns every reading, for [io.github.temenossavant.lattice.core.id.IdText.parseBest].
     */
    suspend fun readAll(context: Context, prepared: Bitmap, passport: Boolean): List<String> = withContext(Dispatchers.Default) {
        val api = TessBaseAPI()
        try {
            if (!api.init(dataDir(context).absolutePath, "eng")) error("The text reader couldn't start")
            val bw = binarize(prepared)
            val passes = buildList {
                add(prepared to TessBaseAPI.PageSegMode.PSM_AUTO)
                add(prepared to TessBaseAPI.PageSegMode.PSM_SPARSE_TEXT)
                add(bw to TessBaseAPI.PageSegMode.PSM_AUTO)
                if (passport) {
                    val top = (prepared.height * 0.62f).toInt()
                    add(Bitmap.createBitmap(prepared, 0, top, prepared.width, prepared.height - top) to TessBaseAPI.PageSegMode.PSM_SINGLE_BLOCK)
                }
            }
            passes.map { (img, mode) ->
                api.setPageSegMode(mode)
                api.setImage(img)
                api.getUTF8Text().orEmpty()
            }
        } finally {
            api.recycle()
        }
    }

    suspend fun read(context: Context, bitmap: Bitmap): String = withContext(Dispatchers.Default) {
        val api = TessBaseAPI()
        try {
            if (!api.init(dataDir(context).absolutePath, "eng")) error("The text reader couldn't start")
            api.setImage(bitmap)
            api.getUTF8Text().orEmpty()
        } finally {
            api.recycle()
        }
    }
}
