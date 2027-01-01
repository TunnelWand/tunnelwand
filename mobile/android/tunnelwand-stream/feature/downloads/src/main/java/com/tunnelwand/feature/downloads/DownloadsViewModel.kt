package com.tunnelwand.feature.downloads

import com.tunnelwand.core.common.launchCatching
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tunnelwand.core.common.Result
import com.tunnelwand.core.domain.port.DownloadsRepository
import com.tunnelwand.core.model.FileEntry
import com.tunnelwand.core.model.LocalDownload
import com.tunnelwand.core.model.isMedia
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

enum class DownloadStatus { DOWNLOADING, COMPLETED, FAILED, PAUSED, PENDING }

enum class DownloadFilter { ALL, DOWNLOADING, COMPLETED, FAILED }

/** Shared filtering used by both the ViewModel getter and the screen (reactive). */
fun filterDownloads(downloads: List<DownloadItem>, filter: DownloadFilter): List<DownloadItem> =
    when (filter) {
        DownloadFilter.ALL -> downloads
        DownloadFilter.DOWNLOADING -> downloads.filter {
            it.status == DownloadStatus.DOWNLOADING ||
                it.status == DownloadStatus.PAUSED ||
                it.status == DownloadStatus.PENDING
        }
        DownloadFilter.COMPLETED -> downloads.filter { it.status == DownloadStatus.COMPLETED }
        DownloadFilter.FAILED -> downloads.filter { it.status == DownloadStatus.FAILED }
    }

data class DownloadItem(
    val id: String,
    val filename: String,
    val sizeBytes: Long,
    val downloadedBytes: Long,
    val status: DownloadStatus,
    /** False for a document, which the player cannot play. */
    val isPlayable: Boolean = true,
)

data class DownloadsUiState(
    val isLoading: Boolean = false,
    val downloads: List<DownloadItem> = emptyList(),
    val filter: DownloadFilter = DownloadFilter.ALL,
    val errorMessage: String? = null,
)

@HiltViewModel
class DownloadsViewModel @Inject constructor(
    private val repository: DownloadsRepository,
) : ViewModel() {

    private val _filter = MutableStateFlow(DownloadFilter.ALL)
    private val _errorMessage = MutableStateFlow<String?>(null)

    val uiState: StateFlow<DownloadsUiState> = combine(
        repository.observeDownloads(),
        _filter,
        _errorMessage,
    ) { downloads, filter, errorMessage ->
        DownloadsUiState(
            isLoading = false,
            downloads = downloads.map(::toUiItem),
            filter = filter,
            errorMessage = errorMessage,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = DownloadsUiState(isLoading = true),
    )

    val filteredDownloads: List<DownloadItem>
        get() = filterDownloads(uiState.value.downloads, uiState.value.filter)

    fun setFilter(filter: DownloadFilter) {
        _filter.value = filter
    }

    /** Offline downloads can't pause/resume; "pause" stops the transfer (retryable). */
    fun pauseDownload(id: String) = repository.cancel(id)

    fun resumeDownload(id: String) {
        viewModelScope.launchCatching({ _errorMessage.value = "Couldn't restart the download" }) {
            repository.retry(id)
        }
    }

    /** Cancel removes the in-flight/pending download entirely. */
    fun cancelDownload(id: String) = deleteDownload(id)

    /**
     * Deletes both the on-disk artifact and the DB row. If the artifact delete
     * fails, the repository keeps the row (so the item stays visible/retryable
     * instead of becoming a silent orphan) and we surface the failure here.
     */
    fun deleteDownload(id: String) {
        viewModelScope.launchCatching({ _errorMessage.value = "Couldn't delete the download" }) {
            when (val result = repository.delete(id)) {
                is Result.Success -> Unit
                is Result.Error -> _errorMessage.value = result.message ?: "Couldn't delete the download"
                Result.Loading -> Unit
            }
        }
    }

    fun dismissError() {
        _errorMessage.value = null
    }

    fun retryDownload(id: String) {
        viewModelScope.launchCatching({ _errorMessage.value = "Couldn't restart the download" }) {
            repository.retry(id)
        }
    }

    private fun toUiItem(entry: LocalDownload): DownloadItem = DownloadItem(
        id = entry.id,
        filename = entry.fileName,
        sizeBytes = entry.totalBytes,
        downloadedBytes = entry.downloadedBytes,
        status = when (entry.status) {
            LocalDownload.STATUS_DOWNLOADING -> DownloadStatus.DOWNLOADING
            LocalDownload.STATUS_COMPLETED -> DownloadStatus.COMPLETED
            LocalDownload.STATUS_FAILED -> DownloadStatus.FAILED
            else -> DownloadStatus.PENDING
        },
        isPlayable = FileEntry(
            name = entry.fileName,
            path = entry.videoPath,
            isDirectory = false,
            extension = entry.fileName.substringAfterLast('.', missingDelimiterValue = ""),
        ).isMedia,
    )
}
