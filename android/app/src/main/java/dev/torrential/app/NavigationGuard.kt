package dev.torrential.app

import java.net.URI
import java.util.Locale

object NavigationGuard {
    const val BLANK_PAGE = "about:blank"

    fun isAllowed(candidate: String?, origin: EngineOrigin): Boolean {
        if (candidate.isNullOrBlank()) return false
        if (candidate == BLANK_PAGE) return true

        val uri = try {
            URI(candidate)
        } catch (error: Exception) {
            return false
        }
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return false
        if (scheme != origin.scheme) return false
        if (uri.userInfo != null || uri.rawUserInfo != null) return false

        val host = EngineOrigin.normalizeHost(uri.host ?: return false) ?: return false
        if (host != origin.host) return false

        val port = if (uri.port != -1) uri.port else EngineOrigin.defaultPort(scheme)
        return port == origin.port
    }

    fun isExternalHttp(candidate: String?): Boolean {
        if (candidate.isNullOrBlank()) return false
        val uri = try {
            URI(candidate)
        } catch (error: Exception) {
            return false
        }
        val scheme = uri.scheme?.lowercase(Locale.ROOT)
        return scheme == "http" || scheme == "https"
    }
}
