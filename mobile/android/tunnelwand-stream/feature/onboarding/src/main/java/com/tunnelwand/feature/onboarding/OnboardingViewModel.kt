package com.tunnelwand.feature.onboarding

import com.tunnelwand.core.common.runCatchingCancellable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tunnelwand.core.domain.port.PairingQrDecoder
import com.tunnelwand.core.common.CertificateFingerprint
import com.tunnelwand.core.common.Result
import com.tunnelwand.core.common.ServerAddress
import com.tunnelwand.core.domain.port.ServerRepository
import com.tunnelwand.core.domain.port.SettingsRepository
import com.tunnelwand.core.model.Server
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class OnboardingUiState(
    val storagePermissionGranted: Boolean = false,
    val serverUrl: String = "",
    val pairingCode: String = "",
    /**
     * The desktop's TLS certificate fingerprint from the pairing QR. Empty
     * when the user typed an address by hand instead of scanning, which
     * pairing rejects — there would be nothing to pin.
     */
    val certSha256: String? = null,
    val isConnecting: Boolean = false,
    val connectionError: String? = null,
    val connectedServer: Server? = null,
    val termsAccepted: Boolean = false,
    val privacyAccepted: Boolean = false,
    val qrScanResult: String? = null,
) {
    /**
     * Pairing is running, or it already succeeded and navigation is pending.
     * The pairing code is single-use, so nothing may start another attempt.
     */
    val isBusy: Boolean
        get() = isConnecting || connectedServer != null
}

@HiltViewModel
class OnboardingViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val serverRepository: ServerRepository,
    private val pairingQrDecoder: PairingQrDecoder,
) : ViewModel() {

    private val _uiState = MutableStateFlow(OnboardingUiState())
    val uiState: StateFlow<OnboardingUiState> = _uiState.asStateFlow()

    fun setStoragePermission(granted: Boolean) {
        _uiState.update { it.copy(storagePermissionGranted = granted) }
    }

    fun updateServerUrl(url: String) {
        _uiState.update { it.copy(serverUrl = url, connectionError = null) }
    }

    fun updatePairingCode(code: String) {
        _uiState.update { it.copy(pairingCode = code, connectionError = null) }
    }

    fun updateCertSha256(value: String) {
        _uiState.update { it.copy(certSha256 = value, connectionError = null) }
    }

    /**
     * Clears a failed scan/pairing message so the scanner can read a QR
     * again. Also called when moving between the scanner and the manual
     * screen, so neither opens showing the other's error.
     */
    fun dismissError() {
        _uiState.update { it.copy(connectionError = null, qrScanResult = null) }
    }

    fun setTermsAccepted(accepted: Boolean) {
        _uiState.update { it.copy(termsAccepted = accepted) }
    }

    fun setPrivacyAccepted(accepted: Boolean) {
        _uiState.update { it.copy(privacyAccepted = accepted) }
    }

    fun onQrCodeScanned(result: String) {
        _uiState.update { it.copy(qrScanResult = result) }
        // Parse QR result - expected format: "tunnelwand://<host>:<port>?code=<pairingCode>"
        parseQrAndConnect(result)
    }

    private fun parseQrAndConnect(qrData: String) {
        if (_uiState.value.isBusy) return
        val payload = pairingQrDecoder.parse(qrData)
        if (payload == null) {
            _uiState.update {
                it.copy(
                    connectionError = "That QR code isn't a TunnelWand pairing code. " +
                        "Scan the QR code shown in the desktop app.",
                )
            }
            return
        }

        if (payload.certSha256 == null) {
            _uiState.update {
                it.copy(
                    connectionError = "This QR code came from an older desktop version. " +
                        "Update the desktop app and scan the new QR code.",
                )
            }
            return
        }

        _uiState.update {
            it.copy(
                serverUrl = "${payload.host}:${payload.port}",
                pairingCode = payload.pairingCode,
                // Carried from the QR into pairing: it is the only way the
                // phone learns which certificate to trust.
                certSha256 = payload.certSha256,
                connectionError = null,
            )
        }
        connectToServer()
    }

    fun connectToServer() {
        val state = _uiState.value
        if (state.isBusy) return
        val address = ServerAddress.parse(state.serverUrl)
        if (address == null) {
            _uiState.update {
                it.copy(connectionError = "Enter the desktop address, like 192.168.1.5:3030.")
            }
            return
        }
        if (CertificateFingerprint.normalize(state.certSha256) == null) {
            _uiState.update {
                it.copy(
                    connectionError = "Enter the certificate fingerprint from the desktop " +
                        "app's Pair screen (64 characters, 0-9 and a-f), or scan the " +
                        "pairing QR code instead.",
                )
            }
            return
        }
        val host = address.host
        val port = address.port

        _uiState.update { it.copy(isConnecting = true, connectionError = null) }

        viewModelScope.launch {
            when (
                val result = serverRepository.pairWithServer(
                    host,
                    port,
                    state.pairingCode,
                    state.certSha256,
                )
            ) {
                is Result.Success -> {
                    // Pairing already stored the server; failing to mark it active
                    // must not report the pairing as failed.
                    runCatchingCancellable { serverRepository.setActiveServer(result.data.id) }
                    _uiState.update {
                        it.copy(
                            isConnecting = false,
                            connectedServer = result.data,
                            connectionError = null,
                        )
                    }
                }
                is Result.Error -> {
                    _uiState.update {
                        it.copy(
                            isConnecting = false,
                            connectionError = result.message ?: "Connection failed",
                        )
                    }
                }
                is Result.Loading -> { /* no-op */ }
            }
        }
    }

    fun completeOnboarding() {
        viewModelScope.launch {
            settingsRepository.setOnboardingCompleted(true)
        }
    }
}
