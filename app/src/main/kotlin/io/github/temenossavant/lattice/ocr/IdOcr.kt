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
    private fun dataDir(context: Context): File {
        val dir = File(context.noBackupFilesDir, "tess")
        val model = File(dir, "tessdata/eng.traineddata")
        if (!model.exists() || model.length() == 0L) {
            model.parentFile?.mkdirs()
            val tmp = File(model.parentFile, "eng.part")
            context.assets.open("tessdata/eng.traineddata").use { i -> tmp.outputStream().use { i.copyTo(it) } }
            tmp.renameTo(model)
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
