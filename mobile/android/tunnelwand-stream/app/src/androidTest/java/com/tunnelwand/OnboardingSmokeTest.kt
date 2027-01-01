package com.tunnelwand

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test

class OnboardingSmokeTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun firstLaunchShowsWelcomeScreen() {
        composeRule.onNodeWithText("TunnelWand").assertIsDisplayed()
        composeRule.onNodeWithText("Your desktop. In your pocket.").assertIsDisplayed()
        composeRule.onNodeWithText("Get started").assertIsDisplayed()
    }

    @Test
    fun getStartedOpensPrivacyTerms() {
        composeRule.onNodeWithText("Get started").performClick()

        composeRule.onNodeWithText("Privacy & terms").assertIsDisplayed()
        composeRule.onNodeWithText("Privacy Policy").assertIsDisplayed()
        composeRule.onNodeWithText("Terms of Service").assertIsDisplayed()
    }
}
