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
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import com.tunnelwand.testutil.FakePairedServerRule
import org.junit.Ignore
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain

/**
 * SignInScreen (feature/auth/.../presentation/SignInScreen.kt) validates inline via
 * AuthViewModel's AuthUiState: an empty field shows no error text (the "Sign In" button
 * is simply disabled), a *non-empty but invalid* value shows the exact error text below
 * the field.
 *
 * There are no `testTag`s anywhere in feature/auth or
 * core/designsystem/component/TextField.kt. `onNodeWithText("Email")` does resolve to a
 * real node (Material3's `OutlinedTextField` label), but — confirmed by an actual failed
 * test run — that node only exposes `SetTextSubstitution`/`ShowTextSubstitution`/
 * `ClearTextSubstitution`/`GetTextLayoutResult` (the semantics every plain `Text()`
 * carries for on-device translation), not `SetText`/`RequestFocus`: it's the decorative
 * label, not the editable field, and merging does not bundle them into one node here.
 * Fields are instead located by their `SemanticsActions.SetText` action, in the same
 * top-to-bottom source order they're declared in `SignInScreen.kt` (Email, then
 * Password) — the same "locate by semantics action, not text" technique
 * ClipMakerSliderBoundariesTest uses for the two undifferentiated sliders there.
 *
 * The screen is wrapped in `Modifier.verticalScroll(rememberScrollState())`
 * (`SignInScreen.kt`); "Forgot password?"/"Skip"/"Create account" sit below the fold on
 * a typical AVD height, so those need `performScrollTo()` before asserting visibility.
 *
 * There is no longer a "Sign In" CTA on the onboarding `WelcomeScreen` — an account is
 * optional, so sign-in now only lives behind Settings -> Profile. [FakePairedServerRule]
 * seeds a healthy paired server before `MainActivity` is created so cold launch lands on
 * the bottom-nav-gated Home destination, from which Settings -> Profile -> "Sign In"
 * reaches this screen the same way a real user would.
 */
@Ignore("Accounts are disabled (ACCOUNTS_ENABLED = false), so sign-in is unreachable.")
class SignInValidationTest {

    private val fakeServerRule = FakePairedServerRule()
    private val composeRule = createAndroidComposeRule<MainActivity>()

    @get:Rule
    val ruleChain: RuleChain = RuleChain.outerRule(fakeServerRule).around(composeRule)

    private val setTextMatcher = SemanticsMatcher.keyIsDefined(SemanticsActions.SetText)

    private fun emailField() = composeRule.onAllNodes(setTextMatcher)[0]
    private fun passwordField() = composeRule.onAllNodes(setTextMatcher)[1]

    private fun openSignIn() {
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
        composeRule.onNodeWithText("Welcome Back").assertIsDisplayed()
    }

    @Test
    fun signInButtonIsDisabledWhenFieldsAreEmpty() {
        openSignIn()

        composeRule.onNodeWithText("Sign In").assertIsNotEnabled()
    }

    @Test
    fun invalidEmailShowsInlineError() {
        openSignIn()

        emailField().performTextInput("not-an-email")

        composeRule.onNodeWithText("Please enter a valid email address").assertIsDisplayed()
        composeRule.onNodeWithText("Sign In").assertIsNotEnabled()
    }

    @Test
    fun shortPasswordShowsInlineError() {
        openSignIn()

        passwordField().performTextInput("short")

        composeRule.onNodeWithText("Password must be at least 8 characters").assertIsDisplayed()
        composeRule.onNodeWithText("Sign In").assertIsNotEnabled()
    }

    @Test
    fun validEmailAndPasswordEnableSignIn() {
        openSignIn()

        emailField().performTextInput("user@example.com")
        passwordField().performTextInput("password123")

        composeRule.onNodeWithText("Please enter a valid email address").assertDoesNotExist()
        composeRule.onNodeWithText("Password must be at least 8 characters").assertDoesNotExist()
        composeRule.onNodeWithText("Sign In").assertIsEnabled()
    }

    @Test
    fun fixingAnInvalidEmailClearsTheInlineError() {
        openSignIn()

        emailField().performTextInput("not-an-email")
        composeRule.onNodeWithText("Please enter a valid email address").assertIsDisplayed()

        emailField().performTextClearance()
        emailField().performTextInput("user@example.com")

        composeRule.onNodeWithText("Please enter a valid email address").assertDoesNotExist()
    }

    @Test
    fun navigationLinksAreReachableFromSignIn() {
        openSignIn()

        composeRule.onNodeWithText("Forgot password?").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Skip").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Create account").performScrollTo().assertIsDisplayed()
    }
}
