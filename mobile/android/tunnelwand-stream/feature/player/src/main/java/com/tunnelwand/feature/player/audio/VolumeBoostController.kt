package com.tunnelwand.feature.player.audio

import android.media.audiofx.LoudnessEnhancer
import kotlin.math.log10
import timber.log.Timber

/**
 * Pushes the player's volume above 100% (VLC-style boost) via the platform
 * [LoudnessEnhancer] effect bound to the player's audio session. ExoPlayer's own
 * volume only spans 0..1 (0–100%); anything louder needs a post-output gain.
 *
 * All calls are guarded — the effect is unavailable on some devices/emulators, in
 * which case this degrades to a silent no-op rather than crashing playback.
 */
class VolumeBoostController(audioSessionId: Int) {

    private var enhancer: LoudnessEnhancer? = null

    init {
        runCatching { enhancer = LoudnessEnhancer(audioSessionId) }
            .onFailure { Timber.d(it, "LoudnessEnhancer unavailable") }
    }

    /**
     * @param percent total requested volume (0..200+). At/below 100 the boost is
     * disabled (ExoPlayer's own volume covers that range); above 100 a matching
     * amplitude gain is applied — e.g. 200% ≈ +6 dB (double amplitude).
     */
    fun apply(percent: Int) {
        runCatching {
            enhancer?.let { e ->
                if (percent > 100) {
                    // gain(dB) = 20·log10(amplitude ratio); LoudnessEnhancer wants millibels.
                    val gainDb = 20.0 * log10(percent / 100.0)
                    val gainMb = (gainDb * 100).toInt().coerceIn(0, 2_000) // cap at +20 dB
                    e.setTargetGain(gainMb)
                    e.enabled = true
                } else {
                    e.setTargetGain(0)
                    e.enabled = false
                }
            }
        }.onFailure { Timber.d(it, "Failed to apply loudness gain") }
    }

    fun release() {
        runCatching { enhancer?.release() }
        enhancer = null
    }
}
