package com.postpole.spoonfile.ui.recipe

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.postpole.spoonfile.data.RecipeEntity
import com.postpole.spoonfile.ui.recipes.RecipeMeta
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
class RatingStarsTest {
    @get:Rule val rule = createComposeRule()

    @Test fun ratingStars_zeroToFive_drawsFiveCharacters() {
        for (n in 0..5) {
            val s = ratingStars(n)
            assertEquals(5, s.length)
            assertEquals(n, s.count { it == '★' })
        }
    }

    @Test fun ratingStars_negative_isAllEmpty() = assertEquals("☆☆☆☆☆", ratingStars(-1))

    @Test fun ratingStars_aboveFive_isAllFull() = assertEquals("★★★★★", ratingStars(9))

    @Test fun ratingStars_intMax_doesNotThrow() = assertEquals("★★★★★", ratingStars(Int.MAX_VALUE))

    @Test fun recipeMeta_ratingNine_rendersWithoutCrash() {
        rule.setContent { SpoonfileTheme { RecipeMeta(RecipeEntity(uid = "u", title = "t", rating = 9, createdAt = 1, updatedAt = 1)) } }
        rule.onNodeWithText("★★★★★").assertIsDisplayed()
    }
}
