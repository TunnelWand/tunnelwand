package com.tunnelwand

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.tunnelwand.testutil.FakePairedServerRule
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain

/**
 * DownloadsScreen (feature/downloads/.../DownloadsScreen.kt). Its filter chips
 * ("All"/"Downloading"/"Completed"/"Failed", `DownloadFilter.entries` order) are M3
 * `FilterChip`s whose `selected` state is real Compose semantics, and the selected
 * filter is held in `DownloadsViewModel`'s `_filter` `MutableStateFlow` (not `remember`).
 * `observeDownloads()` is pure local Room with no seed data, so on a fresh install every
 * filter shows the same `TwEmptyState` ("No Downloads" / "Your downloads will appear
 * here") — there's nothing to download without a real paired desktop, so per-filter
 * *content* differences aren't testable here, only the filter UI's own selection state
 * and its (filter-independent) empty-state behavior.
 *
 * Reached through the real UI: the Saved tab, via [FakePairedServerRule].
 */
class DownloadsFilterStateTest {

    private val fakeServerRule = FakePairedServerRule()
    private val composeRule = createAndroidComposeRule<MainActivity>()

    @get:Rule
    val ruleChain: RuleChain = RuleChain.outerRule(fakeServerRule).around(composeRule)

    private fun navigateToDownloads() {
        composeRule.waitUntil(timeoutMillis = 15_000) {
            composeRule.onAllNodesWithTag("nav_saved").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("nav_saved").performClick()
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithText("No Downloads").fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun emptyStateShowsUnderEveryFilter() {
        navigateToDownloads()

        composeRule.onNodeWithText("No Downloads").assertIsDisplayed()
        composeRule.onNodeWithText("Your downloads will appear here").assertIsDisplayed()

        listOf("Downloading", "Completed", "Failed", "All").forEach { filterLabel ->
            composeRule.onNodeWithText(filterLabel).performClick()
            composeRule.onNodeWithText("No Downloads").assertIsDisplayed()
        }
    }

    @Test
    fun selectingAFilterChipMarksItSelectedAndOthersUnselected() {
        navigateToDownloads()

        composeRule.onNodeWithText("All").assertIsSelected()

        composeRule.onNodeWithText("Completed").performClick()

        composeRule.onNodeWithText("Completed").assertIsSelected()
        composeRule.onNodeWithText("All").assertIsNotSelected()
        composeRule.onNodeWithText("Downloading").assertIsNotSelected()
        composeRule.onNodeWithText("Failed").assertIsNotSelected()
    }
}
