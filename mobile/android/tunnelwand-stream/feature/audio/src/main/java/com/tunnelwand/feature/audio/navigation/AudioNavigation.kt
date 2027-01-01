package com.tunnelwand.feature.audio.navigation

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import com.tunnelwand.feature.audio.AudioPlayerScreen
import com.tunnelwand.navigation.AudioPlayerRoute
import com.tunnelwand.navigation.EqualizerRoute

fun NavGraphBuilder.audioGraph(navController: NavHostController) {
    composable<AudioPlayerRoute> {
        AudioPlayerScreen(
            onBack = { navController.popBackStack() },
            onNavigateToEqualizer = { navController.navigate(EqualizerRoute) },
        )
    }
    // NOTE: do NOT register EqualizerRoute here. `playerGraph` already provides
    // the real EqualizerScreen for it, and both graphs live in the same
    // NavHost (TunnelWandNavHost) with audioGraph added last — so a second
    // registration here silently wins and every user gets a placeholder
    // instead of the working equalizer.
}
