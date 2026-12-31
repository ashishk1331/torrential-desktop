package dev.torrential.app.web

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppCookieTest {
    private val secret = "a".repeat(64)

    @Test
    fun formatsCookieForEngineOrigin() {
        assertEquals("torrential_app=$secret; Path=/; HttpOnly; SameSite=Strict", AppCookie.header(secret))
    }

    @Test
    fun acceptsUpperAndLowerCaseHex() {
        assertTrue(AppCookie.isValidSecret("0123456789abcdef".repeat(4)))
        assertTrue(AppCookie.isValidSecret("ABCDEF0123456789".repeat(4)))
    }

    @Test
    fun rejectsWrongLengthOrNonHexSecrets() {
        assertFalse(AppCookie.isValidSecret(""))
        assertFalse(AppCookie.isValidSecret("a".repeat(63)))
        assertFalse(AppCookie.isValidSecret("a".repeat(65)))
        assertFalse(AppCookie.isValidSecret("g".repeat(64)))
        assertNull(AppCookie.header("not-a-secret"))
    }
}
