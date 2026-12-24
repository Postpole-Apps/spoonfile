package com.postpole.spoonfile.ui.recipes

import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.postpole.spoonfile.data.RecipeEntity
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
class SurpriseMeRowTest {
    @get:Rule val rule = createComposeRule()

    private val pick = RecipeEntity(id = 7, uid = "u7", title = "Lemon pasta", createdAt = 1, updatedAt = 1)

    @Test fun hiddenWithZeroRecipes() {
        rule.setContent { SpoonfileTheme { SurpriseMeRow(0, null, {}, {}) } }
        rule.onNodeWithText("Surprise me").assertDoesNotExist()
    }

    @Test fun hiddenWithOneRecipe() {
        rule.setContent { SpoonfileTheme { SurpriseMeRow(1, null, {}, {}) } }
        rule.onNodeWithText("Surprise me").assertDoesNotExist()
    }

    @Test fun shownWithTwo_is48dp_hasContentDescription_andFiresOnce() {
        var taps = 0
        rule.setContent { SpoonfileTheme { SurpriseMeRow(2, null, { taps++ }, {}) } }
        rule.onNodeWithContentDescription("Pick a random recipe from the list below")
            .assertIsDisplayed().assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(1, taps)
    }

    @Test fun resultCard_tapOpensRecipe_andTryAnotherFiresOnce() {
        val opened = mutableListOf<Long>()
        var again = 0
        rule.setContent { SpoonfileTheme { SurpriseMeRow(5, pick, { again++ }, { opened += it }) } }
        rule.onNodeWithContentDescription("Open Lemon pasta").assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(listOf(7L), opened)
        rule.onNodeWithText("Try another").assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(1, again)
    }
}
