package com.tunnelwand.core.database.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.tunnelwand.core.database.entity.ServerEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ServerDao {

    @Query("SELECT * FROM servers ORDER BY last_connected DESC")
    fun getAllServers(): Flow<List<ServerEntity>>

    @Query("SELECT * FROM servers WHERE id = :id")
    suspend fun getServerById(id: String): ServerEntity?

    @Query("SELECT * FROM servers WHERE id = :id")
    fun observeServerById(id: String): Flow<ServerEntity?>

    @Query("SELECT * FROM servers WHERE is_active = 1 LIMIT 1")
    suspend fun getActiveServer(): ServerEntity?

    @Query("SELECT * FROM servers WHERE is_active = 1 LIMIT 1")
    fun observeActiveServer(): Flow<ServerEntity?>

    @Query("SELECT COUNT(*) FROM servers")
    suspend fun countServers(): Int

    @Query("SELECT COUNT(*) FROM servers WHERE is_paired = 1 AND auth_token IS NOT NULL")
    suspend fun countPairedServers(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertServer(server: ServerEntity)

    @Update
    suspend fun updateServer(server: ServerEntity)

    @Delete
    suspend fun deleteServer(server: ServerEntity)

    @Query("DELETE FROM servers WHERE id = :id")
    suspend fun deleteServerById(id: String)

    @Query("UPDATE servers SET is_active = 0")
    suspend fun deactivateAllServers()

    @Query("UPDATE servers SET is_active = 1, last_connected = :timestamp WHERE id = :id")
    suspend fun setActiveServer(id: String, timestamp: Long = System.currentTimeMillis())

    @Query("UPDATE servers SET auth_token = :authToken, refresh_token = :refreshToken WHERE id = :id")
    suspend fun updateTokens(id: String, authToken: String, refreshToken: String?)

    @Query("UPDATE servers SET is_active = 0, is_paired = 0, auth_token = NULL, refresh_token = NULL WHERE id = :id")
    suspend fun clearAuthAndDeactivate(id: String)
}
