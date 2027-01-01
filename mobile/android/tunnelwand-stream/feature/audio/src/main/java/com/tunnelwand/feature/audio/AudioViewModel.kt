package com.tunnelwand.feature.audio

import com.tunnelwand.core.domain.rule.SharedPath
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tunnelwand.core.domain.usecase.ResolvePlaybackSourceUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class AudioPlayerUiState(
    val trackTitle: String = "Unknown Track",
    val artist: String = "Unknown Artist",
    val album: String = "Unknown Album",
    val currentPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val isPlaying: Boolean = false,
    val isShuffleEnabled: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val hasAlbumArt: Boolean = false,
    val errorMessage: String? = null,
)

enum class RepeatMode { OFF, ALL, ONE }

@HiltViewModel
class AudioViewModel @Inject constructor(
    private val resolvePlaybackSource: ResolvePlaybackSourceUseCase,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val audioPath: String = savedStateHandle["path"] ?: ""

    private val _uiState = MutableStateFlow(
        AudioPlayerUiState(
            trackTitle = SharedPath.name(audioPath).substringBeforeLast(".").ifBlank { "Audio" },
        ),
    )
    val uiState: StateFlow<AudioPlayerUiState> = _uiState.asStateFlow()

    // Source for the screen's ExoPlayer (offline file:// when downloaded, else stream URL).
    private val _streamUrl = MutableStateFlow("")
    val streamUrl: StateFlow<String> = _streamUrl.asStateFlow()

    private val _streamHeaders = MutableStateFlow<Map<String, String>>(emptyMap())
    val streamHeaders: StateFlow<Map<String, String>> = _streamHeaders.asStateFlow()

    init {
        resolveSource()
    }

    private fun resolveSource() {
        viewModelScope.launch {
            val source = resolvePlaybackSource(audioPath)
            if (source == null) {
                _uiState.update { it.copy(errorMessage = "Couldn't load this audio file.") }
                return@launch
            }
            _streamUrl.value = source.url
            _streamHeaders.value = source.headers
        }
    }

    fun onPlaybackError() {
        _uiState.update { it.copy(isPlaying = false, errorMessage = "Playback failed.") }
    }

    fun onPlaybackReady() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    /** Push the live ExoPlayer state from the screen into the UI state. */
    fun syncPlayback(positionMs: Long, durationMs: Long, isPlaying: Boolean) {
        _uiState.update {
            it.copy(
                currentPositionMs = positionMs.coerceAtLeast(0L),
                durationMs = durationMs.coerceAtLeast(0L),
                isPlaying = isPlaying,
            )
        }
    }

    fun togglePlayPause() {
        _uiState.update { it.copy(isPlaying = !it.isPlaying) }
    }

    fun seekTo(positionMs: Long) {
        _uiState.update { it.copy(currentPositionMs = positionMs.coerceIn(0, it.durationMs)) }
    }

    /** No track queue yet, so "previous" restarts the current track. */
    fun skipPrevious() {
        _uiState.update { it.copy(currentPositionMs = 0L) }
    }

    /** No track queue yet — next is a no-op (kept for the control surface). */
    fun skipNext() = Unit

    fun toggleShuffle() {
        _uiState.update { it.copy(isShuffleEnabled = !it.isShuffleEnabled) }
    }

    fun cycleRepeatMode() {
        _uiState.update {
            val next = when (it.repeatMode) {
                RepeatMode.OFF -> RepeatMode.ALL
                RepeatMode.ALL -> RepeatMode.ONE
                RepeatMode.ONE -> RepeatMode.OFF
            }
            it.copy(repeatMode = next)
        }
    }
}
