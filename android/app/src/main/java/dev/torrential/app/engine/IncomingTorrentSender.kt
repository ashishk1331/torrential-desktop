package dev.torrential.app.engine

import android.content.Context
import android.net.Uri
import dev.torrential.app.BuildConfig
import dev.torrential.app.web.AppCookie
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Copies an incoming .torrent file where the local engine can read it, then adds it with a GET request. */
object IncomingTorrentSender {
    private const val MAX_TORRENT_BYTES = 16 * 1024 * 1024

    fun send(context: Context, uri: Uri, port: Int, secret: String, dir: File): String? {
        val bytes = try {
            context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        } catch (_: Exception) {
            null
        } ?: return null
        if (bytes.isEmpty() || bytes.size > MAX_TORRENT_BYTES) return null
        val incoming = File(context.filesDir, "engine/incoming").apply { mkdirs() }
        val file = File(incoming, "incoming.torrent")
        return try {
            file.writeBytes(bytes)
            val access = EngineProtocol.parseAccess(File(context.filesDir, "engine/state/engine-token").readText())
            if (access.port != port) return null
            val hello = EngineProtocol.parseHelloFrame(post(access, secret, 0, EngineProtocol.encodeHello()))
            val reply = post(access, secret, hello.wire, EngineProtocol.encodeGetTorrent(file.absolutePath, dir.absolutePath))
            val result = JSONObject(EngineProtocol.frameJson(reply))
            if (result.optString("type") != "get") return null
            result.optJSONObject("reply")?.optJSONObject("job")?.optString("id")?.takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        } finally {
            file.delete()
        }
    }

    private fun post(access: EngineAccess, secret: String, wire: Int, body: String): ByteArray {
        val url = URL("${access.origin()}${EngineProtocol.ENGINE_PATH}?version=${BuildConfig.VERSION_NAME}&wire=$wire")
        val connection = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 10_000
            readTimeout = 30_000
            doOutput = true
            setRequestProperty("Authorization", "Bearer ${access.token}")
            if (AppCookie.isValidSecret(secret)) setRequestProperty("Cookie", "${AppCookie.NAME}=$secret")
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("User-Agent", "torrential/${BuildConfig.VERSION_NAME} (Android)")
        }
        return try {
            connection.outputStream.use { it.write(body.toByteArray()) }
            val status = connection.responseCode
            if (status != 200) throw IllegalStateException("engine answered HTTP $status")
            connection.inputStream.use { input ->
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    out.write(buffer, 0, read)
                }
                out.toByteArray()
            }
        } finally {
            connection.disconnect()
        }
    }
}
