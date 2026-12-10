package com.postpole.spoonfile.ui.recipe

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.postpole.spoonfile.data.IngredientEntity
import com.postpole.spoonfile.domain.UnitSystem
import com.postpole.spoonfile.ui.theme.SpoonfileTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The Cook mode ingredient list converts at display time only; the stored entities are never touched. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
class CookIngredientUnitsTest {
    @get:Rule val rule = createComposeRule()

    private val ingredients = listOf(
        IngredientEntity(id = 1, position = 0, text = "2 cups milk"),
        IngredientEntity(id = 2, position = 1, text = "1 lb butter"),
        IngredientEntity(id = 3, position = 2, text = "1 cup flour"),
        IngredientEntity(id = 4, position = 3, text = "250 g sugar"),
        IngredientEntity(id = 5, position = 4, text = "salt to taste"),
    )

    private fun show(units: UnitSystem) {
        rule.setContent {
            SpoonfileTheme {
                CookIngredientsSheet(
                    ingredients = ingredients,
                    scale = 1.0,
                    checkedIds = emptySet(),
                    onToggle = { _, _ -> },
                    onDismiss = {},
                    units = units,
                )
            }
        }
    }

    @Test
    fun metricShowsConvertedLines() {
        show(UnitSystem.METRIC)
        rule.onNodeWithText("475 ml milk").assertExists()
        rule.onNodeWithText("454 g butter").assertExists()
        rule.onNodeWithText("1 cup flour").assertExists()
        rule.onNodeWithText("250 g sugar").assertExists()
        rule.onNodeWithText("salt to taste").assertExists()
        rule.onNodeWithText("2 cups milk").assertDoesNotExist()
    }

    @Test
    fun usShowsConvertedLines() {
        show(UnitSystem.US)
        rule.onNodeWithText("8.8 oz sugar").assertExists()
        rule.onNodeWithText("1 lb butter").assertExists()
    }

    @Test
    fun asWrittenShowsStoredLines() {
        show(UnitSystem.AS_WRITTEN)
        rule.onNodeWithText("2 cups milk").assertExists()
        rule.onNodeWithText("1 lb butter").assertExists()
        rule.onNodeWithText("250 g sugar").assertExists()
    }

    @Test
    fun storedTextIsNotChanged() {
        show(UnitSystem.METRIC)
        rule.waitForIdle()
        assertEquals("2 cups milk", ingredients[0].text)
        assertEquals("1 lb butter", ingredients[1].text)
    }
}
