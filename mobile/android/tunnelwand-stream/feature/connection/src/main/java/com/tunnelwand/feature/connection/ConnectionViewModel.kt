package com.tunnelwand.feature.connection

import com.tunnelwand.core.common.launchCatching
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tunnelwand.core.common.CertificateFingerprint
import com.tunnelwand.core.common.PairingCode
import com.tunnelwand.core.domain.port.PairingQrDecoder
import com.tunnelwand.core.common.ServerAddress
import com.tunnelwand.core.common.Result
import com.tunnelwand.core.domain.port.ServerRepository
import com.tunnelwand.core.model.ConnectionState
import com.tunnelwand.core.model.Server
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ConnectionUiState(
    val serverUrl: String = "",
    val pairingCode: String = "",
    /** Desktop certificate fingerprint, typed by hand or filled from a scanned QR. */
    val certSha256: String = "",
    val connectionState: ConnectionState = ConnectionState.Disconnected,
    val errorMessage: String? = null,
    val editingServerName: String = "",
    /**
     * The active (paired) server did not answer its last health check. It
     * stays paired and active; the hub shows it as offline with a retry.
     */
    val activeServerOffline: Boolean = false,
    val checkingActiveServer: Boolean = false,
) {
    /**
     * Pairing (or Set as default's check) is running, or it already
     * succeeded. The hub's own active-server check doesn't count: starting
     * a pairing supersedes it.
     */
    val isBusy: Boolean
        get() = connectionState is ConnectionState.Connecting ||
            connectionState is ConnectionState.Connected
}

sealed interface ConnectionEvent {
    data class ShowToast(val message: String, val isError: Boolean = false) : ConnectionEvent
    data object NavigateToServerManagement : ConnectionEvent
    data object NavigateBack : ConnectionEvent
}

