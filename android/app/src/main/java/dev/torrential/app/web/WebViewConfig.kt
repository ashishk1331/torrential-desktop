package dev.torrential.app.web

import dev.torrential.app.EngineOrigin

object WebViewConfig {
    const val MIN_CHROMIUM_MAJOR = 100
    const val TV_MODE = "on"
    const val TV_MODE_AUTO = "auto"

    fun urlFor(origin: String, tv: Boolean): String =
        "$origin/?tv=${if (tv) TV_MODE else TV_MODE_AUTO}"

    fun urlFor(origin: EngineOrigin, tv: Boolean): String = origin.url(tv)

    fun parseMajor(versionName: String?): Int? =
        versionName?.substringBefore('.')?.toIntOrNull()

    fun isWebViewSupported(major: Int?): Boolean =
        major != null && major >= MIN_CHROMIUM_MAJOR
}
