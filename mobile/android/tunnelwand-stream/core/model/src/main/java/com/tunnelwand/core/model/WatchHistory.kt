package com.tunnelwand.core.model

/** Saved playback position of one video, on the desktop or on this phone. */
data class SavedProgress(
    val positionMs: Long,
    val durationMs: Long,
    val isCompleted: Boolean,
    /** Epoch ms, by the clock of whichever device holds the record. */
    val lastWatchedMs: Long,
)

data class WatchHistoryItem(
    val id: String,
    val videoPath: String,
    val videoName: String,
    val position: Long,
    val duration: Long,
    val lastWatched: Long,
    val isCompleted: Boolean,
    val thumbnailUrl: String? = null,
) {
    val progress: Float
        get() = if (duration > 0) position.toFloat() / duration.toFloat() else 0f
}