@HiltViewModel
class ConnectionViewModel @Inject constructor(
    private val serverRepository: ServerRepository,
    private val pairingQrDecoder: PairingQrDecoder,
) : ViewModel() {

    val savedServers: StateFlow<List<Server>> = serverRepository.getAllServers()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val activeServer: StateFlow<Server?> = serverRepository.observeActiveServer()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _uiState = MutableStateFlow(ConnectionUiState())
    val uiState: StateFlow<ConnectionUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<ConnectionEvent>()
    val events = _events.asSharedFlow()

    /**
     * Id of the previously paired [Server] whose reachability check most
     * recently failed (set from [showOffline] or [verifyActiveServer]), so [retryConnection] knows
     * there is something it can safely retry: re-running a plain health
     * check is always just network I/O, never a one-shot secret.
     *
     * Null whenever the last failure was a fresh QR-pairing attempt (or
     * nothing at all) instead. That case is deliberately not retried the
     * same way: [connectToServer] is driven by a pairing code the desktop
     * consumes the instant it validates it (see `validate_and_consume` in
     * the desktop's pairing service), so replaying it either no-ops or
     * trades the error the user already saw for a more confusing "invalid
     * or expired code" one. Not part of [ConnectionUiState] — this is retry
     * bookkeeping for this ViewModel, not screen state.
     */
    private var lastOfflineServerId: String? = null

    /**
     * Bumped when an active-server check starts and when pairing starts. A
     * check that finishes after either has nothing to say any more: its
     * result is dropped, so it can't set [lastOfflineServerId] or navigate
     * while a pairing is in flight or showing its error.
     */
    private var activeCheckGeneration = 0

    /**
     * The user came from a connected app to pair another desktop, so the
     * current one answering its health check must not count as connected:
     * that would send the hub straight back to Home and block pairing.
     */
    private var addingServer = false

    init {
        viewModelScope.launch {
            activeServer
                .map { it?.id }
                .distinctUntilChanged()
                .collect { verifyActiveServer() }
        }
    }

    /** "Add server" from Server Management while another desktop is connected. */
    fun startAddingServer() {
        addingServer = true
        _uiState.update {
            if (it.connectionState is ConnectionState.Connected) {
                it.copy(connectionState = ConnectionState.Disconnected)
            } else {
                it
            }
        }
    }

    fun updateServerUrl(url: String) {
        _uiState.update { it.copy(serverUrl = url) }
    }

    fun updatePairingCode(code: String) {
        _uiState.update { it.copy(pairingCode = code) }
    }

    fun updateCertSha256(value: String) {
        _uiState.update { it.copy(certSha256 = value) }
    }

    fun updateEditingServerName(name: String) {
        _uiState.update { it.copy(editingServerName = name) }
    }

    /**
     * Leaves the error screen: clears the error so Connect Hub doesn't
     * navigate straight back to it.
     */
    fun dismissError() {
        _uiState.update {
            if (it.connectionState is ConnectionState.Error) {
                it.copy(connectionState = ConnectionState.Disconnected, errorMessage = null)
            } else {
                it.copy(errorMessage = null)
            }
        }
    }

    /**
     * [certSha256] is the desktop's TLS certificate fingerprint from the
     * pairing QR. It is required: the desktop's certificate is self-signed, so
     * the fingerprint scanned out of band is the only thing that can establish
     * which certificate to trust.
     */
    fun connectToServer(host: String, port: Int, pairingCode: String, certSha256: String?) {
        // The pairing code is single-use, so a second attempt (a double tap,
        // or a tap after success but before navigation) would send the used
        // code again and replace the success with "invalid or expired code".
        if (_uiState.value.isBusy) return
        // A fresh pairing attempt is never what "Try Again" should replay —
        // see the kdoc on lastOfflineServerId.
        lastOfflineServerId = null
        // Pairing wins over an active-server check still running.
        activeCheckGeneration++
        // Set synchronously (before launch) so the guard above sees it at once.
        _uiState.update {
            it.copy(connectionState = ConnectionState.Connecting, checkingActiveServer = false)
        }
        viewModelScope.launch {
            when (val result = serverRepository.pairWithServer(host, port, pairingCode, certSha256)) {
                is Result.Success -> {
                    _uiState.update {
                        it.copy(connectionState = ConnectionState.Connected(result.data))
                    }
                    _events.emit(ConnectionEvent.ShowToast("Connected to ${result.data.name}"))
                }
                is Result.Error -> {
                    val message = result.message ?: result.exception?.message ?: "Connection failed"
                    _uiState.update {
                        it.copy(
                            connectionState = ConnectionState.Error(message),
                            errorMessage = message,
                        )
                    }
                }
                Result.Loading -> Unit
            }
        }
    }

    /**
     * Manual pairing: host[:port] + pairing code + the desktop certificate
     * fingerprint. The fingerprint is still required (the desktop certificate
     * is self-signed, so it is the only trust anchor); it is the SHA-256 shown
     * on the desktop's Pair screen under the server address. Everything is
     * validated here so the user gets a specific message, then pairing goes
     * through the same [connectToServer] path as QR pairing.
     */
    fun connectManually() {
        val state = _uiState.value
        if (state.isBusy) return
        val address = ServerAddress.parse(state.serverUrl)
        val message = when {
            address == null -> "Enter the desktop address, like 192.168.1.5:3030."
            PairingCode.normalize(state.pairingCode) == null ->
                "Enter the pairing code shown on the desktop (${PairingCode.DISPLAY_PATTERN})."
            CertificateFingerprint.normalize(state.certSha256) == null ->
                "Enter the certificate fingerprint from the desktop app's Pair screen " +
                    "(64 characters, 0-9 and a-f), or scan the pairing QR code instead."
            else -> null
        }
        if (message != null || address == null) {
            lastOfflineServerId = null
            _uiState.update {
                it.copy(
                    connectionState = ConnectionState.Error(message ?: ""),
                    errorMessage = message,
                )
            }
            return
        }
        connectToServer(address.host, address.port, state.pairingCode, state.certSha256)
    }

    fun connectFromQr(qrData: String) {
        if (_uiState.value.isBusy) return
        val payload = pairingQrDecoder.parse(qrData)
        if (payload == null) {
            val message = "Invalid QR code format"
            lastOfflineServerId = null
            _uiState.update {
                it.copy(
                    connectionState = ConnectionState.Error(message),
                    errorMessage = message,
                )
            }
            return
        }

        _uiState.update {
            it.copy(
                serverUrl = "${payload.host}:${payload.port}",
                pairingCode = payload.pairingCode,
                certSha256 = payload.certSha256.orEmpty(),
                errorMessage = null,
            )
        }
        connectToServer(payload.host, payload.port, payload.pairingCode, payload.certSha256)
    }

    fun disconnectServer() {
        viewModelScope.launchCatching({ report("Couldn't disconnect") }) {
            val server = activeServer.value ?: return@launchCatching
            serverRepository.deactivateServer(server.id)
            _uiState.update { it.copy(connectionState = ConnectionState.Disconnected) }
            _events.emit(ConnectionEvent.ShowToast("Disconnected"))
        }
    }

    fun deleteServer(serverId: String) {
        viewModelScope.launchCatching({ report("Couldn't delete the server") }) {
            val server = serverRepository.getServerById(serverId)
            serverRepository.deleteServer(serverId)
            _events.emit(ConnectionEvent.ShowToast("${server?.name ?: "Server"} deleted"))
        }
    }

    fun editServerName(serverId: String, newName: String) {
        viewModelScope.launchCatching({ report("Couldn't rename the server") }) {
            serverRepository.renameServer(serverId, newName)
            _events.emit(ConnectionEvent.ShowToast("Server renamed"))
        }
    }

    fun setDefaultServer(serverId: String) {
        if (_uiState.value.connectionState is ConnectionState.Connecting) return
        // This check decides now; drop the result of an active-server check still running.
        activeCheckGeneration++
        // Set before launching so a screen that reads the state right after
        // this call (the error screen's Try Again) already sees Connecting.
        _uiState.update {
            it.copy(
                connectionState = ConnectionState.Connecting,
                errorMessage = null,
                checkingActiveServer = false,
            )
        }
        viewModelScope.launchCatching({ failConnection("Couldn't open the saved server") }) {
            val server = serverRepository.getServerById(serverId)
            if (server == null) {
                _uiState.update { it.copy(connectionState = ConnectionState.Disconnected) }
                return@launchCatching
            }
            if (!server.isPaired) {
                val message = "Pair this desktop again by scanning the QR code."
                lastOfflineServerId = null
                _uiState.update {
                    it.copy(
                        connectionState = ConnectionState.Error(message),
                        errorMessage = message,
                    )
                }
                _events.emit(ConnectionEvent.ShowToast(message, isError = true))
                return@launchCatching
            }

            // A failed check never deactivates or forgets the server: a desktop
            // that is off for a moment is still the one the user paired with.
            when (val health = serverRepository.checkServerHealth(server)) {
                is Result.Success -> {
                    if (health.data) {
                        serverRepository.setActiveServer(serverId)
                        _uiState.update {
                            it.copy(
                                connectionState = ConnectionState.Connected(server),
                                activeServerOffline = false,
                            )
                        }
                        _events.emit(ConnectionEvent.ShowToast("Connected to ${server.name}"))
                    } else {
                        showOffline(server)
                    }
                }
                is Result.Error -> showOffline(server, health.message ?: health.exception?.message)
                Result.Loading -> Unit
            }
        }
    }

    /**
     * "Try Again" on the connection error screen.
     *
     * When the failure was a previously paired server going unreachable
     * ([lastOfflineServerId] set), this genuinely retries: it re-runs the
     * same reachability check through [setDefaultServer], so fixing the
     * things the screen's own troubleshooting tips call out — WiFi, the
     * desktop app, being on the same network, a firewall — now actually
     * lets a second attempt succeed instead of only clearing the error.
     *
     * Otherwise (a fresh QR-pairing attempt, or nothing attempted at all)
     * there is nothing safe to replay, so this falls back to clearing the
     * error and letting the caller navigate back to Connect Hub — the same
     * place "Connect to Different Server" already goes.
     */
    fun retryConnection() {
        val serverId = lastOfflineServerId
        if (serverId != null) {
            // setDefaultServer immediately moves connectionState to Connecting
            // and then to Connected/Error once the health check resolves, so
            // there is no separate "clear the error" step to do here.
            setDefaultServer(serverId)
        } else {
            _uiState.update {
                it.copy(connectionState = ConnectionState.Disconnected, errorMessage = null)
            }
        }
    }

    fun setEditingServer(server: Server) {
        _uiState.update { it.copy(editingServerName = server.name) }
    }

    /** "Retry" on the hub's offline active-server card. */
    fun retryActiveServer() {
        if (_uiState.value.checkingActiveServer) return
        viewModelScope.launch { verifyActiveServer() }
    }

    /**
     * Checks the active server when the hub opens. An unreachable server
     * stays paired and active and is shown as offline on the hub with a
     * retry; it does not open the error screen, which is for things the
     * user just tried.
     */
    private suspend fun verifyActiveServer() {
        val server = activeServer.value ?: run {
            activeCheckGeneration++
            _uiState.update {
                it.copy(
                    activeServerOffline = false,
                    checkingActiveServer = false,
                    // Leave Connecting alone: pairing briefly has no active
                    // server while it swaps rows.
                    connectionState = if (it.connectionState is ConnectionState.Connected) {
                        ConnectionState.Disconnected
                    } else {
                        it.connectionState
                    },
                )
            }
            return
        }

        val generation = ++activeCheckGeneration
        _uiState.update { it.copy(checkingActiveServer = true) }
        val reachable = when (val health = serverRepository.checkServerHealth(server)) {
            is Result.Success -> health.data
            else -> false
        }
        // Pairing started (or another check did) while this one ran.
        if (generation != activeCheckGeneration) return
        if (reachable) {
            _uiState.update {
                it.copy(
                    // A pairing in flight decides for itself; navigating away
                    // now would cancel it after the desktop used the code.
                    connectionState = if (addingServer || it.connectionState is ConnectionState.Connecting) {
                        it.connectionState
                    } else {
                        ConnectionState.Connected(server)
                    },
                    activeServerOffline = false,
                    checkingActiveServer = false,
                )
            }
        } else {
            lastOfflineServerId = server.id
            _uiState.update { it.copy(activeServerOffline = true, checkingActiveServer = false) }
        }
    }

    private fun report(message: String) {
        viewModelScope.launch { _events.emit(ConnectionEvent.ShowToast(message, isError = true)) }
    }

    private fun failConnection(message: String) {
        _uiState.update {
            it.copy(connectionState = ConnectionState.Error(message), errorMessage = message)
        }
    }

    private suspend fun showOffline(server: Server, detail: String? = null) {
        lastOfflineServerId = server.id
        val message = detail ?: "${server.name} is offline"
        _uiState.update {
            it.copy(
                connectionState = ConnectionState.Error(message),
                errorMessage = message,
            )
        }
        _events.emit(ConnectionEvent.ShowToast(message, isError = true))
    }
}
