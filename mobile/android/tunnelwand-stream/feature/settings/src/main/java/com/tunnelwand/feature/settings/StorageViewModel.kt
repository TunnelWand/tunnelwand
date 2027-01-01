package com.tunnelwand.feature.settings

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tunnelwand.core.common.Result
import com.tunnelwand.core.common.launchCatching
import com.tunnelwand.core.domain.port.DeviceStorage
import com.tunnelwand.core.domain.port.DownloadsRepository
import com.tunnelwand.core.model.StorageUsage
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class StorageUiState(
    val loading: Boolean = true,
    val deviceTotalBytes: Long = 0L,
    val deviceUsedBytes: Long = 0L,
    val cacheBytes: Long = 0L,
    val downloadsBytes: Long = 0L,
    /** One-shot status message after a clear action (e.g. "Cache cleared"). */
    @StringRes val message: Int? = null,
) {
    /** App-owned bytes the user can reclaim here. */
    val appBytes: Long get() = cacheBytes + downloadsBytes
    val hasCache: Boolean get() = cacheBytes > 0L
    val hasDownloads: Boolean get() = downloadsBytes > 0L
}

@HiltViewModel
class StorageViewModel @Inject constructor(
    private val storage: DeviceStorage,
    private val downloadsRepository: DownloadsRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(StorageUiState())
    val uiState: StateFlow<StorageUiState> = _uiState.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launchCatching({ _uiState.update { it.copy(loading = false) } }) {
            _uiState.update { it.copy(loading = true) }
            show(storage.usage())
        }
    }

    fun clearCache() = clear(R.string.msg_cache_clear_failed) {
        if (storage.clearCache()) R.string.msg_cache_cleared else R.string.msg_cache_clear_failed
    }

    /** Clears both the files on disk and the records that track them. */
    fun clearDownloads() = clear(R.string.msg_downloads_clear_failed) {
        if (downloadsRepository.clearAll() is Result.Error) {
            R.string.msg_downloads_clear_failed
        } else {
            R.string.msg_downloads_cleared
        }
    }

    fun consumeMessage() {
        _uiState.update { it.copy(message = null) }
    }

    /** Runs [action], which names the message to show, then measures again. */
    private fun clear(@StringRes failure: Int, action: suspend () -> Int) {
        viewModelScope.launchCatching({ _uiState.update { it.copy(message = failure) } }) {
            val message = action()
            show(storage.usage(), message)
        }
    }

    private fun show(usage: StorageUsage, @StringRes message: Int? = null) {
        _uiState.update {
            it.copy(
                loading = false,
                deviceTotalBytes = usage.deviceTotalBytes,
                deviceUsedBytes = usage.deviceUsedBytes,
                cacheBytes = usage.cacheBytes,
                downloadsBytes = usage.downloadsBytes,
                message = message ?: it.message,
            )
        }
    }
}
