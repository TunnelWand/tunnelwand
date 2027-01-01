package com.tunnelwand.core.domain.port

import com.tunnelwand.core.model.Bookmark
import kotlinx.coroutines.flow.Flow

/** Persistent video bookmarks (Room-backed). */
interface BookmarksRepository {

    fun observeAllBookmarks(): Flow<List<Bookmark>>

    fun observeBookmarksForVideo(videoPath: String): Flow<List<Bookmark>>

    /** Add a bookmark at [timestamp] (ms). De-duplicates identical timestamps per video. */
    suspend fun addBookmark(videoPath: String, timestamp: Long, label: String)

    suspend fun deleteBookmark(id: String)
}
