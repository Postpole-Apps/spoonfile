package com.postpole.spoonfile.ui.share

import java.io.File
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class WeekCardTest {
    @get:Rule val tmp = TemporaryFolder()

    private val days = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
    private val labels = WeekCardLabels(appName = "Spoonfile", empty = "—", more = { "+$it more" })

    private fun week(vararg planned: Pair<Int, List<String>>): WeekCardContent {
        val byDay = planned.toMap()
        return WeekCardContent.from("Meal plan", days.mapIndexed { i, d -> d to (byDay[i] ?: emptyList()) })
    }

    // --- Model (pure) ---

    @Test fun from_alwaysHasSevenRows_andEmptyDaysAreEmpty() {
        val c = week(0 to listOf("Soup"), 1 to listOf("Pasta"), 2 to listOf("Stew"), 4 to listOf("Pizza"), 6 to listOf("Roast"))
        assertEquals(7, c.rows.size)
        assertEquals(listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"), c.rows.map { it.weekday })
        assertTrue(c.rows[3].titles.isEmpty())
        assertTrue(c.rows[5].titles.isEmpty())
        assertEquals(listOf("Soup"), c.rows[0].titles)
        assertTrue(!c.isEmpty)
    }

    @Test fun from_noMeals_isEmpty() {
        assertTrue(week().isEmpty)
    }

    @Test fun from_longTitle_isTruncatedWithEllipsis() {
        val c = week(0 to listOf("A".repeat(500)))
        val t = c.rows[0].titles.single()
        assertEquals(WeekCardContent.MAX_TITLE_CHARS, t.length)
        assertTrue(t.endsWith("…"))
    }

    @Test fun from_shortTitle_isKept_andBlankIsDropped() {
        val c = week(0 to listOf("  Soup  ", "   "))
        assertEquals(listOf("Soup"), c.rows[0].titles)
    }

    @Test fun from_manyMeals_keepsFirstThree_andCountsRest() {
        val c = week(0 to listOf("a", "b", "c", "d", "e"))
        assertEquals(listOf("a", "b", "c"), c.rows[0].titles)
        assertEquals(2, c.rows[0].moreCount)
    }

    // --- Renderer ---

    @Test fun render_is1080Wide_forFullEmptyAndLongWeeks() {
        val full = WeekCardRenderer.render(week(0 to listOf("Soup"), 2 to listOf("Stew")), labels)
        val long = WeekCardRenderer.render(week(*(0..6).map { it to listOf("Very long title ".repeat(40), "b", "c", "d") }.toTypedArray()), labels)
        assertEquals(1080, full.width)
        assertEquals(1080, long.width)
        assertTrue(long.height > full.height)
    }

    // --- Cache write (follows StorageFailureTest) ---

    @Test fun writeToCache_unwritable_throwsIOException() {
        val cache = tmp.newFolder("cache")
        File(cache, "cards").writeText("not a folder")
        val card = WeekCardRenderer.render(week(0 to listOf("Soup")), labels)
        try {
            RecipeCardRenderer.writeToCache(cache, card)
            fail("expected IOException")
        } catch (_: IOException) {
        }
        assertEquals(listOf("cards"), cache.list()!!.toList())
    }

    @Test fun writeToCache_weekCard_replacesOlderCards() {
        val cache = tmp.newFolder("cache2")
        val card = WeekCardRenderer.render(week(0 to listOf("Soup")), labels)
        RecipeCardRenderer.writeToCache(cache, card)
        val second = RecipeCardRenderer.writeToCache(cache, card)
        assertEquals(listOf(second.name), File(cache, "cards").list()!!.toList())
    }
}
