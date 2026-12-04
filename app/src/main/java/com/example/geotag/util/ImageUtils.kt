package com.example.geotag.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

object ImageUtils {

    // Optimized for fast mobile uploads while remaining crisp and well below the 2 MB limit.
    private const val MAX_BYTES = 500_000L
    private const val MAX_DIMENSION = 1280

    /**
     * Copies the picked image into the cache as a JPEG that is guaranteed to fit the
     * server's size limit (downscaled / recompressed if needed) and upright (EXIF applied).
     * Runs on a background dispatcher. Returns null if the image can't be read.
     */
    suspend fun prepareForUpload(context: Context, uri: Uri): File? = withContext(Dispatchers.IO) {
        try {
            val resolver = context.contentResolver

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null

            var sample = 1
            while (bounds.outWidth / sample > MAX_DIMENSION || bounds.outHeight / sample > MAX_DIMENSION) {
                sample *= 2
            }
            val decodeOptions = BitmapFactory.Options().apply { inSampleSize = sample }
            val decoded = resolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, decodeOptions)
            } ?: return@withContext null

            val orientation = try {
                resolver.openInputStream(uri)?.use {
                    ExifInterface(it).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL
                    )
                } ?: ExifInterface.ORIENTATION_NORMAL
            } catch (e: Exception) {
                ExifInterface.ORIENTATION_NORMAL
            }

            var bitmap = rotateIfNeeded(decoded, orientation)
            val out = File(context.cacheDir, "upload_${System.currentTimeMillis()}.jpg")

            var attempts = 0
            while (true) {
                var quality = 90
                while (true) {
                    FileOutputStream(out).use { bitmap.compress(Bitmap.CompressFormat.JPEG, quality, it) }
                    if (out.length() <= MAX_BYTES || quality <= 40) break
                    quality -= 10
                }
                if (out.length() <= MAX_BYTES || attempts >= 4) break
                attempts++
                val smaller = Bitmap.createScaledBitmap(
                    bitmap,
                    (bitmap.width * 0.7f).toInt().coerceAtLeast(1),
                    (bitmap.height * 0.7f).toInt().coerceAtLeast(1),
                    true
                )
                if (smaller !== bitmap) bitmap.recycle()
                bitmap = smaller
            }
            bitmap.recycle()

            if (out.length() in 1L..MAX_BYTES) out else null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    private fun rotateIfNeeded(source: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            else -> return source
        }
        val rotated = Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
        if (rotated !== source) source.recycle()
        return rotated
    }
}
