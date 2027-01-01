package com.tunnelwand

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.tunnelwand.testutil.FakePairedServerRule
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain

/**
 * TunnelWandNavHost.kt's bottom `NavigationBar` only renders on the visible
 * [TopLevelDestination] routes (HOME/SAVED/SETTINGS, plus MESSAGES once chat is on), each tagged
 * "nav_home"/"nav_saved"/"nav_settings". Reaching any of them from a cold
 * launch requires `StartupViewModel` to resolve `StartupDestination.Home`, which needs a
 * real paired+healthy server — [FakePairedServerRule] provides that via a seeded Room row
 * pointed at an in-process loopback `/health` responder (see its kdoc for why: no Hilt
 * test runner/DI exists in this module to fake the repository instead).
 */
class BottomNavigationSelectedStateTest {

    private val fakeServerRule = FakePairedServerRule()
    private val composeRule = createAndroidComposeRule<MainActivity>()

    @get:Rule
    val ruleChain: RuleChain = RuleChain.outerRule(fakeServerRule).around(composeRule)

    private fun waitForBottomBar() {
        composeRule.waitUntil(timeoutMillis = 15_000) {
            composeRule.onAllNodesWithTag("nav_saved").fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun coldStartLandsOnHomeTabSelected() {
        waitForBottomBar()

        composeRule.onNodeWithText("Recently played").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_home").assertIsSelected()
        composeRule.onNodeWithTag("nav_saved").assertIsNotSelected()
    }

    @Test
    fun tappingEachTabUpdatesSelectionAndLandmarkScreen() {
        waitForBottomBar()

        composeRule.onNodeWithTag("nav_saved").performClick()
        composeRule.onNodeWithTag("nav_saved").assertIsSelected()
        composeRule.onNodeWithTag("nav_home").assertIsNotSelected()
        composeRule.onNodeWithText("No Downloads").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_home").performClick()
        composeRule.onNodeWithTag("nav_home").assertIsSelected()
        composeRule.onNodeWithTag("nav_saved").assertIsNotSelected()
        composeRule.onNodeWithText("Recently played").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_settings").performClick()
        composeRule.onNodeWithTag("nav_settings").assertIsSelected()
        composeRule.onNodeWithTag("nav_home").assertIsNotSelected()
        composeRule.onNodeWithText("Watch together").assertIsDisplayed()
    }
}
