package com.tunnelwand.feature.player.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavBackStackEntry
import com.tunnelwand.feature.player.PlayerViewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.tunnelwand.feature.player.presentation.BookmarksScreen
import com.tunnelwand.feature.player.presentation.ChaptersScreen
import com.tunnelwand.feature.player.presentation.EqualizerScreen
import com.tunnelwand.feature.player.presentation.PlaybackSettingsScreen
import com.tunnelwand.feature.player.presentation.PlaylistQueueScreen
import com.tunnelwand.feature.player.presentation.ShareScreen
import com.tunnelwand.feature.player.presentation.SleepTimerScreen
import com.tunnelwand.feature.player.presentation.SubtitlesAudioScreen
import com.tunnelwand.feature.player.presentation.VideoInfoScreen
import com.tunnelwand.feature.player.presentation.VideoPlayerScreen
import com.tunnelwand.navigation.BookmarksRoute
import com.tunnelwand.navigation.ChaptersRoute
import com.tunnelwand.navigation.EqualizerRoute
import com.tunnelwand.navigation.PlaybackSettingsRoute
import com.tunnelwand.navigation.PlayerRoute
import com.tunnelwand.navigation.PlaylistQueueRoute
import com.tunnelwand.navigation.ShareRoute
import com.tunnelwand.navigation.SleepTimerRoute
import com.tunnelwand.navigation.SubtitlesRoute
import com.tunnelwand.navigation.VideoInfoRoute

/**
 * The ViewModel of the player underneath a sub-screen, so that a bookmark, a
 * speed or a sleep timer set there acts on the video being played.
 */
@Composable
private fun NavHostController.playerViewModel(subScreen: NavBackStackEntry): PlayerViewModel {
    val player = remember(subScreen) { getBackStackEntry<PlayerRoute>() }
    return hiltViewModel(player)
}

fun NavGraphBuilder.playerGraph(navController: NavHostController) {
    composable<PlayerRoute> { backStackEntry ->
        val route = backStackEntry.toRoute<PlayerRoute>()
        VideoPlayerScreen(
            videoPath = route.videoPath,
            onBack = { navController.popBackStack() },
            onSubtitles = { navController.navigate(SubtitlesRoute(route.videoPath)) },
            onPlaybackSettings = { navController.navigate(PlaybackSettingsRoute) },
            onChapters = { navController.navigate(ChaptersRoute(route.videoPath)) },
            onPlaylist = { navController.navigate(PlaylistQueueRoute) },
            onEqualizer = { navController.navigate(EqualizerRoute) },
            onSleepTimer = { navController.navigate(SleepTimerRoute) },
            onBookmarks = { navController.navigate(BookmarksRoute) },
            onInfo = { navController.navigate(VideoInfoRoute(route.videoPath)) },
            onShare = { navController.navigate(ShareRoute(route.videoPath)) },
        )
    }
    composable<VideoInfoRoute> { backStackEntry ->
        val route = backStackEntry.toRoute<VideoInfoRoute>()
        VideoInfoScreen(
            videoPath = route.videoPath,
            onBack = { navController.popBackStack() },
            // Info is only opened from the player, which is still underneath.
            onPlay = { navController.popBackStack() },
            viewModel = navController.playerViewModel(backStackEntry),
        )
    }
    composable<SubtitlesRoute> { backStackEntry ->
        val route = backStackEntry.toRoute<SubtitlesRoute>()
        SubtitlesAudioScreen(
            videoPath = route.videoPath,
            onBack = { navController.popBackStack() },
            viewModel = navController.playerViewModel(backStackEntry),
        )
    }
    composable<PlaybackSettingsRoute> { backStackEntry ->
        PlaybackSettingsScreen(
            onBack = { navController.popBackStack() },
            viewModel = navController.playerViewModel(backStackEntry),
        )
    }
    composable<ChaptersRoute> { backStackEntry ->
        val route = backStackEntry.toRoute<ChaptersRoute>()
        ChaptersScreen(
            videoPath = route.videoPath,
            onBack = { navController.popBackStack() },
            viewModel = navController.playerViewModel(backStackEntry),
        )
    }
    composable<PlaylistQueueRoute> { backStackEntry ->
        PlaylistQueueScreen(
            onBack = { navController.popBackStack() },
            viewModel = navController.playerViewModel(backStackEntry),
        )
    }
    composable<EqualizerRoute> {
        EqualizerScreen(
            onBack = { navController.popBackStack() },
        )
    }
    composable<SleepTimerRoute> { backStackEntry ->
        SleepTimerScreen(
            onBack = { navController.popBackStack() },
            viewModel = navController.playerViewModel(backStackEntry),
        )
    }
    composable<BookmarksRoute> { backStackEntry ->
        BookmarksScreen(
            onBack = { navController.popBackStack() },
            onOpenVideo = { videoPath, positionMs ->
                navController.navigate(PlayerRoute(videoPath, startPositionMs = positionMs)) {
                    popUpTo<PlayerRoute> { inclusive = true }
                }
            },
            viewModel = navController.playerViewModel(backStackEntry),
        )
    }
    composable<ShareRoute> {
        ShareScreen(onBack = { navController.popBackStack() })
    }
}
