package com.tunnelwand.feature.watchtogether

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tunnelwand.core.common.Result as ApiResult
import com.tunnelwand.core.domain.port.PlaybackSync
import com.tunnelwand.core.domain.port.WatchRoomRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** What the app-wide session bar shows. Null [sessionId] means no room. */
data class WatchSessionBarState(
    val sessionId: String? = null,
    val title: String = "",
    val inviteCode: String = "",
    val participantCount: Int = 0,
    /** True while the room has no video selected. */
    val isIdle: Boolean = true,
)

/** How often the bar re-reads the room while it is showing. */
private const val REFRESH_INTERVAL_MS = 5_000L

/**
 * Backs the app-wide Watch Together bar.
 *
 * A room is ongoing state, not a screen: this observes
 * [PlaybackSync.activeSession] so any destination can show that the user
 * is in one, without owning the socket or the room's lifecycle.
 */
@HiltViewModel
class WatchSessionBarViewModel @Inject constructor(
    private val watchRooms: WatchRoomRepository,
    private val playbackSync: PlaybackSync,
) : ViewModel() {

    private val _state = MutableStateFlow(WatchSessionBarState())
    val state: StateFlow<WatchSessionBarState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            playbackSync.activeSession.collectLatest { sessionId ->
                if (sessionId == null) {
                    _state.value = WatchSessionBarState()
                } else {
                    _state.value = WatchSessionBarState(sessionId = sessionId)
                    refreshWhile(sessionId)
                }
            }
        }
    }

    /**
     * Polls the room's details for as long as it stays the active one. The
     * collect above cancels this the moment the active session changes, so
     * there is never more than one poll loop running.
     */
    private suspend fun refreshWhile(sessionId: String) {
        while (true) {
            when (val result = watchRooms.getRoom(sessionId)) {
                is ApiResult.Success -> {
                    val session = result.data
                    _state.value = WatchSessionBarState(
                        sessionId = sessionId,
                        title = session.videoName.takeIf { it.isNotBlank() && it != "unknown" }
                            ?: session.name.ifBlank { "Watch Together" },
                        inviteCode = session.inviteCode,
                        participantCount = session.participants.size,
                        isIdle = session.videoPath.isBlank(),
                    )
                }
                // A failed poll is not proof the room ended — the bar keeps
                // showing what it last knew rather than flickering away.
                is ApiResult.Error -> Unit
                ApiResult.Loading -> Unit
            }
            delay(REFRESH_INTERVAL_MS)
        }
    }
}
