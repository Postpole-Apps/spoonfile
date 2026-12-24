package com.postpole.spoonfile.ui.settings

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.unit.Density
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
class TellAFriendRowTest {
    @get:Rule val rule = createComposeRule()

    private fun show(onClick: () -> Unit = {}) {
        rule.setContent { SpoonfileTheme { TellAFriendRow(onClick = onClick) } }
    }

    @Test fun row_showsLabel_andIsAtLeast48dp() {
        show()
        rule.onNodeWithText("Tell a friend").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
    }

    @Test fun row_fontScale2_notClipped_andStillTappable() {
        var taps = 0
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 2f)) {
                SpoonfileTheme { TellAFriendRow(onClick = { taps++ }) }
            }
        }
        rule.onNodeWithText("Tell a friend").assertIsDisplayed().assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(1, taps)
    }

    @Test fun row_hasContentDescription() {
        show()
        rule.onNodeWithContentDescription("Recommend Spoonfile to a friend").assertIsDisplayed()
    }

    @Test fun row_tapCallsBack_once() {
        var taps = 0
        show { taps++ }
        rule.onNodeWithText("Tell a friend").performClick()
        assertEquals(1, taps)
    }
}
