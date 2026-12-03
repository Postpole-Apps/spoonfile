package com.postpole.spoonfile.ui.importer

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.postpole.spoonfile.ui.recipe.RecipeEditForm
import com.postpole.spoonfile.ui.theme.SpoonfileTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
class ImportPreviewScreenTest {
    @get:Rule val rule = createComposeRule()

    private var closes = 0

    private val noIngredients = "This recipe has no ingredients. Add them below, or save and finish later."
    private val noSteps = "This recipe has no steps. Add them below, or save and finish later."
    private val noBoth = "This recipe has no ingredients or steps. Add them below, or save and finish later."

    private fun show(form: RecipeEditForm, isDirty: Boolean = false) {
        closes = 0
        rule.setContent {
            SpoonfileTheme {
                ImportPreviewContent(
                    form = form,
                    photo = null,
                    categories = emptyList(),
                    suggestedCategories = emptyList(),
                    selectedSuggestions = emptySet(),
                    isDirty = isDirty,
                    onClose = { closes++ },
                    onSave = {},
                    onEdit = {},
                    onTitle = {},
                    onRating = {},
                    onToggleCategory = {},
                    onCreateCategory = {},
                    onToggleSuggestion = {},
                    onRemovePhoto = {},
                )
            }
        }
    }

    private fun form(ingredients: String, steps: String) =
        RecipeEditForm(title = "Soup", ingredients = ingredients, steps = steps)

    @Test
    fun bannerShowsForMissingIngredientsOnly() {
        show(form(ingredients = "  \n", steps = "Boil"))
        rule.onNodeWithText(noIngredients).assertIsDisplayed()
    }

    @Test
    fun bannerShowsForMissingStepsOnly() {
        show(form(ingredients = "Water", steps = ""))
        rule.onNodeWithText(noSteps).assertIsDisplayed()
    }

    @Test
    fun bannerShowsWhenBothAreMissing() {
        show(form(ingredients = "", steps = ""))
        rule.onNodeWithText(noBoth).assertIsDisplayed()
    }

    @Test
    fun bannerHiddenWhenBothFieldsHaveText() {
        show(form(ingredients = "# Base", steps = "Boil"))
        rule.onNodeWithText(noIngredients).assertDoesNotExist()
        rule.onNodeWithText(noSteps).assertDoesNotExist()
        rule.onNodeWithText(noBoth).assertDoesNotExist()
    }

    @Test
    fun closeOnCleanPreviewCallsOnClose() {
        show(form("Water", "Boil"), isDirty = false)
        rule.onNodeWithContentDescription("Cancel").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Leave without saving?").assertDoesNotExist()
        assertEquals(1, closes)
    }

    @Test
    fun closeOnDirtyPreviewShowsDialogAndKeepEditingStays() {
        show(form("Water", "Boil"), isDirty = true)
        rule.onNodeWithContentDescription("Cancel").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Leave without saving?").assertIsDisplayed()
        assertEquals(0, closes)
        rule.onNodeWithText("Keep editing").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Leave without saving?").assertDoesNotExist()
        rule.onNodeWithText("Soup").assertIsDisplayed()
        assertEquals(0, closes)
    }

    @Test
    fun leaveOnDialogCallsOnClose() {
        show(form("Water", "Boil"), isDirty = true)
        rule.onNodeWithContentDescription("Cancel").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Leave").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Leave without saving?").assertDoesNotExist()
        assertEquals(1, closes)
    }
}
