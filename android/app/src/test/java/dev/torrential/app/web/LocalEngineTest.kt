package dev.torrential.app.web

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalEngineTest {
    @Test
    fun parsesPortFromEngineToken() {
        assertEquals(47919, LocalEngine.parsePort("""{"port":47919,"token":"abc"}"""))
    }

    @Test
    fun rejectsMissingOrInvalidPort() {
        assertNull(LocalEngine.parsePort("not json"))
        assertNull(LocalEngine.parsePort("""{"port":0}"""))
        assertNull(LocalEngine.parsePort("""{"port":99999}"""))
    }

    @Test
    fun buildsLoopbackOriginFromToken() {
        val origin = LocalEngine.parseOrigin("""{"port":51234,"token":"abc"}""")
        assertEquals("http://127.0.0.1:51234", origin?.origin)
    }

    @Test
    fun newSecretIs64HexDigitsAndUnique() {
        val first = LocalEngine.newSecret()
        val second = LocalEngine.newSecret()
        assertEquals(64, first.length)
        assertTrue(AppCookie.isValidSecret(first))
        assertNotEquals(first, second)
    }
}
