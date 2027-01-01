package com.tunnelwand.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.tunnelwand.core.database.entity.PlaylistEntity
import com.tunnelwand.core.database.entity.PlaylistVideoEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface PlaylistDao {

    @Query("SELECT * FROM playlists ORDER BY updated_at DESC")
    fun getAllPlaylists(): Flow<List<PlaylistEntity>>

    @Query("SELECT * FROM playlists WHERE id = :id")
    suspend fun getPlaylistById(id: String): PlaylistEntity?

    @Query("SELECT * FROM playlist_videos WHERE playlist_id = :playlistId ORDER BY position ASC")
    fun getPlaylistVideos(playlistId: String): Flow<List<PlaylistVideoEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylist(playlist: PlaylistEntity)

    @Update
    suspend fun updatePlaylist(playlist: PlaylistEntity)

    @Query("DELETE FROM playlists WHERE id = :id")
    suspend fun deletePlaylistById(id: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylistVideo(video: PlaylistVideoEntity)

    @Query("DELETE FROM playlist_videos WHERE playlist_id = :playlistId AND video_path = :videoPath")
    suspend fun removeVideoFromPlaylist(playlistId: String, videoPath: String)

    @Query("SELECT COUNT(*) FROM playlist_videos WHERE playlist_id = :playlistId")
    suspend fun getVideoCount(playlistId: String): Int

    @Query("UPDATE playlist_videos SET position = :position WHERE playlist_id = :playlistId AND video_path = :videoPath")
    suspend fun updateVideoPosition(playlistId: String, videoPath: String, position: Int)
}
