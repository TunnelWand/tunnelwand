package com.tunnelwand

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import org.junit.After
import org.junit.Rule
import org.junit.Test

/**
 * WelcomeScreen in landscape. `AndroidManifest.xml` declares
 * `android:configChanges="orientation|screenSize|screenLayout|smallestScreenSize"` for
 * MainActivity, so rotation does *not* recreate the Activity — Compose just recomposes
 * with the new `Configuration`, meaning `UiDevice.setOrientationLeft()` is a clean way to
 * do this mid-test without losing Compose/ViewModel state.
 *
 * See LargeFontLayoutSmokeTest's kdoc for the real layout-risk finding (WelcomeScreen has
 * no scroll fallback around its two fixed spacers) — this test checks plain landscape at
 * the default font scale, which is the more realistic real-world combination; the
 * short-viewport clipping risk really shows up when large font scale and landscape are
 * combined, which is intentionally left undocumented-by-test (expected-to-clip) rather
 * than encoded as an assertion.
 */
class LandscapeLayoutSmokeTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    private val device: UiDevice = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())

    @After
    fun restorePortrait() {
        device.setOrientationNatural()
        device.unfreezeRotation()
    }

    @Test
    fun welcomeScreenStaysReadableInLandscape() {
        device.setOrientationLeft()

        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithText("Get started").fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNodeWithText("TunnelWand").assertIsDisplayed()
        composeRule.onNodeWithText("Get started").assertIsDisplayed()
    }
}
