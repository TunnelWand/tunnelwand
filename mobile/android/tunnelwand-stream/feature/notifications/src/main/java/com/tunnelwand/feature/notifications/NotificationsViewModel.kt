package com.tunnelwand.feature.notifications

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tunnelwand.core.common.Result
import com.tunnelwand.core.domain.port.NotificationsRepository
import com.tunnelwand.core.model.NotificationEntry
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class NotificationType { INFO, DOWNLOAD, SHARE, SYSTEM }

data class NotificationItem(
    val id: String,
    val title: String,
    val body: String,
    val timestamp: String,
    val isRead: Boolean = false,
    val type: NotificationType = NotificationType.INFO,
)

data class NotificationsUiState(
    val isLoading: Boolean = false,
    val notifications: List<NotificationItem> = emptyList(),
    val errorMessage: String? = null,
)

@HiltViewModel
class NotificationsViewModel @Inject constructor(
    private val repository: NotificationsRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(NotificationsUiState())
    val uiState: StateFlow<NotificationsUiState> = _uiState.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        _uiState.update { it.copy(isLoading = true, errorMessage = null) }
        viewModelScope.launch {
            when (val result = repository.listNotifications()) {
                is Result.Success -> _uiState.update {
                    it.copy(
                        isLoading = false,
                        notifications = result.data.map(::toUiItem),
                        errorMessage = null,
                    )
                }
                is Result.Error -> _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = result.message ?: "Failed to load notifications",
                    )
                }
                Result.Loading -> Unit
            }
        }
    }

    fun markAllRead() {
        viewModelScope.launch {
            val previous = _uiState.value.notifications
            val optimistic = previous.map { it.copy(isRead = true) }
            _uiState.update { it.copy(notifications = optimistic) }
            when (val result = repository.markAllRead()) {
                is Result.Success -> Unit
                is Result.Error -> _uiState.update {
                    it.copy(
                        notifications = previous,
                        errorMessage = result.message ?: "Failed to mark all read",
                    )
                }
                Result.Loading -> Unit
            }
        }
    }

    fun clearAll() {
        viewModelScope.launch {
            val previous = _uiState.value.notifications
            _uiState.update { it.copy(notifications = emptyList()) }
            when (val result = repository.clearAll()) {
                is Result.Success -> Unit
                is Result.Error -> _uiState.update {
                    it.copy(
                        notifications = previous,
                        errorMessage = result.message ?: "Failed to clear notifications",
                    )
                }
                Result.Loading -> Unit
            }
        }
    }

    fun dismissError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    /** Marks a single item as read in local UI state only (server only supports mark-all). */
    fun markReadLocally(id: String) {
        _uiState.update { state ->
            state.copy(
                notifications = state.notifications.map { item ->
                    if (item.id == id) item.copy(isRead = true) else item
                },
            )
        }
    }

    private fun toUiItem(entry: NotificationEntry): NotificationItem = NotificationItem(
        id = entry.id,
        title = entry.title,
        body = entry.body,
        timestamp = entry.createdAt,
        isRead = entry.read,
        type = when (entry.iconType.lowercase()) {
            "download" -> NotificationType.DOWNLOAD
            "share" -> NotificationType.SHARE
            "system" -> NotificationType.SYSTEM
            else -> NotificationType.INFO
        },
    )
}
