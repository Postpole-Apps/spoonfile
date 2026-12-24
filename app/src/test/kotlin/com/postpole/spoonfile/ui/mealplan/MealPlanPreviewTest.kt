package com.postpole.spoonfile.ui.mealplan

import android.content.Context
import androidx.compose.material3.Text
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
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
class MealPlanPreviewTest {
    @get:Rule val rule = createComposeRule()

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private fun show(isPro: Boolean, price: String? = "\$9.99", onOpenPro: () -> Unit = {}) {
        rule.setContent {
            SpoonfileTheme {
                MealPlanGate(isPro = isPro, price = price, onOpenPro = onOpenPro) { Text("REAL PLAN") }
            }
        }
    }

    @Test fun free_showsExampleLabelAndCta_notTheRealPlan() {
        show(isPro = false)
        rule.onNodeWithText(context.getString(R.string.meal_plan_preview_label)).assertIsDisplayed()
        rule.onNodeWithText(context.getString(R.string.pro_buy, "\$9.99")).assertIsDisplayed()
        rule.onNodeWithText("REAL PLAN").assertDoesNotExist()
    }

    @Test fun free_showsPriceFromPlayOnly_andNoPriceUntilItLoads() {
        show(isPro = false, price = null)
        rule.onNodeWithText(context.getString(R.string.pro_buy_no_price)).assertIsDisplayed()
    }

    @Test fun free_ctaCallsOpenPro_andIsTheOnlyAction() {
        var taps = 0
        show(isPro = false, onOpenPro = { taps++ })
        rule.onAllNodes(hasClickAction()).assertCountEquals(1)
        rule.onNodeWithText(context.getString(R.string.pro_buy, "\$9.99")).performClick()
        assertEquals(1, taps)
    }

    @Test fun free_showsAllSevenDays() {
        show(isPro = false)
        listOf(
            R.string.meal_plan_preview_meal_1, R.string.meal_plan_preview_meal_2, R.string.meal_plan_preview_meal_3,
            R.string.meal_plan_preview_meal_4, R.string.meal_plan_preview_meal_5, R.string.meal_plan_preview_meal_6,
            R.string.meal_plan_preview_meal_7,
        ).forEach { id ->
            val text = context.getString(id)
            rule.onNode(hasScrollAction()).performScrollToNode(hasText(text))
            rule.onNodeWithText(text).assertExists()
        }
        rule.onNodeWithTag("meal_plan_preview").assertExists()
    }

    @Test fun pro_showsTheRealPlan_notThePreview() {
        show(isPro = true)
        rule.onNodeWithText("REAL PLAN").assertIsDisplayed()
        rule.onNodeWithText(context.getString(R.string.meal_plan_preview_label)).assertDoesNotExist()
    }
}
