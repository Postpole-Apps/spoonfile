package com.postpole.spoonfile.ui.recipes

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.Column
import com.postpole.spoonfile.ui.theme.SpoonfileTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RecipeFilterChipsTest {
    @get:Rule val rule = createComposeRule()

    private val all = listOf("Soup (25 min)", "Stew (45 min)")

    /** A tiny host that filters a list with the chips, and a Clear button like the no-results block. */
    private fun show(fontScale: Float = 1f) {
        rule.setContent {
            var quick by remember { mutableStateOf(false) }
            var uncooked by remember { mutableStateOf(false) }
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                SpoonfileTheme {
                    Column {
                        RecipeFilterChips(
                            quickOnly = quick,
                            uncookedOnly = uncooked,
                            onQuick = { quick = !quick },
                            onUncooked = { uncooked = !uncooked },
                        )
                        (if (quick) all.filter { it.startsWith("Soup") } else all).forEach { Text(it) }
                        NoResultsBlock(false, quick || uncooked) {
                            quick = false
                            uncooked = false
                        }
                    }
                }
            }
        }
    }

    @Test fun chipToggle_filtersList_andClearRestores() {
        show()
        rule.onNodeWithText("Stew (45 min)").assertIsDisplayed()
        rule.onNodeWithContentDescription("Show only recipes that take 30 minutes or less").performClick()
        rule.onNodeWithText("Under 30 min").assertIsSelected()
        rule.onNodeWithText("Soup (25 min)").assertIsDisplayed()
        rule.onAllStewGone()
        rule.onNodeWithText("Clear search and filters").performClick()
        rule.onNodeWithText("Under 30 min").assertIsNotSelected()
        rule.onNodeWithText("Stew (45 min)").assertIsDisplayed()
    }

    @Test fun chips_have48dpTargets_andDescriptions() {
        show()
        rule.onNodeWithContentDescription("Show only recipes that take 30 minutes or less").assertHeightIsAtLeast(48.dp)
        rule.onNodeWithContentDescription("Show only recipes you have not cooked yet").assertHeightIsAtLeast(48.dp)
    }

    @Test fun chips_atFontScale1_5_areStillDisplayed() {
        show(fontScale = 1.5f)
        rule.onNodeWithText("Under 30 min").assertIsDisplayed()
    }

    private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onAllStewGone() {
        onAllNodesWithTextCount("Stew (45 min)").let { check(it == 0) { "Stew should be filtered out" } }
    }

    private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onAllNodesWithTextCount(text: String) =
        onAllNodes(androidx.compose.ui.test.hasText(text)).fetchSemanticsNodes().size
}
