package com.tunnelwand.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "watch_history")
data class WatchHistoryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    @ColumnInfo(name = "video_path")
    val videoPath: String,
    @ColumnInfo(name = "video_name")
    val videoName: String = "",
    val position: Long = 0L,
    val duration: Long = 0L,
    @ColumnInfo(name = "last_watched")
    val lastWatched: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "is_completed")
    val isCompleted: Boolean = false,
    @ColumnInfo(name = "server_id")
    val serverId: String = "",
)
