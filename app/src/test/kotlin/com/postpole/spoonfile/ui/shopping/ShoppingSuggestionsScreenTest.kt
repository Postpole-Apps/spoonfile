package com.postpole.spoonfile.ui.shopping

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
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
class ShoppingSuggestionsScreenTest {
    @get:Rule val rule = createComposeRule()

    private val added = mutableListOf<String>()
    private var taps = 0

    private fun show(suggestions: List<String>, fontScale: Float = 1f) {
        rule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                SpoonfileTheme {
                    AddItemBar(onAdd = { added += it }, suggestions = suggestions, onSuggestionTap = { taps++ })
                }
            }
        }
    }

    @Test
    fun noSuggestionsShownForEmptyField() {
        show(listOf("onions"))
        rule.onNodeWithContentDescription("Use suggestion onions").assertDoesNotExist()
    }

    @Test
    fun tappingSuggestion_fillsFieldKeepingQuantity_andLogsTap() {
        show(listOf("onions"))
        rule.onNodeWithText("Add an item").performTextInput("2 on")
        rule.onNodeWithContentDescription("Use suggestion onions").performClick()
        rule.onNodeWithText("2 onions").assertIsDisplayed()
        assertEquals(1, taps)
        assertEquals(emptyList<String>(), added)
    }

    @Test
    fun suggestionRow_isAtLeast48dp_andVisibleAtFontScale2() {
        show(listOf("onions"), fontScale = 2f)
        rule.onNodeWithText("Add an item").performTextInput("on")
        rule.onNodeWithContentDescription("Use suggestion onions").assertHeightIsAtLeast(48.dp).assertIsDisplayed()
    }
}
