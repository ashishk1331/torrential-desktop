package dev.torrential.app.web

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import dev.torrential.app.EngineOrigin
import dev.torrential.app.engine.EngineService
import java.io.File
import java.security.SecureRandom

/** Starts the on-device engine and exposes the loopback origin and app secret the WebView needs. */
class LocalEngine(private val context: Context) {
    data class Ready(val origin: EngineOrigin, val appSecret: String)

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    val appSecret: String?
        get() = prefs.getString(KEY_SECRET, null)

    fun start() {
        val secret = appSecret ?: newSecret()
        prefs.edit().putString(KEY_SECRET, secret).apply()
        val intent = Intent(context, EngineService::class.java)
            .putExtra(EXTRA_APP_SECRET, secret)
        ContextCompat.startForegroundService(context, intent)
    }

    fun origin(): EngineOrigin? {
        val token = File(context.filesDir, STATE_TOKEN)
        if (!token.isFile) return null
        return try {
            parseOrigin(token.readText())
        } catch (_: Exception) {
            null
        }
    }

    fun ready(): Ready? {
        val secret = appSecret ?: return null
        val origin = origin() ?: return null
        return Ready(origin, secret)
    }

    companion object {
        const val EXTRA_APP_SECRET = "dev.torrential.app.engine.APP_SECRET"
        private const val PREFS_NAME = "torrential_local_engine"
        private const val KEY_SECRET = "app_secret"
        private const val STATE_TOKEN = "engine/state/engine-token"
        private val PORT = Regex("\"port\"\\s*:\\s*(\\d+)")

        fun newSecret(random: SecureRandom = SecureRandom()): String {
            val bytes = ByteArray(32)
            random.nextBytes(bytes)
            return bytes.joinToString("") { "%02x".format(it) }
        }

        fun parsePort(json: String): Int? =
            PORT.find(json)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it in 1..65535 }

        fun parseOrigin(json: String): EngineOrigin? =
            parsePort(json)?.let { EngineOrigin("http", "127.0.0.1", it) }
    }
}
