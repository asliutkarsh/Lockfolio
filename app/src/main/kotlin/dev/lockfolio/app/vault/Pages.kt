package dev.lockfolio.app.vault

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.util.LruCache
import androidx.core.graphics.createBitmap
import androidx.exifinterface.media.ExifInterface
import dev.lockfolio.core.Scan
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Turns the pages of scans into pictures. They stay in memory only, and are gone when the vault is locked. */
class Pages(private val vault: OpenVault, private val plain: PlainFiles) {
    private val pictures = object : LruCache<Triple<String, Int, Int>, Bitmap>((Runtime.getRuntime().maxMemory() / 4).toInt()) {
        override fun sizeOf(key: Triple<String, Int, Int>, value: Bitmap) = value.allocationByteCount
    }

    /** Android can only draw one page at a time. */
    private val drawing = Mutex()

    suspend fun count(scan: Scan): Int = if (scan.isPdf) reading(scan) { it.pageCount } else 1

    /** A page whose longer side has about [size] pixels. Fails with an IOException that says why there is none. */
    suspend fun picture(scan: Scan, page: Int, size: Int): Bitmap {
        val key = Triple(scan.id, page, size)
        pictures[key]?.let { return it }
        val picture = if (scan.isPdf) reading(scan) { it.draw(page, size) } else withContext(Dispatchers.Default) { decode(size) { vault.open(scan) } }
        return picture.also { pictures.put(key, it) }
    }

    private suspend fun <T> reading(scan: Scan, block: (PdfRenderer) -> T): T = withContext(Dispatchers.IO) {
        drawing.withLock {
            try {
                PdfRenderer(plain.open(vault.channel(scan))).use(block)
            } catch (e: SecurityException) {
                throw IOException("This PDF has a password of its own. Share it with an app that can ask for it.", e)
            }
        }
    }

    private fun PdfRenderer.draw(page: Int, size: Int): Bitmap = openPage(page).use {
        val scale = size.toFloat() / maxOf(it.width, it.height)
        val picture = createBitmap((it.width * scale).toInt().coerceAtLeast(1), (it.height * scale).toInt().coerceAtLeast(1))
        // A PDF has no background of its own.
        picture.eraseColor(Color.WHITE)
        it.render(picture, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
        picture
    }

    companion object {
        /** Whether Android can show this kind of picture at all. */
        fun isPicture(open: () -> InputStream): Boolean = bounds(open()).outWidth > 0

        private fun bounds(input: InputStream) = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
            input.use { BitmapFactory.decodeStream(it, null, this) }
        }

        private inline fun decode(size: Int, open: () -> InputStream): Bitmap {
            val bounds = bounds(open())
            val longer = maxOf(bounds.outWidth, bounds.outHeight)
            // Only halves can be skipped while decoding, so this comes out between three quarters and one and a half of the size.
            val sample = generateSequence(1) { it * 2 }.first { longer / it <= size * 3 / 2 }
            val picture = open().use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) } ?: throw IOException("This picture cannot be shown")
            if (bounds.outMimeType != "image/jpeg") return picture
            // Cameras store how the phone was held, instead of turning the picture.
            val matrix = open().use { ExifInterface(it) }.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL).toMatrix() ?: return picture
            return Bitmap.createBitmap(picture, 0, 0, picture.width, picture.height, matrix, true)
        }

        private fun Int.toMatrix(): Matrix? {
            val (degrees, isMirrored) = when (this) {
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> 0f to true
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f to false
                ExifInterface.ORIENTATION_FLIP_VERTICAL -> 180f to true
                ExifInterface.ORIENTATION_TRANSPOSE -> 90f to true
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f to false
                ExifInterface.ORIENTATION_TRANSVERSE -> 270f to true
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f to false
                else -> return null
            }
            return Matrix().apply {
                postRotate(degrees)
                if (isMirrored) postScale(-1f, 1f)
            }
        }
    }
}
