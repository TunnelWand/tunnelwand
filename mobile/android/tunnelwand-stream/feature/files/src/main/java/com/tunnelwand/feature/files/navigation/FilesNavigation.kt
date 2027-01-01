package com.tunnelwand.feature.files.navigation

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.tunnelwand.core.model.FileEntry
import com.tunnelwand.core.model.isPlayableAudio
import com.tunnelwand.core.model.isPlayableVideo
import com.tunnelwand.feature.files.presentation.FileBrowserScreen
import com.tunnelwand.feature.files.presentation.SearchScreen
import com.tunnelwand.navigation.AudioPlayerRoute
import com.tunnelwand.navigation.FileBrowserRoute
import com.tunnelwand.navigation.PlayerRoute
import com.tunnelwand.navigation.SearchRoute

fun NavGraphBuilder.filesGraph(navController: NavHostController) {
    // Route a tapped file to the right player: audio → audio player, video → video player.
    // When [pickForSessionId] is set, the browser is in Watch Together picker mode: the
    // video is opened bound to that session id, so the player's existing repoint-on-open
    // flow (PlayerViewModel.connectWatchTogether) attaches it to the room instead of just
    // playing it back solo. Audio has no session-sync support, so it always plays solo.
    fun openFile(navController: NavHostController, entry: FileEntry, pickForSessionId: String? = null) {
        when {
            entry.isPlayableAudio -> navController.navigate(AudioPlayerRoute(entry.path))
            entry.isPlayableVideo -> navController.navigate(
                PlayerRoute(videoPath = entry.path, watchTogetherSessionId = pickForSessionId),
            )
        }
    }

    composable<FileBrowserRoute> { backStackEntry ->
        val route = backStackEntry.toRoute<FileBrowserRoute>()
        FileBrowserScreen(
            pickForSessionId = route.pickForSessionId,
            filter = route.filter,
            onNavigateToSearch = { navController.navigate(SearchRoute) },
            onFileClick = { entry -> openFile(navController, entry, route.pickForSessionId) },
            onBack = { navController.popBackStack() },
        )
    }
    composable<SearchRoute> {
        SearchScreen(
            onBack = { navController.popBackStack() },
            onFileClick = { entry -> openFile(navController, entry) },
            onFolderClick = { entry ->
                navController.navigate(FileBrowserRoute(entry.path))
            },
        )
    }
}
