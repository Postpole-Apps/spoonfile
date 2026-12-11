package com.postpole.spoonfile.ui.shopping

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import com.postpole.spoonfile.data.ShoppingItemEntity
import com.postpole.spoonfile.ui.theme.SpoonfileTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The text field is tested outside a dialog window: a focusable text field inside a Compose Dialog never lets
 * Robolectric's compose idling settle. The empty / unchanged rules are covered in [ShoppingEditTest].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
class EditItemDialogTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun tappingItemText_callsOnEdit() {
        var edits = 0
        rule.setContent {
            SpoonfileTheme {
                ShoppingItemRow(
                    ShoppingItemEntity(id = 1, text = "2 onions", createdAt = 0),
                    onChecked = {},
                    onRemove = {},
                    onEdit = { edits++ },
                )
            }
        }
        rule.onNodeWithText("onions").performClick()
        assertEquals(1, edits)
    }

    @Test
    fun field_isPrefilled_editable_andShowsInlineError() {
        var text by mutableStateOf("2 onions")
        var error by mutableStateOf(false)
        rule.setContent {
            SpoonfileTheme {
                EditItemField(text = text, error = error, onChange = { text = it }, onDone = {})
            }
        }
        rule.onNode(hasSetTextAction() and hasText("2 onions")).assertIsDisplayed()
        rule.onAllNodesWithText("Item text can't be empty").assertCountEquals(0)

        rule.onNode(hasSetTextAction()).performTextClearance()
        rule.onNode(hasSetTextAction()).performTextInput("3 onions")
        assertEquals("3 onions", text)

        error = true
        rule.onNodeWithText("Item text can't be empty").assertIsDisplayed()
    }
}
