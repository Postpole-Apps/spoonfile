package com.postpole.spoonfile.ui.mealplan

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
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
class MealPlanShareMenuTest {
    @get:Rule val rule = createComposeRule()

    private var text = 0
    private var image = 0

    private fun show(isPro: Boolean, hasMeals: Boolean) {
        rule.setContent {
            SpoonfileTheme {
                MealPlanShareMenu(isPro, hasMeals, onShareText = { text++ }, onShareImage = { image++ })
            }
        }
    }

    @Test fun pro_menuHasBothItems_imageFiresOnce() {
        show(isPro = true, hasMeals = true)
        rule.onNodeWithTag("meal_plan_share").performClick()
        rule.onNodeWithTag("meal_plan_share_text").assertIsEnabled()
        rule.onNodeWithTag("meal_plan_share_image").assertIsEnabled().performClick()
        assertEquals(1, image)
        assertEquals(0, text)
    }

    @Test fun pro_emptyWeek_imageDisabled_textStillWorks() {
        show(isPro = true, hasMeals = false)
        rule.onNodeWithTag("meal_plan_share").performClick()
        rule.onNodeWithTag("meal_plan_share_image").assertIsNotEnabled()
        rule.onNodeWithTag("meal_plan_share_text").performClick()
        assertEquals(1, text)
        assertEquals(0, image)
    }

    @Test fun free_noShareMenu() {
        show(isPro = false, hasMeals = true)
        rule.onNodeWithTag("meal_plan_share").assertDoesNotExist()
        rule.onNodeWithTag("meal_plan_share_image").assertDoesNotExist()
    }
}
