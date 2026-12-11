package com.postpole.spoonfile.ui.recipes

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.postpole.spoonfile.ui.theme.SpoonfileTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class QuickFilterChipsTest {
    @get:Rule val rule = createComposeRule()

    @Test fun chips_toggle_andClearResets() {
        var quick by mutableStateOf(false)
        var uncooked by mutableStateOf(false)
        rule.setContent {
            SpoonfileTheme {
                androidx.compose.foundation.layout.Column {
                    QuickFilterChips(quick, uncooked, { quick = !quick }, { uncooked = !uncooked })
                    NoResultsBlock(false, quick || uncooked) {
                        quick = false
                        uncooked = false
                    }
                }
            }
        }
        rule.onNodeWithText("Under 30 min").performClick()
        rule.onNodeWithText("Not cooked yet").performClick()
        rule.onNodeWithText("Under 30 min").assertIsSelected()
        rule.onNodeWithText("Not cooked yet").assertIsSelected()
        rule.onNodeWithText("Clear search and filters").assertIsDisplayed().performClick()
        rule.onNodeWithText("Under 30 min").assertIsNotSelected()
        rule.onNodeWithText("Not cooked yet").assertIsNotSelected()
    }
}
