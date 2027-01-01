package com.tunnelwand.core.data.download

import com.tunnelwand.core.database.dao.DownloadDao
import com.tunnelwand.core.database.entity.DownloadEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

internal class FakeDownloadDao(vararg initial: DownloadEntity) : DownloadDao {
    val rows = initial.associateBy { it.id }.toMutableMap()

    override fun getAllDownloads(): Flow<List<DownloadEntity>> = flowOf(rows.values.toList())
    override suspend fun updateStatus(id: String, status: String) {
        rows[id]?.let { rows[id] = it.copy(status = status) }
    }
    override suspend fun deleteById(id: String) {
        rows.remove(id)
    }

    override fun getDownloadsByStatus(status: String): Flow<List<DownloadEntity>> = error("unused")
    override suspend fun getDownloadById(id: String): DownloadEntity? = rows[id]
    override fun observeDownloadById(id: String): Flow<DownloadEntity?> = error("unused")
    override suspend fun insert(download: DownloadEntity) = error("unused")
    override suspend fun update(download: DownloadEntity) = error("unused")
    override suspend fun updateProgress(id: String, progress: Float, downloadedSize: Long) = error("unused")
    override suspend fun clearCompleted() = error("unused")
    override suspend fun clearAll() = error("unused")
}
