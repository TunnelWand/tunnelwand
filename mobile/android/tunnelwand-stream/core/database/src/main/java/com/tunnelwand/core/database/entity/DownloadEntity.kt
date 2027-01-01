package com.tunnelwand.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "downloads")
data class DownloadEntity(
    @PrimaryKey
    val id: String,
    @ColumnInfo(name = "video_path")
    val videoPath: String,
    @ColumnInfo(name = "file_name")
    val fileName: String,
    val progress: Float = 0f,
    val status: String = "PENDING",
    @ColumnInfo(name = "total_size")
    val totalSize: Long = 0L,
    @ColumnInfo(name = "downloaded_size")
    val downloadedSize: Long = 0L,
    @ColumnInfo(name = "created_at")
    val createdAt: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "local_path")
    val localPath: String = "",
    @ColumnInfo(name = "server_id")
    val serverId: String = "",
)
