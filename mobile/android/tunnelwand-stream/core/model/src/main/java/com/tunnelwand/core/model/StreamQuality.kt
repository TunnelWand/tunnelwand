package com.tunnelwand.core.model

enum class StreamQuality(val label: String, val maxHeight: Int, val bitrate: Int) {
    AUTO("Auto", Int.MAX_VALUE, 0),
    LOW("480p", 480, 1_500_000),
    MEDIUM("720p", 720, 4_000_000),
    HIGH("1080p", 1080, 8_000_000),
    ULTRA("4K", 2160, 20_000_000),
    ORIGINAL("Original", Int.MAX_VALUE, Int.MAX_VALUE),
}
