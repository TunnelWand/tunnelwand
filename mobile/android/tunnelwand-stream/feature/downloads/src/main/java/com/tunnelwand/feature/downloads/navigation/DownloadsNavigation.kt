package com.tunnelwand.feature.downloads.navigation

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import com.tunnelwand.feature.downloads.DownloadsScreen
import com.tunnelwand.navigation.DownloadsRoute
import com.tunnelwand.navigation.PlayerRoute

fun NavGraphBuilder.downloadsGraph(navController: NavHostController) {
    composable<DownloadsRoute> {
        DownloadsScreen(
            // The download id is the library video path; the player auto-detects
            // the completed local file and plays it offline.
            onPlay = { videoPath -> navController.navigate(PlayerRoute(videoPath)) },
        )
    }
}
