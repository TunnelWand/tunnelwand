package com.tunnelwand.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.tunnelwand.core.database.entity.WatchHistoryEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface WatchHistoryDao {

    @Query("SELECT * FROM watch_history ORDER BY last_watched DESC")
    fun getAllHistory(): Flow<List<WatchHistoryEntity>>

    @Query("SELECT * FROM watch_history ORDER BY last_watched DESC LIMIT :limit")
    fun getRecentHistory(limit: Int = 20): Flow<List<WatchHistoryEntity>>

    @Query("SELECT * FROM watch_history WHERE is_completed = 0 AND position > 0 ORDER BY last_watched DESC")
    fun getContinueWatching(): Flow<List<WatchHistoryEntity>>

    @Query("SELECT * FROM watch_history WHERE video_path = :videoPath LIMIT 1")
    suspend fun getByVideoPath(videoPath: String): WatchHistoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: WatchHistoryEntity)

    @Query(
        """
        UPDATE watch_history
        SET position = :position, duration = :duration, last_watched = :timestamp, is_completed = :isCompleted
        WHERE video_path = :videoPath
        """
    )
    suspend fun updateProgress(
        videoPath: String,
        position: Long,
        duration: Long,
        isCompleted: Boolean = false,
        timestamp: Long = System.currentTimeMillis(),
    )

    @Query("DELETE FROM watch_history WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM watch_history")
    suspend fun clearAll()
}
