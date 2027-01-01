package com.tunnelwand.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tunnelwand.core.common.Result
import com.tunnelwand.core.domain.port.ServerRepository
import com.tunnelwand.core.domain.port.VideoRepository
import com.tunnelwand.core.model.WatchHistoryItem
import com.tunnelwand.core.model.Server
import com.tunnelwand.core.model.Video
import com.tunnelwand.core.domain.port.SessionTokens
import com.tunnelwand.core.domain.port.bearerHeaders
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Whether the active desktop answered its last health check. */
enum class ServerStatus { Checking, Online, Offline }

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val videoRepository: VideoRepository,
    private val serverRepository: ServerRepository,
    sessionTokens: SessionTokens,
) : ViewModel() {

    val activeServer: StateFlow<Server?> = serverRepository.observeActiveServer()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val hiddenRecentIds = MutableStateFlow<Set<String>>(emptySet())
    private val recentRefreshTrigger = MutableStateFlow(0)

    @OptIn(ExperimentalCoroutinesApi::class)
    val recentlyPlayed: StateFlow<List<WatchHistoryItem>> = combine(
        recentRefreshTrigger.flatMapLatest { videoRepository.getWatchHistory() },
        hiddenRecentIds,
    ) { items, hiddenIds ->
        items.filterNot { it.id in hiddenIds }
    }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    val continueWatching: StateFlow<List<WatchHistoryItem>> = combine(
        recentRefreshTrigger.flatMapLatest { videoRepository.getContinueWatching() },
        hiddenRecentIds,
    ) { items, hiddenIds ->
        items.filterNot { it.id in hiddenIds }
    }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val thumbnailHeaders: StateFlow<Map<String, String>> = sessionTokens.token
        .map(::bearerHeaders)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    private val _favorites = MutableStateFlow<List<Video>>(emptyList())
    val favorites: StateFlow<List<Video>> = _favorites.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _serverStatus = MutableStateFlow(ServerStatus.Checking)
    val serverStatus: StateFlow<ServerStatus> = _serverStatus.asStateFlow()

    init {
        viewModelScope.launch {
            activeServer
                .map { it?.id }
                .distinctUntilChanged()
                .collect { verifyActiveServer() }
        }
        loadFavorites()
    }

    private fun loadFavorites() {
        viewModelScope.launch {
            _isLoading.value = true
            val result = videoRepository.getFavorites()
            if (result is Result.Success) _favorites.value = result.data
            _isLoading.value = false
        }
    }

    fun refresh() {
        viewModelScope.launch { verifyActiveServer() }
        recentRefreshTrigger.update { it + 1 }
        loadFavorites()
    }

    /** "Retry" on the offline server pill. */
    fun retryServer() {
        if (_serverStatus.value == ServerStatus.Checking) return
        refresh()
    }

    fun removeRecentlyPlayed(item: WatchHistoryItem) {
        hiddenRecentIds.update { it + item.id }
        viewModelScope.launch {
            when (videoRepository.deleteWatchHistoryEntry(item.id)) {
                is Result.Success -> Unit
                else -> hiddenRecentIds.update { it - item.id }
            }
        }
    }

    fun removeFavorite(video: Video) {
        val previous = _favorites.value
        _favorites.value = previous.filterNot { it.path == video.path }
        viewModelScope.launch {
            when (videoRepository.setFavorite(video.path, false)) {
                is Result.Success -> Unit
                else -> _favorites.value = previous
            }
        }
    }

    /**
     * A failed check only marks the server offline. It stays paired and
     * active, so the next launch still opens Home rather than the Connect Hub.
     */
    private suspend fun verifyActiveServer() {
        val server = activeServer.value ?: return
        _serverStatus.value = ServerStatus.Checking
        val isReachable = when (val result = serverRepository.checkServerHealth(server)) {
            is Result.Success -> result.data
            else -> false
        }
        _serverStatus.value = if (isReachable) ServerStatus.Online else ServerStatus.Offline
    }
}
