package com.tunnelwand.feature.watchtogether.navigation

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.tunnelwand.feature.watchtogether.WatchTogetherActiveScreen
import com.tunnelwand.feature.watchtogether.WatchTogetherLobbyScreen
import com.tunnelwand.navigation.FileBrowserRoute
import com.tunnelwand.navigation.PlayerRoute
import com.tunnelwand.navigation.WatchTogetherActiveRoute
import com.tunnelwand.navigation.WatchTogetherLobbyRoute

fun NavGraphBuilder.watchTogetherGraph(navController: NavHostController) {
    composable<WatchTogetherLobbyRoute> {
        WatchTogetherLobbyScreen(
            onBack = { navController.popBackStack() },
            onJoinSession = { sessionId ->
                navController.navigate(WatchTogetherActiveRoute(sessionId))
            },
        )
    }
    composable<WatchTogetherActiveRoute> { backStackEntry ->
        val route = backStackEntry.toRoute<WatchTogetherActiveRoute>()
        WatchTogetherActiveScreen(
            sessionId = route.sessionId,
            onBack = { navController.popBackStack() },
            onLeave = { navController.popBackStack() },
            onPlayVideo = {
                navController.navigate(
                    PlayerRoute(videoPath = it, watchTogetherSessionId = route.sessionId),
                )
            },
            // Sessions start with no video. Send the host to the library, in
            // picker mode for this session, to pick one — opening a video
            // there launches the player bound to this session id, and the
            // player's existing repoint-on-open flow attaches it.
            onChooseVideo = {
                navController.navigate(FileBrowserRoute(pickForSessionId = route.sessionId))
            },
        )
    }
}
