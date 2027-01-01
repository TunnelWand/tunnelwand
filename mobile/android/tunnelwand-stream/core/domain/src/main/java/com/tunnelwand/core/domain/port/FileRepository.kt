package com.tunnelwand.core.domain.port

import com.tunnelwand.core.common.Result
import com.tunnelwand.core.model.FileEntry
import kotlinx.coroutines.flow.Flow

interface FileRepository {

    suspend fun browseFolder(path: String = ""): Result<List<FileEntry>>

    /**
     * The desktop's indexed media library (`GET /api/v1/videos`): every file
     * the desktop has ever scanned or streamed at least one playback-progress
     * update for, carrying a real thumbnail and duration where known — unlike
     * [browseFolder], which is a live, un-indexed filesystem walk. Enriched
     * with resume position from watch history before returning.
     */
    suspend fun listLibraryVideos(): Result<List<FileEntry>>

    suspend fun searchVideos(query: String): Result<List<FileEntry>>

    suspend fun saveSearchQuery(query: String)

    fun getRecentSearches(): Flow<List<String>>

    suspend fun clearSearchHistory()
}
