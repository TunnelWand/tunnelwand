package com.tunnelwand.core.model

/**
 * An on-device offline download of a library video. Backed by the local Room
 * `downloads` table — distinct from server-side download jobs.
 */
data class LocalDownload(
    val id: String,
    val fileName: String,
    val videoPath: String,
    val totalBytes: Long,
    val downloadedBytes: Long,
    val progress: Float,
    val status: String,
    val localPath: String,
) {
    companion object {
        const val STATUS_PENDING = "PENDING"
        const val STATUS_DOWNLOADING = "DOWNLOADING"
        const val STATUS_COMPLETED = "COMPLETED"
        const val STATUS_FAILED = "FAILED"
    }
}
