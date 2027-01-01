package com.tunnelwand.core.network

import com.tunnelwand.core.domain.port.PlaybackSync
import com.tunnelwand.core.model.SyncPlaybackEvent
import com.tunnelwand.core.model.SyncSessionState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Client for the Watch Together playback-sync WebSocket
 * (`/api/v1/syncplay/sessions/{id}/ws`). Implements the [PlaybackSync] port.
 */
@Singleton
class SyncPlaybackClient @Inject constructor(
    private val webSocketManager: WebSocketManager,
) : PlaybackSync {

    private val _activeSession = MutableStateFlow<String?>(null)

    override val activeSession: StateFlow<String?> = _activeSession.asStateFlow()

    override val activeSessionId: String? get() = _activeSession.value

    override fun connect(sessionId: String): Flow<SyncPlaybackEvent> {
        _activeSession.value = sessionId
        return webSocketManager.connect(pathFor(sessionId)).map(::toEvent)
    }

    override fun sendPlay(sessionId: String, positionMs: Long) =
        send(sessionId, "Play") { put("position_secs", positionMs / 1000.0) }

    override fun sendPause(sessionId: String, positionMs: Long) =
        send(sessionId, "Pause") { put("position_secs", positionMs / 1000.0) }

    override fun sendSeek(sessionId: String, positionMs: Long) =
        send(sessionId, "Seek") { put("position_secs", positionMs / 1000.0) }

    /** Fire a clock-sync probe. Cheap; safe to call on a timer. */
    override fun sendPing(sessionId: String) =
        send(sessionId, "Ping") { put("client_sent_ms", System.currentTimeMillis()) }

    /**
     * Offset to ADD to local wall-clock time to get server time. Estimated
     * NTP-style; 0 until the first Pong lands.
     */
    @Volatile
    var clockOffsetMs: Long = 0L
        private set

    /** Round-trip time of the sample the current offset came from. */
    @Volatile
    override var rttMs: Long = 0L
        private set

    // Keep a window and pick the LOWEST-RTT sample rather than averaging: the
    // least-delayed probe is the one least corrupted by queueing asymmetry.
    private val clockSamples = ArrayDeque<Pair<Long, Long>>() // (rtt, offset)

    @Synchronized
    private fun recordClockSample(clientSentMs: Long, serverRecvMs: Long, serverSendMs: Long) {
        if (clientSentMs <= 0L) return
        val clientRecvMs = System.currentTimeMillis()
        val offset = ((serverRecvMs - clientSentMs) + (serverSendMs - clientRecvMs)) / 2
        val rtt = (clientRecvMs - clientSentMs) - (serverSendMs - serverRecvMs)
        if (rtt < 0) return

        clockSamples.addLast(rtt to offset)
        while (clockSamples.size > CLOCK_SAMPLE_WINDOW) clockSamples.removeFirst()

        val best = clockSamples.minByOrNull { it.first } ?: return
        rttMs = best.first
        clockOffsetMs = best.second
    }

    /** Server time now, as best we can estimate it. */
    override fun serverNowMs(): Long = System.currentTimeMillis() + clockOffsetMs

    override fun sendSyncCheck(sessionId: String, positionMs: Long, latencyMs: Int) =
        send(sessionId, "SyncCheck") {
            put("position_secs", positionMs / 1000.0)
            put("latency_ms", latencyMs)
        }

    fun sendBuffering(sessionId: String, deviceId: String) =
        send(sessionId, "Buffering") { put("device_id", deviceId) }

    fun sendReady(sessionId: String, deviceId: String) =
        send(sessionId, "Ready") { put("device_id", deviceId) }

    override fun disconnect(sessionId: String) {
        _activeSession.compareAndSet(sessionId, null)
        webSocketManager.disconnect(pathFor(sessionId))
    }

    private companion object {
        const val CLOCK_SAMPLE_WINDOW = 8
    }

    private fun hostDeviceId(session: JSONObject): String {
        val participants = session.optJSONArray("participants") ?: return ""
        return (0 until participants.length())
            .mapNotNull(participants::optJSONObject)
            .firstOrNull { it.optBoolean("is_host") }
            ?.optString("device_id")
            .orEmpty()
    }

    private fun pathFor(sessionId: String) = "api/v1/syncplay/sessions/$sessionId/ws"

    private fun send(sessionId: String, type: String, data: JSONObject.() -> Unit): Boolean {
        val message = JSONObject()
            .put("type", type)
            .put("data", JSONObject().apply(data))
        return webSocketManager.send(pathFor(sessionId), message.toString())
    }

    private fun toEvent(event: WebSocketEvent): SyncPlaybackEvent = when (event) {
        is WebSocketEvent.Connected -> SyncPlaybackEvent.Connected
        is WebSocketEvent.Closed -> SyncPlaybackEvent.Disconnected
        is WebSocketEvent.Error ->
            SyncPlaybackEvent.Failed(event.throwable.message ?: "Connection failed")
        is WebSocketEvent.Binary -> SyncPlaybackEvent.Rejected("Unexpected binary frame")
        is WebSocketEvent.Text -> parseText(event.text)
    }

    private fun parseText(text: String): SyncPlaybackEvent = runCatching {
        val json = JSONObject(text)
        val data = json.getJSONObject("data")
        when (val type = json.getString("type")) {
            "SessionUpdate" -> SyncPlaybackEvent.SessionUpdate(
                SyncSessionState(
                    sessionId = data.getString("id"),
                    status = data.optString("status", "paused"),
                    positionSecs = data.optDouble("position_secs", 0.0),
                    durationSecs = data.optDouble("duration_secs", 0.0),
                    videoPath = data.optString("video_path", ""),
                    anchorAtMs = data.optLong("last_sync_ms", 0L),
                    hostDeviceId = hostDeviceId(data),
                ),
            )

            "Seek" -> SyncPlaybackEvent.CorrectiveSeek(
                (data.optDouble("position_secs", 0.0) * 1000).toLong(),
            )

            "Pong" -> {
                recordClockSample(
                    clientSentMs = data.optLong("client_sent_ms", 0L),
                    serverRecvMs = data.optLong("server_recv_ms", 0L),
                    serverSendMs = data.optLong("server_send_ms", 0L),
                )
                SyncPlaybackEvent.ClockSynced
            }

            "Error" -> SyncPlaybackEvent.Rejected(data.optString("message", "Sync error"))

            else -> SyncPlaybackEvent.Rejected("Unknown message type: $type")
        }
    }.getOrElse { SyncPlaybackEvent.Rejected("Malformed sync message") }
}
