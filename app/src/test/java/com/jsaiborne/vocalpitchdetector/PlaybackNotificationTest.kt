package com.jsaiborne.vocalpitchdetector

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackNotificationTest {

    @Test
    fun playbackNotificationText_playingWithDuration() {
        val status = PlaybackStatus(title = "Take 1", isPlaying = true, positionMs = 10_000L, durationMs = 83_000L)
        assertEquals("Playing · 1:23", playbackNotificationText(status))
    }

    @Test
    fun playbackNotificationText_playingWithoutDuration() {
        val status = PlaybackStatus(title = "Take 1", isPlaying = true, positionMs = 0L, durationMs = 0L)
        assertEquals("Playing", playbackNotificationText(status))
    }

    @Test
    fun playbackNotificationText_pausedWithDuration() {
        val status = PlaybackStatus(title = "Take 1", isPlaying = false, positionMs = 42_000L, durationMs = 83_000L)
        assertEquals("Paused at 0:42 / 1:23", playbackNotificationText(status))
    }

    @Test
    fun playbackNotificationText_pausedWithoutDuration() {
        val status = PlaybackStatus(title = "Take 1", isPlaying = false, positionMs = 42_000L, durationMs = 0L)
        assertEquals("Paused at 0:42", playbackNotificationText(status))
    }

    @Test
    fun playbackNotificationText_nullStatus() {
        assertEquals("Paused", playbackNotificationText(null))
    }
}
