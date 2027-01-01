package com.tunnelwand.feature.notifications.navigation

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import com.tunnelwand.feature.notifications.NotificationsScreen
import com.tunnelwand.navigation.NotificationsRoute

fun NavGraphBuilder.notificationsGraph(navController: NavHostController) {
    composable<NotificationsRoute> {
        NotificationsScreen(onBack = { navController.popBackStack() })
    }
}
