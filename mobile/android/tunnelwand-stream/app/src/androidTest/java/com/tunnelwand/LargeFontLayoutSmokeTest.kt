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
 * WelcomeScreen (feature/onboarding/.../presentation/WelcomeScreen.kt) needs no backend
 * and matches OnboardingSmokeTest's baseline strings, making it the simplest real screen
 * to layout-smoke-test at a large font scale.
 *
 * Real layout risk found while writing this test: WelcomeScreen is a plain `Column` with
 * **no `verticalScroll`** — two `Spacer(weight(1f))`s bracket a fixed-`160.dp` icon
 * circle, title, subtitle, and a fixed-`56.dp` button. All text uses raw `fontSize = X.sp`
 * (which scales with the system font setting), while the icon box and button height do
 * not. At an aggressive scale (and worse, combined with landscape's short viewport) the
 * flexible spacers can hit zero and the fixed-size elements can get clipped or pushed
 * off-screen — there's no scroll fallback. This test uses a moderate 1.3x scale
 * specifically to stay within the screen's survivable range while still exercising the
 * font-scale code path; it deliberately does not assert at an extreme scale (e.g. 2.0x)
 * since that's expected-to-clip material, not a smoke check — flagging that combination
 * as a real design gap rather than encoding a flaky/expected-fail test.
 *
 * `android:configChanges` for MainActivity does not include `fontScale`, so changing the
 * system font scale via `settings put` triggers a normal OS-driven Activity recreation;
 * `ActivityScenario` tracks that recreation transparently. The font scale is reset in
 * `@After` regardless of test outcome so it doesn't leak into other tests or the device's
 * real settings.
 */
class LargeFontLayoutSmokeTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    private val device: UiDevice = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())

    @After
    fun resetFontScale() {
        device.executeShellCommand("settings put system font_scale 1.0")
    }

    @Test
    fun welcomeScreenStaysReadableAtLargeFontScale() {
        device.executeShellCommand("settings put system font_scale 1.3")

        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithText("Get started").fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNodeWithText("TunnelWand").assertIsDisplayed()
        composeRule.onNodeWithText("Your desktop. In your pocket.").assertIsDisplayed()
        composeRule.onNodeWithText("Get started").assertIsDisplayed()
    }
}
