package com.postpole.spoonfile.ui.recipes

import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.postpole.spoonfile.ui.theme.SpoonfileTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NoResultsTest {
    @get:Rule val rule = createComposeRule()

    private fun show(noFavouritesYet: Boolean, hasActiveFilters: Boolean, onClear: () -> Unit = {}) {
        rule.setContent {
            SpoonfileTheme { NoResultsBlock(noFavouritesYet, hasActiveFilters, onClear) }
        }
    }

    @Test fun noResults_search_showsGenericTextAndButton() {
        show(noFavouritesYet = false, hasActiveFilters = true)
        rule.onNodeWithText("No recipes match.").assertIsDisplayed()
        rule.onNodeWithText("Clear search and filters").assertIsDisplayed()
    }

    @Test fun noResults_favouritesOnly_showsFavouritesTextAndButton() {
        show(noFavouritesYet = true, hasActiveFilters = true)
        rule.onNodeWithText("No favourites yet. Open a recipe and tap the heart.").assertIsDisplayed()
        rule.onNodeWithText("Clear search and filters").assertIsDisplayed()
    }

    @Test fun noResults_noFilters_showsNoButton() {
        show(noFavouritesYet = false, hasActiveFilters = false)
        rule.onNodeWithText("No recipes match.").assertIsDisplayed()
        assertEquals(0, rule.onAllNodesWithText("Clear search and filters").fetchSemanticsNodes().size)
    }

    @Test fun noResults_buttonTap_callsOnClear_once() {
        var clears = 0
        show(noFavouritesYet = false, hasActiveFilters = true, onClear = { clears++ })
        rule.onNodeWithText("Clear search and filters").performClick()
        rule.waitForIdle()
        assertEquals(1, clears)
    }

    @Test fun noResults_button_isAtLeast48dpTall() {
        show(noFavouritesYet = false, hasActiveFilters = true)
        rule.onNodeWithText("Clear search and filters").assertHeightIsAtLeast(48.dp)
    }
}
