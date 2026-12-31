package dev.torrential.app.storage
import dev.torrential.app.policy.StoragePolicy

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File

object DownloadStore {
    const val UNINSTALL_WARNING = "Downloads are kept in the app's storage. Uninstalling Torrential deletes them."

    fun downloadDirectory(context: Context): File =
        File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir, "torrential")
            .apply { mkdirs() }

    fun freeBytes(context: Context): Long {
        val dir = downloadDirectory(context)
        return dir.usableSpace
    }

    fun hasRoom(context: Context, policy: StoragePolicy, incomingBytes: Long = 0): Boolean =
        freeBytes(context) - incomingBytes >= policy.minimumFreeBytes

    fun saveToMediaStore(context: Context, file: File, name: String = file.name): Uri? {
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, name)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/Torrential")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
        }
        val resolver = context.contentResolver
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        }
        val uri = resolver.insert(collection, values) ?: return null
        return try {
            resolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.Video.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            }
            uri
        } catch (error: Exception) {
            resolver.delete(uri, null, null)
            null
        }
    }
}
