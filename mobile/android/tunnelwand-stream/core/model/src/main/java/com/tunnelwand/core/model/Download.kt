package com.tunnelwand.core.model

import kotlinx.datetime.Instant
import kotlinx.serialization.Serializable

@Serializable
data class Download(
    val id: String,
    val videoPath: String,
    val fileName: String,
    val progress: Float = 0f,
    val status: DownloadStatus = DownloadStatus.PENDING,
    val totalSize: Long = 0L,
    val downloadedSize: Long = 0L,
    val createdAt: Instant,
)

@Serializable
enum class DownloadStatus {
    PENDING,
    DOWNLOADING,
    PAUSED,
    COMPLETED,
    FAILED,
    CANCELLED,
}
