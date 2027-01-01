package com.tunnelwand.core.network.dto

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonNames

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class BrowseResponse(
    @SerialName("path")
    val path: String = "",
    @JsonNames("items")
    @SerialName("entries")
    val entries: List<FileEntryDto> = emptyList(),
)

@Serializable
data class FileEntryDto(
    @SerialName("name")
    val name: String = "",
    @SerialName("path")
    val path: String = "",
    @SerialName("is_dir")
    val isDir: Boolean = false,
    @SerialName("size")
    val size: Long = 0L,
    @SerialName("modified")
    val modified: Long = 0L,
    @SerialName("extension")
    val extension: String = "",
    @SerialName("mime_type")
    val mimeType: String = "",
)

@Serializable
data class VideoListResponse(
    @SerialName("videos")
    val videos: List<VideoDto>,
)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class VideoDto(
    @SerialName("id")
    val id: String = "",
    @SerialName("path")
    val path: String,
    @SerialName("name")
    val name: String,
    @SerialName("duration")
    val duration: Long = 0L,
    @SerialName("resolution")
    val resolution: String = "",
    @SerialName("codec")
    val codec: String = "",
    @SerialName("size")
    val size: Long = 0L,
    // Present only on `GET /api/v1/videos` (the indexed media library backing
    // the Files tab's Library view) — always absent/null from
    // `GET /api/v1/videos/search`, which walks the raw filesystem.
    @SerialName("mime_type")
    val mimeType: String? = null,
    @SerialName("media_type")
    val mediaType: String? = null,
    @JsonNames("thumbnail_path")
    @SerialName("thumbnail_url")
    val thumbnailUrl: String? = null,
    @SerialName("duration_secs")
    val durationSecs: Double? = null,
    @SerialName("modified_at")
    val modifiedAt: String? = null,
)

@Serializable
data class VideoInfoResponse(
    @SerialName("path")
    val path: String,
    @SerialName("name")
    val name: String,
    @SerialName("duration")
    val duration: Long = 0L,
    @SerialName("resolution")
    val resolution: String = "",
    @SerialName("codec")
    val codec: String = "",
    @SerialName("size")
    val size: Long = 0L,
    @SerialName("subtitles")
    val subtitles: List<SubtitleDto> = emptyList(),
    @SerialName("chapters")
    val chapters: List<ChapterDto> = emptyList(),
)

@Serializable
data class SubtitleDto(
    @SerialName("index")
    val index: Int,
    @SerialName("language")
    val language: String,
    @SerialName("label")
    val label: String,
    @SerialName("is_default")
    val isDefault: Boolean = false,
    @SerialName("is_forced")
    val isForced: Boolean = false,
)

@Serializable
data class ChapterDto(
    @SerialName("title")
    val title: String,
    @SerialName("start_time")
    val startTime: Long,
    @SerialName("end_time")
    val endTime: Long,
    @SerialName("thumbnail_url")
    val thumbnailUrl: String? = null,
)
