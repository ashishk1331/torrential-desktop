package dev.torrential.app.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class EngineLifecycleTest {
    @Test
    fun endpointIsReusedUntilTheServiceClearsIt() {
        val store = EngineEndpointStore()
        var ports = 0
        var secrets = 0
        val first = store.currentOrCreate({ ++ports }, { "s${++secrets}" })
        val second = store.currentOrCreate({ ++ports }, { "s${++secrets}" })
        assertEquals(first, second)
        assertEquals(1, ports)
        store.clear()
        val next = store.currentOrCreate({ ++ports }, { "s${++secrets}" })
        assertFalse(next == first)
    }

    @Test
    fun retryWaitsForTheServiceToFinishStopping() {
        val gate = EngineStopGate()
        val token = gate.next()
        val done = AtomicBoolean(false)
        val arrived = CountDownLatch(1)
        Thread {
            done.set(gate.await(token, 2_000))
            arrived.countDown()
        }.start()
        Thread.sleep(50)
        assertFalse("await must not finish before the stop is complete", done.get())
        gate.complete(token)
        assertTrue(arrived.await(1, TimeUnit.SECONDS))
        assertTrue(done.get())
    }

    @Test
    fun torrentFileGetNamesTheFileAsATarget() {
        val body = EngineProtocol.encodeGetTorrent("/data/app/incoming.torrent", "/data/downloads")
        assertTrue(body.contains("\"op\":\"get\""))
        assertTrue(body.contains("\"kind\":\"torrent_file\""))
        assertTrue(body.contains("\"value\":\"/data/app/incoming.torrent\""))
    }
}
