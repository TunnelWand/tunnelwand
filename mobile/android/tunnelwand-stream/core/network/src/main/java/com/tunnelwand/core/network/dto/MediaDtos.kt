package com.tunnelwand.core.network.dto

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonNames

@Serializable
data class PlaybackProgressRequest(
    @SerialName("position")
    val position: Long,
    @SerialName("duration")
    val duration: Long,
    @SerialName("is_completed")
    val isCompleted: Boolean = false,
)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class HistoryEntryDto(
    @SerialName("id")
    val id: String = "",
    @SerialName("video_id")
    val videoId: String = "",
    @SerialName("video_path")
    val videoPath: String = "",
    @SerialName("video_name")
    val videoName: String = "",
    @SerialName("position")
    val position: Long = 0L,
    @SerialName("duration")
    val duration: Long = 0L,
    @JsonNames("thumbnail_path")
    @SerialName("thumbnail_url")
    val thumbnailUrl: String? = null,
    @SerialName("last_watched")
    val lastWatched: Long = 0L,
    @SerialName("is_completed")
    val isCompleted: Boolean = false,
)
