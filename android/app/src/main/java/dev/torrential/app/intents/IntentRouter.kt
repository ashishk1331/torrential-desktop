package dev.torrential.app.intents

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast

sealed class IncomingTorrent {
    data class Magnet(val uri: String) : IncomingTorrent()
    data class TorrentFile(val uri: Uri) : IncomingTorrent()
}

object IntentRouter {
    fun read(intent: Intent?): IncomingTorrent? {
        if (intent?.action != Intent.ACTION_VIEW) return null
        val data = intent.data ?: return null
        return when {
            data.scheme == "magnet" -> IncomingTorrent.Magnet(data.toString())
            intent.type == "application/x-bittorrent" -> IncomingTorrent.TorrentFile(data)
            data.toString().endsWith(".torrent", ignoreCase = true) -> IncomingTorrent.TorrentFile(data)
            else -> null
        }
    }

    /** Always asks before adding a magnet or .torrent file to the engine. */
    fun confirm(context: Context, incoming: IncomingTorrent, onAdd: (IncomingTorrent) -> Unit) {
        val label = when (incoming) {
            is IncomingTorrent.Magnet -> "magnet link"
            is IncomingTorrent.TorrentFile -> fileName(context, incoming.uri) ?: "torrent file"
        }
        android.app.AlertDialog.Builder(context)
            .setTitle("Add to Torrential?")
            .setMessage("Add this $label to your downloads?")
            .setPositiveButton("Add") { _, _ -> onAdd(incoming) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    /** The name of the file. The last part of its address is often only a number. */
    private fun fileName(context: Context, uri: Uri): String? {
        val name = try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null }
        } catch (_: Exception) {
            null
        }
        return (name ?: uri.lastPathSegment)?.takeIf { it.isNotBlank() }
    }

    fun showAdded(context: Context) {
        Toast.makeText(context, "Asked Torrential to add the download", Toast.LENGTH_SHORT).show()
    }
}
