package dev.torrential.tv

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NavigationGuardTest {
    private val origin = EngineOrigin.normalize("http://192.168.1.20:47919").getOrThrow()

    @Test
    fun allowsSameOriginPathsAndQueries() {
        assertTrue(NavigationGuard.isAllowed("http://192.168.1.20:47919/", origin))
        assertTrue(NavigationGuard.isAllowed("http://192.168.1.20:47919/pair?code=1#x", origin))
    }

    @Test
    fun hostComparisonIsCaseInsensitive() {
        val local = EngineOrigin.normalize("http://mycomputer.local:47919").getOrThrow()
        assertTrue(NavigationGuard.isAllowed("http://MyComputer.LOCAL:47919/", local))
    }

    @Test
    fun blocksDifferentPort() {
        assertFalse(NavigationGuard.isAllowed("http://192.168.1.20:47920/", origin))
    }

    @Test
    fun blocksImplicitDefaultHttpPortWhenEngineUses47919() {
        assertFalse(NavigationGuard.isAllowed("http://192.168.1.20/", origin))
    }

    @Test
    fun blocksDifferentScheme() {
        assertFalse(NavigationGuard.isAllowed("https://192.168.1.20:47919/", origin))
    }

    @Test
    fun blocksDifferentHost() {
        assertFalse(NavigationGuard.isAllowed("http://192.168.1.21:47919/", origin))
        assertFalse(NavigationGuard.isAllowed("http://example.com/", origin))
    }

    @Test
    fun blocksNonHttpSchemes() {
        assertFalse(NavigationGuard.isAllowed("file:///etc/passwd", origin))
        assertFalse(NavigationGuard.isAllowed("content://provider/x", origin))
        assertFalse(NavigationGuard.isAllowed("javascript:alert(1)", origin))
        assertFalse(NavigationGuard.isAllowed("data:text/html,hi", origin))
    }

    @Test
    fun allowsBlankPage() {
        assertTrue(NavigationGuard.isAllowed("about:blank", origin))
    }

    @Test
    fun httpsOriginAllowsImplicit443AndBlocksOtherPorts() {
        val secure = EngineOrigin.normalize("https://tv.example.com").getOrThrow()
        assertTrue(NavigationGuard.isAllowed("https://tv.example.com/", secure))
        assertTrue(NavigationGuard.isAllowed("https://tv.example.com:443/path", secure))
        assertFalse(NavigationGuard.isAllowed("https://tv.example.com:8443/", secure))
        assertFalse(NavigationGuard.isAllowed("http://tv.example.com:443/", secure))
    }

    @Test
    fun rejectsMalformedAndBlankCandidates() {
        assertFalse(NavigationGuard.isAllowed(null, origin))
        assertFalse(NavigationGuard.isAllowed("", origin))
        assertFalse(NavigationGuard.isAllowed("http://[bad", origin))
    }

    @Test
    fun classifiesExternalHttpLinks() {
        assertTrue(NavigationGuard.isExternalHttp("https://github.com/ashishk1331/torrential-desktop"))
        assertTrue(NavigationGuard.isExternalHttp("http://example.com"))
        assertFalse(NavigationGuard.isExternalHttp("javascript:alert(1)"))
        assertFalse(NavigationGuard.isExternalHttp(null))
    }
}
