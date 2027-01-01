package com.tunnelwand.core.data.di

import com.tunnelwand.core.data.adapter.DeviceStorageAdapter
import com.tunnelwand.core.domain.port.DeviceStorage
import com.tunnelwand.core.data.adapter.PairingQrDecoderAdapter
import com.tunnelwand.core.domain.port.PairingQrDecoder
import com.tunnelwand.core.data.adapter.AccountAuthRepositoryAdapter
import com.tunnelwand.core.data.adapter.AuditLogRepositoryAdapter
import com.tunnelwand.core.data.adapter.BookmarksRepositoryAdapter
import com.tunnelwand.core.data.adapter.ChatRepositoryAdapter
import com.tunnelwand.core.data.adapter.ClipsRepositoryAdapter
import com.tunnelwand.core.data.adapter.DeviceRegistrationRepositoryAdapter
import com.tunnelwand.core.data.adapter.DocumentRepositoryAdapter
import com.tunnelwand.core.data.adapter.DownloadsRepositoryAdapter
import com.tunnelwand.core.data.adapter.FileRepositoryAdapter
import com.tunnelwand.core.data.adapter.NotificationsRepositoryAdapter
import com.tunnelwand.core.data.adapter.RecoveryRepositoryAdapter
import com.tunnelwand.core.data.adapter.ServerRepositoryAdapter
import com.tunnelwand.core.data.adapter.SettingsRepositoryAdapter
import com.tunnelwand.core.data.adapter.VideoRepositoryAdapter
import com.tunnelwand.core.data.adapter.WatchRoomRepositoryAdapter
import com.tunnelwand.core.data.auth.DesktopTokenRefresher
import com.tunnelwand.core.domain.port.AccountAuthRepository
import com.tunnelwand.core.domain.port.AuditLogRepository
import com.tunnelwand.core.domain.port.BookmarksRepository
import com.tunnelwand.core.domain.port.ChatRepository
import com.tunnelwand.core.domain.port.ClipsRepository
import com.tunnelwand.core.domain.port.DeviceRegistrationRepository
import com.tunnelwand.core.domain.port.DocumentRepository
import com.tunnelwand.core.domain.port.DownloadsRepository
import com.tunnelwand.core.domain.port.FileRepository
import com.tunnelwand.core.domain.port.NotificationsRepository
import com.tunnelwand.core.domain.port.RecoveryRepository
import com.tunnelwand.core.domain.port.ServerRepository
import com.tunnelwand.core.domain.port.SettingsRepository
import com.tunnelwand.core.domain.port.VideoRepository
import com.tunnelwand.core.domain.port.WatchRoomRepository
import com.tunnelwand.core.network.TokenRefresher
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** Binds each domain port to the adapter that implements it. */
@Module
@InstallIn(SingletonComponent::class)
abstract class DataModule {

    @Binds
    @Singleton
    abstract fun bindAccountAuthRepository(adapter: AccountAuthRepositoryAdapter): AccountAuthRepository

    @Binds
    @Singleton
    abstract fun bindAuditLogRepository(adapter: AuditLogRepositoryAdapter): AuditLogRepository

    @Binds
    @Singleton
    abstract fun bindBookmarksRepository(adapter: BookmarksRepositoryAdapter): BookmarksRepository

    @Binds
    @Singleton
    abstract fun bindChatRepository(adapter: ChatRepositoryAdapter): ChatRepository

    @Binds
    @Singleton
    abstract fun bindClipsRepository(adapter: ClipsRepositoryAdapter): ClipsRepository

    @Binds
    @Singleton
    abstract fun bindDocumentRepository(adapter: DocumentRepositoryAdapter): DocumentRepository

    @Binds
    @Singleton
    abstract fun bindDownloadsRepository(adapter: DownloadsRepositoryAdapter): DownloadsRepository

    @Binds
    @Singleton
    abstract fun bindDeviceStorage(adapter: DeviceStorageAdapter): DeviceStorage

    @Binds
    @Singleton
    abstract fun bindFileRepository(adapter: FileRepositoryAdapter): FileRepository

    @Binds
    @Singleton
    abstract fun bindNotificationsRepository(adapter: NotificationsRepositoryAdapter): NotificationsRepository

    @Binds
    @Singleton
    abstract fun bindServerRepository(adapter: ServerRepositoryAdapter): ServerRepository

    @Binds
    @Singleton
    abstract fun bindSettingsRepository(adapter: SettingsRepositoryAdapter): SettingsRepository

    @Binds
    @Singleton
    abstract fun bindVideoRepository(adapter: VideoRepositoryAdapter): VideoRepository

    @Binds
    @Singleton
    abstract fun bindRecoveryRepository(adapter: RecoveryRepositoryAdapter): RecoveryRepository

    @Binds
    @Singleton
    abstract fun bindDeviceRegistrationRepository(adapter: DeviceRegistrationRepositoryAdapter): DeviceRegistrationRepository

    @Binds
    @Singleton
    abstract fun bindWatchRoomRepository(adapter: WatchRoomRepositoryAdapter): WatchRoomRepository

    @Binds
    @Singleton
    abstract fun bindPairingQrDecoder(adapter: PairingQrDecoderAdapter): PairingQrDecoder

    @Binds
    @Singleton
    abstract fun bindTokenRefresher(refresher: DesktopTokenRefresher): TokenRefresher
}
