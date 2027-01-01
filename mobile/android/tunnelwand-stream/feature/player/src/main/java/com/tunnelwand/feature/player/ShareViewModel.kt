package com.tunnelwand.feature.player

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tunnelwand.core.domain.port.FileRepository
import com.tunnelwand.core.domain.rule.SharedPath
import com.tunnelwand.core.domain.usecase.DisplayPathUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** What may be shared about a video: its location within the shared folder. */
@HiltViewModel
class ShareViewModel @Inject constructor(
    fileRepository: FileRepository,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val videoPath: String = savedStateHandle["videoPath"] ?: ""
    val videoName: String = SharedPath.name(videoPath).ifBlank { "Video" }

    private val _shareText = MutableStateFlow<String?>(null)
    val shareText: StateFlow<String?> = _shareText.asStateFlow()

    init {
        viewModelScope.launch {
            _shareText.value = DisplayPathUseCase(fileRepository)(videoPath)
        }
    }
}
