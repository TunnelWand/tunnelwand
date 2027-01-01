package com.tunnelwand.core.domain.usecase

import com.tunnelwand.core.common.Result
import com.tunnelwand.core.domain.port.DeviceRegistrationRepository
import com.tunnelwand.core.domain.port.DownloadsRepository
import com.tunnelwand.core.domain.port.SessionTokens
import com.tunnelwand.core.domain.port.SettingsRepository
import com.tunnelwand.core.domain.port.VideoRepository
import com.tunnelwand.core.model.DownloadEnqueueResult
import com.tunnelwand.core.model.LocalDownload
import com.tunnelwand.core.model.SavedProgress
import com.tunnelwand.core.model.Video
import com.tunnelwand.core.model.WatchHistoryItem
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf

/** Hand-written fakes: only what a use case touches does anything. */
internal class FakeVideoRepository(
    var server: SavedProgress? = null,
    var local: SavedProgress? = null,
    var streamUrl: String? = "https://desktop/api/v1/video/a.mp4",
    var serverDelayMs: Long = 0L,
) : VideoRepository {

    override suspend fun getServerProgress(videoPath: String): SavedProgress? {
        delay(serverDelayMs)
        return server
    }

    override suspend fun getLocalProgress(videoPath: String): SavedProgress? = local

    override suspend fun getStreamUrl(videoPath: String): String =
        streamUrl ?: throw IllegalStateException("No active paired desktop server")

    override suspend fun getVideoInfo(videoId: String): Result<Video> = error("unused")
    override suspend fun getVideoList(): Result<List<Video>> = error("unused")
    override suspend fun getFavorites(): Result<List<Video>> = error("unused")
    override suspend fun isFavorite(videoPath: String): Result<Boolean> = error("unused")
    override suspend fun setFavorite(videoPath: String, isFavorite: Boolean): Result<Boolean> = error("unused")
    override fun getWatchHistory(): Flow<List<WatchHistoryItem>> = error("unused")
    override fun getContinueWatching(): Flow<List<WatchHistoryItem>> = error("unused")
    override suspend fun deleteWatchHistoryEntry(historyId: String): Result<Unit> = error("unused")
    override suspend fun updatePlaybackProgress(
        videoPath: String,
        position: Long,
        duration: Long,
        isCompleted: Boolean,
    ) = error("unused")
}

internal class FakeDownloadsRepository(var localPath: String? = null) : DownloadsRepository {
    override suspend fun completedLocalPath(videoPath: String): String? = localPath
    override fun observeDownloads(): Flow<List<LocalDownload>> = emptyFlow()
    override suspend fun enqueue(videoPath: String, fileName: String): DownloadEnqueueResult = error("unused")
    override suspend fun retry(id: String) = error("unused")
    override fun cancel(id: String) = error("unused")
    override suspend fun delete(id: String): Result<Unit> = error("unused")
    override suspend fun clearAll(): Result<Unit> = error("unused")
}

internal class FakeSessionTokens(private val current: String?) : SessionTokens {
    override val token = MutableStateFlow(current)
    override val sessionExpired = MutableSharedFlow<Unit>()
    override fun getToken(): String? = current
}

internal class FakeDeviceRegistration(
    var renameResult: Result<Unit> = Result.Success(Unit),
) : DeviceRegistrationRepository {
    val renames = mutableListOf<String>()
    var refreshes = 0

    override suspend fun renameThisDevice(name: String): Result<Unit> {
        renames += name
        return renameResult
    }

    override suspend fun refreshAccessToken() {
        refreshes++
    }
}

internal class FakeSettingsRepository : SettingsRepository {
    var storedDeviceName: String? = "unset"

    override suspend fun setDeviceName(name: String?) {
        storedDeviceName = name
    }

    override val hasCompletedOnboarding: Flow<Boolean> = emptyFlow()
    override val activeServerId: Flow<String?> = emptyFlow()
    override val theme: Flow<String> = emptyFlow()
    override val playbackSpeed: Flow<Float> = emptyFlow()
    override val autoPlayNext: Flow<Boolean> = emptyFlow()
    override val subtitleLanguage: Flow<String> = emptyFlow()
    override val downloadQuality: Flow<String> = emptyFlow()
    override val sleepTimerDuration: Flow<Long> = emptyFlow()
    override val language: Flow<String> = emptyFlow()
    override val simultaneousDownloads: Flow<Int> = emptyFlow()
    override val deviceName: Flow<String?> = flowOf(null)
    override val downloadLocationUri: Flow<String?> = emptyFlow()
    override val pushNotifications: Flow<Boolean> = emptyFlow()
    override val notificationSound: Flow<Boolean> = emptyFlow()
    override val equalizerEnabled = MutableStateFlow(false)
    override val equalizerPreset = MutableStateFlow("Flat")
    override val equalizerBands = MutableStateFlow(emptyMap<String, Float>())
    override val equalizerBassBoost = MutableStateFlow(0f)
    override val equalizerVirtualizer = MutableStateFlow(0f)
    override suspend fun setEqualizerBands(bands: Map<String, Float>) = error("unused")
    override suspend fun setEqualizerBassBoost(strength: Float) = error("unused")
    override suspend fun setEqualizerVirtualizer(strength: Float) = error("unused")
    override suspend fun setOnboardingCompleted(completed: Boolean) = error("unused")
    override suspend fun setActiveServerId(serverId: String?) = error("unused")
    override suspend fun setTheme(theme: String) = error("unused")
    override suspend fun setPlaybackSpeed(speed: Float) = error("unused")
    override suspend fun setAutoPlayNext(enabled: Boolean) = error("unused")
    override suspend fun setSubtitleLanguage(language: String) = error("unused")
    override suspend fun setDownloadQuality(quality: String) = error("unused")
    override suspend fun setSleepTimerDuration(durationMinutes: Long) = error("unused")
    override suspend fun setLanguage(language: String) = error("unused")
    override suspend fun setSimultaneousDownloads(count: Int) = error("unused")
    override suspend fun setDownloadLocationUri(uri: String?) = error("unused")
    override suspend fun setPushNotifications(enabled: Boolean) = error("unused")
    override suspend fun setNotificationSound(enabled: Boolean) = error("unused")
    override suspend fun setEqualizerEnabled(enabled: Boolean) = error("unused")
    override suspend fun setEqualizerPreset(preset: String) = error("unused")
    override suspend fun clearAll() = error("unused")
}
