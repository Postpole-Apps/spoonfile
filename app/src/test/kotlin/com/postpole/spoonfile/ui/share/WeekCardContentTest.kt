package com.postpole.spoonfile.ui.share

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WeekCardContentTest {
    private val week = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

    @Test fun always_sevenRows_evenWithFewerDays() {
        assertEquals(7, WeekCardContent.from("h", week.map { it to emptyList<String>() }).days.size)
        assertEquals(7, WeekCardContent.from("h", week.take(3).map { it to emptyList<String>() }).days.size)
    }

    @Test fun fiveMeals_sevenRows_emptyDaysEmpty() {
        val days = week.mapIndexed { i, d -> d to if (i < 5) listOf("Meal $i") else emptyList() }
        val c = WeekCardContent.from("h", days)
        assertEquals(7, c.days.size)
        assertEquals(5, c.days.count { it.titles.isNotEmpty() })
        assertTrue(c.days[5].titles.isEmpty() && c.days[6].titles.isEmpty())
        assertTrue(c.hasMeals)
    }

    @Test fun emptyWeek_hasNoMeals() {
        assertFalse(WeekCardContent.from("h", week.map { it to emptyList<String>() }).hasMeals)
    }

    @Test fun longTitle_truncatedWithEllipsis() {
        val t = WeekCardContent.from("h", listOf("Mon" to listOf("x".repeat(200)))).days[0].titles.single()
        assertEquals(WeekCardContent.MAX_TITLE_CHARS + 1, t.length)
        assertTrue(t.endsWith("…"))
    }

    @Test fun shortTitle_unchanged_blankDropped() {
        val d = WeekCardContent.from("h", listOf("Mon" to listOf(" Soup ", "  "))).days[0]
        assertEquals(listOf("Soup"), d.titles)
    }

    @Test fun manyTitlesInOneDay_areCapped() {
        val d = WeekCardContent.from("h", listOf("Mon" to List(10) { "m$it" })).days[0]
        assertEquals(WeekCardContent.MAX_TITLES_PER_DAY, d.titles.size)
    }
}
