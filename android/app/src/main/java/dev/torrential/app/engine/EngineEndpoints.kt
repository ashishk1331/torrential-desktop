package dev.torrential.app.engine

data class EngineEndpoint(val port: Int, val secret: String)

/** Keeps one port and secret for the life of the engine service, so a reopened activity matches the engine. */
class EngineEndpointStore {
    private var current: EngineEndpoint? = null

    @Synchronized
    fun currentOrCreate(choosePort: () -> Int, newSecret: () -> String): EngineEndpoint {
        current?.let { return it }
        return EngineEndpoint(choosePort(), newSecret()).also { current = it }
    }

    @Synchronized
    fun clear() {
        current = null
    }
}
