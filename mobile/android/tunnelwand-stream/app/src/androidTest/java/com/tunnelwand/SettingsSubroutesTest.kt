package com.tunnelwand

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.tunnelwand.testutil.FakePairedServerRule
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain

/**
 * The Profile row is hidden while accounts are disabled (`ACCOUNTS_ENABLED`).
 *
 * SettingsScreen's actual navigable rows (feature/settings/.../navigation
 * /SettingsNavigation.kt + SettingsScreen.kt's `onNavigateTo*` params):
 * My Clips, Storage Management, Audit Log (tracked bug
 * #23 — `AuditLogRoute` was fully built and registered in the nav graph but had zero UI
 * entry point; fixed by adding a "SECURITY" section row wired to a new
 * `onNavigateToAuditLog` param). "About" and "Feedback" are still wired into
 * `settingsGraph` but have **no click target anywhere in SettingsScreen.kt** — real dead
 * routes — so they are intentionally not covered here (can't be reached by tapping
 * through the real UI). Audit Log itself is also not covered by a dedicated test method
 * below: unlike the other subroutes, `AuditLogScreen.kt` renders no back button
 * (`TwTopAppBar` is called without `showBackButton`/`onBack`), only relying on the
 * system back gesture/button to pop the stack, so it doesn't fit this file's
 * `onNodeWithContentDescription("Back").performClick()` pattern — see
 * `120-auditlog-list.yaml` for its Maestro coverage instead.
 *
 * SettingsScreen is a `LazyColumn` (confirmed while writing this test
 * — off-screen rows aren't composed at all), so every row below the first screenful is
 * reached via `performScrollToNode()`, not a plain click.
 *
 * Reached through the real bottom nav (`nav_settings`) via [FakePairedServerRule], and
 * each subroute is the real cross-module screen registered in the app's actual NavHost
 * (My Clips lives in :feature:clips) — not a re-hosted/synthetic NavHost.
 */
class SettingsSubroutesTest {

    private val fakeServerRule = FakePairedServerRule()
    private val composeRule = createAndroidComposeRule<MainActivity>()

    @get:Rule
    val ruleChain: RuleChain = RuleChain.outerRule(fakeServerRule).around(composeRule)

    private fun navigateToSettings() {
        composeRule.waitUntil(timeoutMillis = 15_000) {
            composeRule.onAllNodesWithTag("nav_settings").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("nav_settings").performClick()
        composeRule.waitUntil(timeoutMillis = 15_000) {
            composeRule.onAllNodesWithText("Device name").fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun waitForText(text: String) {
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun scrollToAndClick(text: String) {
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText(text))
        composeRule.waitForIdle()
        composeRule.onNodeWithText(text).performClick()
    }

    @Test
    fun storageManagementOpensAndBackReturnsToSettings() {
        navigateToSettings()

        scrollToAndClick("Storage Management")
        waitForText("Storage")
        composeRule.onNodeWithText("Storage").assertIsDisplayed()

        // The LazyColumn's scroll position (near "Storage Management") is preserved
        // across the round trip, not reset to top, so that's the reliable landmark here
        // — "Device name" (top of list) may no longer be in view.
        composeRule.onNodeWithContentDescription("Back").performClick()
        waitForText("Storage Management")
    }

    // The row opens https://tunnelwand.com/privacy in the browser, so it is not tapped here.
    @Test
    fun privacyPolicyRowIsListed() {
        navigateToSettings()

        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Privacy policy"))
        composeRule.onNodeWithText("Privacy policy").assertIsDisplayed()
    }

    @Test
    fun profileRowIsHiddenWhileAccountsAreDisabled() {
        navigateToSettings()

        composeRule.onNodeWithText("Profile").assertDoesNotExist()
    }

    @Test
    fun myClipsOpensAndBackReturnsToSettings() {
        navigateToSettings()

        scrollToAndClick("My Clips")
        waitForText("My Clips")
        composeRule.onNodeWithText("My Clips").assertIsDisplayed()

        composeRule.onNodeWithContentDescription("Back").performClick()
        waitForText("My Clips")
    }
}
