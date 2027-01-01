package com.tunnelwand.core.domain.port

import com.tunnelwand.core.common.Result
import com.tunnelwand.core.model.SavedProgress
import com.tunnelwand.core.model.Video
import com.tunnelwand.core.model.WatchHistoryItem
import kotlinx.coroutines.flow.Flow

interface VideoRepository {

    suspend fun getVideoInfo(videoId: String): Result<Video>

    suspend fun getVideoList(): Result<List<Video>>

    suspend fun getFavorites(): Result<List<Video>>

    suspend fun isFavorite(videoPath: String): Result<Boolean>

    suspend fun setFavorite(videoPath: String, isFavorite: Boolean): Result<Boolean>

    fun getWatchHistory(): Flow<List<WatchHistoryItem>>

    fun getContinueWatching(): Flow<List<WatchHistoryItem>>

    suspend fun deleteWatchHistoryEntry(historyId: String): Result<Unit>

    /** Saved progress on the desktop; null if unreachable or it has none. */
    suspend fun getServerProgress(videoPath: String): SavedProgress?

    /** Saved progress on this phone; null if never played here. */
    suspend fun getLocalProgress(videoPath: String): SavedProgress?

    suspend fun updatePlaybackProgress(videoPath: String, position: Long, duration: Long, isCompleted: Boolean = false)

    suspend fun getStreamUrl(videoPath: String): String
}
