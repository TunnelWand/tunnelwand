package com.tunnelwand.feature.home.navigation

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import com.tunnelwand.feature.home.presentation.FavoritesScreen
import com.tunnelwand.feature.home.presentation.HomeScreen
import com.tunnelwand.feature.home.presentation.RecentlyPlayedScreen
import com.tunnelwand.feature.home.presentation.UserProfileScreen
import com.tunnelwand.navigation.ConnectionGraph
import com.tunnelwand.navigation.FavoritesRoute
import com.tunnelwand.navigation.FileBrowserRoute
import com.tunnelwand.navigation.HomeRoute
import com.tunnelwand.navigation.PlayerRoute
import com.tunnelwand.navigation.RecentlyPlayedRoute
import com.tunnelwand.navigation.SearchRoute
import com.tunnelwand.navigation.SignInRoute
import com.tunnelwand.navigation.UserProfileRoute

fun NavGraphBuilder.homeGraph(navController: NavHostController) {
    composable<HomeRoute> {
        HomeScreen(
            onNavigateToVideos = { navController.navigate(FileBrowserRoute(filter = "videos")) },
            onNavigateToMusic = { navController.navigate(FileBrowserRoute(filter = "audio")) },
            onNavigateToFolders = { navController.navigate(FileBrowserRoute(filter = "folders")) },
            onNavigateToSearch = { navController.navigate(SearchRoute) },
            onNavigateToRecentlyPlayed = { navController.navigate(RecentlyPlayedRoute) },
            onNavigateToFavorites = { navController.navigate(FavoritesRoute) },
            onNavigateToPlayer = { path, startPositionMs ->
                navController.navigate(PlayerRoute(path, startPositionMs))
            },
            onNavigateToConnect = {
                navController.navigate(ConnectionGraph) { launchSingleTop = true }
            },
        )
    }
    composable<RecentlyPlayedRoute> {
        RecentlyPlayedScreen(
            onBack = { navController.popBackStack() },
            onItemClick = { path, startPositionMs ->
                navController.navigate(PlayerRoute(path, startPositionMs))
            },
        )
    }
    composable<FavoritesRoute> {
        FavoritesScreen(
            onBack = { navController.popBackStack() },
            onItemClick = { path -> navController.navigate(PlayerRoute(path)) },
        )
    }
    composable<UserProfileRoute> {
        UserProfileScreen(
            onBack = { navController.popBackStack() },
            onSignIn = { navController.navigate(SignInRoute) },
        )
    }
}
