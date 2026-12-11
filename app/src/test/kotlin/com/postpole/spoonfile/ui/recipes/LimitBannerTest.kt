package com.postpole.spoonfile.ui.recipes

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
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
class LimitBannerTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun banner_showsReassuringWording_andButtonOpensPro() {
        var opened = 0
        rule.setContent { SpoonfileTheme { LimitBanner { opened++ } } }
        rule.onNodeWithText(
            "You've reached the free limit of 75 recipes. Your recipes are safe and stay on your device. Pro lets you add more.",
        ).assertIsDisplayed()
        rule.onNodeWithText("Unlock Pro").performClick()
        assertEquals(1, opened)
    }
}
