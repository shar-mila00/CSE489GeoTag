package com.example.geotag.util

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Device-local photo override for a landmark. The server's image for a landmark can't be edited
 * through the API, so this lets the user show a more fitting picture instead. The server data is
 * never touched; "Go back to the server photo" simply removes the override.
 */
object LocalImageStore {
    private const val PREFS = "landmark_local_photos"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun get(context: Context, landmarkId: Int): File? {
        val path = prefs(context).getString(landmarkId.toString(), null) ?: return null
        return File(path).takeIf { it.exists() }
    }

    suspend fun save(context: Context, landmarkId: Int, uri: Uri): Boolean = withContext(Dispatchers.IO) {
        try {
            val prepared = ImageUtils.prepareForUpload(context, uri) ?: return@withContext false
            val dir = File(context.filesDir, "landmark_photos").apply { mkdirs() }
            // A new file name each time, so Coil's cache never shows the previous picture.
            val dest = File(dir, "${landmarkId}_${System.currentTimeMillis()}.jpg")
            prepared.copyTo(dest, overwrite = true)
            prepared.delete()

            val key = landmarkId.toString()
            val old = prefs(context).getString(key, null)
            prefs(context).edit().putString(key, dest.absolutePath).apply()
            old?.let { File(it).delete() }
            true
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            false
        }
    }

    fun clear(context: Context, landmarkId: Int) {
        val key = landmarkId.toString()
        prefs(context).getString(key, null)?.let { File(it).delete() }
        prefs(context).edit().remove(key).apply()
    }
}
