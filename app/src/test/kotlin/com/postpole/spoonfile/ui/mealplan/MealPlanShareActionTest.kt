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
class MealPlanShareActionTest {
    @get:Rule val rule = createComposeRule()

    private var text = 0
    private var image = 0

    private fun show(isPro: Boolean, hasMeals: Boolean = true) {
        rule.setContent {
            SpoonfileTheme { MealPlanShareAction(isPro, hasMeals, { text++ }, { image++ }) }
        }
    }

    @Test fun pro_menuHasImageItem_callbackFiresOnce() {
        show(isPro = true)
        rule.onNodeWithContentDescription("Share week").performClick()
        rule.onNodeWithText("Share as image").assertIsEnabled().performClick()
        assertEquals(1, image)
        assertEquals(0, text)
    }

    @Test fun pro_textItemStillShares() {
        show(isPro = true)
        rule.onNodeWithContentDescription("Share week").performClick()
        rule.onNodeWithText("Share week").performClick()
        assertEquals(1, text)
        assertEquals(0, image)
    }

    @Test fun free_noShareAction() {
        show(isPro = false)
        rule.onNodeWithContentDescription("Share week").assertDoesNotExist()
    }

    @Test fun emptyWeek_imageItemDisabled() {
        show(isPro = true, hasMeals = false)
        rule.onNodeWithContentDescription("Share week").performClick()
        rule.onNodeWithText("Share as image").assertIsNotEnabled()
    }
}
