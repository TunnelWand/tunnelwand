package com.tunnelwand.core.domain.usecase

import com.tunnelwand.core.domain.port.SettingsRepository
import com.tunnelwand.core.domain.rule.EqualizerPresets
import com.tunnelwand.core.model.EqualizerSettings
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

/** The saved equalizer: a named preset supplies its own bands, Custom the saved ones. */
class ObserveEqualizerUseCase @Inject constructor(
    private val settings: SettingsRepository,
) {

    operator fun invoke(): Flow<EqualizerSettings> = combine(
        settings.equalizerEnabled,
        settings.equalizerPreset,
        settings.equalizerBands,
        settings.equalizerBassBoost,
        settings.equalizerVirtualizer,
    ) { enabled, preset, custom, bassBoost, virtualizer ->
        EqualizerSettings(
            enabled = enabled,
            preset = preset,
            bands = EqualizerPresets.GAINS[preset] ?: custom,
            bassBoost = bassBoost,
            virtualizer = virtualizer,
        )
    }.distinctUntilChanged()
}
