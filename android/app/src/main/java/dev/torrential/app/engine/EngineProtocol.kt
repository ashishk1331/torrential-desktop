package dev.torrential.app.engine

import java.nio.ByteBuffer

data class EngineAccess(val port: Int, val token: String) {
    fun origin(): String = "http://127.0.0.1:$port"
}

data class EngineHello(val engineVersion: String, val wire: Int, val pid: Int)

object EngineProtocol {
    const val DEFAULT_PORT = 47919
    const val ENGINE_PATH = "/engine"
    const val MAX_FRAME = 33_554_432

    fun encodeHello(): String = "{\"op\":\"hello\"}"
    fun encodeShutdown(asked: Boolean): String = "{\"op\":\"shutdown\",\"asked\":$asked}"

    private fun quoted(value: String): String =
        "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\""

    fun encodeGetTorrent(path: String, dir: String): String =
        "{\"op\":\"get\",\"target\":{\"kind\":\"torrent_file\",\"value\":${quoted(path)}},\"dir\":${quoted(dir)},\"files\":[],\"max_size\":null,\"dry_run\":false}"

    fun frameJson(bytes: ByteArray): String {
        if (bytes.size < 4) throw IllegalArgumentException("the engine's reply ended before its frame")
        val length = ByteBuffer.wrap(bytes, 0, 4).int
        if (length < 0 || length > MAX_FRAME || bytes.size < 4 + length) throw IllegalArgumentException("invalid frame")
        return String(bytes, 4, length, Charsets.UTF_8)
    }

    private fun text(json: String, key: String): String? {
        val pattern = Regex("\"" + Regex.escape(key) + "\"\\s*:\\s*\"([^\"]*)\"")
        return pattern.find(json)?.groupValues?.get(1)
    }

    private fun number(json: String, key: String): Int? {
        val pattern = Regex("\"" + Regex.escape(key) + "\"\\s*:\\s*(-?[0-9]+)")
        return pattern.find(json)?.groupValues?.get(1)?.toIntOrNull()
    }

    fun parseAccess(json: String): EngineAccess {
        val port = number(json, "port") ?: throw IllegalArgumentException("missing port")
        val token = text(json, "token") ?: throw IllegalArgumentException("missing token")
        return EngineAccess(port = port, token = token)
    }

    fun parseHelloFrame(bytes: ByteArray): EngineHello {
        if (bytes.size < 4) throw IllegalArgumentException("the engine's reply ended before its frame")
        val length = ByteBuffer.wrap(bytes, 0, 4).int
        if (length < 0 || length > MAX_FRAME) throw IllegalArgumentException("invalid frame length $length")
        if (bytes.size < 4 + length) throw IllegalArgumentException("the engine's reply ended inside its frame")
        val json = String(bytes, 4, length, Charsets.UTF_8)
        val kind = text(json, "type")
        if (kind != "hello") throw IllegalArgumentException("unexpected reply: $kind")
        return EngineHello(
            engineVersion = text(json, "engine_version") ?: "",
            wire = number(json, "wire") ?: 0,
            pid = number(json, "pid") ?: 0,
        )
    }

    fun parseReplyKind(bytes: ByteArray): String {
        if (bytes.size < 4) throw IllegalArgumentException("the engine's reply ended before its frame")
        val length = ByteBuffer.wrap(bytes, 0, 4).int
        if (length < 0 || length > MAX_FRAME || bytes.size < 4 + length) throw IllegalArgumentException("invalid frame")
        return text(String(bytes, 4, length, Charsets.UTF_8), "type") ?: ""
    }
}
