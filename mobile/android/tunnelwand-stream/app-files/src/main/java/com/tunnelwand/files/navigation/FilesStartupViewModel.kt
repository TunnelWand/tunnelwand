package com.tunnelwand.files.navigation

import com.tunnelwand.core.common.runCatchingCancellable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tunnelwand.core.domain.port.ServerRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class FilesStartupDestination {
    Library,
    Onboarding,
}

data class FilesStartupUiState(
    val isLoading: Boolean = true,
    val destination: FilesStartupDestination? = null,
)

/**
 * Decides whether TunnelWand Files should land on the document library (a
 * paired desktop server already exists) or the reused onboarding/pairing flow.
 */
@HiltViewModel
class FilesStartupViewModel @Inject constructor(
    private val serverRepository: ServerRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(FilesStartupUiState())
    val uiState: StateFlow<FilesStartupUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            // Unreadable storage leads to pairing rather than a crash on launch.
            val activeServer =
                runCatchingCancellable { serverRepository.getActiveServer() }.getOrNull()
            val destination = if (activeServer?.isPaired == true) {
                FilesStartupDestination.Library
            } else {
                FilesStartupDestination.Onboarding
            }
            _uiState.value = FilesStartupUiState(isLoading = false, destination = destination)
        }
    }
}
