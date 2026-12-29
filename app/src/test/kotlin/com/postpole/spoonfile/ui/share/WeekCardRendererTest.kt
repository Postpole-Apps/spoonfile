package com.postpole.spoonfile.ui.share

import android.graphics.Bitmap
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
class WeekCardRendererTest {
    @get:Rule val tmp = TemporaryFolder()

    private val labels = WeekCardLabels(more = { "+$it more" }, footer = "Spoonfile")
    private val weekdays = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")

    private fun week(vararg meals: Pair<Int, List<String>>): List<Pair<String, List<String>>> {
        val byDay = meals.toMap()
        return weekdays.mapIndexed { i, d -> d to (byDay[i] ?: emptyList()) }
    }

    // --- pure card model ---

    @Test fun model_fiveMeals_sevenRows_emptyDaysEmpty() {
        val c = WeekCardContent.from(
            "Meal plan",
            week(0 to listOf("Soup"), 1 to listOf("Pasta"), 3 to listOf("Curry"), 4 to listOf("Pizza"), 6 to listOf("Roast")),
        )
        assertEquals(7, c.rows.size)
        assertEquals(listOf(false, false, true, false, false, true, false), c.rows.map { it.isEmpty })
        assertTrue(c.rows[2].isEmpty)
        assertTrue(c.rows[5].isEmpty)
        assertEquals("Monday", c.rows[0].weekday)
    }

    @Test fun model_longTitleIsShortened() {
        val c = WeekCardContent.from("H", week(0 to listOf("Long ".repeat(200))))
        val t = c.rows[0].titles.single()
        assertEquals(WeekCardContent.MAX_TITLE_CHARS, t.length)
        assertTrue(t.endsWith("…"))
    }

    @Test fun model_shortenDoesNotSplitSurrogatePair() {
        val t = WeekCardContent.shorten("a".repeat(38) + "🍲" + "tail")
        assertTrue(!Character.isHighSurrogate(t[t.length - 2]))
        assertTrue(t.endsWith("…"))
    }

    @Test fun model_manyMealsCappedAndCounted_blanksDropped() {
        val c = WeekCardContent.from("H", week(0 to listOf("a", " ", "b", "c", "d", "e")))
        assertEquals(listOf("a", "b", "c"), c.rows[0].titles)
        assertEquals(2, c.rows[0].moreCount)
    }

    @Test fun model_atMostSevenRows() {
        val c = WeekCardContent.from("H", (1..9).map { "D$it" to emptyList<String>() })
        assertEquals(7, c.rows.size)
    }

    // --- rendering ---

    @Test fun render_is1080Wide_forEmptyFullAndHugeWeeks() {
        val empty = WeekCardRenderer.render(WeekCardContent.from("Meal plan", week()), labels)
        val full = WeekCardRenderer.render(
            WeekCardContent.from("Meal plan " + "x".repeat(500), weekdays.map { it to listOf("Very long ".repeat(50), "b", "c", "d") }),
            labels,
        )
        assertEquals(1080, empty.width)
        assertEquals(1080, full.width)
        assertTrue(full.height > empty.height)
    }

    // --- cache write failures (follows StorageFailureTest) ---

    @Test fun writeToCache_unwritable_throwsIOException() {
        val cache = tmp.newFolder("cache")
        File(cache, "cards").writeText("not a folder")
        val bmp = Bitmap.createBitmap(20, 20, Bitmap.Config.ARGB_8888)
        try {
            RecipeCardRenderer.writeToCache(cache, bmp, WeekCardRenderer.CACHE_PREFIX)
            fail("expected IOException")
        } catch (_: IOException) {
        }
    }

    @Test fun writeToCache_removesOlderRecipeAndWeekCards() {
        val cache = tmp.newFolder("cache2")
        val bmp = Bitmap.createBitmap(20, 20, Bitmap.Config.ARGB_8888)
        RecipeCardRenderer.writeToCache(cache, bmp)
        val week = RecipeCardRenderer.writeToCache(cache, bmp, WeekCardRenderer.CACHE_PREFIX)
        assertEquals(listOf(week.name), File(cache, "cards").list()!!.toList())
        assertTrue(week.name.startsWith("week-card-"))
    }

    @Test fun shareSource_meal_plan_image_id() {
        assertEquals("meal_plan_image", ShareSource.MEAL_PLAN_IMAGE.id)
    }
}
