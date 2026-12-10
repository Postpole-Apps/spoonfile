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

/** The Cook mode ingredient list shows the chosen units; the stored ingredient text is never changed. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
class CookIngredientsUnitsTest {
    @get:Rule val rule = createComposeRule()

    private val ingredients = listOf(
        IngredientEntity(id = 1, position = 0, text = "2 cups milk"),
        IngredientEntity(id = 2, position = 1, text = "1 lb butter"),
        IngredientEntity(id = 3, position = 2, text = "1 cup flour"),
        IngredientEntity(id = 4, position = 3, text = "salt to taste"),
        IngredientEntity(id = 5, position = 4, text = "250 g sugar"),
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

    @Test fun metric_showsConvertedLines() {
        show(UnitSystem.METRIC)
        rule.onNodeWithText("475 ml milk").assertExists()
        rule.onNodeWithText("454 g butter").assertExists()
        rule.onNodeWithText("1 cup flour").assertExists()
        rule.onNodeWithText("salt to taste").assertExists()
        rule.onNodeWithText("250 g sugar").assertExists()
    }

    @Test fun us_showsConvertedLines() {
        show(UnitSystem.US)
        rule.onNodeWithText("8.8 oz sugar").assertExists()
        rule.onNodeWithText("2 cups milk").assertExists()
    }

    @Test fun asWritten_showsTheStoredLines() {
        show(UnitSystem.AS_WRITTEN)
        for (line in ingredients.map { it.text }) rule.onNodeWithText(line).assertExists()
    }

    @Test fun storedTextIsNotChanged() {
        show(UnitSystem.METRIC)
        assertEquals(
            listOf("2 cups milk", "1 lb butter", "1 cup flour", "salt to taste", "250 g sugar"),
            ingredients.map { it.text },
        )
    }
}
