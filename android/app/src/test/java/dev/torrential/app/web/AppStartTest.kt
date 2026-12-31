package dev.torrential.app.web

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppStartTest {
    @Test
    fun keepsAFreeSavedPort() {
        assertEquals(48001, AppStart.choosePort(48001, { true }, { 50000 }))
    }

    @Test
    fun picksAFreeFallbackWhenTheSavedPortIsTaken() {
        assertEquals(47919, AppStart.choosePort(48001, { it == 47919 }, { 50000 }))
        assertEquals(50000, AppStart.choosePort(48001, { false }, { 50000 }))
    }

    @Test
    fun interceptsOnlyThePageAndAssets() {
        assertEquals("web/index.html", AppStart.assetFor("/"))
        assertEquals("web/index.html", AppStart.assetFor("/index.html"))
        for (path in listOf("/bookmarks", "/downloads", "/settings", "/devices", "/watch/abc?file=1", "/title/tt001", "/play/tt001:1:2", "/torrents")) {
            assertEquals("web/index.html", AppStart.assetFor(path))
        }
        assertEquals("web/assets/app-123.js", AppStart.assetFor("/assets/app-123.js"))
        for (path in listOf("/api/home", "/api/", "/engine", "/abc123/0/film.mkv", "/abc123/0/film.srt", "/assets/../secret")) {
            assertNull(path, AppStart.assetFor(path))
        }
    }

    @Test
    fun failureScriptIsReadableAndStandsAboveTheSearchField() {
        val script = AppStart.failureScript("The Torrential engine is missing at /data/user/0/app/lib/libtorrential.so")
        assertTrue(script.contains("Torrential could not start its engine."))
        assertFalse(script.contains("/data/user/0"))
        assertTrue(script.contains("Try again"))
        assertTrue(script.contains("torrential-retry://start"))
        assertTrue(script.contains("querySelector('search')"))
        assertTrue(script.contains("search.parentNode.insertBefore(box, search)"))
        assertTrue(script.contains("setInterval"))
        assertTrue(script.contains("overflow-wrap:anywhere"))
    }

    @Test
    fun failureMessageStaysShort() {
        assertEquals("Torrential could not start its engine.", AppStart.failureMessage("The engine is missing at /data/x"))
        assertEquals("Torrential took too long to start.", AppStart.failureMessage("The engine did not start within 20 seconds."))
    }

    @Test
    fun resumeOnlyRestartsPollingForALiveActivity() {
        assertTrue(AppStart.shouldPollOnResume(true, false, false))
        assertFalse(AppStart.shouldPollOnResume(false, false, false))
        assertFalse(AppStart.shouldPollOnResume(true, true, false))
        assertFalse(AppStart.shouldPollOnResume(true, false, true))
    }

    @Test
    fun resumeMarksReadyOrShowsTheStoredFailure() {
        assertEquals(AppStart.ResumeAction.Ready, AppStart.resumeAction(true, null, null))
        assertEquals(AppStart.ResumeAction.ShowFailure, AppStart.resumeAction(false, "failed", null))
        assertEquals(AppStart.ResumeAction.ShowFailure, AppStart.resumeAction(false, null, "engine failed"))
        assertEquals(AppStart.ResumeAction.Poll, AppStart.resumeAction(false, null, null))
        assertEquals(AppStart.ResumeAction.Poll, AppStart.resumeAction(false, null, "  "))
    }

    @Test
    fun screenStaysOnOnlyWhilePlayingInTheForeground() {
        assertTrue(AppStart.keepsScreenOn(true, true))
        assertFalse(AppStart.keepsScreenOn(false, true))
        assertFalse(AppStart.keepsScreenOn(true, false))
        assertFalse(AppStart.keepsScreenOn(false, false))
    }
}
