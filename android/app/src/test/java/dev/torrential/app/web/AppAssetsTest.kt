package dev.torrential.app.web

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AppAssetsTest {
    private val web = File("src/main/assets/web")

    @Test
    fun bundledPageIsTheAppOnlyHeader() {
        val html = File(web, "index.html").readText()
        val css = File(web, "assets").listFiles().orEmpty().first { it.name.endsWith(".css") }.readText()
        assertTrue(html.contains("meta name=\"torrential-app\""))
        assertTrue(html.contains("data-torrential-app=\"starting\""))
        assertTrue(css.contains("#torrential-starting"))
        assertTrue(css.contains("html:not([data-torrential-app=starting]) #torrential-starting"))
        assertFalse(html.contains("Another computer"))
        assertFalse(html.contains("Change server"))
    }

    @Test
    fun androidBootWaitsForReadyAndIsInsertedBeforeTheHashedModule() {
        val html = File(web, "index.html").readText()
        val android = html.indexOf("src=\"/assets/android-boot.js\"")
        val boot = html.indexOf("<script type=\"module\" src=\"/assets/boot")
        assertTrue("android-boot.js must be in the bundled page", android >= 0)
        assertTrue("the hashed module boot script must still be present", boot >= 0)
        assertTrue("android-boot.js must run before the module boots", android < boot)
        val script = File(web, "assets/android-boot.js").readText()
        assertTrue(script.contains("state !== 'ready'"))
        assertTrue(script.contains("document.documentElement.dataset.torrentialApp"))
        assertTrue(script.contains("window.Torrential"))
        assertTrue(script.contains("bridge.setPlaying"))
        assertTrue(script.contains("document.addEventListener('play'"))
        assertTrue(script.contains("document.addEventListener('pause'"))
        assertTrue("a video that left the page must stop holding the screen on", script.contains("!video.isConnected"))
    }
}
