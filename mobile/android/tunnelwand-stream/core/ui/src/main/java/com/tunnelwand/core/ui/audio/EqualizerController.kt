package com.tunnelwand.core.ui.audio

import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.Virtualizer
import com.tunnelwand.core.model.EqualizerSettings
import timber.log.Timber

/**
 * Applies the player's equalizer settings to a real Android audio session via the
 * platform [Equalizer]/[BassBoost]/[Virtualizer] effects. All calls are guarded —
 * effects are unavailable on some devices/emulators, in which case this degrades to
 * a silent no-op rather than crashing playback.
 */
class EqualizerController(audioSessionId: Int) {

    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var virtualizer: Virtualizer? = null

    // Our UI band labels → center frequency (Hz).
    private val bandCenters = linkedMapOf(
        "60Hz" to 60,
        "230Hz" to 230,
        "910Hz" to 910,
        "3.6kHz" to 3_600,
        "14kHz" to 14_000,
    )

    init {
        runCatching { equalizer = Equalizer(0, audioSessionId) }
            .onFailure { Timber.d(it, "Equalizer effect unavailable") }
        runCatching { bassBoost = BassBoost(0, audioSessionId) }
            .onFailure { Timber.d(it, "BassBoost effect unavailable") }
        runCatching { virtualizer = Virtualizer(0, audioSessionId) }
            .onFailure { Timber.d(it, "Virtualizer effect unavailable") }
    }

    fun apply(settings: EqualizerSettings) {
        val (enabled, _, bands, bassBoostStrength, virtualizerStrength) = settings
        runCatching {
            equalizer?.let { eq ->
                eq.enabled = enabled
                if (enabled) {
                    val range = eq.bandLevelRange // [min, max] in millibels
                    val min = range[0].toInt()
                    val max = range[1].toInt()
                    bandCenters.forEach { (label, hz) ->
                        val gainDb = bands[label] ?: 0f
                        val millibels = (gainDb * 100).toInt().coerceIn(min, max)
                        val bandIndex = eq.getBand(hz * 1000) // getBand expects milliHertz
                        if (bandIndex >= 0) eq.setBandLevel(bandIndex, millibels.toShort())
                    }
                }
            }
        }.onFailure { Timber.d(it, "Failed to apply equalizer bands") }

        runCatching {
            bassBoost?.takeIf { it.strengthSupported }?.let { bb ->
                bb.enabled = enabled && bassBoostStrength > 0f
                if (bb.enabled) bb.setStrength(bassBoostStrength.toInt().coerceIn(0, 1000).toShort())
            }
        }.onFailure { Timber.d(it, "Failed to apply bass boost") }

        runCatching {
            virtualizer?.takeIf { it.strengthSupported }?.let { v ->
                v.enabled = enabled && virtualizerStrength > 0f
                if (v.enabled) v.setStrength(virtualizerStrength.toInt().coerceIn(0, 1000).toShort())
            }
        }.onFailure { Timber.d(it, "Failed to apply virtualizer") }
    }

    fun release() {
        runCatching { equalizer?.release() }
        runCatching { bassBoost?.release() }
        runCatching { virtualizer?.release() }
        equalizer = null
        bassBoost = null
        virtualizer = null
    }
}
