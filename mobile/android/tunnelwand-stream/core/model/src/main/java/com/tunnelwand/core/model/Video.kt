package com.tunnelwand.core.model

import kotlinx.serialization.Serializable

@Serializable
data class Video(
    val path: String,
    val name: String,
    val duration: Long = 0L,
    val resolution: String = "",
    val codec: String = "",
    val size: Long = 0L,
    val thumbnailUrl: String? = null,
    val subtitles: List<Subtitle> = emptyList(),
    val chapters: List<Chapter> = emptyList(),
)
