package com.postpole.spoonfile.ui.share

import java.io.File
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class WeekCardRendererTest {
    @get:Rule val tmp = TemporaryFolder()

    private val labels = WeekCardLabels(more = { "+$it more" }, footer = "Spoonfile")
    private val names = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

    private fun week(vararg meals: Pair<Int, List<String>>): List<Pair<String, List<String>>> {
        val byDay = meals.toMap()
        return names.mapIndexed { i, n -> n to (byDay[i] ?: emptyList()) }
    }

    @Test fun content_alwaysSevenRows_emptyDaysEmpty() {
        val c = WeekCardContent.from(
            "Plan",
            week(0 to listOf("Soup"), 2 to listOf("Stew"), 3 to listOf("Pie"), 4 to listOf("Rice"), 6 to listOf("Cake")),
        )
        assertEquals(7, c.days.size)
        assertEquals(2, c.days.count { it.titles.isEmpty() })
        assertFalse(c.isEmpty)
    }

    @Test fun content_shortWeekIsPadded_longWeekIsCut() {
        assertEquals(7, WeekCardContent.from("P", listOf("Mon" to listOf("a"))).days.size)
        assertEquals(7, WeekCardContent.from("P", week() + week()).days.size)
        assertTrue(WeekCardContent.from("P", week()).isEmpty)
    }

    @Test fun content_longTitlesTruncated_blanksDropped_extrasCounted() {
        val c = WeekCardContent.from("P", week(0 to listOf("a".repeat(100), " ", "b", "c", "d", "e")))
        val day = c.days[0]
        assertEquals("a".repeat(40) + "…", day.titles[0])
        assertEquals(listOf("b", "c"), day.titles.drop(1))
        assertEquals(2, day.moreCount)
    }

    @Test fun render_is1080Wide_withLongTitlesAndNoMeals() {
        val long = WeekCardContent.from("Meal plan " + "x".repeat(300), week(0 to listOf("Long ".repeat(200), "b", "c", "d")))
        assertEquals(1080, WeekCardRenderer.render(long, labels).width)
        assertEquals(1080, WeekCardRenderer.render(WeekCardContent.from("P", week()), labels).width)
    }

    @Test fun writeToCache_unwritable_throwsIOException_andLeavesNothing() {
        val cache = tmp.newFolder("cache")
        File(cache, "cards").writeText("not a folder")
        val bmp = WeekCardRenderer.render(WeekCardContent.from("P", week(0 to listOf("Soup"))), labels)
        try {
            RecipeCardRenderer.writeToCache(cache, bmp, prefix = "week-card")
            fail("expected IOException")
        } catch (_: IOException) {
        }
        assertEquals(listOf("cards"), cache.list()!!.toList())
    }

    @Test fun writeToCache_deletesOlderCards() {
        val cache = tmp.newFolder("cache2")
        val bmp = WeekCardRenderer.render(WeekCardContent.from("P", week()), labels)
        RecipeCardRenderer.writeToCache(cache, bmp)
        val newest = RecipeCardRenderer.writeToCache(cache, bmp, prefix = "week-card")
        assertEquals(listOf(newest.name), File(cache, "cards").list()!!.toList())
    }
}
