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
