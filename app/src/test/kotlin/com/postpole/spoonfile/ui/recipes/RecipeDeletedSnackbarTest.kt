package com.postpole.spoonfile.ui.recipes

import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.remember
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RecipeDeletedSnackbarTest {
    @get:Rule val rule = createComposeRule()

    private val undone = mutableListOf<Long>()
    private val committed = mutableListOf<Long>()

    private fun show(id: Long?) {
        rule.setContent {
            SpoonfileTheme(darkTheme = false) {
                val host = remember { SnackbarHostState() }
                RecipeDeletedSnackbarEffect(id, host, onUndo = { undone += it }, onCommit = { committed += it })
                SnackbarHost(host)
            }
        }
    }

    @Test
    fun pendingDelete_showsMessageAndUndo_andUndoFiresOnce() {
        show(7L)
        rule.onNodeWithText("Recipe deleted").assertIsDisplayed()
        rule.onNodeWithText("Undo").assertIsDisplayed().performClick()
        rule.waitForIdle()
        assertEquals(listOf(7L), undone)
        assertEquals(emptyList<Long>(), committed)
    }

    @Test
    fun snackbarTimingOut_commitsOnce_andNeverUndoes() {
        show(7L)
        rule.mainClock.advanceTimeBy(30_000)
        rule.waitForIdle()
        assertEquals(listOf(7L), committed)
        assertEquals(emptyList<Long>(), undone)
    }

    @Test
    fun noPendingDelete_showsNothing() {
        show(null)
        rule.mainClock.advanceTimeBy(30_000)
        rule.onNodeWithText("Recipe deleted").assertDoesNotExist()
        assertEquals(emptyList<Long>(), committed)
    }
}
