package com.tunnelwand.feature.clips.navigation

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import com.tunnelwand.feature.clips.ClipsListScreen
import com.tunnelwand.navigation.ClipsListRoute
import com.tunnelwand.navigation.PlayerRoute

fun NavGraphBuilder.clipsGraph(navController: NavHostController) {
    composable<ClipsListRoute> {
        ClipsListScreen(
            onBack = { navController.popBackStack() },
            onOpenClip = { url -> navController.navigate(PlayerRoute(url)) },
        )
    }
}
