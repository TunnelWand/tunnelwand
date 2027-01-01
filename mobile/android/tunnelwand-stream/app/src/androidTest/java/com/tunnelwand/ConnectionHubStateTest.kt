package com.tunnelwand

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.tunnelwand.core.database.entity.ServerEntity
import com.tunnelwand.testutil.OnboardingCompletedRule
import com.tunnelwand.testutil.TestHilt
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain

/**
 * ConnectHubScreen (feature/connection/.../presentation/ConnectHubScreen.kt). Reached
 * with no backend at all via [OnboardingCompletedRule] — onboarding is optional-account
 * only (no forced sign-in step), so cold launch with onboarding already marked complete
 * and no active server lands here directly, the same as a returning user whose paired
 * server later went away. Its "Recent servers" section header only renders
 * `if (savedServers.isNotEmpty())` — there is no dedicated empty-state placeholder for
 * it, so its *absence* is the empty-state assertion. `savedServers` comes from
 * `ServerRepository.getAllServers()`, a reactive Room `Flow`, so inserting a row
 * directly via the real `ServerDao` (through the [TestHilt] entry point — no test-only
 * DI exists in this module) makes it appear live without relaunching the Activity.
 */
class ConnectionHubStateTest {

    private val onboardingCompletedRule = OnboardingCompletedRule()
    private val composeRule = createAndroidComposeRule<MainActivity>()

    @get:Rule
    val ruleChain: RuleChain = RuleChain.outerRule(onboardingCompletedRule).around(composeRule)

    @Before
    fun clearSavedServers() {
        TestHilt.deleteAllServers()
    }

    @After
    fun cleanUp() {
        TestHilt.deleteAllServers()
    }

    // As discovered in SignInValidationTest: onNodeWithText(label) resolves to the
    // decorative TwTextField label, not the editable field. "Server URL" is the first
    // TwTextField declared in ConnectHubScreen.kt, "Pairing Code" the second.
    private fun serverUrlField() =
        composeRule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.SetText))[0]

    private fun navigateToConnectHub() {
        composeRule.waitUntil(timeoutMillis = 15_000) {
            composeRule.onAllNodesWithText("Scan QR code").fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun emptyConnectHubHasNoRecentServersSection() {
        navigateToConnectHub()

        composeRule.onNodeWithText("Scan QR code").assertIsDisplayed()
        composeRule.onNodeWithText("Connect manually").assertIsDisplayed()
        composeRule.onNodeWithText("Recent servers").assertDoesNotExist()
    }

    @Test
    fun savedServerAppearsReactivelyInRecentServers() {
        navigateToConnectHub()
        composeRule.onNodeWithText("Recent servers").assertDoesNotExist()

        runBlocking {
            TestHilt.serverDao().insertServer(
                ServerEntity(
                    id = "androidtest-saved-server",
                    name = "Living Room PC",
                    host = "192.168.1.50",
                    port = 3030,
                    isPaired = false,
                    isActive = false,
                ),
            )
        }

        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithText("Recent servers").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Recent servers").assertIsDisplayed()
        composeRule.onNodeWithText("Living Room PC").assertIsDisplayed()
        composeRule.onNodeWithText("192.168.1.50:3030").assertIsDisplayed()
    }

    @Test
    fun manualConnectButtonRequiresANonBlankServerUrl() {
        navigateToConnectHub()
        // The form is collapsed until asked for.
        composeRule.onNodeWithText("Connect manually").performClick()

        composeRule.onNodeWithText("Connect").performScrollTo().assertIsNotEnabled()

        serverUrlField().performTextInput("192.168.1.105:3030")

        composeRule.onNodeWithText("Connect").performScrollTo().assertIsEnabled()
    }
}
