package com.tunnelwand.core.data.adapter

import com.tunnelwand.core.common.Result
import com.tunnelwand.core.data.download.OfflineDownloadManager
import com.tunnelwand.core.data.download.toLocalDownload
import com.tunnelwand.core.database.dao.DownloadDao
import com.tunnelwand.core.domain.port.DownloadsRepository
import com.tunnelwand.core.model.DownloadEnqueueResult
import com.tunnelwand.core.model.LocalDownload
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

@Singleton
class DownloadsRepositoryAdapter @Inject constructor(
    private val downloadDao: DownloadDao,
    private val manager: OfflineDownloadManager,
) : DownloadsRepository {

    override fun observeDownloads(): Flow<List<LocalDownload>> =
        downloadDao.getAllDownloads().map { rows -> rows.map { it.toLocalDownload() } }

    override suspend fun enqueue(videoPath: String, fileName: String): DownloadEnqueueResult =
        manager.enqueue(videoPath, fileName)

    override suspend fun retry(id: String) = manager.retry(id)

    override fun cancel(id: String) = manager.cancel(id)

    override suspend fun delete(id: String): Result<Unit> = manager.delete(id)

    override suspend fun clearAll(): Result<Unit> = manager.clearAll()

    override suspend fun completedLocalPath(videoPath: String): String? =
        manager.completedPlayableUri(videoPath)
}
