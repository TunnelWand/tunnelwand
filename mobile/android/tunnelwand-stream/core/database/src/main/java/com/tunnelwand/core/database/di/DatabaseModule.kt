package com.tunnelwand.core.database.di

import android.content.Context
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.tunnelwand.core.database.TunnelWandDatabase
import com.tunnelwand.core.database.dao.BookmarkDao
import com.tunnelwand.core.database.dao.ClipDao
import com.tunnelwand.core.database.dao.DownloadDao
import com.tunnelwand.core.database.dao.PlaylistDao
import com.tunnelwand.core.database.dao.SearchHistoryDao
import com.tunnelwand.core.database.dao.ServerDao
import com.tunnelwand.core.database.dao.WatchHistoryDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): TunnelWandDatabase {
        return Room.databaseBuilder(
            context,
            TunnelWandDatabase::class.java,
            "tunnelwand.db",
        )
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
            .fallbackToDestructiveMigration()
            .build()
    }

    @Provides
    fun provideServerDao(database: TunnelWandDatabase): ServerDao = database.serverDao()

    @Provides
    fun provideWatchHistoryDao(database: TunnelWandDatabase): WatchHistoryDao = database.watchHistoryDao()

    @Provides
    fun provideBookmarkDao(database: TunnelWandDatabase): BookmarkDao = database.bookmarkDao()

    @Provides
    fun provideDownloadDao(database: TunnelWandDatabase): DownloadDao = database.downloadDao()

    @Provides
    fun providePlaylistDao(database: TunnelWandDatabase): PlaylistDao = database.playlistDao()

    @Provides
    fun provideClipDao(database: TunnelWandDatabase): ClipDao = database.clipDao()

    @Provides
    fun provideSearchHistoryDao(database: TunnelWandDatabase): SearchHistoryDao = database.searchHistoryDao()

    private val MIGRATION_1_2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE servers ADD COLUMN refresh_token TEXT")
        }
    }

    /**
     * Adds the pinned TLS certificate fingerprint. Existing rows get NULL,
     * which the repository reads as "paired before TLS, needs re-pairing" —
     * see [com.tunnelwand.core.database.entity.ServerEntity.certSha256].
     */
    private val MIGRATION_2_3 = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE servers ADD COLUMN cert_sha256 TEXT")
        }
    }
}
