package com.postpole.spoonfile.ui.recipe

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.SaverScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.postpole.spoonfile.data.IngredientEntity
import com.postpole.spoonfile.ui.theme.SpoonfileTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
class CookIngredientsSheetTest {
    @get:Rule val rule = createComposeRule()

    private val ingredients = listOf(
        IngredientEntity(id = 1, position = 0, text = "Dough", isHeader = true),
        IngredientEntity(id = 2, position = 1, text = "100 g flour"),
        IngredientEntity(id = 3, position = 2, text = "2 eggs"),
    )

    private fun show(initial: Set<Long> = emptySet()) {
        rule.setContent {
            var checked by remember { mutableStateOf(initial) }
            SpoonfileTheme {
                CookIngredientsSheet(
                    ingredients = ingredients,
                    scale = 2.0,
                    checkedIds = checked,
                    onToggle = { id, on -> checked = if (on) checked + id else checked - id },
                    onDismiss = {},
                )
            }
        }
    }

    @Test
    fun headerRowIsNotACheckbox() {
        show()
        rule.onNodeWithText("Dough").assertExists()
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Role))
    }

    @Test
    fun tappingAnIngredientChecksIt() {
        show()
        rule.onNodeWithText("200 g flour").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("200 g flour")
            .assertIsOn()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox))
        rule.onNodeWithText("4 eggs").assertIsOff()
    }

    @Test
    fun tappingAgainUnchecksIt() {
        show()
        rule.onNodeWithText("200 g flour").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("200 g flour").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("200 g flour").assertIsOff()
    }

    @Test
    fun checkedIdsAreHonouredOnFirstComposition() {
        show(initial = setOf(3L))
        rule.onNodeWithText("4 eggs").assertIsOn()
        rule.onNodeWithText("200 g flour").assertIsOff()
    }

    @Test
    fun scaledTextIsShown() {
        show()
        rule.onNodeWithText("200 g flour").assertExists()
        rule.onNodeWithText("100 g flour").assertDoesNotExist()
    }

    @Test
    fun saverRoundTripsIds() {
        val ids = setOf(2L, 3L, 99L)
        val scope = object : SaverScope {
            override fun canBeSaved(value: Any) = true
        }
        val saved = with(CheckedIdsSaver) { scope.save(ids) }
        assertEquals(ids, CheckedIdsSaver.restore(saved!!))
    }
}
