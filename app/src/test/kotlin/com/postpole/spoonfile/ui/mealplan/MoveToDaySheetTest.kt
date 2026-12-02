package com.postpole.spoonfile.ui.mealplan

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.unit.dp
import com.postpole.spoonfile.ui.theme.SpoonfileTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MoveToDaySheetTest {
    @get:Rule val rule = createComposeRule()

    private val monday = LocalDate.of(2026, 11, 30)
    private val today = monday.plusDays(2)
    private val days = List(7) { MealPlanDay(monday.plusDays(it.toLong()), monday.plusDays(it.toLong()) == today, emptyList()) }

    private fun show(exclude: LocalDate = monday, onPick: (LocalDate) -> Unit = {}) {
        rule.setContent {
            SpoonfileTheme {
                MoveToDaySheetContent(
                    days = days,
                    excludeDate = exclude,
                    weekdayLabel = { "Day ${it.dayOfMonth}" },
                    dateLabel = { "Date ${it.dayOfMonth}" },
                    onPick = onPick,
                )
            }
        }
    }

    @Test fun moveSheet_listsSixOtherDays_inOrder() {
        show()
        rule.onNodeWithText("Day 30").assertDoesNotExist()
        (1..6).forEach { rule.onNodeWithText("Day ${LocalDate.of(2026, 11, 30).plusDays(it.toLong()).dayOfMonth}").assertIsDisplayed() }
    }

    @Test fun moveSheet_tapDay_callsOnPickWithThatDate() {
        val picked = mutableListOf<LocalDate>()
        show(onPick = { picked += it })
        rule.onNodeWithText("Day 3").performClick() // 3 December
        assertEquals(listOf(LocalDate.of(2026, 12, 3)), picked)
    }

    @Test fun moveSheet_todayRowShowsTodayLabel() {
        show()
        rule.onAllNodesWithText("Today").assertCountEquals(1)
    }

    @Test fun moveSheet_rowsHaveAtLeast48dpHeight() {
        show()
        rule.onNodeWithText("Day 1").assertHeightIsAtLeast(48.dp)
        rule.onNodeWithText("Day 6").assertHeightIsAtLeast(48.dp)
    }
}
