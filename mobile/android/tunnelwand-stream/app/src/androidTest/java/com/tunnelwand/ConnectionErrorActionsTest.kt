package com.tunnelwand

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.tunnelwand.testutil.OnboardingCompletedRule
import com.tunnelwand.testutil.TestHilt
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain

/**
 * ConnectionErrorScreen (feature/connection/.../presentation/ConnectionErrorScreen.kt).
 * Reached deterministically with zero real network I/O: `ServerRepositoryAdapter
 * .pairWithServer()` validates `PairingCode.normalize(pairingCode)` *before* touching
 * the network, and returns a synchronous
 * `Result.Error(..., "Enter the pairing code shown on the desktop (XXXX-XXXX).")` for any string that
 * isn't a valid `XXXX-XXXX` code (including a blank one). `ConnectHubScreen`'s
 * `LaunchedEffect(connectionState)` then navigates to `ConnectionErrorRoute` — no
 * `waitUntil`-worthy timeout involved, unlike a syntactically valid but unreachable code
 * which would attempt a real HTTP call.
 *
 * **Regression coverage for two real bugs found while originally writing this test**
 * (confirmed via live semantics-tree dumps — `composeRule.onRoot().printToLog(...)` —
 * not routed around), both traced to the same root cause in `ConnectionNavigation.kt`:
 * `ConnectHubRoute`'s composable used to get its `ConnectionViewModel` via
 * `hiltViewModel(backStackEntry)` (scoped to ConnectHub's *own* nav entry), while
 * `ConnectionErrorRoute`'s composable got its `ConnectionViewModel` via
 * `hiltViewModel(parentEntry)` where `parentEntry =
 * navController.getBackStackEntry(ConnectionGraph)` (scoped to the *graph*, one level
 * up). That resolved to two different `ConnectionViewModel` *instances* that both
 * claimed to represent "the" connection state:
 *
 * 1. **The error screen never showed the actual failure reason.** ConnectHub's
 *    (route-scoped) instance set `errorMessage = "Invalid pairing code format. Use
 *    XXXX-XXXX."`, but `ConnectionErrorScreen` read `uiState.errorMessage` off the
 *    *graph*-scoped instance, whose `errorMessage` was still its default `null` — so it
 *    always fell back to the generic
 *    `"Could not connect to the server. The connection timed out or the server is
 *    unreachable."` text.
 *
 * 2. **"Try again" and "Connect to different server" didn't work at all** — tapping
 *    either bounced straight back to the same ConnectionErrorScreen instead of
 *    returning to ConnectHub, because `retryConnection()` reset the *graph*-scoped
 *    instance's `connectionState` while ConnectHubScreen's `LaunchedEffect` watched the
 *    *route*-scoped instance, which was never touched and was still
 *    `ConnectionState.Error(...)` — an infinite bounce back to the error screen.
 *
 * **Fixed**: `ConnectHubRoute` now also resolves its `ConnectionViewModel` via
 * `hiltViewModel(parentEntry)`, so ConnectHub, ConnectionError, and ServerManagement all
 * share one graph-scoped `ConnectionViewModel` instance for the lifetime of
 * `ConnectionGraph`. This test now asserts the correct, fixed behavior: the specific
 * error message reaches the error screen, and both buttons return to ConnectHub.
 */
class ConnectionErrorActionsTest {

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

    private fun navigateToConnectHub() {
        // Onboarding is already marked complete with no active server (see
        // OnboardingCompletedRule), so cold launch lands directly on ConnectHub —
        // there is no forced sign-in/skip step to walk through any more.
        composeRule.waitUntil(timeoutMillis = 15_000) {
            composeRule.onAllNodesWithText("Scan QR code").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()
    }

    // As discovered in SignInValidationTest: onNodeWithText(label) resolves to the
    // decorative TwTextField label, not the editable field. "Server URL" is the first
    // TwTextField declared in ConnectHubScreen.kt, "Pairing Code" the second.
    private fun triggerInvalidPairingCodeError(serverUrl: String, pairingCode: String) {
        composeRule.onNodeWithText("Connect manually").performClick()
        val setTextMatcher = SemanticsMatcher.keyIsDefined(SemanticsActions.SetText)
        composeRule.onAllNodes(setTextMatcher)[0].performTextInput(serverUrl)
        composeRule.onAllNodes(setTextMatcher)[1].performTextInput(pairingCode)
        composeRule.onNodeWithText("Connect").performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithText("Connection failed").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()
    }

    @Test
    fun invalidPairingCodeNavigatesToConnectionErrorScreenWithTroubleshootingTips() {
        navigateToConnectHub()

        triggerInvalidPairingCodeError("192.168.1.105:3030", "nope")

        composeRule.onNodeWithText("Connection error").assertIsDisplayed()
        composeRule.onNodeWithText("Connection failed").assertIsDisplayed()
        // Fixed (see class kdoc): ConnectHub and ConnectionError now share one
        // graph-scoped ConnectionViewModel, so the specific pairing-code format
        // error set by ConnectHub's connect attempt actually reaches this screen
        // instead of falling back to the generic message.
        composeRule.onNodeWithText(
            "Enter the pairing code shown on the desktop (XXXX-XXXX).",
        ).assertIsDisplayed()
        composeRule.onNodeWithText("Troubleshooting tips").assertIsDisplayed()
        composeRule.onNodeWithText("Check that your phone is connected to WiFi").assertIsDisplayed()
        composeRule.onNodeWithText("Make sure TunnelWand desktop app is running").assertIsDisplayed()
        composeRule.onNodeWithText("Ensure both devices are on the same network").assertIsDisplayed()
        composeRule.onNodeWithText("Check if your firewall is blocking connections").assertIsDisplayed()
        composeRule.onNodeWithText("Try again").assertIsDisplayed()
        composeRule.onNodeWithText("Connect to different server").assertIsDisplayed()
    }

    @Test
    fun tryAgainReturnsToConnectHub() {
        navigateToConnectHub()
        triggerInvalidPairingCodeError("192.168.1.105:3030", "still-invalid")

        composeRule.onNodeWithText("Try again").performClick()
        composeRule.waitForIdle()

        // Fixed (see class kdoc): retryConnection() now resets the same
        // ConnectionViewModel instance that ConnectHubScreen's LaunchedEffect
        // observes, so popping back stack lands cleanly on ConnectHub instead of
        // bouncing straight back to ConnectionErrorScreen.
        composeRule.onNodeWithText("Connection error").assertDoesNotExist()
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithText("Scan QR code").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Scan QR code").assertIsDisplayed()
    }

    @Test
    fun connectToDifferentServerAlsoReturnsToConnectHub() {
        navigateToConnectHub()
        triggerInvalidPairingCodeError("192.168.1.105:3030", "still-invalid")

        composeRule.onNodeWithText("Connect to different server").performClick()
        composeRule.waitForIdle()

        // Same fix as "Try again" — both buttons wire to the single graph-scoped
        // ConnectionViewModel instance now shared with ConnectHubScreen, so both
        // actually get the user back to ConnectHub.
        composeRule.onNodeWithText("Connection error").assertDoesNotExist()
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithText("Scan QR code").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Scan QR code").assertIsDisplayed()
    }
}
