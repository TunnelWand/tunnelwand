package com.tunnelwand

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.tunnelwand.testutil.FakePairedServerRule
import org.junit.Ignore
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain

/**
 * ForgotPasswordScreen (feature/auth/.../presentation/ForgotPasswordScreen.kt). Submitting
 * calls the account server, so it is not covered here; `AuthViewModelStateTest` covers the
 * success and error states.
 *
 * As discovered in SignInValidationTest, `onNodeWithText(label)` resolves to the
 * decorative label `Text`, not the editable field — the single Email field here is
 * located by its `SemanticsActions.SetText` action instead. SignInScreen's
 * "Forgot password?" link sits below the fold on a typical AVD height (the screen is a
 * `verticalScroll` `Column`), so it needs `performScrollTo()` before it can be clicked.
 *
 * There is no longer a "Sign In" CTA on the onboarding `WelcomeScreen` — an account is
 * optional, so reaching Sign In now goes through Settings -> Profile, same as
 * [SignInValidationTest]. [FakePairedServerRule] seeds a healthy paired server before
 * `MainActivity` is created so cold launch lands on Home.
 */
@Ignore("Accounts are disabled (ACCOUNTS_ENABLED = false), so sign-in is unreachable.")
class ForgotPasswordStateTest {

    private val fakeServerRule = FakePairedServerRule()
    private val composeRule = createAndroidComposeRule<MainActivity>()

    @get:Rule
    val ruleChain: RuleChain = RuleChain.outerRule(fakeServerRule).around(composeRule)

    private fun emailField() =
        composeRule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.SetText))[0]

    private fun openForgotPassword() {
        composeRule.waitUntil(timeoutMillis = 15_000) {
            composeRule.onAllNodesWithTag("nav_settings").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("nav_settings").performClick()
        composeRule.waitUntil(timeoutMillis = 15_000) {
            composeRule.onAllNodesWithText("Profile").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Profile").performClick()
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithText("Sign In").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Sign In").performClick()
        composeRule.onNodeWithText("Forgot password?").performScrollTo().performClick()
        composeRule.onNodeWithText("Forgot Password?").assertIsDisplayed()
    }

    @Test
    fun sendResetLinkIsDisabledWhenEmailIsEmpty() {
        openForgotPassword()

        composeRule.onNodeWithText("Send Reset Link").assertIsNotEnabled()
    }

    @Test
    fun invalidEmailShowsInlineErrorAndKeepsButtonDisabled() {
        openForgotPassword()

        emailField().performTextInput("not-an-email")

        composeRule.onNodeWithText("Please enter a valid email address").assertIsDisplayed()
        composeRule.onNodeWithText("Send Reset Link").assertIsNotEnabled()
    }

    @Test
    fun validEmailEnablesSendResetLink() {
        openForgotPassword()

        emailField().performTextInput("user@example.com")

        composeRule.onNodeWithText("Send Reset Link").assertIsEnabled()
    }

    @Test
    fun backToSignInReturnsToSignInScreen() {
        openForgotPassword()

        composeRule.onNodeWithText("Back to Sign In").performClick()

        composeRule.onNodeWithText("Welcome Back").assertIsDisplayed()
    }
}
