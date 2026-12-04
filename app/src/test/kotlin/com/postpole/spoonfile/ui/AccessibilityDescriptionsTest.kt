package com.postpole.spoonfile.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import org.junit.Assert.assertTrue
import com.postpole.spoonfile.ui.recipe.RatingDialog
import com.postpole.spoonfile.ui.recipe.RecipeEditForm
import com.postpole.spoonfile.ui.recipe.RecipeFormFields
import com.postpole.spoonfile.ui.recipe.ServingsStepper
import com.postpole.spoonfile.ui.recipes.RecipeSearchField
import com.postpole.spoonfile.ui.recipes.TodayPlanCard
import com.postpole.spoonfile.ui.recipes.TodayPlanItem
import com.postpole.spoonfile.ui.theme.SpoonfileTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Icon-only controls on the recipe list, detail and edit screens are found by description and have >= 48dp touch targets. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
class AccessibilityDescriptionsTest {
    @get:Rule val rule = createComposeRule()

    private fun SemanticsNodeInteraction.assertTouchTarget() {
        val bounds = fetchSemanticsNode().touchBoundsInRoot
        val min = 48 * rule.density.density - 0.5f
        assertTrue("touch width ${bounds.width} px", bounds.width >= min)
        assertTrue("touch height ${bounds.height} px", bounds.height >= min)
    }

    @Test
    fun listScreenControlsHaveDescriptions() {
        rule.setContent {
            SpoonfileTheme {
                Column {
                    RecipeSearchField(query = "soup", onQuery = {})
                    TodayPlanCard(
                        items = listOf(TodayPlanItem(1, 2, "Soup")),
                        onOpenRecipe = {},
                        onCook = {},
                        onSeeWeek = {},
                    )
                }
            }
        }
        rule.onNodeWithContentDescription("Clear search").assertIsDisplayed().assertTouchTarget()
        rule.onNodeWithContentDescription("Start cook mode for Soup").assertIsDisplayed().assertTouchTarget()
    }

    @Test
    fun detailScreenControlsHaveDescriptions() {
        rule.setContent {
            SpoonfileTheme {
                Column {
                    ServingsStepper(servings = 4.0, onStep = {})
                    RatingDialog(current = 2, onPick = {}, onDismiss = {})
                }
            }
        }
        rule.onNodeWithContentDescription("Fewer servings").assertIsDisplayed().assertTouchTarget()
        rule.onNodeWithContentDescription("More servings").assertIsDisplayed().assertTouchTarget()
        rule.onNodeWithContentDescription("3 stars").assertIsDisplayed().assertTouchTarget()
    }

    @Test
    fun editScreenStarsHaveDescriptions() {
        rule.setContent {
            SpoonfileTheme {
                Column {
                    RecipeFormFields(
                        form = RecipeEditForm(title = "Soup"),
                        categories = emptyList(),
                        onEdit = {},
                        onTitle = {},
                        onRating = {},
                        onToggleCategory = {},
                        onCreateCategory = {},
                    )
                }
            }
        }
        rule.onNodeWithContentDescription("1 stars").assertTouchTarget()
    }
}
