package com.tunnelwand.core.network.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class ClipDto(
    val id: Long,
    @SerialName("video_id") val videoId: Long,
    @SerialName("video_name") val videoName: String,
    val title: String,
    @SerialName("start_secs") val startSecs: Double,
    @SerialName("end_secs") val endSecs: Double,
    @SerialName("duration_secs") val durationSecs: Double,
    @SerialName("output_path") val outputPath: String? = null,
    val status: String,
    @SerialName("created_at") val createdAt: String,
)

@Serializable
data class CropRectDto(
    val x: Int,
    val y: Int,
    val width: Int,
    val height: Int,
)

@Serializable
data class CreateClipRequest(
    /** Either [videoId] (when known) or [videoPath] (server resolves it). */
    @SerialName("video_id") val videoId: Long = 0L,
    @SerialName("video_path") val videoPath: String? = null,
    val title: String,
    @SerialName("start_secs") val startSecs: Double,
    @SerialName("end_secs") val endSecs: Double,
    val crop: CropRectDto? = null,
)

@Serializable
data class DeleteClipResponse(val deleted: Boolean)
