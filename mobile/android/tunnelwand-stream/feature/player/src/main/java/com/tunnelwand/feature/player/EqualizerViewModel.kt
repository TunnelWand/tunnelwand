package com.tunnelwand.feature.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tunnelwand.core.domain.port.SettingsRepository
import com.tunnelwand.core.domain.rule.EqualizerPresets
import com.tunnelwand.core.domain.usecase.ObserveEqualizerUseCase
import com.tunnelwand.core.model.EqualizerSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Edits the saved equalizer. The playback services observe the same settings, so
 * neither player needs to be on screen, and audio and video share one setup.
 */
@HiltViewModel
class EqualizerViewModel @Inject constructor(
    private val settings: SettingsRepository,
    observeEqualizer: ObserveEqualizerUseCase,
) : ViewModel() {

    val state: StateFlow<EqualizerSettings> = observeEqualizer()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), EqualizerSettings())

    fun toggleEnabled() = save { setEqualizerEnabled(!state.value.enabled) }

    fun setPreset(preset: String) = save { setEqualizerPreset(preset) }

    /** Moving a band starts from what is audible now and makes it a custom setup. */
    fun setBand(band: String, gain: Float) {
        val bands = state.value.bands + (band to gain)
        save {
            setEqualizerBands(bands)
            setEqualizerPreset(EqualizerPresets.CUSTOM)
        }
    }

    fun setBassBoost(strength: Float) = save { setEqualizerBassBoost(strength) }

    fun setVirtualizer(strength: Float) = save { setEqualizerVirtualizer(strength) }

    private fun save(write: suspend SettingsRepository.() -> Unit) {
        viewModelScope.launch { settings.write() }
    }
}
