package com.postpole.spoonfile.ui.recipe

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.postpole.spoonfile.data.RecipeEntity
import com.postpole.spoonfile.data.RecipeWithDetails
import com.postpole.spoonfile.ui.theme.SpoonfileTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
class LastTimeTest {
    @get:Rule val rule = createComposeRule()

    private val details = RecipeWithDetails(
        recipe = RecipeEntity(uid = "u", title = "Soup", createdAt = 0, updatedAt = 0),
        ingredients = emptyList(),
        steps = emptyList(),
        categories = emptyList(),
    )
    private val pages = List(3) { CookPage(it + 1, "Do thing ${it + 1}", null) }

    @Test fun neverCookedShowsNothing() {
        assertNull(lastTime(null, 4, "Nov 3: less salt"))
    }

    @Test fun cookedWithNeitherShowsNothing() {
        assertNull(lastTime(1L, 0, null))
        assertNull(lastTime(1L, 0, "  \n\n "))
    }

    @Test fun usesNewestNoteEntry() {
        assertEquals("Nov 4: more garlic", lastTimeNote("Nov 3: less salt\n\nNov 4: more garlic"))
    }

    @Test fun cardWithNoteAndRating() {
        rule.setContent { SpoonfileTheme { LastTimeCard(LastTime(4, "less salt")) } }
        rule.onNodeWithText("Last time").assertIsDisplayed()
        rule.onNodeWithText("less salt").assertIsDisplayed()
        rule.onNodeWithContentDescription("4 of 5 stars").assertExists()
    }

    @Test fun cardWithRatingOnly() {
        rule.setContent { SpoonfileTheme { LastTimeCard(LastTime(3, null)) } }
        rule.onNodeWithContentDescription("3 of 5 stars").assertExists()
        rule.onNodeWithTag("last_time_note").assertDoesNotExist()
    }

    @Test fun cardWithNeitherIsNotComposed() {
        rule.setContent {
            SpoonfileTheme { lastTime(1L, 0, null)?.let { LastTimeCard(it) } }
        }
        rule.onNodeWithTag("last_time_card").assertDoesNotExist()
    }

    @Test fun longNoteIsTruncatedAndExpands() {
        // Many short lines overflow the 3-line cap regardless of font metrics.
        val long = List(12) { "line ${it + 1}" }.joinToString("\n")
        rule.setContent { SpoonfileTheme { LastTimeCard(LastTime(0, long)) } }
        rule.onNodeWithText("Show more").assertIsDisplayed().performClick()
        rule.onNodeWithText("Show less").assertIsDisplayed()
    }

    @Test fun hintShownOnFirstStepOnly() {
        rule.setContent {
            SpoonfileTheme {
                CookPager(details, pages, 1.0, Color.White, Color.Black, {}, {}, { _, _ -> }, {}, lastTime = LastTime(4, "less salt"))
            }
        }
        rule.onNodeWithTag("last_time_hint").assertExists()
        rule.onNodeWithText("Next step").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("last_time_hint").assertDoesNotExist()
    }

    @Test fun dismissIsRememberedAcrossRecreation() {
        val tester = StateRestorationTester(rule)
        tester.setContent {
            SpoonfileTheme {
                CookPager(details, pages, 1.0, Color.White, Color.Black, {}, {}, { _, _ -> }, {}, lastTime = LastTime(4, "less salt"))
            }
        }
        rule.onNodeWithContentDescription("Dismiss last time hint").performClick()
        rule.onNodeWithTag("last_time_hint").assertDoesNotExist()
        tester.emulateSavedInstanceStateRestore()
        rule.waitForIdle()
        rule.onNodeWithTag("last_time_hint").assertDoesNotExist()
    }

    @Test fun noHintWithoutLastTime() {
        rule.setContent {
            SpoonfileTheme { CookPager(details, pages, 1.0, Color.White, Color.Black, {}, {}, { _, _ -> }, {}) }
        }
        rule.onNodeWithTag("last_time_hint").assertDoesNotExist()
    }
}
