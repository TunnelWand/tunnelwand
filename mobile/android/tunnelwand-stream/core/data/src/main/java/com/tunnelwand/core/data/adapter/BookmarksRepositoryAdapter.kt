package com.tunnelwand.core.data.adapter

import com.tunnelwand.core.database.dao.BookmarkDao
import com.tunnelwand.core.database.entity.BookmarkEntity
import com.tunnelwand.core.domain.port.BookmarksRepository
import com.tunnelwand.core.model.Bookmark
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.datetime.Instant

@Singleton
class BookmarksRepositoryAdapter @Inject constructor(
    private val bookmarkDao: BookmarkDao,
) : BookmarksRepository {

    override fun observeAllBookmarks(): Flow<List<Bookmark>> =
        bookmarkDao.getAllBookmarks().map { rows -> rows.map { it.toModel() } }

    override fun observeBookmarksForVideo(videoPath: String): Flow<List<Bookmark>> =
        bookmarkDao.getBookmarksForVideo(videoPath).map { rows -> rows.map { it.toModel() } }

    override suspend fun addBookmark(videoPath: String, timestamp: Long, label: String) {
        // Stable id per (video, timestamp) so re-bookmarking the same moment is a no-op.
        val id = "${videoPath.hashCode().toUInt()}-$timestamp"
        bookmarkDao.insert(
            BookmarkEntity(
                id = id,
                videoPath = videoPath,
                timestamp = timestamp,
                label = label.ifBlank { "Bookmark" },
            ),
        )
    }

    override suspend fun deleteBookmark(id: String) {
        bookmarkDao.deleteById(id)
    }

    private fun BookmarkEntity.toModel(): Bookmark = Bookmark(
        id = id,
        videoPath = videoPath,
        timestamp = timestamp,
        label = label,
        createdAt = Instant.fromEpochMilliseconds(createdAt),
    )
}
