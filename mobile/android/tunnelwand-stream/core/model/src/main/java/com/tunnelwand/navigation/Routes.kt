package com.tunnelwand.navigation

import kotlinx.serialization.Serializable

// ── Onboarding ──────────────────────────────────────────────────────────────

@Serializable data object OnboardingGraph

@Serializable data object WelcomeRoute
@Serializable data object PermissionsRoute
@Serializable data object QRScannerRoute
@Serializable data object ManualIPRoute
@Serializable data object PrivacyTermsRoute

// ── Auth ────────────────────────────────────────────────────────────────────

@Serializable data object AuthGraph

@Serializable data object SignInRoute
@Serializable data object CreateAccountRoute
@Serializable data object ForgotPasswordRoute

// ── Connection ──────────────────────────────────────────────────────────────

@Serializable data object ConnectionGraph

@Serializable data object ConnectHubRoute
@Serializable data object ConnectionQrScannerRoute
@Serializable data object ServerManagementRoute
@Serializable data object ConnectionErrorRoute

// ── Main screens ────────────────────────────────────────────────────────────

@Serializable data object HomeRoute

// Bottom-nav hub for features that don't warrant their own tab (Downloads,
// Clips, Chat, Notifications) — keeps them one tap away from every screen,
// not just discoverable via Home shortcuts/icons or a Settings row.

@Serializable data object RecentlyPlayedRoute

@Serializable data object FavoritesRoute

@Serializable data class FileBrowserRoute(
    val path: String? = null,
    /**
     * Non-null when this screen was opened from Watch Together to pick a
     * video for session [pickForSessionId], rather than to browse for local
     * playback. Tapping a video then opens it bound to that session (via
     * `PlayerRoute.watchTogetherSessionId`) so the player's existing
     * repoint-on-open flow attaches it, instead of playing it back solo.
     */
    val pickForSessionId: String? = null,
    /** Set by a Home tile: "videos", "audio" or "folders". */
    val filter: String? = null,
)

@Serializable data object SearchRoute

@Serializable data class PlayerRoute(
    val videoPath: String,
    val startPositionMs: Long = 0L,
    val watchTogetherSessionId: String? = null,
)

@Serializable data class AudioPlayerRoute(val path: String)

@Serializable data class VideoInfoRoute(val videoPath: String)

@Serializable data class SubtitlesRoute(val videoPath: String)

@Serializable data object PlaybackSettingsRoute

@Serializable data class ChaptersRoute(val videoPath: String)

@Serializable data object PlaylistQueueRoute

@Serializable data object EqualizerRoute

@Serializable data object SleepTimerRoute

@Serializable data object BookmarksRoute

@Serializable data object ClipsListRoute

@Serializable data class ShareRoute(val videoPath: String)

@Serializable data object SettingsRoute

@Serializable data object StorageRoute

@Serializable data object DownloadsRoute

@Serializable data object WatchTogetherLobbyRoute

@Serializable data class WatchTogetherActiveRoute(val sessionId: String)

@Serializable data object ChatListRoute

@Serializable data class ChatConversationRoute(val chatId: String)

@Serializable data object NotificationsRoute

@Serializable data object AuditLogGraph
@Serializable data object AuditLogRoute


@Serializable data object AboutRoute
@Serializable data object FeedbackRoute

@Serializable data object UserProfileRoute

@Serializable data object RemoteControlRoute
@Serializable data object ScreencastRoute

// ── TunnelWand Files (document scanner) ────────────────────────────────────

@Serializable data object DocumentLibraryRoute
@Serializable data object ScanRoute
