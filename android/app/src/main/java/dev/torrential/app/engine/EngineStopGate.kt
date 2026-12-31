package dev.torrential.app.engine

/** Lets a retry wait for the service to finish stopping the engine instead of sleeping a fixed time. */
class EngineStopGate {
    private val lock = Object()
    private var latest = 0L
    private var completed = 0L

    fun next(): Long = synchronized(lock) {
        latest += 1
        latest
    }

    fun complete(token: Long) = synchronized(lock) {
        if (token > completed) completed = token
        lock.notifyAll()
    }

    fun await(token: Long, timeoutMs: Long): Boolean = synchronized(lock) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (completed < token) {
            val left = deadline - System.currentTimeMillis()
            if (left <= 0) return false
            lock.wait(left)
        }
        true
    }
}
