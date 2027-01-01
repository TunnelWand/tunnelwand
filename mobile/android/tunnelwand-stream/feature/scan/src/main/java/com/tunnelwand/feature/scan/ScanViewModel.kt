package com.tunnelwand.feature.scan

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tunnelwand.core.common.Result
import com.tunnelwand.core.domain.port.DocumentRepository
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

data class ScanUiState(
    val isUploading: Boolean = false,
    val totalPages: Int = 0,
    val uploadedPages: Int = 0,
    val errorMessage: String? = null,
)

@HiltViewModel
class ScanViewModel @Inject constructor(
    private val repository: DocumentRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ScanUiState())
    val uiState: StateFlow<ScanUiState> = _uiState.asStateFlow()

    private val _uploadFinished = MutableSharedFlow<Boolean>(extraBufferCapacity = 1)
    val uploadFinished: SharedFlow<Boolean> = _uploadFinished.asSharedFlow()

    fun uploadPages(pageUris: List<Uri>) {
        if (pageUris.isEmpty()) return
        _uiState.update {
            it.copy(
                isUploading = true,
                totalPages = pageUris.size,
                uploadedPages = 0,
                errorMessage = null,
            )
        }
        viewModelScope.launch {
            var failure: String? = null
            for (uri in pageUris) {
                when (val result = repository.uploadPage(uri.toString())) {
                    is Result.Success -> _uiState.update {
                        it.copy(uploadedPages = it.uploadedPages + 1)
                    }
                    is Result.Error -> {
                        failure = result.message ?: "Failed to upload scanned page"
                    }
                    Result.Loading -> Unit
                }
                if (failure != null) break
            }
            _uiState.update { it.copy(isUploading = false, errorMessage = failure) }
            _uploadFinished.emit(failure == null)
        }
    }

    fun dismissError() {
        _uiState.update { it.copy(errorMessage = null) }
    }
}
