package com.tunnelwand

import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextInput
import com.tunnelwand.core.designsystem.theme.TunnelWandTheme
import com.tunnelwand.feature.chat.ChatConversationScreen
import org.junit.Rule
import org.junit.Test

/**
 * Correction (found during the final E2E coverage audit): the claim below that
 * `ChatConversationRoute` has no real `navigate()` call site is **stale/incorrect** —
 * `ChatNavigation.kt`'s `ChatListScreen(onChatClick = { chatId -> navController.navigate(
 * ChatConversationRoute(chatId)) })` wires it up, and `disabled/38-chat-send.yaml` drives this
 * exact path live (Home → Messages → tap a device conversation → send). The dead-route
 * pattern this comment describes DOES still apply to `AboutRoute`, `FeedbackRoute`,
 * `PlaybackSettingsRoute`, `VideoInfoRoute`, and the in-player `ShareRoute` — see
 * `135-settings-about-privacy-feedback.yaml`, `96-player-playback-settings.yaml`, and
 * `167-player-video-info-share-unreachable.yaml` for the verified findings on those.
 * `ChatConversationRoute` was just misidentified as belonging to that list; it doesn't.
 *
 * Original rationale for this test (still valid on its own merits, independent of the
 * above): hosting `ChatConversationScreen` directly against the already-launched
 * Activity's real Hilt graph (real `hiltViewModel()`, no fakes) verifies the draft text
 * is retained by `ChatViewModel` — a genuine `StateFlow` field
 * (`ChatConversationUiState.inputText`), not `remember { mutableStateOf() }` — across a
 * real Activity recreate, which is faster and more isolated than driving there through
 * a live paired session the way `38-chat-send.yaml` does.
 */
class ChatDraftRotationTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    private fun hostChatScreen() {
        composeRule.activity.setContent {
            TunnelWandTheme {
                ChatConversationScreen(onBack = {})
            }
        }
    }

    @Test
    fun draftTextSurvivesActivityRecreate() {
        hostChatScreen()

        composeRule.onNodeWithText("Type a message...").performTextInput("Hello from the test")
        composeRule.onNodeWithText("Hello from the test").assertIsDisplayed()

        composeRule.activityRule.scenario.recreate()

        // The real Activity's own onCreate() would re-show the real NavHost (Onboarding)
        // at this point; re-host the screen directly again, same as before recreate().
        hostChatScreen()

        composeRule.onNodeWithText("Hello from the test").assertIsDisplayed()
    }

    @Test
    fun sendButtonAndInputFieldAreBothPresent() {
        hostChatScreen()

        composeRule.onNodeWithContentDescription("Send").assertIsDisplayed()
        composeRule.onNodeWithText("Type a message...").performTextInput("Draft in progress")
        composeRule.onNodeWithText("Draft in progress").assertIsDisplayed()
    }
}
