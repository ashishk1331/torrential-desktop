package dev.torrential.app.engine

import android.content.Context
import java.io.File
import java.security.SecureRandom

data class EngineEnvironment(
    val home: String,
    val temp: String,
    val path: String,
    val certDir: String,
    val appSecret: String,
    val networkFile: String,
    val deleteMode: String,
    val h264Encoder: String,
) {
    fun asMap(): Map<String, String> = mapOf(
        "TORRENTIAL_HOME" to home,
        "HOME" to home,
        "TMPDIR" to temp,
        "PATH" to path,
        "SSL_CERT_DIR" to certDir,
        "TORRENTIAL_APP_SECRET" to appSecret,
        "TORRENTIAL_NETWORK_FILE" to networkFile,
        "TORRENTIAL_DELETE" to deleteMode,
        "TORRENTIAL_H264_ENCODER" to h264Encoder,
    )

    companion object {
        const val CERT_DIR = "/apex/com.android.conscrypt/cacerts:/system/etc/security/cacerts"
        const val NETWORK_FILE = "network.json"

        fun forDevice(context: Context, secret: String): EngineEnvironment {
            val engineDir = File(context.filesDir, "engine").apply { mkdirs() }
            val binDir = File(context.filesDir, "bin").apply { mkdirs() }
            val cacheDir = context.cacheDir.apply { mkdirs() }
            return EngineEnvironment(
                home = engineDir.absolutePath,
                temp = cacheDir.absolutePath,
                path = binDir.absolutePath,
                certDir = CERT_DIR,
                appSecret = secret,
                networkFile = File(engineDir, NETWORK_FILE).absolutePath,
                deleteMode = "permanent",
                h264Encoder = "mediacodec",
            )
        }

        fun newSecret(random: SecureRandom = SecureRandom()): String {
            val bytes = ByteArray(32)
            random.nextBytes(bytes)
            return bytes.joinToString("") { "%02x".format(it) }
        }
    }
}
