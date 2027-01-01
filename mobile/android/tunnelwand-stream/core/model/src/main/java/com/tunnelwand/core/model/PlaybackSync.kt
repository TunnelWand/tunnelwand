package com.tunnelwand.core.model

/** Playback state broadcast by the server for a Watch Together session. */
data class SyncSessionState(
    val sessionId: String,
    val status: String,
    val positionSecs: Double,
    val durationSecs: Double,
    val videoPath: String,
    /**
     * Server time (epoch ms) at which [positionSecs] was correct. Together they
     * form an anchor the client projects forward itself, instead of treating a
     * pushed position as instantaneously true.
     */
    val anchorAtMs: Long = 0L,
    /** Device id of the room's host, whose position is the session's clock. */
    val hostDeviceId: String = "",
) {
    val isPlaying: Boolean get() = status == "playing"
    val positionMs: Long get() = (positionSecs * 1000).toLong()

    /**
     * Whether anyone has actually driven playback in this session yet. A newly
     * created session is `"live"` — or `"idle"` when it has no video at all —
     * position 0 with nobody having pressed play, which must not be adopted as
     * "pause at 0".
     */
    val hasPlaybackIntent: Boolean
        get() = status == "playing" || status == "paused" || status == "buffering"
}

sealed interface SyncPlaybackEvent {
    data object Connected : SyncPlaybackEvent
    /** A clock-sync probe came back; the offset estimate improved. */
    data object ClockSynced : SyncPlaybackEvent
    data class SessionUpdate(val session: SyncSessionState) : SyncPlaybackEvent
    /** Corrective seek sent to this client alone after drift detection. */
    data class CorrectiveSeek(val positionMs: Long) : SyncPlaybackEvent
    /** The connection itself failed. */
    data class Failed(val message: String) : SyncPlaybackEvent
    /**
     * The server refused a command, or sent something unreadable. The socket
     * is still open and the session carries on.
     */
    data class Rejected(val message: String) : SyncPlaybackEvent
    data object Disconnected : SyncPlaybackEvent
}
