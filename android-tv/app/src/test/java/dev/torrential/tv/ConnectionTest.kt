package dev.torrential.tv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectionTest {
    private fun normalize(raw: String): EngineOrigin =
        EngineOrigin.normalize(raw).getOrThrow()

    @Test
    fun bareHostUsesHttpAndDefaultPort() {
        val origin = normalize("mycomputer.local")
        assertEquals("http", origin.scheme)
        assertEquals("mycomputer.local", origin.host)
        assertEquals(47919, origin.port)
        assertEquals("http://mycomputer.local:47919", origin.origin)
    }

    @Test
    fun bareHostWithPort() {
        assertEquals("http://192.168.1.20:8080", normalize("192.168.1.20:8080").origin)
    }

    @Test
    fun explicitHttpOrigin() {
        assertEquals("http://192.168.1.20:47919", normalize("http://192.168.1.20:47919").origin)
    }

    @Test
    fun stripsPathQueryAndFragment() {
        val origin = normalize("http://mycomputer.local:47919/pair?x=1#code")
        assertEquals("http://mycomputer.local:47919", origin.origin)
    }

    @Test
    fun httpsDefaultsTo443() {
        val origin = normalize("https://tv.example.com")
        assertEquals("https://tv.example.com:443", origin.origin)
        assertTrue(origin.isHttps)
    }

    @Test
    fun httpsKeepsCustomPort() {
        assertEquals("https://tv.example.com:8443", normalize("https://tv.example.com:8443").origin)
    }

    @Test
    fun normalizesSchemeAndHostCase() {
        assertEquals("https://mycomputer.local:47919", normalize("HTTPS://MyComputer.LOCAL:47919").origin)
    }

    @Test
    fun acceptsBracketedIpv6() {
        val origin = normalize("http://[fe80::1]:47919")
        assertEquals("fe80::1", origin.host)
        assertEquals("http://[fe80::1]:47919", origin.origin)
    }

    @Test
    fun tvUrlAppendsTvMode() {
        val origin = normalize("mycomputer.local:47919")
        assertEquals("http://mycomputer.local:47919/?tv=on", origin.tvUrl())
        assertEquals("http://mycomputer.local:47919/?tv=on", origin.url(true))
    }

    @Test
    fun phoneAndTabletUrlClearsRememberedTvMode() {
        val origin = normalize("mycomputer.local:47919")
        assertEquals("http://mycomputer.local:47919/?tv=auto", origin.url(false))
    }

    @Test
    fun rejectsEmptyInput() {
        assertTrue(EngineOrigin.normalize("   ").isFailure)
    }

    @Test
    fun rejectsUnsupportedScheme() {
        assertTrue(EngineOrigin.normalize("ftp://host:47919").isFailure)
    }

    @Test
    fun rejectsCredentials() {
        assertTrue(EngineOrigin.normalize("http://user:pass@host:47919").isFailure)
    }

    @Test
    fun rejectsInvalidPort() {
        assertTrue(EngineOrigin.normalize("host:0").isFailure)
        assertTrue(EngineOrigin.normalize("host:99999").isFailure)
    }

    @Test
    fun rejectsWhitespaceInsideAddress() {
        assertTrue(EngineOrigin.normalize("my computer:47919").isFailure)
    }

    @Test
    fun rejectsMalformedAddress() {
        assertTrue(EngineOrigin.normalize("http://").isFailure)
        assertTrue(EngineOrigin.normalize("http://host:abc").isFailure)
    }
}
