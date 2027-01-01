package com.tunnelwand.core.datastore

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.emptyPreferences
import java.io.IOException
import kotlinx.coroutines.flow.catch
import timber.log.Timber
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PreferencesManager @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {

    // An unreadable or unwritable preferences file means defaults and lost
    // writes, not a crash in whichever screen happened to touch it.
    private val preferences: Flow<Preferences> = dataStore.data.catch { e ->
        if (e !is IOException) throw e
        Timber.w(e, "Could not read preferences")
        emit(emptyPreferences())
    }

    private suspend fun edit(transform: (MutablePreferences) -> Unit) {
        try {
            dataStore.edit { transform(it) }
        } catch (e: IOException) {
            Timber.w(e, "Could not save preferences")
        }
    }
    // --- Onboarding ---

    val hasCompletedOnboarding: Flow<Boolean> = preferences.map { prefs ->
        prefs[Keys.HAS_COMPLETED_ONBOARDING] ?: false
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        edit { prefs ->
            prefs[Keys.HAS_COMPLETED_ONBOARDING] = completed
        }
    }

    // --- Active Server ---

    val activeServerId: Flow<String?> = preferences.map { prefs ->
        prefs[Keys.ACTIVE_SERVER_ID]
    }

    suspend fun setActiveServerId(serverId: String?) {
        edit { prefs ->
            if (serverId != null) {
                prefs[Keys.ACTIVE_SERVER_ID] = serverId
            } else {
                prefs.remove(Keys.ACTIVE_SERVER_ID)
            }
        }
    }

    // --- Theme ---

    val theme: Flow<String> = preferences.map { prefs ->
        prefs[Keys.THEME] ?: Theme.SYSTEM
    }

    suspend fun setTheme(theme: String) {
        edit { prefs ->
            prefs[Keys.THEME] = theme
        }
    }

    // --- Playback ---

    val playbackSpeed: Flow<Float> = preferences.map { prefs ->
        prefs[Keys.PLAYBACK_SPEED] ?: 1.0f
    }

    suspend fun setPlaybackSpeed(speed: Float) {
        edit { prefs ->
            prefs[Keys.PLAYBACK_SPEED] = speed
        }
    }

    val autoPlayNext: Flow<Boolean> = preferences.map { prefs ->
        prefs[Keys.AUTO_PLAY_NEXT] ?: true
    }

    suspend fun setAutoPlayNext(enabled: Boolean) {
        edit { prefs ->
            prefs[Keys.AUTO_PLAY_NEXT] = enabled
        }
    }

    // --- Subtitles ---

    val subtitleLanguage: Flow<String> = preferences.map { prefs ->
        prefs[Keys.SUBTITLE_LANGUAGE] ?: "en"
    }

    suspend fun setSubtitleLanguage(language: String) {
        edit { prefs ->
            prefs[Keys.SUBTITLE_LANGUAGE] = language
        }
    }

    // --- Downloads ---

    val downloadQuality: Flow<String> = preferences.map { prefs ->
        prefs[Keys.DOWNLOAD_QUALITY] ?: "ORIGINAL"
    }

    suspend fun setDownloadQuality(quality: String) {
        edit { prefs ->
            prefs[Keys.DOWNLOAD_QUALITY] = quality
        }
    }

    // --- Sleep Timer ---

    val sleepTimerDuration: Flow<Long> = preferences.map { prefs ->
        prefs[Keys.SLEEP_TIMER_DURATION] ?: 0L
    }

    suspend fun setSleepTimerDuration(durationMinutes: Long) {
        edit { prefs ->
            prefs[Keys.SLEEP_TIMER_DURATION] = durationMinutes
        }
    }

    // --- Language ---

    val language: Flow<String> = preferences.map { prefs ->
        prefs[Keys.LANGUAGE] ?: "en"
    }

    suspend fun setLanguage(language: String) {
        edit { prefs -> prefs[Keys.LANGUAGE] = language }
    }

    // --- Downloads: concurrency ---

    val simultaneousDownloads: Flow<Int> = preferences.map { prefs ->
        prefs[Keys.SIMULTANEOUS_DOWNLOADS] ?: 3
    }

    suspend fun setSimultaneousDownloads(count: Int) {
        edit { prefs -> prefs[Keys.SIMULTANEOUS_DOWNLOADS] = count }
    }

    // --- Identity: user-chosen device name (null = use the device default) ---

    val deviceName: Flow<String?> = preferences.map { prefs ->
        prefs[Keys.DEVICE_NAME]?.takeIf { it.isNotBlank() }
    }

    suspend fun setDeviceName(name: String?) {
        edit { prefs ->
            val trimmed = name?.trim()
            if (trimmed.isNullOrBlank()) {
                prefs.remove(Keys.DEVICE_NAME)
            } else {
                prefs[Keys.DEVICE_NAME] = trimmed
            }
        }
    }

    // --- Downloads: location (SAF tree URI; null = app default) ---

    val downloadLocationUri: Flow<String?> = preferences.map { prefs ->
        prefs[Keys.DOWNLOAD_LOCATION_URI]
    }

    suspend fun setDownloadLocationUri(uri: String?) {
        edit { prefs ->
            if (uri != null) {
                prefs[Keys.DOWNLOAD_LOCATION_URI] = uri
            } else {
                prefs.remove(Keys.DOWNLOAD_LOCATION_URI)
            }
        }
    }

    // --- Equalizer ---

    val equalizerEnabled: Flow<Boolean> = preferences.map { prefs ->
        prefs[Keys.EQUALIZER_ENABLED] ?: false
    }

    suspend fun setEqualizerEnabled(enabled: Boolean) {
        edit { prefs -> prefs[Keys.EQUALIZER_ENABLED] = enabled }
    }

    val equalizerPreset: Flow<String> = preferences.map { prefs ->
        prefs[Keys.EQUALIZER_PRESET] ?: "Flat"
    }

    suspend fun setEqualizerPreset(preset: String) {
        edit { prefs -> prefs[Keys.EQUALIZER_PRESET] = preset }
    }

    /** Stored as `60Hz=3.0;230Hz=0.0`; unreadable entries are skipped. */
    val equalizerBands: Flow<Map<String, Float>> = preferences.map { prefs ->
        prefs[Keys.EQUALIZER_BANDS].orEmpty()
            .split(';')
            .mapNotNull { entry ->
                val gain = entry.substringAfter('=', "").toFloatOrNull() ?: return@mapNotNull null
                entry.substringBefore('=') to gain
            }
            .toMap()
    }

    suspend fun setEqualizerBands(bands: Map<String, Float>) {
        edit { prefs ->
            prefs[Keys.EQUALIZER_BANDS] = bands.entries.joinToString(";") { "${it.key}=${it.value}" }
        }
    }

    val equalizerBassBoost: Flow<Float> = preferences.map { it[Keys.EQUALIZER_BASS_BOOST] ?: 0f }

    suspend fun setEqualizerBassBoost(strength: Float) {
        edit { prefs -> prefs[Keys.EQUALIZER_BASS_BOOST] = strength }
    }

    val equalizerVirtualizer: Flow<Float> = preferences.map { it[Keys.EQUALIZER_VIRTUALIZER] ?: 0f }

    suspend fun setEqualizerVirtualizer(strength: Float) {
        edit { prefs -> prefs[Keys.EQUALIZER_VIRTUALIZER] = strength }
    }

    // --- Notifications ---

    val pushNotifications: Flow<Boolean> = preferences.map { prefs ->
        prefs[Keys.PUSH_NOTIFICATIONS] ?: true
    }

    suspend fun setPushNotifications(enabled: Boolean) {
        edit { prefs -> prefs[Keys.PUSH_NOTIFICATIONS] = enabled }
    }

    val notificationSound: Flow<Boolean> = preferences.map { prefs ->
        prefs[Keys.NOTIFICATION_SOUND] ?: true
    }

    suspend fun setNotificationSound(enabled: Boolean) {
        edit { prefs -> prefs[Keys.NOTIFICATION_SOUND] = enabled }
    }

    // --- Clear All ---

    suspend fun clearAll() {
        edit { it.clear() }
    }

    private object Keys {
        val HAS_COMPLETED_ONBOARDING = booleanPreferencesKey("has_completed_onboarding")
        val ACTIVE_SERVER_ID = stringPreferencesKey("active_server_id")
        val THEME = stringPreferencesKey("theme")
        val PLAYBACK_SPEED = floatPreferencesKey("playback_speed")
        val AUTO_PLAY_NEXT = booleanPreferencesKey("auto_play_next")
        val SUBTITLE_LANGUAGE = stringPreferencesKey("subtitle_language")
        val DOWNLOAD_QUALITY = stringPreferencesKey("download_quality")
        val SLEEP_TIMER_DURATION = longPreferencesKey("sleep_timer_duration")
        val LANGUAGE = stringPreferencesKey("language")
        val SIMULTANEOUS_DOWNLOADS = intPreferencesKey("simultaneous_downloads")
        val DOWNLOAD_LOCATION_URI = stringPreferencesKey("download_location_uri")
        val DEVICE_NAME = stringPreferencesKey("device_name")
        val EQUALIZER_ENABLED = booleanPreferencesKey("equalizer_enabled")
        val EQUALIZER_PRESET = stringPreferencesKey("equalizer_preset")
        val EQUALIZER_BANDS = stringPreferencesKey("equalizer_bands")
        val EQUALIZER_BASS_BOOST = floatPreferencesKey("equalizer_bass_boost")
        val EQUALIZER_VIRTUALIZER = floatPreferencesKey("equalizer_virtualizer")
        val PUSH_NOTIFICATIONS = booleanPreferencesKey("push_notifications")
        val NOTIFICATION_SOUND = booleanPreferencesKey("notification_sound")
    }

    object Theme {
        const val DARK = "dark"
        const val LIGHT = "light"
        const val SYSTEM = "system"
    }
}
