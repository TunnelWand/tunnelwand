package com.tunnelwand.feature.settings

import com.tunnelwand.core.common.launchCatching
import com.tunnelwand.core.domain.port.DeviceStorage
import kotlin.coroutines.cancellation.CancellationException
import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tunnelwand.core.domain.port.RecoveryRepository
import com.tunnelwand.core.domain.port.SettingsRepository
import com.tunnelwand.core.domain.usecase.RenameDeviceUseCase
import com.tunnelwand.core.model.PendingRecoveryChallenge
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject

data class SettingsUiState(
    // Appearance
    /** Name this device shows up as on other devices. */
    val deviceName: String = "",
    // Downloads
    val downloadLocation: String = "",
    // Security
    val recoveryChallenges: List<PendingRecoveryChallenge> = emptyList(),
    val recoveryLoading: Boolean = false,
    /** Challenge id currently being approved, if any — drives per-row loading/disabled state. */
    val loadingChallengeId: String? = null,
    val recoveryMessage: String? = null,
    val recoveryError: String? = null,
    // Storage
    val usedSpace: String = "—",
    val cacheSize: String = "—",
    // About
    val appVersion: String = "",
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val recoveryRepository: RecoveryRepository,
    private val renameDevice: RenameDeviceUseCase,
    private val settingsRepository: SettingsRepository,
    private val storage: DeviceStorage,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        // Read the real installed version rather than a literal that silently
        // goes stale the next time versionName is bumped.
        SettingsUiState(
            appVersion = installedVersionName(),
            downloadLocation = context.getString(R.string.value_internal_storage),
        ),
    )
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    private fun installedVersionName(): String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName
    }.getOrNull().orEmpty()

    init {
        refreshRecoveryChallenges()
        refreshStorageSizes()
        viewModelScope.launch {
            settingsRepository.deviceName.collect { name ->
                _uiState.update { it.copy(deviceName = name.orEmpty()) }
            }
        }
        // Load persisted preferences and reflect them as display labels.
        viewModelScope.launch {
            settingsRepository.downloadLocationUri.collect { uri ->
                _uiState.update { it.copy(downloadLocation = displayNameForTreeUri(uri)) }
            }
        }
    }

    fun setDeviceName(name: String) {
        viewModelScope.launch { renameDevice(name) }
    }

    /** Persist the SAF tree URI the user picked for downloads (null restores the app default). */
    fun setDownloadLocation(uri: String?) {
        viewModelScope.launch { settingsRepository.setDownloadLocationUri(uri) }
    }

    /**
     * Turn a SAF tree URI into a readable folder label, e.g.
     * `content://…/tree/primary%3AMovies%2FTunnelWand` → "Movies/TunnelWand".
     * Falls back to the app default label when no custom folder is set.
     */
    private fun displayNameForTreeUri(uri: String?): String {
        val defaultLocation = context.getString(R.string.value_internal_storage)
        if (uri.isNullOrBlank()) return defaultLocation
        val decoded = java.net.URLDecoder.decode(uri, Charsets.UTF_8.name())
        val docId = decoded.substringAfterLast("/tree/", "").ifEmpty { return defaultLocation }
        // docId looks like "primary:Movies/TunnelWand" or "1234-5678:Folder".
        val path = docId.substringAfter(':', docId)
        val volume = docId.substringBefore(':')
        return when {
            path.isBlank() && volume.equals("primary", ignoreCase = true) -> defaultLocation
            path.isBlank() -> context.getString(R.string.value_sd_card)
            else -> path.trimEnd('/').ifBlank { defaultLocation }
        }
    }

    /** Recompute the cache + total app-storage labels. */
    fun refreshStorageSizes() {
        viewModelScope.launchCatching({ Unit }) {
            val usage = storage.usage()
            _uiState.update {
                it.copy(
                    cacheSize = formatBytes(usage.cacheBytes),
                    usedSpace = formatBytes(usage.cacheBytes + usage.downloadsBytes),
                )
            }
        }
    }

    fun clearCache() {
        viewModelScope.launchCatching({ Unit }) {
            storage.clearCache()
            refreshStorageSizes()
        }
    }

    fun refreshRecoveryChallenges() {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    recoveryLoading = true,
                    recoveryMessage = null,
                    recoveryError = null,
                )
            }
            try {
                val challenges = recoveryRepository.pendingChallenges()
                _uiState.update {
                    it.copy(
                        recoveryChallenges = challenges,
                        recoveryLoading = false,
                        recoveryError = null,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        recoveryLoading = false,
                        recoveryError = context.getString(R.string.msg_recovery_check_error),
                    )
                }
            }
        }
    }

    fun approveRecoveryChallenge(challengeId: String) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    // Per-challenge, not the global recoveryLoading flag: with
                    // several pending requests, approving one must not disable
                    // the Approve button on all the others.
                    loadingChallengeId = challengeId,
                    recoveryMessage = null,
                    recoveryError = null,
                )
            }
            try {
                recoveryRepository.approve(challengeId)
                _uiState.update {
                    it.copy(
                        loadingChallengeId = null,
                        recoveryChallenges = it.recoveryChallenges.filterNot { challenge ->
                            challenge.challengeId == challengeId
                        },
                        recoveryMessage = context.getString(R.string.msg_recovery_approved),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        loadingChallengeId = null,
                        recoveryError = context.getString(R.string.msg_recovery_approve_error),
                    )
                }
            }
        }
    }
}
