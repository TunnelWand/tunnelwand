package com.tunnelwand.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import com.tunnelwand.core.database.dao.BookmarkDao
import com.tunnelwand.core.database.dao.ClipDao
import com.tunnelwand.core.database.dao.DownloadDao
import com.tunnelwand.core.database.dao.PlaylistDao
import com.tunnelwand.core.database.dao.SearchHistoryDao
import com.tunnelwand.core.database.dao.ServerDao
import com.tunnelwand.core.database.dao.WatchHistoryDao
import com.tunnelwand.core.database.entity.BookmarkEntity
import com.tunnelwand.core.database.entity.ClipEntity
import com.tunnelwand.core.database.entity.DownloadEntity
import com.tunnelwand.core.database.entity.PlaylistEntity
import com.tunnelwand.core.database.entity.PlaylistVideoEntity
import com.tunnelwand.core.database.entity.SearchHistoryEntity
import com.tunnelwand.core.database.entity.ServerEntity
import com.tunnelwand.core.database.entity.WatchHistoryEntity

@Database(
    entities = [
        ServerEntity::class,
        WatchHistoryEntity::class,
        BookmarkEntity::class,
        DownloadEntity::class,
        PlaylistEntity::class,
        PlaylistVideoEntity::class,
        ClipEntity::class,
        SearchHistoryEntity::class,
    ],
    version = 3,
    exportSchema = true,
)
abstract class TunnelWandDatabase : RoomDatabase() {
    abstract fun serverDao(): ServerDao
    abstract fun watchHistoryDao(): WatchHistoryDao
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun downloadDao(): DownloadDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun clipDao(): ClipDao
    abstract fun searchHistoryDao(): SearchHistoryDao
}
