package dev.torrential.app.web

import android.view.KeyEvent

data class DomKey(val key: String, val code: String, val keyCode: Int)

object MediaKeys {
    enum class Command { Toggle, Forward, Rewind }

    fun forKeyCode(keyCode: Int): DomKey? = when (keyCode) {
        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
        KeyEvent.KEYCODE_MEDIA_PLAY,
        KeyEvent.KEYCODE_MEDIA_PAUSE,
        -> DomKey(" ", "Space", 32)
        KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> DomKey("ArrowRight", "ArrowRight", 39)
        KeyEvent.KEYCODE_MEDIA_REWIND -> DomKey("ArrowLeft", "ArrowLeft", 37)
        else -> null
    }

    fun command(keyCode: Int): Command? = when (keyCode) {
        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
        KeyEvent.KEYCODE_MEDIA_PLAY,
        KeyEvent.KEYCODE_MEDIA_PAUSE,
        -> Command.Toggle
        KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> Command.Forward
        KeyEvent.KEYCODE_MEDIA_REWIND -> Command.Rewind
        else -> null
    }
}
