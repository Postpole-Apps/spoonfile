package com.postpole.spoonfile.ui.settings

import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.isToggleable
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
class ShareFooterRowTest {
    @get:Rule val rule = createComposeRule()

    private fun show(checked: Boolean, onToggle: () -> Unit = {}) {
        rule.setContent { SpoonfileTheme { ShareFooterRow(checked = checked, onToggle = onToggle) } }
    }

    @Test fun shareFooterRow_showsLabelAndHint() {
        show(true)
        rule.onNodeWithText("Add a Spoonfile link when sharing").assertIsDisplayed()
        rule.onNodeWithText(
            "Adds one line with a link to Spoonfile at the end of a shared recipe, list or meal plan.",
        ).assertIsDisplayed()
    }

    @Test fun shareFooterRow_tapCallsToggle_once() {
        var taps = 0
        show(true) { taps++ }
        rule.onNodeWithText("Add a Spoonfile link when sharing").performClick()
        assertEquals(1, taps)
    }

    // The row is a `selectable(role = Role.Switch)`, so its on/off state is the `selected` semantic
    // (TalkBack reads it as on/off for Role.Switch), not a ToggleableState.
    @Test fun shareFooterRow_isOneSwitchNode_withCheckedState() {
        show(true)
        rule.onNode(isSelectable()).assertIsSelected()
        assertEquals(1, rule.onAllNodes(isSelectable()).fetchSemanticsNodes().size)
        assertEquals(0, rule.onAllNodes(isToggleable()).fetchSemanticsNodes().size)
    }

    @Test fun shareFooterRow_unchecked_isOff() {
        show(false)
        rule.onNode(isSelectable()).assertIsNotSelected()
    }
}
