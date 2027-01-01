package com.tunnelwand.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.ui.graphics.vector.ImageVector
import com.tunnelwand.core.common.FeatureFlags

enum class TopLevelDestination(
    val route: Any,
    val icon: ImageVector,
    val selectedIcon: ImageVector,
    val label: String,
) {
    HOME(
        route = HomeRoute,
        icon = Icons.Outlined.Home,
        selectedIcon = Icons.Filled.Home,
        label = "Home",
    ),
    SAVED(
        route = DownloadsRoute,
        icon = Icons.Outlined.Download,
        selectedIcon = Icons.Filled.Download,
        label = "Saved",
    ),
    MESSAGES(
        route = ChatListRoute,
        icon = Icons.AutoMirrored.Outlined.Chat,
        selectedIcon = Icons.AutoMirrored.Filled.Chat,
        label = "Messages",
    ),
    SETTINGS(
        route = SettingsRoute,
        icon = Icons.Outlined.Tune,
        selectedIcon = Icons.Filled.Tune,
        label = "Settings",
    );

    companion object {
        /** The tabs in the bottom bar. Messages waits for [FeatureFlags.CHAT_ENABLED]. */
        val visible: List<TopLevelDestination>
            get() = entries.filter { it != MESSAGES || FeatureFlags.CHAT_ENABLED }
    }
}
