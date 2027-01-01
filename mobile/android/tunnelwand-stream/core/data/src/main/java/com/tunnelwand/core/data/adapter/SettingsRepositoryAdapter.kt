package com.tunnelwand.core.data.adapter

import com.tunnelwand.core.datastore.PreferencesManager
import com.tunnelwand.core.domain.port.SettingsRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow

@Singleton
class SettingsRepositoryAdapter @Inject constructor(
    private val preferencesManager: PreferencesManager,
) : SettingsRepository {

    override val hasCompletedOnboarding: Flow<Boolean> = preferencesManager.hasCompletedOnboarding
    override val activeServerId: Flow<String?> = preferencesManager.activeServerId
    override val theme: Flow<String> = preferencesManager.theme
    override val playbackSpeed: Flow<Float> = preferencesManager.playbackSpeed
    override val autoPlayNext: Flow<Boolean> = preferencesManager.autoPlayNext
    override val subtitleLanguage: Flow<String> = preferencesManager.subtitleLanguage
    override val downloadQuality: Flow<String> = preferencesManager.downloadQuality
    override val sleepTimerDuration: Flow<Long> = preferencesManager.sleepTimerDuration
    override val language: Flow<String> = preferencesManager.language
    override val simultaneousDownloads: Flow<Int> = preferencesManager.simultaneousDownloads
    override val deviceName: Flow<String?> = preferencesManager.deviceName
    override val downloadLocationUri: Flow<String?> = preferencesManager.downloadLocationUri
    override val pushNotifications: Flow<Boolean> = preferencesManager.pushNotifications
    override val notificationSound: Flow<Boolean> = preferencesManager.notificationSound
    override val equalizerEnabled: Flow<Boolean> = preferencesManager.equalizerEnabled
    override val equalizerPreset: Flow<String> = preferencesManager.equalizerPreset
    override val equalizerBands: Flow<Map<String, Float>> = preferencesManager.equalizerBands
    override val equalizerBassBoost: Flow<Float> = preferencesManager.equalizerBassBoost
    override val equalizerVirtualizer: Flow<Float> = preferencesManager.equalizerVirtualizer

    override suspend fun setOnboardingCompleted(completed: Boolean) {
        preferencesManager.setOnboardingCompleted(completed)
    }

    override suspend fun setActiveServerId(serverId: String?) {
        preferencesManager.setActiveServerId(serverId)
    }

    override suspend fun setTheme(theme: String) {
        preferencesManager.setTheme(theme)
    }

    override suspend fun setPlaybackSpeed(speed: Float) {
        preferencesManager.setPlaybackSpeed(speed)
    }

    override suspend fun setAutoPlayNext(enabled: Boolean) {
        preferencesManager.setAutoPlayNext(enabled)
    }

    override suspend fun setSubtitleLanguage(language: String) {
        preferencesManager.setSubtitleLanguage(language)
    }

    override suspend fun setDownloadQuality(quality: String) {
        preferencesManager.setDownloadQuality(quality)
    }

    override suspend fun setSleepTimerDuration(durationMinutes: Long) {
        preferencesManager.setSleepTimerDuration(durationMinutes)
    }

    override suspend fun setLanguage(language: String) {
        preferencesManager.setLanguage(language)
    }

    override suspend fun setSimultaneousDownloads(count: Int) {
        preferencesManager.setSimultaneousDownloads(count)
    }

    override suspend fun setDeviceName(name: String?) {
        preferencesManager.setDeviceName(name)
    }

    override suspend fun setDownloadLocationUri(uri: String?) {
        preferencesManager.setDownloadLocationUri(uri)
    }

    override suspend fun setPushNotifications(enabled: Boolean) {
        preferencesManager.setPushNotifications(enabled)
    }

    override suspend fun setNotificationSound(enabled: Boolean) {
        preferencesManager.setNotificationSound(enabled)
    }

    override suspend fun setEqualizerEnabled(enabled: Boolean) {
        preferencesManager.setEqualizerEnabled(enabled)
    }

    override suspend fun setEqualizerPreset(preset: String) {
        preferencesManager.setEqualizerPreset(preset)
    }

    override suspend fun setEqualizerBands(bands: Map<String, Float>) {
        preferencesManager.setEqualizerBands(bands)
    }

    override suspend fun setEqualizerBassBoost(strength: Float) {
        preferencesManager.setEqualizerBassBoost(strength)
    }

    override suspend fun setEqualizerVirtualizer(strength: Float) {
        preferencesManager.setEqualizerVirtualizer(strength)
    }

    override suspend fun clearAll() {
        preferencesManager.clearAll()
    }
}
