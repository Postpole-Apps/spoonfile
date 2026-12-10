package com.postpole.spoonfile.ui.recipe

import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.graphics.Color
import com.postpole.spoonfile.data.RecipeEntity
import com.postpole.spoonfile.data.RecipeWithDetails
import com.postpole.spoonfile.ui.theme.SpoonfileTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
class CookStepRestorationTest {
    @get:Rule val rule = createComposeRule()

    private val details = RecipeWithDetails(
        recipe = RecipeEntity(uid = "u", title = "Soup", createdAt = 0, updatedAt = 0),
        ingredients = emptyList(),
        steps = emptyList(),
        categories = emptyList(),
    )

    private fun pages(count: Int) = List(count) { CookPage(it + 1, "Do thing ${it + 1}", null) }

    @Test
    fun stepSurvivesRecreation() {
        val tester = StateRestorationTester(rule)
        tester.setContent {
            SpoonfileTheme {
                CookPager(details, pages(7), 1.0, Color.White, Color.Black, {}, {}, { _, _ -> }, {})
            }
        }
        repeat(3) {
            rule.onNodeWithText("Next step").performClick()
            rule.waitForIdle()
        }
        rule.onNodeWithText("Step 4 of 7").assertExists()

        tester.emulateSavedInstanceStateRestore()
        rule.waitForIdle()

        rule.onNodeWithText("Step 4 of 7").assertExists()
    }

    @Test
    fun clampKeepsIndexInRange() {
        assertEquals(3, clampStepIndex(3, 7))
        assertEquals(6, clampStepIndex(9, 7))
        assertEquals(0, clampStepIndex(-2, 7))
    }

    @Test
    fun clampWithNoStepsDoesNotCrash() {
        assertEquals(0, clampStepIndex(5, 0))
    }
}
