package com.jsaiborne.vocalpitchdetector

import kotlinx.coroutines.flow.MutableStateFlow

/** What the playback notification shows. */
data class PlaybackStatus(
    val title: String,
    val isPlaying: Boolean,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L
)

/** Subtitle text shown in the playback notification. */
internal fun playbackNotificationText(status: PlaybackStatus?): String {
    if (status == null) return "Paused"
    val hasDuration = status.durationMs > 0L
    return if (status.isPlaying) {
        if (hasDuration) "Playing · ${formatDuration(status.durationMs)}" else "Playing"
    } else {
        val pos = formatDuration(status.positionMs)
        if (hasDuration) "Paused at $pos / ${formatDuration(status.durationMs)}" else "Paused at $pos"
    }
}

/** The playback actions the notification can trigger. */
interface PlaybackControls {
    fun togglePlayPause()
    fun pause()
    fun stopPlayback()
}

/**
 * Connects the open playback screen's [PlaybackViewModel] (which owns the player) to
 * [PlaybackService] (which shows the notification and keeps playback alive in the background).
 */
object PlaybackSession {
    /** Null when no recording is open for playback; the service ends itself when it turns null. */
    val status = MutableStateFlow<PlaybackStatus?>(null)

    @Volatile
    var controls: PlaybackControls? = null
}
