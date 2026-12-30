package com.postpole.spoonfile.ui.recipe

import android.content.Context
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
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
class MealPlanDemoSheetTest {
    @get:Rule val rule = createComposeRule()

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    /** Mirrors the screen: the sheet exists only when the free-user event has been handled. */
    private fun show(showDemo: Boolean, onSeePro: () -> Unit = {}) {
        rule.setContent {
            SpoonfileTheme {
                var visible by remember { mutableStateOf(showDemo) }
                Text("DETAIL")
                if (visible) MealPlanDemoSheet(title = "Lemon soup", onSeePro = onSeePro, onDismiss = { visible = false })
            }
        }
    }

    @Test fun free_showsSheetWithTitleSlotPitchAndCta() {
        show(showDemo = true)
        rule.onNodeWithTag("meal_plan_demo_sheet").assertIsDisplayed()
        rule.onNodeWithText("Lemon soup").assertIsDisplayed()
        rule.onNodeWithText(context.getString(R.string.detail_meal_plan_demo_pitch)).assertIsDisplayed()
        rule.onNodeWithText(context.getString(R.string.pro_prompt_see_pro)).assertIsDisplayed()
    }

    @Test fun pro_showsNoSheet() {
        show(showDemo = false)
        rule.onNodeWithTag("meal_plan_demo_sheet").assertDoesNotExist()
        rule.onNodeWithText(context.getString(R.string.pro_prompt_see_pro)).assertDoesNotExist()
    }

    @Test fun cta_firesCallbackOnce() {
        var taps = 0
        show(showDemo = true, onSeePro = { taps++ })
        rule.onNodeWithText(context.getString(R.string.pro_prompt_see_pro)).performClick()
        assertEquals(1, taps)
    }
}
