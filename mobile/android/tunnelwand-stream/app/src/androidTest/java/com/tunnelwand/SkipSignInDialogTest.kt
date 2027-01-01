package com.tunnelwand

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.tunnelwand.testutil.TestHilt
import org.junit.After
import org.junit.Before
import org.junit.Ignore
import org.junit.Rule
import org.junit.Test

/**
 * SkipWarningScreen (feature/auth/.../presentation/SkipWarningScreen.kt) is a
 * `ModalBottomSheet`, not an `AlertDialog`, reached from SignInScreen's "Skip" text
 * button. On a fresh/clean install (no paired server), "Continue Without Account"
 * lands on ConnectHubScreen, not FileBrowserRoute — see
 * `AuthNavigation.kt`/`SkipWarningScreen.kt` (`hasPairedServer` gates the destination).
 * We proactively clear the `servers` table so a paired-server row left behind by another
 * test class in the same instrumented run can't change that destination.
 */
@Ignore("Accounts are disabled (ACCOUNTS_ENABLED = false), so sign-in is unreachable. Also stale before that: Welcome no longer has \"Sign in\" and the skip sheet is not in the nav graph.")
class SkipSignInDialogTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Before
    fun clearSavedServers() {
        TestHilt.deleteAllServers()
    }

    @After
    fun cleanUp() {
        TestHilt.deleteAllServers()
    }

    private fun openSkipWarning() {
        composeRule.onNodeWithText("Sign in").performClick()
        composeRule.onNodeWithText("Skip").performClick()
        composeRule.onNodeWithText("Skip Sign In?").assertIsDisplayed()
    }

    @Test
    fun skipWarningShowsTitleBodyAndFeatureLimitList() {
        openSkipWarning()

        composeRule.onNodeWithText(
            "Without an account, you won't be able to sync your settings across devices, " +
                "access cloud features, or participate in Watch Together sessions.",
        ).assertIsDisplayed()

        composeRule.onNodeWithText("Cloud sync and backup").assertIsDisplayed()
        composeRule.onNodeWithText("Watch Together sessions").assertIsDisplayed()
        composeRule.onNodeWithText("Cross-device history").assertIsDisplayed()
        composeRule.onNodeWithText("Cross-device library sync").assertIsDisplayed()

        composeRule.onNodeWithText("Continue Without Account").assertIsDisplayed()
    }

    @Test
    fun signInButtonInSheetReturnsToSignInScreen() {
        openSkipWarning()

        composeRule.onNodeWithText("Sign In").performClick()

        composeRule.onNodeWithText("Welcome Back").assertIsDisplayed()
    }

    @Test
    fun continueWithoutAccountReachesConnectHubOnAFreshInstall() {
        openSkipWarning()

        composeRule.onNodeWithText("Continue Without Account").performClick()

        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithText("Scan QR Code").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Scan QR Code").assertIsDisplayed()
    }
}
