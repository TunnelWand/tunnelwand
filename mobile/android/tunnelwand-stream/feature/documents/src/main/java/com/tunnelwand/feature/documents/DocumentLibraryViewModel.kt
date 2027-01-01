package com.tunnelwand.feature.documents

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tunnelwand.core.common.Result
import com.tunnelwand.core.domain.port.DocumentRepository
import com.tunnelwand.core.model.Document
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class DocumentLibraryUiState(
    val isLoading: Boolean = false,
    val documents: List<Document> = emptyList(),
    val selectedIds: Set<Long> = emptySet(),
    val errorMessage: String? = null,
    val isMerging: Boolean = false,
) {
    val isSelectionMode: Boolean get() = selectedIds.isNotEmpty()
    val canMerge: Boolean get() = selectedIds.size >= 2
}

@HiltViewModel
class DocumentLibraryViewModel @Inject constructor(
    private val repository: DocumentRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(DocumentLibraryUiState())
    val uiState: StateFlow<DocumentLibraryUiState> = _uiState.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        _uiState.update { it.copy(isLoading = true, errorMessage = null) }
        viewModelScope.launch {
            when (val result = repository.listDocuments()) {
                is Result.Success -> _uiState.update {
                    it.copy(isLoading = false, documents = result.data, errorMessage = null)
                }
                is Result.Error -> _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = result.message ?: "Failed to load documents",
                    )
                }
                Result.Loading -> Unit
            }
        }
    }

    fun toggleSelection(id: Long) {
        _uiState.update { state ->
            val updated = if (id in state.selectedIds) {
                state.selectedIds - id
            } else {
                state.selectedIds + id
            }
            state.copy(selectedIds = updated)
        }
    }

    fun clearSelection() {
        _uiState.update { it.copy(selectedIds = emptySet()) }
    }

    fun deleteDocument(id: Long) {
        val previous = _uiState.value.documents
        _uiState.update { state ->
            state.copy(
                documents = state.documents.filterNot { it.id == id },
                selectedIds = state.selectedIds - id,
            )
        }
        viewModelScope.launch {
            when (val result = repository.deleteDocument(id)) {
                is Result.Success -> Unit
                is Result.Error -> _uiState.update {
                    it.copy(
                        documents = previous,
                        errorMessage = result.message ?: "Failed to delete document",
                    )
                }
                Result.Loading -> Unit
            }
        }
    }

    fun mergeSelected(title: String) {
        val ids = _uiState.value.selectedIds.toList()
        if (ids.size < 2) return
        _uiState.update { it.copy(isMerging = true, errorMessage = null) }
        viewModelScope.launch {
            when (val result = repository.mergeDocuments(ids, title)) {
                is Result.Success -> {
                    _uiState.update { it.copy(isMerging = false, selectedIds = emptySet()) }
                    refresh()
                }
                is Result.Error -> _uiState.update {
                    it.copy(
                        isMerging = false,
                        errorMessage = result.message ?: "Failed to merge documents",
                    )
                }
                Result.Loading -> Unit
            }
        }
    }

    fun dismissError() {
        _uiState.update { it.copy(errorMessage = null) }
    }
}
