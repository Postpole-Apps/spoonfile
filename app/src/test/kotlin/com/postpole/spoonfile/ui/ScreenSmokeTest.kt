package com.postpole.spoonfile.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.postpole.spoonfile.data.RecipeEntity
import com.postpole.spoonfile.data.RecipeWithDetails
import com.postpole.spoonfile.data.StepEntity
import com.postpole.spoonfile.ui.recipe.CookPager
import com.postpole.spoonfile.ui.recipe.RecipeEditForm
import com.postpole.spoonfile.ui.recipe.RecipeFormFields
import com.postpole.spoonfile.ui.recipe.ServingsStepper
import com.postpole.spoonfile.ui.recipe.clampStepIndex
import com.postpole.spoonfile.ui.recipe.cookPages
import com.postpole.spoonfile.ui.recipes.RecipeGridCard
import com.postpole.spoonfile.ui.recipes.RecipeRow
import com.postpole.spoonfile.ui.theme.SpoonfileTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.ParameterizedRobolectricTestRunner.Parameters
import org.robolectric.annotation.Config

/**
 * Composes the Hilt-free building blocks of the recipe screens (list row and grid card, detail servings,
 * edit form, cook mode) with the awkward data real users produce. A throw on any fixture fails the build.
 * Full screens that need a Hilt ViewModel are covered through the stateless pieces they are made of.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(sdk = [34])
class ScreenSmokeTest(private val name: String, private val details: RecipeWithDetails) {
    @get:Rule val rule = createComposeRule()

    companion object {
        private fun recipe(title: String, imageFile: String? = null, servings: Double? = 4.0) = RecipeEntity(
            id = 1, uid = "u", title = title, imageFile = imageFile, servings = servings, createdAt = 0, updatedAt = 0,
        )

        private fun fixture(r: RecipeEntity, steps: List<String> = emptyList()) = RecipeWithDetails(
            recipe = r,
            ingredients = emptyList(),
            steps = steps.mapIndexed { i, t -> StepEntity(id = i + 1L, recipeId = 1, position = i, text = t) },
            categories = emptyList(),
        )

        @JvmStatic
        @Parameters(name = "{0}")
        fun fixtures(): List<Array<Any>> = listOf(
            arrayOf("long title, nothing else", fixture(recipe("T".repeat(300)))),
            arrayOf("missing photo file", fixture(recipe("Soup", imageFile = "gone.jpg"), listOf("Stir"))),
            arrayOf("servings zero", fixture(recipe("Soup", servings = 0.0), listOf("Stir"))),
            arrayOf("servings null", fixture(recipe("Soup", servings = null), listOf("Stir"))),
        )
    }

    private val load: suspend (String, Int) -> androidx.compose.ui.graphics.ImageBitmap? = { _, _ -> null }

    @Test fun recipeRowAndGridCardRender() {
        rule.setContent {
            SpoonfileTheme {
                Column {
                    RecipeRow(details.recipe, load) {}
                    RecipeGridCard(details.recipe, load) {}
                }
            }
        }
        rule.waitForIdle()
    }

    @Test fun servingsStepperRendersForAnyServings() {
        rule.setContent { SpoonfileTheme { ServingsStepper(details.recipe.servings ?: 0.0, onStep = {}) } }
        rule.waitForIdle()
    }

    @Test fun editFormRenders() {
        val form = RecipeEditForm(
            title = details.recipe.title,
            servings = details.recipe.servings?.toString().orEmpty(),
            imageFile = details.recipe.imageFile,
            loaded = true,
        )
        rule.setContent {
            SpoonfileTheme {
                Column { RecipeFormFields(form, emptyList(), {}, {}, {}, {}, {}) }
            }
        }
        rule.waitForIdle()
    }

    @Test fun cookModeRendersOrFallsBackWithoutSteps() {
        val pages = cookPages(details)
        if (pages.isEmpty()) {
            // CookModeScreen shows its "no steps" state instead of the pager; the index clamp must stay safe.
            assertEquals(0, clampStepIndex(5, pages.size))
            return
        }
        rule.setContent {
            SpoonfileTheme {
                Column(Modifier.fillMaxSize()) {
                    CookPager(details, pages, 1.0, Color.White, Color.Black, {}, {}, { _, _ -> }, {})
                }
            }
        }
        rule.onNodeWithText(pages.first().text).assertExists()
    }
}
