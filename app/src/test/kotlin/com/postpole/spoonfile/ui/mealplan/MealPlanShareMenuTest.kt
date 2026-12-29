package com.postpole.spoonfile.ui.mealplan

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.postpole.spoonfile.ui.theme.SpoonfileTheme
import java.util.concurrent.atomic.AtomicInteger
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

    private val text = AtomicInteger()
    private val image = AtomicInteger()

    private fun show(isPro: Boolean, canShareImage: Boolean = true) {
        rule.setContent {
            SpoonfileTheme { MealPlanShareMenu(isPro, canShareImage, { text.incrementAndGet() }, { image.incrementAndGet() }) }
        }
    }

    @Test fun pro_menuHasBothItems_andImageCallbackFiresOnce() {
        show(isPro = true)
        rule.onNodeWithContentDescription("Share week").performClick()
        rule.onNodeWithText("Share week").assertIsEnabled()
        rule.onNodeWithText("Share as image").assertIsEnabled().performClick()
        rule.waitForIdle()
        assertEquals(1, image.get())
        assertEquals(0, text.get())
    }

    @Test fun pro_textItemStillWorks() {
        show(isPro = true)
        rule.onNodeWithContentDescription("Share week").performClick()
        rule.onNodeWithText("Share week").performClick()
        rule.waitForIdle()
        assertEquals(1, text.get())
        assertEquals(0, image.get())
    }

    @Test fun pro_emptyWeek_disablesImageItem() {
        show(isPro = true, canShareImage = false)
        rule.onNodeWithContentDescription("Share week").performClick()
        rule.onNodeWithText("Share as image").assertIsNotEnabled()
    }

    @Test fun free_noShareMenu() {
        show(isPro = false)
        rule.onNodeWithContentDescription("Share week").assertDoesNotExist()
    }
}
