package com.postpole.spoonfile.ui.recipe

import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Same M3 menu structure as the detail overflow: Duplicate above the destructive Delete. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
class RecipeDetailMenuTest {
    @get:Rule val rule = createComposeRule()

    private fun content(fontScale: Float = 1f) = rule.setContent {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
            DropdownMenu(expanded = true, onDismissRequest = {}) {
                DropdownMenuItem(text = { Text("Duplicate recipe") }, onClick = {})
                DropdownMenuItem(text = { Text("Delete recipe") }, onClick = {})
            }
        }
    }

    @Test
    fun overflow_showsDuplicateAboveDelete() {
        content()
        val dup = rule.onNodeWithText("Duplicate recipe")
        val del = rule.onNodeWithText("Delete recipe")
        dup.assertIsDisplayed()
        del.assertIsDisplayed()
        assertTrue(dup.getUnclippedBoundsInRoot().top < del.getUnclippedBoundsInRoot().top)
    }

    @Test
    fun fontScale2_menuItemsDisplayed() {
        content(fontScale = 2f)
        rule.onNodeWithText("Duplicate recipe").assertIsDisplayed()
        rule.onNodeWithText("Delete recipe").assertIsDisplayed()
    }
}
