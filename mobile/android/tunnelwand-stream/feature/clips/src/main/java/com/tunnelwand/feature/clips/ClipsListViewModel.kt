package com.tunnelwand.feature.clips

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tunnelwand.core.common.Result
import com.tunnelwand.core.domain.port.ClipsRepository
import com.tunnelwand.core.model.Clip
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ClipsListUiState(
    val isLoading: Boolean = false,
    val clips: List<Clip> = emptyList(),
    val errorMessage: String? = null,
)

data class ClipShareRequest(val url: String, val title: String)

@HiltViewModel
class ClipsListViewModel @Inject constructor(
    private val repository: ClipsRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ClipsListUiState())
    val uiState: StateFlow<ClipsListUiState> = _uiState.asStateFlow()

    private val _openClipRequests = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val openClipRequests: SharedFlow<String> = _openClipRequests.asSharedFlow()

    private val _shareRequests = MutableSharedFlow<ClipShareRequest>(extraBufferCapacity = 1)
    val shareRequests: SharedFlow<ClipShareRequest> = _shareRequests.asSharedFlow()

    init {
        refresh()
    }

    fun refresh() {
        _uiState.update { it.copy(isLoading = true, errorMessage = null) }
        viewModelScope.launch {
            when (val result = repository.listClips()) {
                is Result.Success -> _uiState.update {
                    it.copy(isLoading = false, clips = result.data, errorMessage = null)
                }
                is Result.Error -> _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = result.message ?: "Failed to load clips",
                    )
                }
                Result.Loading -> Unit
            }
        }
    }

    fun deleteClip(id: Long) {
        val previous = _uiState.value.clips
        _uiState.update { state -> state.copy(clips = state.clips.filterNot { it.id == id }) }
        viewModelScope.launch {
            when (val result = repository.deleteClip(id)) {
                is Result.Success -> Unit
                is Result.Error -> _uiState.update {
                    it.copy(
                        clips = previous,
                        errorMessage = result.message ?: "Failed to delete clip",
                    )
                }
                Result.Loading -> Unit
            }
        }
    }

    fun playClip(clip: Clip) {
        openCompletedClip(clip) { url -> _openClipRequests.emit(url) }
    }

    fun shareClip(clip: Clip) {
        openCompletedClip(clip) { url -> _shareRequests.emit(ClipShareRequest(url, clip.title)) }
    }

    fun dismissError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    private fun openCompletedClip(clip: Clip, onUrl: suspend (String) -> Unit) {
        if (!clip.status.equals("completed", ignoreCase = true)) {
            _uiState.update { it.copy(errorMessage = "Clip is not ready yet") }
            return
        }
        viewModelScope.launch {
            when (val result = repository.getClipStreamUrl(clip.id)) {
                is Result.Success -> onUrl(result.data)
                is Result.Error -> _uiState.update {
                    it.copy(errorMessage = result.message ?: "Couldn't open clip")
                }
                Result.Loading -> Unit
            }
        }
    }
}
