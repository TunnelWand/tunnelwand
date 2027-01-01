package com.tunnelwand

import android.Manifest
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.rule.GrantPermissionRule
import org.junit.Rule
import org.junit.Test

/**
 * PermissionsScreen (feature/onboarding/.../presentation/PermissionsScreen.kt) is now
 * Storage-only: Camera moved to onboarding's QRScannerScreen (requested the instant that
 * screen opens, with its own "permission denied" fallback UI), Notifications moved to
 * feature/files' and feature/player's download-initiation code paths (requested the
 * instant a download actually starts), and Microphone was removed entirely — the WebRTC
 * subsystem it was for is gone and nothing in the app records audio. Storage itself is
 * never a real runtime permission on this screen — see `onStorageToggle(Build.VERSION
 * .SDK_INT > Build.VERSION_CODES.P)` in PermissionsScreen.kt — it's derived purely from
 * the OS version, never routed through a permission launcher, so "Continue" here always
 * advances immediately with no system dialog involved.
 *
 * Camera is still pre-granted via [GrantPermissionRule] so that navigating on to
 * QRScannerScreen (`grantPermissionsAdvancesImmediatelyWhenAlreadyGranted`) doesn't pop
 * a real system dialog — that screen's own contextual request fires the moment it opens.
 */
class PermissionScreenStatesTest {

    @get:Rule
    val permissionRule: GrantPermissionRule = GrantPermissionRule.grant(Manifest.permission.CAMERA)

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    private fun openPermissionsScreen() {
        composeRule.onNodeWithText("Get started").performClick()
        composeRule.onNodeWithTag("privacy_terms_checkbox").performClick()
        composeRule.onNodeWithTag("privacy_policy_checkbox").performClick()
        composeRule.onNodeWithText("Continue").performClick()
        composeRule.onNodeWithText("Storage access").assertIsDisplayed()
    }

    @Test
    fun storageRowIsVisibleWithItsDescription() {
        openPermissionsScreen()

        composeRule.onNodeWithText("TunnelWand needs storage access to save your downloads.")
            .assertIsDisplayed()

        composeRule.onNodeWithText("Storage").assertIsDisplayed()
        composeRule.onNodeWithText("Downloads use app storage on this Android version").assertIsDisplayed()

        // Camera, Notifications and Microphone no longer appear here.
        composeRule.onAllNodesWithText("Camera").assertCountEquals(0)
        composeRule.onAllNodesWithText("Notifications").assertCountEquals(0)
        composeRule.onAllNodesWithText("Microphone").assertCountEquals(0)

        composeRule.onNodeWithText("Continue").assertIsDisplayed()
    }

    @Test
    fun continueAdvancesImmediately() {
        openPermissionsScreen()

        // Storage needs no runtime grant on this Android version, so "Continue" always
        // takes the immediate-advance path — no system dialog, no waiting.
        composeRule.onNodeWithText("Continue").performClick()

        composeRule.onNodeWithText("Scan QR code").assertIsDisplayed()
    }

    @Test
    fun backButtonReturnsToPrivacyTerms() {
        openPermissionsScreen()

        composeRule.onNodeWithContentDescription("Back").performClick()

        composeRule.onNodeWithText("Privacy & terms").assertIsDisplayed()
    }
}
