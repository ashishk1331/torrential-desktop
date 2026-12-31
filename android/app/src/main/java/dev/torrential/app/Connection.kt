package dev.torrential.app

import java.net.URI
import java.util.Locale

const val DEFAULT_ENGINE_PORT = 47919

enum class DeviceClass { Tv, Phone, Tablet }

/** Which shell sits on this device, from its UI mode, leanback feature and smallest width. */
object ScreenKind {
    const val UI_MODE_TV = 4

    fun of(uiModeType: Int, hasLeanback: Boolean, smallestScreenWidthDp: Int): DeviceClass =
        when {
            uiModeType == UI_MODE_TV || hasLeanback -> DeviceClass.Tv
            smallestScreenWidthDp >= 600 -> DeviceClass.Tablet
            else -> DeviceClass.Phone
        }
}

data class EngineOrigin(
    val scheme: String,
    val host: String,
    val port: Int,
) {
    val origin: String
        get() {
            val renderedHost = if (host.contains(':')) "[$host]" else host
            return "$scheme://$renderedHost:$port"
        }

    fun url(tv: Boolean): String = "$origin/?tv=" + if (tv) "on" else "auto"

    fun tvUrl(): String = url(true)

    val isHttps: Boolean
        get() = scheme == "https"

    companion object {
        fun normalize(raw: String): Result<EngineOrigin> {
            val input = raw.trim()
            if (input.isEmpty()) {
                return Result.failure(IllegalArgumentException("Enter an engine address"))
            }
            if (input.any { it.isWhitespace() }) {
                return Result.failure(IllegalArgumentException("Address contains whitespace"))
            }

            val withScheme = if (input.contains("://")) input else "http://$input"
            val uri = try {
                URI(withScheme)
            } catch (error: Exception) {
                return Result.failure(IllegalArgumentException("Malformed address", error))
            }

            val scheme = uri.scheme?.lowercase(Locale.ROOT)
                ?: return Result.failure(IllegalArgumentException("Missing scheme"))
            if (scheme != "http" && scheme != "https") {
                return Result.failure(IllegalArgumentException("Unsupported scheme"))
            }
            if (uri.userInfo != null || uri.rawUserInfo != null) {
                return Result.failure(IllegalArgumentException("Address must not include credentials"))
            }

            val uriHost = uri.host ?: return Result.failure(IllegalArgumentException("Missing host"))
            val host = normalizeHost(uriHost)
                ?: return Result.failure(IllegalArgumentException("Invalid host"))
            if (host.isEmpty() || host.any { it.isWhitespace() || it == '/' || it == '\\' }) {
                return Result.failure(IllegalArgumentException("Invalid host"))
            }

            val port = when {
                uri.port != -1 -> uri.port
                scheme == "https" -> 443
                else -> DEFAULT_ENGINE_PORT
            }
            if (port !in 1..65535) {
                return Result.failure(IllegalArgumentException("Invalid port"))
            }

            return Result.success(EngineOrigin(scheme = scheme, host = host, port = port))
        }

        internal fun normalizeHost(host: String): String? {
            val lower = host.lowercase(Locale.ROOT)
            return when {
                lower.startsWith("[") && lower.endsWith("]") -> {
                    val inner = lower.substring(1, lower.length - 1)
                    if (inner.isEmpty() || inner.any { it == '[' || it == ']' }) null else inner
                }
                lower.contains(':') -> {
                    if (lower.any { it == '[' || it == ']' }) null else lower
                }
                else -> lower
            }
        }

        internal fun defaultPort(scheme: String): Int = when (scheme.lowercase(Locale.ROOT)) {
            "https" -> 443
            "http" -> 80
            else -> -1
        }
    }
}
