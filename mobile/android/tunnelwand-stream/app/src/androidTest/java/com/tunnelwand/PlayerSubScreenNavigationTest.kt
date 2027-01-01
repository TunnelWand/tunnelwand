package com.tunnelwand

import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.rememberNavController
import com.tunnelwand.core.designsystem.theme.TunnelWandTheme
import com.tunnelwand.feature.player.navigation.playerGraph
import com.tunnelwand.navigation.PlayerRoute
import org.junit.Rule
import org.junit.Test

/**
 * `VideoPlayerScreen` is reachable with no backend at all when `videoPath` starts with
 * "/": `PlayerViewModel.loadVideoInfo()` special-cases such paths and calls
 * `setFallbackVideoInfo()` synchronously (no network). Streaming never starts without a
 * server (the player shows its error overlay), but the top bar, overflow menu and
 * sub-screen navigation are independent of the stream.
 *
 * This hosts only `feature/player`'s own real nav graph (`playerGraph`) directly against
 * the launched Activity, rather than the full app NavHost — reaching the same screen
 * through `MainActivity`'s real navigation would additionally require a
 * `FakePairedServerRule` plus tapping through a real video list, which is unrelated to
 * what this test is actually verifying (in-player sub-screen navigation state).
 */
class PlayerSubScreenNavigationTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    private fun hostPlayerGraph() {
        composeRule.activity.setContent {
            TunnelWandTheme {
                val navController = rememberNavController()
                NavHost(
                    navController = navController,
                    startDestination = PlayerRoute("/test.mp4"),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    playerGraph(navController)
                }
            }
        }
    }

    @Test
    fun overflowMenuNavigatesToChaptersAndBackReturnsToPlayer() {
        hostPlayerGraph()

        composeRule.onNodeWithContentDescription("More options").performClick()
        composeRule.onNodeWithText("Chapters").performClick()

        composeRule.onNodeWithText("Chapters").assertIsDisplayed()
        composeRule.onNodeWithText("No chapters").assertIsDisplayed()

        composeRule.onNodeWithContentDescription("Back").performClick()
        composeRule.onNodeWithContentDescription("More options").assertIsDisplayed()
    }

    @Test
    fun overflowMenuNavigatesToBookmarksAndBackReturnsToPlayer() {
        hostPlayerGraph()

        composeRule.onNodeWithContentDescription("More options").performClick()
        composeRule.onNodeWithText("Bookmarks").performClick()

        composeRule.onNodeWithText("Bookmarks").assertIsDisplayed()
        composeRule.onNodeWithText("No bookmarks").assertIsDisplayed()

        composeRule.onNodeWithContentDescription("Back").performClick()
        composeRule.onNodeWithContentDescription("More options").assertIsDisplayed()
    }

    @Test
    fun overflowMenuNavigatesToEqualizerAndSleepTimer() {
        hostPlayerGraph()

        composeRule.onNodeWithContentDescription("More options").performClick()
        composeRule.onNodeWithText("Equalizer").performClick()
        composeRule.onNodeWithText("Enable equalizer").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Back").performClick()

        composeRule.onNodeWithContentDescription("More options").performClick()
        composeRule.onNodeWithText("Sleep timer").performClick()
        composeRule.onNodeWithText("Sleep timer").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Back").performClick()

        composeRule.onNodeWithContentDescription("More options").assertIsDisplayed()
    }

    @Test
    fun overflowMenuNavigatesToSubtitlesAndAudioScreen() {
        hostPlayerGraph()

        composeRule.onNodeWithContentDescription("More options").performClick()
        composeRule.onNodeWithText("Subtitles").performClick()

        composeRule.onNodeWithText("Subtitles & audio").assertIsDisplayed()
        composeRule.onNodeWithText("Off").assertIsDisplayed()
    }
}
