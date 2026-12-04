package com.postpole.spoonfile.ui.recipe

import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.postpole.spoonfile.data.RecipeEntity
import com.postpole.spoonfile.ui.recipes.RecipeSearchField
import com.postpole.spoonfile.ui.theme.SpoonfileTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AccessibilityTargetsTest {
    @get:Rule val rule = createComposeRule()

    /** Touch bounds include the padding Material adds to reach the minimum interactive size. */
    private fun assertTouchTarget48(cd: String) {
        val bounds = rule.onNodeWithContentDescription(cd).fetchSemanticsNode().touchBoundsInRoot
        val min = with(rule.density) { 48.dp.toPx() } - 0.5f
        assertTrue("$cd touch width ${bounds.width}", bounds.width >= min)
        assertTrue("$cd touch height ${bounds.height}", bounds.height >= min)
    }

    @Test fun sourceLink_isAtLeast48dpTall() {
        val recipe = RecipeEntity(
            uid = "u", title = "t", sourceName = "Site", sourceUrl = "https://example.com", createdAt = 1, updatedAt = 1,
        )
        rule.setContent { SpoonfileTheme { SourceLine(recipe) {} } }
        rule.onNodeWithText("Source: Site").assertHeightIsAtLeast(48.dp)
    }

    @Test fun servingsButtons_foundByDescription_andAtLeast48dp() {
        rule.setContent { SpoonfileTheme { ServingsStepper(4.0) {} } }
        for (cd in listOf("Fewer servings", "More servings")) {
            assertTouchTarget48(cd)
        }
    }

    @Test fun ratingStars_foundByDescription_andAtLeast48dp() {
        rule.setContent { SpoonfileTheme { RatingDialog(current = 2, onPick = {}, onDismiss = {}) } }
        for (n in 1..5) {
            assertTouchTarget48("$n stars")
        }
    }

    @Test fun searchClear_isAtLeast48dp() {
        rule.setContent { SpoonfileTheme { RecipeSearchField("soup") {} } }
        assertTouchTarget48("Clear search")
    }
}
