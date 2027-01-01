package com.tunnelwand.core.domain.port

import com.tunnelwand.core.model.SyncPlaybackEvent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/** Live channel that keeps the players of a Watch Together session in step. */
interface PlaybackSync {

    /**
     * The session this device is currently part of, observable so any screen
     * can show that a room is running without owning the connection.
     */
    val activeSession: StateFlow<String?>

    /**
     * Survives leaving the Watch Together screen, so the player can tell it
     * should stay in sync even when it wasn't opened from that screen.
     */
    val activeSessionId: String?

    /** Round-trip time of the sample the server clock estimate came from. */
    val rttMs: Long

    /** Server time now, as best it can be estimated. */
    fun serverNowMs(): Long

    fun connect(sessionId: String): Flow<SyncPlaybackEvent>

    fun disconnect(sessionId: String)

    // Each send returns false when the message could not be queued.
    fun sendPlay(sessionId: String, positionMs: Long): Boolean

    fun sendPause(sessionId: String, positionMs: Long): Boolean

    fun sendSeek(sessionId: String, positionMs: Long): Boolean

    /** Clock-sync probe. Cheap; safe to call on a timer. */
    fun sendPing(sessionId: String): Boolean

    fun sendSyncCheck(sessionId: String, positionMs: Long, latencyMs: Int = 0): Boolean
}
