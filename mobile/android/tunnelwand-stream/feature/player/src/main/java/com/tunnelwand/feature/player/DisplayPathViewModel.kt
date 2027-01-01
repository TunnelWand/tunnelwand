package com.tunnelwand.feature.player

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tunnelwand.core.domain.port.FileRepository
import com.tunnelwand.core.domain.rule.SharedPath
import com.tunnelwand.core.domain.usecase.DisplayPathUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Where a video is, as it may be shown: from the shared folder down. */
@HiltViewModel
class DisplayPathViewModel @Inject constructor(
    fileRepository: FileRepository,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val videoPath: String = savedStateHandle["videoPath"] ?: ""

    // The name alone until the shared folders are known.
    private val _path = MutableStateFlow(SharedPath.name(videoPath))
    val path: StateFlow<String> = _path.asStateFlow()

    init {
        // A file on this phone has no shared folder to be shown from.
        if ("://" !in videoPath) {
            viewModelScope.launch { _path.value = DisplayPathUseCase(fileRepository)(videoPath) }
        }
    }
}
