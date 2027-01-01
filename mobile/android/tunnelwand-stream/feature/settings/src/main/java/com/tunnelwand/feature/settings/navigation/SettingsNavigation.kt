package com.tunnelwand.feature.settings.navigation

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import com.tunnelwand.feature.settings.AboutScreen
import com.tunnelwand.feature.settings.FeedbackScreen
import com.tunnelwand.feature.settings.SettingsScreen
import com.tunnelwand.feature.settings.StorageScreen
import com.tunnelwand.navigation.AboutRoute
import com.tunnelwand.navigation.AuditLogRoute
import com.tunnelwand.navigation.ClipsListRoute
import com.tunnelwand.navigation.FeedbackRoute
import com.tunnelwand.navigation.NotificationsRoute
import com.tunnelwand.navigation.ServerManagementRoute
import com.tunnelwand.navigation.SettingsRoute
import com.tunnelwand.navigation.StorageRoute
import com.tunnelwand.navigation.UserProfileRoute
import com.tunnelwand.navigation.WatchTogetherLobbyRoute

fun NavGraphBuilder.settingsGraph(navController: NavHostController) {
    composable<SettingsRoute> {
        SettingsScreen(
            onNavigateToStorage = { navController.navigate(StorageRoute) },
            onNavigateToClips = { navController.navigate(ClipsListRoute) },
            onNavigateToProfile = { navController.navigate(UserProfileRoute) },
            onNavigateToAuditLog = { navController.navigate(AuditLogRoute) },
            onNavigateToAbout = { navController.navigate(AboutRoute) },
            onNavigateToFeedback = { navController.navigate(FeedbackRoute) },
            onBack = { navController.popBackStack() },
            onNavigateToServers = { navController.navigate(ServerManagementRoute) },
            onNavigateToWatchTogether = { navController.navigate(WatchTogetherLobbyRoute) },
            onNavigateToNotifications = { navController.navigate(NotificationsRoute) },
        )
    }
    composable<StorageRoute> {
        StorageScreen(onBack = { navController.popBackStack() })
    }
    composable<AboutRoute> {
        AboutScreen(onBack = { navController.popBackStack() })
    }
    composable<FeedbackRoute> {
        FeedbackScreen(onBack = { navController.popBackStack() })
    }
}
