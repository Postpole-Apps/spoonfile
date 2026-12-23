package com.postpole.spoonfile.ui.pro

import android.content.Context
import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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
@Config(sdk = [34])
class ProScreenContentTest {
    @get:Rule val rule = createComposeRule()

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private fun str(id: Int, vararg args: Any) = context.getString(id, *args)

    private class Taps {
        var buy = 0
        var restore = 0
        var back = 0
    }

    private fun show(isPro: Boolean, recipeCount: Int?, removeAdsOwned: Boolean = false, price: String? = "\$9.99"): Taps {
        val taps = Taps()
        rule.setContent {
            SpoonfileTheme {
                ProScreenContent(
                    isPro = isPro,
                    removeAdsOwned = removeAdsOwned,
                    price = price,
                    pending = false,
                    unavailable = false,
                    canLaunchPurchase = true,
                    recipeCount = recipeCount,
                    snackbarHostState = SnackbarHostState(),
                    onBack = { taps.back++ },
                    onBuy = { taps.buy++ },
                    onRestore = { taps.restore++ },
                )
            }
        }
        return taps
    }

    @Test fun freeUser_seesComparisonCountAndPrice() {
        show(isPro = false, recipeCount = 68)
        rule.onNodeWithText(str(R.string.pro_compare_title)).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText(str(R.string.pro_compare_count, 68, 75)).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText(str(R.string.pro_compare_recipes_free, 75)).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText(str(R.string.pro_compare_recipes_pro)).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText(str(R.string.pro_compare_never_locked)).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText(str(R.string.pro_pay_once)).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText(str(R.string.pro_buy, "\$9.99")).assertIsDisplayed()
    }

    @Test fun buyAndRestore_stillCallTheSameCallbacks() {
        val taps = show(isPro = false, recipeCount = 10)
        rule.onNodeWithText(str(R.string.pro_buy, "\$9.99")).assertIsEnabled().performClick()
        rule.onNodeWithText(str(R.string.pro_restore)).performClick()
        assertEquals(1, taps.buy)
        assertEquals(1, taps.restore)
        assertEquals(0, taps.back)
    }

    @Test fun proUser_seesOwnedStateWithoutComparison() {
        show(isPro = true, recipeCount = null)
        rule.onNodeWithText(str(R.string.pro_owned_headline)).assertIsDisplayed()
        rule.onNodeWithText(str(R.string.pro_active)).assertIsDisplayed()
        rule.onNodeWithText(str(R.string.pro_compare_title)).assertDoesNotExist()
    }

    @Test fun countLine_isHiddenWhenNull() {
        show(isPro = false, recipeCount = null)
        rule.onNodeWithText(str(R.string.pro_compare_title)).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText(str(R.string.pro_compare_count, 0, 75)).assertDoesNotExist()
    }

    @Test fun adsRow_isHiddenForRemoveAdsOwners() {
        show(isPro = false, recipeCount = 5, removeAdsOwned = true)
        rule.onNodeWithText(str(R.string.pro_compare_ads_free)).assertDoesNotExist()
    }
}
