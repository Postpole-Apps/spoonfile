package com.postpole.spoonfile.ui.mealplan

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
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

    private fun show(isPro: Boolean, hasMeals: Boolean = true, onText: () -> Unit = {}, onImage: () -> Unit = {}) {
        rule.setContent {
            SpoonfileTheme { MealPlanShareMenu(isPro, hasMeals, onText, onImage) }
        }
    }

    @Test fun pro_menuHasImageItem_andCallbackFiresOnce() {
        var image = 0
        var text = 0
        show(isPro = true, onText = { text++ }, onImage = { image++ })
        rule.onNodeWithContentDescription("Share week").performClick()
        rule.onNodeWithText("Share as image").assertIsEnabled().performClick()
        assertEquals(1, image)
        assertEquals(0, text)
    }

    @Test fun pro_emptyWeek_imageItemDisabled() {
        show(isPro = true, hasMeals = false)
        rule.onNodeWithContentDescription("Share week").performClick()
        rule.onNodeWithText("Share as image").assertIsNotEnabled()
        rule.onNodeWithText("Share as text").assertIsEnabled()
    }

    @Test fun free_noShareButton() {
        show(isPro = false)
        rule.onNodeWithContentDescription("Share week").assertDoesNotExist()
        rule.onNodeWithText("Share as image").assertDoesNotExist()
    }
}
