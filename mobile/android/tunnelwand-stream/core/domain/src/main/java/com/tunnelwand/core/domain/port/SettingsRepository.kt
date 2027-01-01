package com.tunnelwand.core.domain.port

import kotlinx.coroutines.flow.Flow

interface SettingsRepository {

    val hasCompletedOnboarding: Flow<Boolean>
    val activeServerId: Flow<String?>
    val theme: Flow<String>
    val playbackSpeed: Flow<Float>
    val autoPlayNext: Flow<Boolean>
    val subtitleLanguage: Flow<String>
    val downloadQuality: Flow<String>
    val sleepTimerDuration: Flow<Long>
    val language: Flow<String>
    val simultaneousDownloads: Flow<Int>
    /** User-chosen device name; null means fall back to the hardware default. */
    val deviceName: Flow<String?>
    val downloadLocationUri: Flow<String?>
    val pushNotifications: Flow<Boolean>
    val notificationSound: Flow<Boolean>
    val equalizerEnabled: Flow<Boolean>
    val equalizerPreset: Flow<String>
    /** Hand-set band gains (dB), used when the preset is not a named one. */
    val equalizerBands: Flow<Map<String, Float>>
    val equalizerBassBoost: Flow<Float>
    val equalizerVirtualizer: Flow<Float>

    suspend fun setOnboardingCompleted(completed: Boolean)
    suspend fun setActiveServerId(serverId: String?)
    suspend fun setTheme(theme: String)
    suspend fun setPlaybackSpeed(speed: Float)
    suspend fun setAutoPlayNext(enabled: Boolean)
    suspend fun setSubtitleLanguage(language: String)
    suspend fun setDownloadQuality(quality: String)
    suspend fun setSleepTimerDuration(durationMinutes: Long)
    suspend fun setLanguage(language: String)
    suspend fun setSimultaneousDownloads(count: Int)
    suspend fun setDeviceName(name: String?)
    suspend fun setDownloadLocationUri(uri: String?)
    suspend fun setPushNotifications(enabled: Boolean)
    suspend fun setNotificationSound(enabled: Boolean)
    suspend fun setEqualizerEnabled(enabled: Boolean)
    suspend fun setEqualizerPreset(preset: String)
    suspend fun setEqualizerBands(bands: Map<String, Float>)
    suspend fun setEqualizerBassBoost(strength: Float)
    suspend fun setEqualizerVirtualizer(strength: Float)
    suspend fun clearAll()
}
