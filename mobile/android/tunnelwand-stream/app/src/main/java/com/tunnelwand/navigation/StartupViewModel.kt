package com.tunnelwand.navigation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tunnelwand.core.common.Result
import com.tunnelwand.core.common.StartDestination
import com.tunnelwand.core.common.resolveStartDestination
import com.tunnelwand.core.domain.port.ServerRepository
import com.tunnelwand.core.domain.port.SettingsRepository
import com.tunnelwand.core.domain.port.SessionTokens
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class StartupUiState(
    val isLoading: Boolean = true,
    val destination: StartDestination? = null,
)

@HiltViewModel
class StartupViewModel @Inject constructor(
    settingsRepository: SettingsRepository,
    private val serverRepository: ServerRepository,
    sessionTokens: SessionTokens,
) : ViewModel() {

    val sessionExpired = sessionTokens.sessionExpired

    private val _desktopUnreachable = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /**
     * Fired when the background reachability check (started only after the
     * app has already navigated somewhere — see [uiState]) finds the paired
     * desktop unreachable. The UI surfaces this as a dismissible banner on
     * whatever screen the user has landed on; it never blocks or redirects
     * navigation by itself.
     */
    val desktopUnreachable = _desktopUnreachable.asSharedFlow()

    /**
     * The initial destination, decided from local state only (does a paired
     * server row exist?) so cold start never waits on network I/O — a slow
     * or unreachable desktop used to hold the app on a spinner for up to the
     * health-check client's full timeout. Reachability is verified
     * separately, in the background, by [verifyActiveServerInBackground].
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val uiState = combine(
        settingsRepository.hasCompletedOnboarding,
        serverRepository.observeActiveServer(),
        ::Pair,
    ).mapLatest { (hasCompletedOnboarding, activeServer) ->
        val destination = resolveStartDestination(
            hasPairedServer = activeServer?.isPaired == true,
            hasCompletedOnboarding = hasCompletedOnboarding,
        )

        StartupUiState(
            isLoading = false,
            destination = destination,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = StartupUiState(),
    )

    init {
        verifyActiveServerInBackground()
    }

    /**
     * Confirms the optimistically-chosen paired server is actually reachable,
     * after the fact. On failure it only emits [desktopUnreachable] for the
     * UI to show as a banner. The server stays paired and active: a desktop
     * that is asleep or briefly off the network is still the one the user
     * paired with, and the next launch should open Home again (which shows
     * it as offline with a retry), not the Connect Hub.
     */
    private fun verifyActiveServerInBackground() {
        viewModelScope.launch {
            serverRepository.observeActiveServer()
                .map { it?.takeIf { server -> server.isPaired } }
                .distinctUntilChanged { old, new -> old?.id == new?.id }
                .collect { server ->
                    if (server == null) return@collect
                    val reachable = when (val health = serverRepository.checkServerHealth(server)) {
                        is Result.Success -> health.data
                        else -> false
                    }
                    if (!reachable) _desktopUnreachable.tryEmit(Unit)
                }
        }
    }
}
