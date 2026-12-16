package com.postpole.spoonfile.ui.recipes

import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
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
class EmptyStateTest {
    @get:Rule val rule = createComposeRule()

    private val link = "Import from a link"
    private val scan = "Scan a recipe"
    // The brand name is kept out of strings.xml by CopyRulesTest, so the file-import button says "recipe file".
    private val paprika = "Import a recipe file"
    private val manual = "Write your own"

    @Test
    fun showsFourActionsAndPrivacyLine_eachAtLeast48dp() {
        rule.setContent { SpoonfileTheme(darkTheme = false) { EmptyState({}, {}, {}, {}) } }
        listOf(link, scan, paprika, manual).forEach {
            rule.onNodeWithText(it).performScrollTo().assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        }
        rule.onNodeWithText("Your recipes stay on this device.").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Pro", substring = true).assertDoesNotExist()
    }

    @Test
    fun eachButtonFiresItsOwnCallbackOnce() {
        val calls = mutableListOf<String>()
        rule.setContent {
            SpoonfileTheme(darkTheme = false) {
                EmptyState(
                    onPasteLink = { calls += "link" },
                    onScan = { calls += "scan" },
                    onImport = { calls += "paprika" },
                    onWriteOwn = { calls += "manual" },
                )
            }
        }
        listOf(link, scan, paprika, manual).forEach { rule.onNodeWithText(it).performScrollTo().performClick() }
        assertEquals(listOf("link", "scan", "paprika", "manual"), calls)
    }

    @Test
    fun withARecipe_theEmptyStateIsNotShown() {
        // The screen only renders EmptyState for RecipesBody.EMPTY; one recipe must pick the list instead.
        assertEquals(RecipesBody.EMPTY, recipesBody(loaded = true, isEmptyLibrary = true))
        assertEquals(RecipesBody.LIST, recipesBody(loaded = true, isEmptyLibrary = false))
        assertEquals(RecipesBody.BLANK, recipesBody(loaded = false, isEmptyLibrary = true))
    }
}
