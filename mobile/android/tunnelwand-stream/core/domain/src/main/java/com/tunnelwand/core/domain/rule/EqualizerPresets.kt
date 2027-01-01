package com.tunnelwand.core.domain.rule

/** Per-preset band gains (dB) for the five UI bands. */
object EqualizerPresets {
    /** The preset name once a band has been moved by hand. */
    const val CUSTOM = "Custom"

    val BANDS = listOf("60Hz", "230Hz", "910Hz", "3.6kHz", "14kHz")

    val GAINS: Map<String, Map<String, Float>> = mapOf(
        "Flat" to mapOf("60Hz" to 0f, "230Hz" to 0f, "910Hz" to 0f, "3.6kHz" to 0f, "14kHz" to 0f),
        "Bass Boost" to mapOf("60Hz" to 8f, "230Hz" to 5f, "910Hz" to 0f, "3.6kHz" to 0f, "14kHz" to 0f),
        "Treble Boost" to mapOf("60Hz" to 0f, "230Hz" to 0f, "910Hz" to 0f, "3.6kHz" to 5f, "14kHz" to 8f),
        "Vocal" to mapOf("60Hz" to -2f, "230Hz" to 0f, "910Hz" to 4f, "3.6kHz" to 3f, "14kHz" to 0f),
        "Rock" to mapOf("60Hz" to 5f, "230Hz" to 3f, "910Hz" to -1f, "3.6kHz" to 3f, "14kHz" to 5f),
        "Pop" to mapOf("60Hz" to -1f, "230Hz" to 2f, "910Hz" to 4f, "3.6kHz" to 2f, "14kHz" to -1f),
        "Jazz" to mapOf("60Hz" to 3f, "230Hz" to 1f, "910Hz" to 0f, "3.6kHz" to 2f, "14kHz" to 4f),
        "Classical" to mapOf("60Hz" to 4f, "230Hz" to 2f, "910Hz" to 0f, "3.6kHz" to 3f, "14kHz" to 4f),
    )
}
