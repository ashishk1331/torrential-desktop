package dev.torrential.app.engine

import android.content.Context
import android.os.Build
import android.system.Os
import dev.torrential.app.BuildConfig
import dev.torrential.app.storage.DownloadStore
import dev.torrential.app.web.AppCookie
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** Starts, watches and stops the engine process that serves this device's loopback UI. */
class EngineSupervisor(
    private val context: Context,
    private val port: Int = EngineProtocol.DEFAULT_PORT,
    secret: String = EngineEnvironment.newSecret(),
) {
    private val home = File(context.filesDir, "engine").apply { mkdirs() }
    private val state = File(home, "state").apply { mkdirs() }
    private val logs = File(home, "logs").apply { mkdirs() }
    private val tokenFile = File(state, "engine-token")
    private val logFile = File(logs, "engine.log")
    private val previousLog = File(logs, "engine.log.1")
    private val bin = File(context.filesDir, "bin").apply { mkdirs() }
    private val config = File(home, "config").apply { mkdirs() }
    private val secret = secret
    private val env = EngineEnvironment.forDevice(context, secret)
    private val stopping = AtomicBoolean(false)
    private val running = AtomicBoolean(false)
    private var process: Process? = null
    private var watcher: Thread? = null
    private var access: EngineAccess? = null
    private var hello: EngineHello? = null
    private var onStatus: ((String) -> Unit)? = null
    private var lastError: String? = null

    val isRunning: Boolean get() = running.get()
    val appSecret: String get() = secret
    val currentAccess: EngineAccess? get() = access
    val currentHello: EngineHello? get() = hello
    val lastFailure: String? get() = lastError

    fun setStatusListener(listener: (String) -> Unit) {
        onStatus = listener
    }

    @Synchronized
    fun start(): Boolean {
        if (running.get()) return true
        stopping.set(false)
        lastError = null
        writeConfig()
        linkBinaries()
        stopOldEngine()
        if (!spawn()) {
            running.set(false)
            return false
        }
        running.set(true)
        startWatcher()
        return true
    }

    @Synchronized
    fun stop() {
        stopping.set(true)
        running.set(false)
        val current = access
        if (current != null) {
            try {
                request(current, EngineProtocol.encodeShutdown(true), 5000)
            } catch (_: Exception) {
            }
        }
        val child = process
        if (child != null) {
            if (!child.waitFor(10, TimeUnit.SECONDS)) {
                child.destroy()
                if (!child.waitFor(2, TimeUnit.SECONDS)) child.destroyForcibly()
            }
        }
        process = null
        access = null
        hello = null
    }

    private fun linkBinaries() {
        val nativeDir = context.applicationInfo.nativeLibraryDir
        link(File(nativeDir, "libffmpeg.so"), File(bin, "ffmpeg"))
        link(File(nativeDir, "libffprobe.so"), File(bin, "ffprobe"))
    }

    private fun link(source: File, target: File) {
        if (!source.exists()) return
        try {
            // exists() is false for a link to a folder that an app update removed, and that link must go too.
            target.delete()
            Os.symlink(source.absolutePath, target.absolutePath)
        } catch (_: Exception) {
            try {
                source.copyTo(target, overwrite = true)
                target.setExecutable(true)
            } catch (_: Exception) {
            }
        }
    }

    private fun writeConfig() {
        val downloads = DownloadStore.downloadDirectory(context)
        downloads.mkdirs()
        val file = File(config, "config.yaml")
        val text = "downloads:\n  dir: ${downloads.absolutePath}\nupdates: off\nffmpeg:\n  fetch: false\nplays:\n  max: 20GiB\n"
        file.writeText(text)
    }

    private fun engineBinary(): File {
        val nativeDir = context.applicationInfo.nativeLibraryDir
        val candidates = listOf(
            File(nativeDir, "libtorrential.so"),
            File(context.filesDir, "engine/libtorrential.so"),
        )
        return candidates.firstOrNull { it.isFile } ?: File(nativeDir, "libtorrential.so")
    }

    private fun stopOldEngine() {
        try {
            if (tokenFile.isFile) {
                val old = EngineProtocol.parseAccess(tokenFile.readText())
                request(old, EngineProtocol.encodeShutdown(true), 1500)
            }
        } catch (_: Exception) {
        }
        tokenFile.delete()
    }

    private fun spawn(): Boolean {
        val binary = engineBinary()
        if (!binary.isFile) {
            lastError = "The Torrential engine is missing at ${binary.absolutePath}"
            return false
        }
        rotateLog()
        tokenFile.delete()
        val builder = ProcessBuilder(binary.absolutePath, "daemon", "run", "--http-port", port.toString())
        builder.environment().apply {
            putAll(env.asMap())
            remove("LD_PRELOAD")
        }
        builder.redirectInput(ProcessBuilder.Redirect.from(File("/dev/null")))
        logFile.parentFile?.mkdirs()
        builder.redirectOutput(ProcessBuilder.Redirect.appendTo(logFile))
        builder.redirectErrorStream(true)
        val child = try {
            builder.start()
        } catch (error: Exception) {
            lastError = "torrential could not start its engine: ${error.message}"
            return false
        }
        process = child
        val deadline = System.currentTimeMillis() + 15_000
        while (System.currentTimeMillis() < deadline) {
            if (!child.isAlive) {
                lastError = "The engine exited while starting (${child.exitValue()})\n\n${tailLog()}"
                return false
            }
            if (probeExisting()) return true
            Thread.sleep(100)
        }
        child.destroy()
        lastError = "The engine did not start within 15 seconds\n\n${tailLog()}"
        return false
    }

    private fun probeExisting(): Boolean {
        val file = tokenFile
        if (!file.isFile) return false
        val parsed = try {
            EngineProtocol.parseAccess(file.readText())
        } catch (_: Exception) {
            return false
        }
        if (parsed.port != port) return false
        return try {
            val reply = request(parsed, EngineProtocol.encodeHello(), 1500)
            val hello = EngineProtocol.parseHelloFrame(reply)
            access = parsed
            this.hello = hello
            onStatus?.invoke("Engine ${hello.engineVersion} running")
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun request(access: EngineAccess, body: String, timeoutMs: Int): ByteArray {
        val url = URL("${access.origin()}${EngineProtocol.ENGINE_PATH}?version=${BuildConfig.VERSION_NAME}&wire=0")
        val connection = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            doOutput = true
            setRequestProperty("Authorization", "Bearer ${access.token}")
            if (AppCookie.isValidSecret(secret)) setRequestProperty("Cookie", "${AppCookie.NAME}=$secret")
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("User-Agent", "torrential/${BuildConfig.VERSION_NAME} (Android)")
        }
        return try {
            connection.outputStream.use { it.write(body.toByteArray()) }
            val status = connection.responseCode
            if (status != 200) throw IllegalStateException("engine answered HTTP $status")
            connection.inputStream.use { input ->
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    out.write(buffer, 0, read)
                }
                out.toByteArray()
            }
        } catch (error: SocketTimeoutException) {
            throw IllegalStateException("the engine did not respond in time", error)
        } finally {
            connection.disconnect()
        }
    }

    private fun startWatcher() {
        if (watcher?.isAlive == true) return
        watcher = Thread {
            var delay = 1_000L
            while (!stopping.get()) {
                val child = process
                if (child != null) {
                    try {
                        val code = child.waitFor()
                        if (stopping.get()) break
                        lastError = "The engine stopped unexpectedly (exit $code)"
                    } catch (_: InterruptedException) {
                        break
                    }
                }
                if (stopping.get()) break
                running.set(false)
                Thread.sleep(delay)
                if (stopping.get()) break
                if (spawn()) {
                    running.set(true)
                    delay = 1_000L
                } else {
                    delay = (delay * 2).coerceAtMost(60_000L)
                    lastError = (lastError ?: "The engine could not start") + "\n\n${tailLog()}"
                    onStatus?.invoke(lastError ?: "Engine stopped")
                }
            }
        }.apply {
            name = "torrential-engine-supervisor"
            isDaemon = true
            start()
        }
    }

    private fun rotateLog() {
        if (logFile.length() < 10L * 1024 * 1024) return
        if (previousLog.exists()) previousLog.delete()
        logFile.renameTo(previousLog)
    }

    private fun tailLog(limit: Int = 4096): String {
        if (!logFile.isFile) return ""
        return try {
            val bytes = logFile.readBytes()
            String(bytes, maxOf(0, bytes.size - limit), minOf(bytes.size, limit))
        } catch (_: Exception) {
            ""
        }
    }
}
