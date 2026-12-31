package dev.torrential.app.web

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MediaKeysTest {
    @Test
    fun playPauseMapsToSpace() {
        val key = MediaKeys.forKeyCode(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
        assertEquals(DomKey(" ", "Space", 32), key)
        assertEquals(key, MediaKeys.forKeyCode(KeyEvent.KEYCODE_MEDIA_PLAY))
        assertEquals(key, MediaKeys.forKeyCode(KeyEvent.KEYCODE_MEDIA_PAUSE))
    }

    @Test
    fun fastForwardAndRewindMapToArrows() {
        assertEquals(
            DomKey("ArrowRight", "ArrowRight", 39),
            MediaKeys.forKeyCode(KeyEvent.KEYCODE_MEDIA_FAST_FORWARD),
        )
        assertEquals(
            DomKey("ArrowLeft", "ArrowLeft", 37),
            MediaKeys.forKeyCode(KeyEvent.KEYCODE_MEDIA_REWIND),
        )
    }

    @Test
    fun otherKeysAreNotIntercepted() {
        assertNull(MediaKeys.forKeyCode(KeyEvent.KEYCODE_DPAD_CENTER))
        assertNull(MediaKeys.forKeyCode(KeyEvent.KEYCODE_BACK))
    }
}
