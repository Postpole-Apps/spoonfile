package com.postpole.spoonfile.ui.recipe

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.postpole.spoonfile.R
import com.postpole.spoonfile.data.IngredientEntity
import com.postpole.spoonfile.data.RecipeEntity
import com.postpole.spoonfile.data.RecipeWithDetails
import com.postpole.spoonfile.data.StepEntity
import com.postpole.spoonfile.ui.theme.SpoonfileTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Wide (tablet / landscape) versus narrow (phone portrait) layouts of recipe detail and Cook mode. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WideLayoutTest {
    @get:Rule val rule = createComposeRule()

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private val recipe = RecipeEntity(id = 1, uid = "u", title = "Pancakes", createdAt = 0, updatedAt = 0)
    private val details = RecipeWithDetails(
        recipe,
        listOf(IngredientEntity(id = 1, recipeId = 1, position = 0, text = "2 cups milk")),
        listOf(StepEntity(id = 1, recipeId = 1, position = 0, text = "Whisk the eggs")),
        emptyList(),
    )

    private fun showDetail() {
        val state = RecipeDetailUiState(loading = false, details = details)
        rule.setContent {
            SpoonfileTheme(darkTheme = false) { DetailBody(state, { _, _ -> null }, {}) }
        }
    }

    private fun showCook(widthDp: Int) {
        val pages = listOf(CookPage(1, "Whisk the eggs", null), CookPage(2, "Fold in the ricotta", null))
        rule.setContent {
            SpoonfileTheme(darkTheme = false) {
                Box(Modifier.size(width = widthDp.dp, height = 800.dp)) {
                    CookPager(details, pages, 1.0, Color.White, Color.Black, {}, {}, { _, _ -> }, {})
                }
            }
        }
    }

    @Config(sdk = [34], qualifiers = "w840dp-h900dp-xhdpi")
    @Test fun detail_wide_showsIngredientsAndStepsSideBySide() {
        showDetail()
        rule.onNodeWithTag("detail_wide").assertExists()
        val ingredients = rule.onNodeWithTag("detail_ingredients_column").assertIsDisplayed().fetchSemanticsNode()
        val steps = rule.onNodeWithTag("detail_steps_column").assertIsDisplayed().fetchSemanticsNode()
        assertTrue("columns sit side by side", ingredients.boundsInRoot.right <= steps.boundsInRoot.left)
        assertTrue("columns share a top edge", ingredients.boundsInRoot.top == steps.boundsInRoot.top)
    }

    @Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
    @Test fun detail_narrow_isSingleColumn() {
        showDetail()
        rule.onNodeWithTag("detail_narrow").assertExists()
        rule.onNodeWithTag("detail_ingredients_column").assertDoesNotExist()
        rule.onNodeWithTag("detail_steps_column").assertDoesNotExist()
        rule.onNodeWithText("2 cups milk").assertExists()
    }

    @Config(sdk = [34], qualifiers = "w840dp-h900dp-xhdpi")
    @Test fun cook_wide_hasIngredientsPanelAndReachableButtons() {
        showCook(840)
        rule.onNodeWithTag("cook_wide").assertExists()
        rule.onNodeWithTag("cook_ingredients_panel").assertIsDisplayed()
        rule.onNodeWithText("2 cups milk").assertIsDisplayed()
        rule.onNodeWithText(context.getString(R.string.cook_next)).assertIsDisplayed()
        rule.onNodeWithText(context.getString(R.string.cook_back)).assertIsDisplayed()
        // Step text never runs wider than the readable cap.
        val step = rule.onNodeWithText("Whisk the eggs").fetchSemanticsNode()
        val maxPx = with(rule.density) { 640.dp.toPx() }
        assertTrue("step text <= 640dp", step.boundsInRoot.width <= maxPx + 0.5f)
    }

    @Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
    @Test fun cook_narrow_hasNoPanelAndKeepsIngredientsButton() {
        showCook(360)
        rule.onNodeWithTag("cook_narrow").assertExists()
        rule.onNodeWithTag("cook_ingredients_panel").assertDoesNotExist()
        rule.onNodeWithText(context.getString(R.string.cook_ingredients)).assertIsDisplayed()
        rule.onNodeWithText(context.getString(R.string.cook_next)).assertIsDisplayed()
    }
}
