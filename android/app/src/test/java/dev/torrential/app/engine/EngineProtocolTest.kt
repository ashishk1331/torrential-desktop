package dev.torrential.app.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.nio.ByteBuffer

class EngineProtocolTest {
    private fun frame(json: String): ByteArray {
        val bytes = json.toByteArray()
        return ByteBuffer.allocate(4 + bytes.size).putInt(bytes.size).put(bytes).array()
    }

    @Test
    fun parsesHelloFrame() {
        val hello = EngineProtocol.parseHelloFrame(frame("""{"type":"hello","engine_version":"0.9.4","wire":1,"pid":42}"""))
        assertEquals("0.9.4", hello.engineVersion)
        assertEquals(1, hello.wire)
        assertEquals(42, hello.pid)
    }

    @Test
    fun parsesAccessFile() {
        val access = EngineProtocol.parseAccess("""{"port":47919,"token":"abcd"}""")
        assertEquals(47919, access.port)
        assertEquals("abcd", access.token)
        assertEquals("http://127.0.0.1:47919", access.origin())
    }

    @Test
    fun rejectsTruncatedFrame() {
        assertThrows(IllegalArgumentException::class.java) {
            EngineProtocol.parseHelloFrame(byteArrayOf(0, 0, 0, 5, 1))
        }
    }

    @Test
    fun encodesRequests() {
        assertEquals("{\"op\":\"hello\"}", EngineProtocol.encodeHello())
        assertEquals("{\"op\":\"shutdown\",\"asked\":true}", EngineProtocol.encodeShutdown(true))
    }
}
