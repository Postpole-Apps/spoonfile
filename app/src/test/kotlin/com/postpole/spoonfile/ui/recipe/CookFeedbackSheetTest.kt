package com.postpole.spoonfile.ui.recipe

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.postpole.spoonfile.ui.theme.SpoonfileTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
class CookFeedbackSheetTest {
    @get:Rule val rule = createComposeRule()

    private fun show(
        rating: Int = 3,
        fontScale: Float = 1f,
        onSave: (Int, String) -> Unit = { _, _ -> },
        onSkip: (String) -> Unit = {},
        onShare: () -> Unit = {},
    ) {
        rule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                SpoonfileTheme { CookFeedbackSheet(rating, onSave, onSkip, onShare) }
            }
        }
    }

    @Test
    fun stars_haveCountDescriptionsAndStateDescription() {
        show(rating = 3)
        rule.onNodeWithContentDescription("3 stars")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Selected"))
        rule.onNodeWithContentDescription("1 star")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Selected"))
        rule.onNodeWithContentDescription("4 stars")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Not selected"))
    }

    @Test
    fun stars_and_buttons_atLeast48dp() {
        show()
        for (cd in listOf("1 star", "2 stars", "5 stars")) {
            rule.onNodeWithContentDescription(cd).assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        }
        rule.onNodeWithText("Skip").assertHeightIsAtLeast(48.dp)
        rule.onNodeWithText("Save").assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun fontScale2_saveAndSkipStayVisible() {
        show(fontScale = 2f)
        rule.onNodeWithText("Skip").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Save").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun shareButton_hiddenAtZeroStars() {
        show(rating = 0)
        rule.onNodeWithText("Share this recipe").assertDoesNotExist()
    }

    @Test
    fun shareButton_hiddenAtThreeStars() {
        show(rating = 3)
        rule.onNodeWithText("Share this recipe").assertDoesNotExist()
    }

    @Test
    fun shareButton_shownAtFourStars_andAtLeast48dp() {
        show(rating = 4)
        rule.onNodeWithText("Share this recipe").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        rule.onNodeWithContentDescription("Share this recipe as an image").assertExists()
    }

    @Test
    fun shareButton_shownAtFiveStars() {
        show(rating = 5)
        rule.onNodeWithText("Share this recipe").assertIsDisplayed()
    }

    @Test
    fun shareButton_appearsWhenUserPicksFourStars_andHidesWhenLowered() {
        show(rating = 2)
        rule.onNodeWithText("Share this recipe").assertDoesNotExist()
        rule.onNodeWithContentDescription("4 stars").performClick()
        rule.onNodeWithText("Share this recipe").assertIsDisplayed()
        rule.onNodeWithContentDescription("3 stars").performClick()
        rule.onNodeWithText("Share this recipe").assertDoesNotExist()
    }

    @Test
    fun shareButton_callsOnShareOnce_andDoesNotSaveOrSkip() {
        val shares = AtomicInteger()
        val saves = AtomicInteger()
        val skips = AtomicInteger()
        show(rating = 5, onSave = { _, _ -> saves.incrementAndGet() }, onSkip = { skips.incrementAndGet() }, onShare = { shares.incrementAndGet() })
        rule.onNodeWithText("Share this recipe").performClick()
        rule.waitForIdle()
        assertEquals(1, shares.get())
        assertEquals(0, saves.get())
        assertEquals(0, skips.get())
        // The sheet is still open and can be saved afterwards.
        rule.onNodeWithText("Save").performClick()
        rule.waitForIdle()
        assertEquals(1, saves.get())
    }

    @Test
    fun fontScale2_shareButtonStaysVisible() {
        show(rating = 5, fontScale = 2f)
        rule.onNodeWithText("Share this recipe").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun save_callsOnSaveOnce_evenOnDoubleTap() {
        val saves = AtomicInteger()
        var savedRating = -1
        show(rating = 3, onSave = { r, _ ->
            saves.incrementAndGet()
            savedRating = r
        })
        rule.onNodeWithText("Save").performClick()
        rule.onNodeWithText("Save").performClick()
        rule.waitForIdle()
        assertEquals(1, saves.get())
        assertEquals(3, savedRating)
    }
}
