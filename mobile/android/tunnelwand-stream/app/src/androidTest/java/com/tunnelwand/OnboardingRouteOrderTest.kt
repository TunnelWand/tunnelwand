package com.tunnelwand

import android.Manifest
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.rule.GrantPermissionRule
import org.junit.Rule
import org.junit.Test

/**
 * Walks the onboarding graph in its real declared order (see
 * `feature/onboarding/.../navigation/OnboardingNavigation.kt`):
 * Welcome -> PrivacyTerms -> Permissions -> QRScanner (-> ManualIP, only reachable with
 * a real successful pairing, so not covered here — see ConnectionHubStateTest/
 * ConnectionErrorActionsTest for the pairing-adjacent flows that don't need a route
 * through onboarding). The feature-slides pager (formerly between PrivacyTerms and
 * Permissions) and the standalone Install Desktop screen (formerly between Permissions
 * and QRScanner — its guidance is now an expandable "Don't have the desktop app?"
 * section on QRScannerScreen itself) were both removed; a successful QR/manual-IP
 * pairing now lands directly on Home instead of a terminal "All Set" screen.
 *
 * Permissions is now Storage-only (Camera moved to QRScannerScreen, Notifications to
 * the first download, Microphone removed entirely — see PermissionsScreen.kt), so
 * tapping "Continue" there never involves a runtime permission dialog. Camera is
 * pre-granted via [GrantPermissionRule] purely so QRScannerScreen's own contextual
 * request (fired the instant that screen opens) doesn't pop a real system dialog here —
 * see PermissionScreenStatesTest for the dedicated coverage of Permissions' own states.
 */
class OnboardingRouteOrderTest {

    @get:Rule
    val permissionRule: GrantPermissionRule = GrantPermissionRule.grant(Manifest.permission.CAMERA)

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    private fun acceptConsentAndContinue() {
        composeRule.onNodeWithTag("privacy_terms_checkbox").performClick()
        composeRule.onNodeWithTag("privacy_policy_checkbox").performClick()
        composeRule.onNodeWithText("Continue").performClick()
    }

    @Test
    fun backNavigationReturnsFromPrivacyTermsToWelcome() {
        // Welcome (start destination)
        composeRule.onNodeWithText("TunnelWand").assertIsDisplayed()
        composeRule.onNodeWithText("Get started").assertIsDisplayed()

        // Welcome -> PrivacyTerms
        composeRule.onNodeWithText("Get started").performClick()
        composeRule.onNodeWithText("Privacy & terms").assertIsDisplayed()

        // PrivacyTerms -> Back -> Welcome (round trip)
        composeRule.onNodeWithContentDescription("Back").performClick()
        composeRule.onNodeWithText("TunnelWand").assertIsDisplayed()
        composeRule.onNodeWithText("Get started").assertIsDisplayed()
    }

    @Test
    fun fullForwardChainReachesQrScannerInOrder() {
        // Welcome -> PrivacyTerms
        composeRule.onNodeWithText("Get started").performClick()
        composeRule.onNodeWithText("Privacy & terms").assertIsDisplayed()

        // PrivacyTerms -> Permissions, only once consent is given (the feature-slides
        // pager formerly here was removed).
        acceptConsentAndContinue()
        composeRule.onNodeWithText("Storage access").assertIsDisplayed()

        // Permissions -> QRScanner (Storage needs no runtime grant on this Android
        // version, so "Continue" always advances immediately; the standalone Install
        // Desktop screen formerly here was folded into QRScanner itself).
        composeRule.onNodeWithText("Continue").performClick()
        composeRule.onNodeWithText("Scan QR code").assertIsDisplayed()
        composeRule.onNodeWithText("Don't have the desktop app?").assertIsDisplayed()
    }

    @Test
    fun backNavigationUnwindsInReverseRouteOrder() {
        composeRule.onNodeWithText("Get started").performClick()
        acceptConsentAndContinue()
        composeRule.onNodeWithText("Storage access").assertIsDisplayed()
        composeRule.onNodeWithText("Continue").performClick()
        composeRule.onNodeWithText("Scan QR code").assertIsDisplayed()

        // QRScanner -> Back -> Permissions
        composeRule.onNodeWithContentDescription("Back").performClick()
        composeRule.onNodeWithText("Storage access").assertIsDisplayed()

        // Permissions -> Back -> PrivacyTerms
        composeRule.onNodeWithContentDescription("Back").performClick()
        composeRule.onNodeWithText("Privacy & terms").assertIsDisplayed()

        // Forward again proves the route order is deterministic/repeatable, not a
        // one-shot artifact of the first pass. Both checkboxes are still checked
        // from the first pass (OnboardingViewModel is graph-scoped and survives the
        // popBackStack above), so just re-tap Continue rather than re-toggling them
        // (which would uncheck and re-disable it).
        composeRule.onNodeWithText("Continue").performClick()
        composeRule.onNodeWithText("Storage access").assertIsDisplayed()
    }
}
