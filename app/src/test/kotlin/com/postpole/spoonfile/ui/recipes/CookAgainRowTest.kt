package com.postpole.spoonfile.ui.recipes

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.postpole.spoonfile.data.RecipeEntity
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
class CookAgainRowTest {
    @get:Rule val rule = createComposeRule()

    private fun recipes(n: Int) = (1..n).map {
        RecipeEntity(id = 100L + it, uid = "u$it", title = "Dish $it", createdAt = 1, updatedAt = 1, lastCookedAt = 1000L * it)
    }

    private fun show(list: List<RecipeEntity>, fontScale: Float = 1f, dark: Boolean = false, onOpen: (Long) -> Unit = {}) {
        rule.setContent { Themed(fontScale, dark) { CookAgainRow(list, onOpen) } }
    }

    @Composable
    private fun Themed(fontScale: Float, dark: Boolean, content: @Composable () -> Unit) {
        val density = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = fontScale)) {
            SpoonfileTheme(darkTheme = dark) { content() }
        }
    }

    @Test
    fun rendersTitleAndCards_withContentDescriptionAnd48dp() {
        show(recipes(3))
        rule.onNodeWithText("Cook again").assertIsDisplayed()
        rule.onNodeWithContentDescription("Dish 1").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        rule.onNodeWithContentDescription("Dish 3").assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun tapCard_opensThatRecipe() {
        val opened = mutableListOf<Long>()
        show(recipes(3), onOpen = { opened += it })
        rule.onNodeWithContentDescription("Dish 2").performClick()
        assertEquals(listOf(102L), opened)
    }

    @Test
    fun darkTheme_fontScale15_longTitleStillClickable() {
        val long = "A very long recipe title that keeps going and going so that it has to wrap"
        show(listOf(recipes(1).first().copy(title = long)), fontScale = 1.5f, dark = true)
        rule.onNodeWithContentDescription(long).assertIsDisplayed().assertHeightIsAtLeast(48.dp)
    }
}
