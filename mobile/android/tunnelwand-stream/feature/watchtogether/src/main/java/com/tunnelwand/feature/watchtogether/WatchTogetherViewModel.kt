package com.tunnelwand.feature.watchtogether

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tunnelwand.core.common.Result as ApiResult
import com.tunnelwand.core.domain.port.DeviceIdProvider
import com.tunnelwand.core.domain.port.PlaybackSync
import com.tunnelwand.core.domain.port.WatchRoomRepository
import com.tunnelwand.core.model.PairedDevice
import com.tunnelwand.core.model.SyncPlaybackEvent
import com.tunnelwand.core.model.WatchRoom
import com.tunnelwand.core.model.WatchRoomMessage
import com.tunnelwand.core.model.WatchRoomParticipant
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class Participant(
    val id: String,
    val name: String,
    val isHost: Boolean = false,
)

data class ChatMessage(
    val id: String,
    val senderName: String,
    val text: String,
    val timestamp: String,
    /** True when this device sent it — drives right-aligned own bubbles. */
    val isMine: Boolean = false,
)

data class ActiveSession(
    val sessionId: String,
    val title: String,
    val subtitle: String,
    val participantCount: Int,
    /**
     * Blank unless this device has joined the session — the server only
     * discloses the code to participants, so a listed session is discoverable
     * but not one-tap joinable by a stranger.
     */
    val inviteCode: String,
    val videoPath: String = "",
    /** True when the room is at its cap and will refuse further joiners. */
    val isFull: Boolean = false,
)

data class WatchTogetherActiveState(
    val sessionId: String = "",
    val inviteCode: String = "",
    val videoTitle: String = "Watch Together",
    val videoPath: String = "",
    val syncStatus: String = "Connecting",
    val participants: List<Participant> = emptyList(),
    val messages: List<ChatMessage> = emptyList(),
    val messageInput: String = "",
    /** True when this device is the session host (drives host-only controls). */
    val isHost: Boolean = false,
    val hostOnlyControl: Boolean = false,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
)

data class LinkedDevice(
    val id: String,
    val name: String,
    val isOnline: Boolean,
    val isCurrentDevice: Boolean,
    val ipAddress: String?,
)

data class WatchTogetherLobbyState(
    val sessionCode: String = "",
    /** Name the host is typing for the session they are about to create. */
    val sessionName: String = "",
    /** Host's choice for the next session they create. */
    val hostOnlyControl: Boolean = false,
    val activeSessions: List<ActiveSession> = emptyList(),
    val linkedDevices: List<LinkedDevice> = emptyList(),
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
)

/** Used when the host does not type a name for their session. */
private const val DEFAULT_SESSION_NAME = "Watch Together"

sealed interface WatchTogetherEvent {
    data class NavigateToSession(val sessionId: String) : WatchTogetherEvent
}

