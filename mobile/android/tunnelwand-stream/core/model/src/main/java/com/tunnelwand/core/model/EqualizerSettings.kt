package com.tunnelwand.core.model

/** The equalizer as it should sound. [bands] are gains in dB by UI label. */
data class EqualizerSettings(
    val enabled: Boolean = false,
    val preset: String = "Flat",
    val bands: Map<String, Float> = emptyMap(),
    /** 0..1000. */
    val bassBoost: Float = 0f,
    /** 0..1000. */
    val virtualizer: Float = 0f,
)
