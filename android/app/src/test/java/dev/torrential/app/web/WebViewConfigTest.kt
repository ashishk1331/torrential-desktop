package dev.torrential.app.web

import dev.torrential.app.EngineOrigin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WebViewConfigTest {
    @Test
    fun tvLoadsWithTvModeOn() {
        assertEquals("http://host:47919/?tv=on", WebViewConfig.urlFor("http://host:47919", true))
    }

    @Test
    fun phoneAndTabletLoadWithTvModeAuto() {
        assertEquals("http://host:47919/?tv=auto", WebViewConfig.urlFor("http://host:47919", false))
    }

    @Test
    fun originHelperMatchesEngineOriginUrl() {
        val origin = EngineOrigin.normalize("host:47919").getOrThrow()
        assertEquals(origin.tvUrl(), WebViewConfig.urlFor(origin, true))
        assertEquals(origin.url(false), WebViewConfig.urlFor(origin, false))
    }

    @Test
    fun webViewBaselineIsChromium100() {
        assertFalse(WebViewConfig.isWebViewSupported(null))
        assertFalse(WebViewConfig.isWebViewSupported(99))
        assertTrue(WebViewConfig.isWebViewSupported(100))
        assertTrue(WebViewConfig.isWebViewSupported(131))
    }

    @Test
    fun parsesMajorVersionFromPackageName() {
        assertEquals(131, WebViewConfig.parseMajor("131.0.6778.39"))
        assertEquals(100, WebViewConfig.parseMajor("100"))
        assertEquals(null, WebViewConfig.parseMajor(null))
        assertEquals(null, WebViewConfig.parseMajor("dev"))
    }
}
