package com.tunnelwand

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test

/**
 * PrivacyTermsScreen's "Continue" button is `enabled = termsAccepted && privacyAccepted`
 * (feature/onboarding/.../presentation/PrivacyTermsScreen.kt) — both checkboxes are
 * required, checking only one is not enough. This is enforced purely in Compose
 * (`Button(enabled = ...)`); there's no separate ViewModel-side validation blocking
 * navigation.
 */
class ConsentGatingTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    private fun openPrivacyTerms() {
        composeRule.onNodeWithText("Get started").performClick()
        composeRule.onNodeWithText("Privacy & terms").assertIsDisplayed()
    }

    @Test
    fun continueIsDisabledUntilBothBoxesAreChecked() {
        openPrivacyTerms()

        composeRule.onNodeWithText("Continue").assertIsNotEnabled()

        composeRule.onNodeWithTag("privacy_terms_checkbox").performClick()
        composeRule.onNodeWithText("Continue").assertIsNotEnabled()

        composeRule.onNodeWithTag("privacy_policy_checkbox").performClick()
        composeRule.onNodeWithText("Continue").assertIsEnabled()
    }

    @Test
    fun uncheckingEitherBoxDisablesContinueAgain() {
        openPrivacyTerms()

        composeRule.onNodeWithTag("privacy_terms_checkbox").performClick()
        composeRule.onNodeWithTag("privacy_policy_checkbox").performClick()
        composeRule.onNodeWithText("Continue").assertIsEnabled()

        // Uncheck just the terms box — the pair-requirement should re-gate the button.
        composeRule.onNodeWithTag("privacy_terms_checkbox").performClick()
        composeRule.onNodeWithText("Continue").assertIsNotEnabled()
    }

    @Test
    fun checkingOnlyPrivacyPolicyIsNotEnoughOnItsOwn() {
        openPrivacyTerms()

        composeRule.onNodeWithTag("privacy_policy_checkbox").performClick()
        composeRule.onNodeWithText("Continue").assertIsNotEnabled()
    }

    @Test
    fun acceptingBothAndContinuingReachesTheNextOnboardingScreen() {
        openPrivacyTerms()

        composeRule.onNodeWithTag("privacy_terms_checkbox").performClick()
        composeRule.onNodeWithTag("privacy_policy_checkbox").performClick()
        composeRule.onNodeWithText("Continue").performClick()

        // Privacy & Terms goes straight to Permissions now — the feature-slides
        // pager in between was removed (see OnboardingNavigation.kt).
        composeRule.onNodeWithText("Storage access").assertIsDisplayed()
    }
}
