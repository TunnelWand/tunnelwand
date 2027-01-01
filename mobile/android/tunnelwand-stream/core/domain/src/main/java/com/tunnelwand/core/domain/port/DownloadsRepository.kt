package com.tunnelwand.core.domain.port

import com.tunnelwand.core.common.Result
import com.tunnelwand.core.model.DownloadEnqueueResult
import com.tunnelwand.core.model.LocalDownload
import kotlinx.coroutines.flow.Flow

/**
 * Offline downloads: videos saved onto this device, and the record of them.
 */
interface DownloadsRepository {

    /** Live list of downloads, newest first. */
    fun observeDownloads(): Flow<List<LocalDownload>>

    /** Start downloading [videoPath] for offline use. */
    suspend fun enqueue(videoPath: String, fileName: String): DownloadEnqueueResult

    /** Retry a failed download. */
    suspend fun retry(id: String)

    /** Cancel an in-flight download (keeps the row for retry). */
    fun cancel(id: String)

    /**
     * Delete a download (file + row). Returns [Result.Error] if the on-disk
     * artifact couldn't be removed; the row is kept in that case so the item
     * stays visible/retryable instead of becoming a silent orphaned file.
     */
    suspend fun delete(id: String): Result<Unit>

    /**
     * Remove every download (file + row). Returns [Result.Error] if a file
     * couldn't be removed; its row is kept.
     */
    suspend fun clearAll(): Result<Unit>

    /** Absolute path of a COMPLETED offline download for [videoPath], or null. */
    suspend fun completedLocalPath(videoPath: String): String?
}