@HiltViewModel
class WatchTogetherViewModel @Inject constructor(
    private val watchRooms: WatchRoomRepository,
    private val playbackSync: PlaybackSync,
    private val deviceIdProvider: DeviceIdProvider,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val sessionIdArg: String? = savedStateHandle["sessionId"]

    private val _events = MutableSharedFlow<WatchTogetherEvent>()
    val events = _events.asSharedFlow()

    private val _lobbyState = MutableStateFlow(WatchTogetherLobbyState())
    val lobbyState: StateFlow<WatchTogetherLobbyState> = _lobbyState.asStateFlow()

    private val _activeState = MutableStateFlow(
        WatchTogetherActiveState(sessionId = sessionIdArg.orEmpty())
    )
    val activeState: StateFlow<WatchTogetherActiveState> = _activeState.asStateFlow()

    private var messagePollingJob: Job? = null
    private var messagePollingSessionId: String? = null
    private var playbackSyncJob: Job? = null
    private var playbackSyncSessionId: String? = null

    init {
        // Lobby data is (re)fetched by WatchTogetherLobbyScreen's own
        // LaunchedEffect(Unit) every time that screen enters composition —
        // including on returning from the Active screen after Leave — rather
        // than once here. This ViewModel instance is shared across
        // navigations back to the Lobby route (hiltViewModel() is scoped to
        // the surviving NavBackStackEntry), so a one-shot init-time fetch
        // would otherwise never refresh a stale "Active Sessions Nearby"
        // list (see leaveSession()/joinSession() below — tracked bug #20).
        sessionIdArg
            ?.takeIf { it.isNotBlank() }
            ?.let(::loadActiveSession)
    }

    fun refreshLobby() {
        viewModelScope.launch {
            _lobbyState.update { it.copy(isLoading = true, errorMessage = null) }

            val sessionsResult = watchRooms.listRooms()
            val devicesResult = watchRooms.listPairedDevices()

            val sessions = when (sessionsResult) {
                is ApiResult.Success -> sessionsResult.data
                else -> emptyList()
            }
            val devices = when (devicesResult) {
                is ApiResult.Success -> devicesResult.data
                else -> emptyList()
            }
            val error = listOfNotNull(
                when (sessionsResult) {
                    is ApiResult.Error -> sessionsResult.message
                    else -> null
                },
                when (devicesResult) {
                    is ApiResult.Error -> devicesResult.message
                    else -> null
                },
            ).firstOrNull()

            _lobbyState.update {
                it.copy(
                    activeSessions = sessions.map { session -> session.toActiveSession() },
                    // Only devices that are actually around right now. The
                    // endpoint returns every device ever paired, so this used
                    // to list long-dead devices as "Previously linked" and
                    // your own phone as "This device" — neither of which tells
                    // you anything about who you can watch with.
                    linkedDevices = devices
                        .map { device -> device.toLinkedDevice() }
                        .filter { it.isOnline && !it.isCurrentDevice },
                    isLoading = false,
                    errorMessage = error,
                )
            }
        }
    }

    fun updateSessionCode(code: String) {
        _lobbyState.update { it.copy(sessionCode = code, errorMessage = null) }
    }

    fun clearLobbyError() {
        _lobbyState.update { it.copy(errorMessage = null) }
    }

    fun setSessionName(name: String) {
        _lobbyState.update { it.copy(sessionName = name) }
    }

    fun setHostOnlyControl(enabled: Boolean) {
        _lobbyState.update { it.copy(hostOnlyControl = enabled) }
    }

    fun createSession() {
        val hostOnlyControl = _lobbyState.value.hostOnlyControl
        val name = _lobbyState.value.sessionName.trim().ifBlank { DEFAULT_SESSION_NAME }
        viewModelScope.launch {
            _lobbyState.update { it.copy(isLoading = true, errorMessage = null) }
            // Deliberately NO video here. This used to silently attach the
            // host's most recently watched video, so a brand-new session
            // showed a video the host never chose. The video is set when
            // someone actually opens one — via the player's Watch Together
            // action, or by the host opening a video while in a session.
            when (
                val result = watchRooms.createRoom(name = name, hostOnlyControl = hostOnlyControl)
            ) {
                is ApiResult.Success -> {
                    _lobbyState.update {
                        it.copy(
                            sessionName = "",
                            activeSessions = (listOf(result.data.toActiveSession()) + it.activeSessions)
                                .distinctBy { session -> session.sessionId },
                            isLoading = false,
                            errorMessage = null,
                        )
                    }
                    _events.emit(WatchTogetherEvent.NavigateToSession(result.data.id))
                }
                is ApiResult.Error -> {
                    _lobbyState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = result.message ?: "Could not create session.",
                        )
                    }
                }
                ApiResult.Loading -> Unit
            }
        }
    }

    /**
     * Tapping a listed session. The server only discloses a session's invite
     * code to devices that already joined it, so a row the user is not part of
     * carries no code — point them at the code field instead of failing with a
     * generic "Enter a session code."
     */
    fun joinListedSession(session: ActiveSession) {
        when {
            session.isFull ->
                _lobbyState.update { it.copy(errorMessage = "\"${session.title}\" is full.") }
            session.inviteCode.isBlank() ->
                _lobbyState.update {
                    it.copy(
                        errorMessage = "Ask the host for the code to join \"${session.title}\".",
                    )
                }
            else -> joinSession(session.inviteCode)
        }
    }

    fun joinSession(inviteCode: String = _lobbyState.value.sessionCode) {
        val code = inviteCode.trim()
        if (code.isBlank()) {
            _lobbyState.update { it.copy(errorMessage = "Enter a session code.") }
            return
        }

        viewModelScope.launch {
            _lobbyState.update { it.copy(isLoading = true, errorMessage = null) }
            when (val result = watchRooms.joinRoom(code)) {
                is ApiResult.Success -> {
                    _lobbyState.update {
                        it.copy(
                            sessionCode = "",
                            isLoading = false,
                            errorMessage = null,
                        )
                    }
                    _events.emit(WatchTogetherEvent.NavigateToSession(result.data.id))
                }
                is ApiResult.Error -> {
                    val message = result.message ?: "Could not join session."
                    // Defense in depth for the same staleness (tracked bug
                    // #20) the Lobby-screen refresh trigger above fixes: if
                    // the server rejects the join because the session is no
                    // longer live (e.g. the other side already left), drop
                    // that entry from "Active Sessions Nearby" immediately
                    // instead of leaving a row the server will keep
                    // rejecting until the next full refreshLobby().
                    val sessionGone = message.contains("not found", ignoreCase = true) ||
                        message.contains("not live", ignoreCase = true) ||
                        message.contains("ended", ignoreCase = true)
                    _lobbyState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = message,
                            activeSessions = if (sessionGone) {
                                it.activeSessions.filterNot { session ->
                                    session.inviteCode == code || session.sessionId == code
                                }
                            } else {
                                it.activeSessions
                            },
                        )
                    }
                }
                ApiResult.Loading -> Unit
            }
        }
    }

    fun loadActiveSession(sessionId: String) {
        if (sessionId.isBlank()) return
        viewModelScope.launch {
            _activeState.update {
                it.copy(sessionId = sessionId, isLoading = true, errorMessage = null)
            }
            when (val result = watchRooms.getRoom(sessionId)) {
                is ApiResult.Success -> {
                    val session = result.data
                    _activeState.update {
                        it.copy(
                            sessionId = session.id,
                            inviteCode = session.inviteCode,
                            videoTitle = session.displayTitle(),
                            videoPath = session.videoPath,
                            syncStatus = session.state.displayState(),
                            participants = session.participants.map { participant ->
                                participant.toParticipant()
                            },
                            isHost = session.participants.any {
                                it.id == deviceIdProvider.deviceId && it.isHost
                            },
                            hostOnlyControl = session.hostOnlyControl,
                            isLoading = false,
                            errorMessage = null,
                        )
                    }
                    startMessagePolling(session.id)
                    startPlaybackSync(session.id)
                }
                is ApiResult.Error -> {
                    _activeState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = result.message ?: "Could not load session.",
                        )
                    }
                }
                ApiResult.Loading -> Unit
            }
        }
    }

    fun updateMessageInput(text: String) {
        _activeState.update { it.copy(messageInput = text) }
    }

    fun sendMessage() {
        val sessionId = _activeState.value.sessionId
        val text = _activeState.value.messageInput.trim()
        if (sessionId.isBlank() || text.isBlank()) return

        viewModelScope.launch {
            _activeState.update { it.copy(messageInput = "", errorMessage = null) }
            when (val result = watchRooms.sendMessage(sessionId, text)) {
                is ApiResult.Success -> {
                    _activeState.update {
                        it.copy(messages = (it.messages + result.data.toChatMessage(deviceIdProvider.deviceId)).distinctBy { message ->
                            message.id
                        })
                    }
                }
                is ApiResult.Error -> {
                    _activeState.update {
                        it.copy(
                            messageInput = text,
                            errorMessage = result.message ?: "Could not send message.",
                        )
                    }
                }
                ApiResult.Loading -> Unit
            }
        }
    }

    fun leaveSession() {
        val sessionId = _activeState.value.sessionId
        if (sessionId.isBlank()) return
        messagePollingJob?.cancel()
        messagePollingJob = null
        messagePollingSessionId = null
        playbackSyncJob?.cancel()
        playbackSyncJob = null
        playbackSyncSessionId = null
        playbackSync.disconnect(sessionId)
        viewModelScope.launch {
            watchRooms.leaveRoom(sessionId)
        }
    }

    /** Host-only: change who may drive playback, without recreating the session. */
    fun setSessionHostOnlyControl(enabled: Boolean) {
        val sessionId = _activeState.value.sessionId
        if (sessionId.isBlank()) return
        // Optimistic — the switch should feel instant; reverted on failure.
        _activeState.update { it.copy(hostOnlyControl = enabled) }
        viewModelScope.launch {
            when (val result = watchRooms.setHostOnlyControl(sessionId, enabled)) {
                is ApiResult.Success -> _activeState.update {
                    it.copy(hostOnlyControl = result.data.hostOnlyControl)
                }
                is ApiResult.Error -> _activeState.update {
                    it.copy(
                        hostOnlyControl = !enabled,
                        errorMessage = result.message ?: "Could not change playback control.",
                    )
                }
                ApiResult.Loading -> Unit
            }
        }
    }

    /** Live playback state for the session card, replacing the frozen one-shot fetch. */
    private fun startPlaybackSync(sessionId: String) {
        if (playbackSyncSessionId == sessionId && playbackSyncJob?.isActive == true) return
        playbackSyncJob?.cancel()
        playbackSyncSessionId = sessionId
        playbackSyncJob = viewModelScope.launch {
            playbackSync.connect(sessionId).collect { event ->
                when (event) {
                    is SyncPlaybackEvent.SessionUpdate -> _activeState.update {
                        it.copy(syncStatus = event.session.status.displayState())
                    }
                    is SyncPlaybackEvent.Connected -> Unit
                    is SyncPlaybackEvent.ClockSynced -> Unit
                    is SyncPlaybackEvent.CorrectiveSeek -> Unit
                    is SyncPlaybackEvent.Rejected -> Unit
                    is SyncPlaybackEvent.Disconnected,
                    is SyncPlaybackEvent.Failed,
                    -> _activeState.update { it.copy(syncStatus = "Disconnected") }
                }
            }
        }
    }

    private fun startMessagePolling(sessionId: String) {
        if (messagePollingSessionId == sessionId && messagePollingJob?.isActive == true) return
        messagePollingJob?.cancel()
        messagePollingSessionId = sessionId
        messagePollingJob = viewModelScope.launch {
            while (true) {
                refreshMessages(sessionId)
                delay(3_000)
            }
        }
    }

    private suspend fun refreshMessages(sessionId: String) {
        when (val result = watchRooms.listMessages(sessionId)) {
            is ApiResult.Success -> {
                _activeState.update {
                    it.copy(messages = result.data.map { message -> message.toChatMessage(deviceIdProvider.deviceId) })
                }
            }
            is ApiResult.Error -> Unit
            ApiResult.Loading -> Unit
        }
    }
}

