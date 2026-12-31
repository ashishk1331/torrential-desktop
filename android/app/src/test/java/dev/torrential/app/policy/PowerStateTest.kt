package dev.torrential.app.policy

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PowerStateTest {
    @Test
    fun locksAreHeldOnlyWhileAJobNeedsTheNetwork() {
        assertTrue(PowerState.keepsLocks(listOf("queued")))
        assertTrue(PowerState.keepsLocks(listOf("done", "downloading")))
        assertFalse(PowerState.keepsLocks(listOf("paused", "done", "error")))
        assertFalse(PowerState.keepsLocks(emptyList()))
    }
}
