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
 * CreateAccountScreen (feature/auth/.../presentation/CreateAccountScreen.kt) validates
 * Username/Email/Password/Confirm Password the same way SignInScreen does: empty fields
 * show no inline error (the button is just disabled), non-empty-but-invalid values show
 * an exact error string under the field.
 *
 * As discovered (and fixed) in SignInValidationTest, `onNodeWithText(label)` resolves to
 * the decorative Material3 label `Text`, not the editable field — fields are located by
 * their `SemanticsActions.SetText` action in declared source order: Username, Email,
 * Password, Confirm Password. The screen title heading and the submit button share the
 * exact same literal string "Create Account" (`CreateAccountScreen.kt` lines 106 and
 * 233), so `onNodeWithText("Create Account")` matches two nodes — the button is
 * disambiguated by picking the second (composition-order) match.
 *
 * There is no longer a "Sign In" CTA on the onboarding `WelcomeScreen` — an account is
 * optional, so reaching Sign In (and from there, Create Account) now goes through
 * Settings -> Profile, same as [SignInValidationTest]. [FakePairedServerRule] seeds a
 * healthy paired server before `MainActivity` is created so cold launch lands on Home.
 */
@Ignore("Accounts are disabled (ACCOUNTS_ENABLED = false), so sign-in is unreachable.")
class CreateAccountValidationTest {

    private val fakeServerRule = FakePairedServerRule()
    private val composeRule = createAndroidComposeRule<MainActivity>()

    @get:Rule
    val ruleChain: RuleChain = RuleChain.outerRule(fakeServerRule).around(composeRule)

    private val setTextMatcher = SemanticsMatcher.keyIsDefined(SemanticsActions.SetText)

    private fun usernameField() = composeRule.onAllNodes(setTextMatcher)[0]
    private fun emailField() = composeRule.onAllNodes(setTextMatcher)[1]
    private fun passwordField() = composeRule.onAllNodes(setTextMatcher)[2]
    private fun confirmPasswordField() = composeRule.onAllNodes(setTextMatcher)[3]

    private fun createAccountTitle() = composeRule.onAllNodesWithText("Create Account")[0]
    private fun createAccountButton() = composeRule.onAllNodesWithText("Create Account")[1]

    private fun openCreateAccount() {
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
        composeRule.onNodeWithText("Create account").performScrollTo().performClick()
        createAccountTitle().assertIsDisplayed()
    }

    @Test
    fun createAccountButtonIsDisabledWhenFieldsAreEmpty() {
        openCreateAccount()

        createAccountButton().assertIsNotEnabled()
    }

    @Test
    fun shortUsernameShowsInlineError() {
        openCreateAccount()

        usernameField().performTextInput("ab")

        composeRule.onNodeWithText("Username must be at least 3 characters").assertIsDisplayed()
    }

    @Test
    fun usernameWithSymbolsShowsInlineError() {
        openCreateAccount()

        usernameField().performTextInput("bad name!")

        composeRule.onNodeWithText("Username can only contain letters, numbers, and underscores")
            .assertIsDisplayed()
    }

    @Test
    fun invalidEmailShowsInlineError() {
        openCreateAccount()

        emailField().performTextInput("not-an-email")

        composeRule.onNodeWithText("Please enter a valid email address").assertIsDisplayed()
    }

    @Test
    fun shortPasswordShowsInlineError() {
        openCreateAccount()

        passwordField().performTextInput("short")

        composeRule.onNodeWithText("Password must be at least 8 characters").assertIsDisplayed()
    }

    @Test
    fun mismatchedConfirmPasswordShowsInlineError() {
        openCreateAccount()

        passwordField().performTextInput("password123")
        confirmPasswordField().performTextInput("password124")

        composeRule.onNodeWithText("Passwords do not match").assertIsDisplayed()
        createAccountButton().assertIsNotEnabled()
    }

    @Test
    fun allFieldsValidEnablesCreateAccount() {
        openCreateAccount()

        usernameField().performTextInput("testuser")
        emailField().performTextInput("user@example.com")
        passwordField().performTextInput("password123")
        confirmPasswordField().performTextInput("password123")

        composeRule.onNodeWithText("Username must be at least 3 characters").assertDoesNotExist()
        composeRule.onNodeWithText("Please enter a valid email address").assertDoesNotExist()
        composeRule.onNodeWithText("Passwords do not match").assertDoesNotExist()
        createAccountButton().assertIsEnabled()
    }

    @Test
    fun signInLinkReturnsToSignInScreen() {
        openCreateAccount()

        composeRule.onNodeWithText("Sign in").performScrollTo().performClick()

        composeRule.onNodeWithText("Welcome Back").assertIsDisplayed()
    }
}
