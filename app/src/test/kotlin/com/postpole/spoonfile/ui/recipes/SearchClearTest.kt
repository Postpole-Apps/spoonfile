package com.postpole.spoonfile.ui.recipes

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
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
class SearchClearTest {
    @get:Rule val rule = createComposeRule()

    private var query by mutableStateOf("")

    private fun show(initial: String) {
        query = initial
        rule.setContent { SpoonfileTheme { RecipeSearchField(query) { query = it } } }
    }

    @Test fun searchField_emptyQuery_showsNoClearButton() {
        show("")
        assertEquals(0, rule.onAllNodesWithContentDescription("Clear search").fetchSemanticsNodes().size)
    }

    @Test fun searchField_withText_showsClearButton_andTapEmptiesIt() {
        show("soup")
        rule.onNodeWithContentDescription("Clear search").performClick()
        rule.waitForIdle()
        assertEquals("", query)
        assertEquals(0, rule.onAllNodesWithContentDescription("Clear search").fetchSemanticsNodes().size)
    }

    @Test fun searchField_clearButton_hasContentDescription() {
        show("soup")
        rule.onNodeWithContentDescription("Clear search").assertIsDisplayed()
    }
}
