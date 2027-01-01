package com.tunnelwand.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.tunnelwand.core.database.entity.ClipEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ClipDao {

    @Query("SELECT * FROM clips ORDER BY created_at DESC")
    fun getAllClips(): Flow<List<ClipEntity>>

    @Query("SELECT * FROM clips WHERE source_path = :sourcePath ORDER BY created_at DESC")
    fun getClipsForVideo(sourcePath: String): Flow<List<ClipEntity>>

    @Query("SELECT * FROM clips WHERE id = :id")
    suspend fun getClipById(id: String): ClipEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(clip: ClipEntity)

    @Update
    suspend fun update(clip: ClipEntity)

    @Query("UPDATE clips SET status = :status WHERE id = :id")
    suspend fun updateStatus(id: String, status: String)

    @Query("UPDATE clips SET output_path = :outputPath, status = 'COMPLETED' WHERE id = :id")
    suspend fun markCompleted(id: String, outputPath: String)

    @Query("DELETE FROM clips WHERE id = :id")
    suspend fun deleteById(id: String)
}
