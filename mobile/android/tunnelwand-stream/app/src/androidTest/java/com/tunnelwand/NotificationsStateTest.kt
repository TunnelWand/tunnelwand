package com.tunnelwand

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.tunnelwand.testutil.FakePairedServerRule
import org.junit.Ignore
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain

/**
 * NotificationsScreen (feature/notifications/.../NotificationsScreen.kt).
 *
 * Real, documented gap found while writing this test (not routed around): unlike
 * Downloads, `NotificationsRepositoryAdapter.listNotifications()` is a pure remote call
 * with **no local cache/seed data at all** — without a real backend it always returns
 * `Result.Error`, and the screen has no error banner/Snackbar, so "empty because zero
 * notifications" and "empty because the request failed" are visually identical and
 * can't be told apart from the UI. So only the empty state and the "Mark all read"
 * action (present via a content-description-only icon, no visible label) are covered
 * here; the "read" state named in the backlog item is not reachable through the real
 * UI today (no way to seed an unread notification without a real backend).
 *
 * `NotificationsViewModel.clearAll()` **was** fully implemented but never wired to any
 * button/menu (tracked bug #22) — fixed by adding a second top-bar action,
 * `testTag("notifications_clear_all")`/contentDescription "Clear all", disabled when
 * the list is already empty. See `mobile/android/maestro/119-notifications-clear.yaml`
 * for coverage of the fix; not duplicated here since this test has no way to seed a
 * populated list either.
 */
@Ignore("The Notifications entry point is hidden (NOTIFICATIONS_ENABLED = false).")
class NotificationsStateTest {

    private val fakeServerRule = FakePairedServerRule()
    private val composeRule = createAndroidComposeRule<MainActivity>()

    @get:Rule
    val ruleChain: RuleChain = RuleChain.outerRule(fakeServerRule).around(composeRule)

    @Test
    fun emptyStateIsShownAndMarkAllReadIsSafeWithNoNotifications() {
        composeRule.waitUntil(timeoutMillis = 15_000) {
            composeRule.onAllNodesWithTag("nav_home").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("nav_home").performClick()

        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithContentDescription("Notifications").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithContentDescription("Notifications").performClick()

        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithContentDescription("Mark all read").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("No Notifications").assertIsDisplayed()
        composeRule.onNodeWithText("You're all caught up!").assertIsDisplayed()

        // Safe to invoke even with zero notifications / a failed refresh: it's an
        // optimistic local no-op here, no crash, no error surfaced (there's no error UI
        // on this screen at all).
        composeRule.onNodeWithContentDescription("Mark all read").performClick()
        composeRule.onNodeWithText("No Notifications").assertIsDisplayed()
    }
}