private fun WatchRoom.toActiveSession(): ActiveSession {
    val title = name.ifBlank { displayTitle() }
    val host = hostName.ifBlank { "Unknown host" }
    // The invite code is only disclosed to participants, so for everyone else
    // there is nothing useful to put here — show the headcount instead of a
    // "No code" placeholder that reads like something is broken.
    val detail = when {
        inviteCode.isNotBlank() -> "Code $inviteCode"
        isFull -> "Full"
        maxParticipants != null -> "${participants.size}/$maxParticipants joined"
        else -> "Enter the code to join"
    }
    return ActiveSession(
        sessionId = id,
        title = title,
        subtitle = "$host - $detail",
        participantCount = participants.size,
        inviteCode = inviteCode,
        videoPath = videoPath,
        isFull = isFull,
    )
}

private fun WatchRoom.displayTitle(): String {
    return videoName
        .takeIf { it.isNotBlank() && it != "unknown" }
        ?: name.takeIf { it.isNotBlank() }
        ?: "Watch Together"
}

private fun String.displayState(): String {
    return when (lowercase()) {
        "live" -> "Live"
        // A room with no video selected yet. It is open and joinable, so it
        // must not read as an error or an empty state.
        "idle" -> "Waiting for a video"
        "ended" -> "Ended"
        "playing" -> "Playing"
        "paused" -> "Paused"
        "buffering" -> "Buffering"
        else -> ifBlank { "Live" }
    }
}

private fun WatchRoomParticipant.toParticipant(): Participant {
    return Participant(
        id = id,
        name = name.ifBlank { "Linked device" },
        isHost = isHost,
    )
}

private fun PairedDevice.toLinkedDevice(): LinkedDevice {
    return LinkedDevice(
        id = id,
        name = name.ifBlank { "Linked device" },
        isOnline = isOnline,
        isCurrentDevice = isCurrentDevice,
        ipAddress = ipAddress,
    )
}

private fun WatchRoomMessage.toChatMessage(myDeviceId: String): ChatMessage {
    return ChatMessage(
        id = id,
        senderName = senderName.ifBlank { "Linked device" },
        text = text,
        timestamp = createdAt.toDisplayTime(),
        isMine = senderId.isNotBlank() && senderId == myDeviceId,
    )
}

private fun String.toDisplayTime(): String {
    return takeIf { it.isNotBlank() }?.substringAfter('T')?.take(5) ?: "Now"
}
