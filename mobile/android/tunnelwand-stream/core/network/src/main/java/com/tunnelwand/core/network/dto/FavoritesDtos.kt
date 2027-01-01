package com.tunnelwand.core.network.dto

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonNames

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class FavoriteDto(
    @SerialName("video_id")
    val videoId: String = "",
    @SerialName("video_name")
    val videoName: String = "",
    @SerialName("video_path")
    val videoPath: String = "",
    @SerialName("size")
    val size: Long = 0L,
    @SerialName("duration")
    val duration: Long = 0L,
    @JsonNames("thumbnail_path")
    @SerialName("thumbnail_url")
    val thumbnailUrl: String? = null,
    @SerialName("added_at")
    val addedAt: Long = 0L,
)

@Serializable
data class FavoriteStatusResponse(
    @SerialName("is_favorited")
    val isFavorited: Boolean,
)

@Serializable
data class FavoriteToggleResponse(
    @SerialName("success")
    val success: Boolean,
    @SerialName("is_favorited")
    val isFavorited: Boolean,
)
