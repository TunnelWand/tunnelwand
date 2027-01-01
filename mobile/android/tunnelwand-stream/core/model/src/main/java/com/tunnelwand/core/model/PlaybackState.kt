package com.tunnelwand.core.model

data class PlaybackState(
    val videoPath: String = "",
    val position: Long = 0L,
    val duration: Long = 0L,
    val isPlaying: Boolean = false,
    val playbackSpeed: Float = 1.0f,
    val volume: Float = 1.0f,
    val isMuted: Boolean = false,
    val playerState: PlayerState = PlayerState.Idle,
    val subtitleIndex: Int = -1,
    val audioTrackIndex: Int = 0,
) {
    val progress: Float
        get() = if (duration > 0) position.toFloat() / duration.toFloat() else 0f
}

sealed interface PlayerState {
    data object Idle : PlayerState
    data object Buffering : PlayerState
    data object Ready : PlayerState
    data object Playing : PlayerState
    data object Paused : PlayerState
    data object Ended : PlayerState
    data class Error(val message: String) : PlayerState
}
