package com.postpole.spoonfile.ui.mealplan

import android.content.Context
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.postpole.spoonfile.R
import com.postpole.spoonfile.ui.theme.SpoonfileTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
class MealPlanShareMenuTest {
    @get:Rule val rule = createComposeRule()

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val shareCd get() = context.getString(R.string.meal_plan_share)
    private val imageLabel get() = context.getString(R.string.detail_share_image)

    private fun show(isPro: Boolean, hasMeals: Boolean = true, onText: () -> Unit = {}, onImage: () -> Unit = {}) {
        rule.setContent {
            SpoonfileTheme { MealPlanShareMenu(isPro, hasMeals, onText, onImage) }
        }
    }

    @Test fun free_noShareAction() {
        show(isPro = false)
        rule.onNodeWithContentDescription(shareCd).assertDoesNotExist()
    }

    @Test fun pro_menuHasImageItem_andCallbackFiresOnce() {
        var taps = 0
        var textTaps = 0
        show(isPro = true, onText = { textTaps++ }, onImage = { taps++ })
        rule.onNodeWithContentDescription(shareCd).performClick()
        rule.onNodeWithText(imageLabel).assertIsEnabled().performClick()
        assertEquals(1, taps)
        assertEquals(0, textTaps)
    }

    @Test fun pro_emptyWeek_imageItemDisabled() {
        var taps = 0
        show(isPro = true, hasMeals = false, onImage = { taps++ })
        rule.onNodeWithContentDescription(shareCd).performClick()
        rule.onNodeWithText(imageLabel).assertIsNotEnabled()
        assertEquals(0, taps)
    }
}
