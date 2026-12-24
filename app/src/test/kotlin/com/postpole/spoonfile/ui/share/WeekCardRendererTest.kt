package com.postpole.spoonfile.ui.share

import android.graphics.Bitmap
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

    private val days = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

    private fun week(vararg meals: Pair<Int, List<String>>): List<Pair<String, List<String>>> {
        val byDay = meals.toMap()
        return days.mapIndexed { i, d -> d to (byDay[i] ?: emptyList()) }
    }

    // --- card model ---

    @Test fun content_alwaysSevenRows_emptyDaysStayEmpty() {
        val c = WeekCardContent.from("Week", week(0 to listOf("Soup"), 2 to listOf("Pasta"), 4 to listOf("A", "B"), 5 to listOf("C"), 6 to listOf("D")))
        assertEquals(7, c.rows.size)
        assertEquals(listOf(false, true, false, true, false, false, false), c.rows.map { it.titles.isEmpty() })
        assertFalse(c.isEmpty)
    }

    @Test fun content_emptyWeek_isEmpty() {
        assertTrue(WeekCardContent.from("Week", week()).isEmpty)
    }

    @Test fun content_shortInput_isPaddedToSeven() {
        assertEquals(7, WeekCardContent.from("Week", listOf("Mon" to listOf("Soup"))).rows.size)
    }

    @Test fun content_longTitle_isTruncated_blankDropped() {
        val c = WeekCardContent.from("Week", week(0 to listOf("x".repeat(200), "  ")))
        val titles = c.rows[0].titles
        assertEquals(1, titles.size)
        assertEquals(WeekCardContent.MAX_TITLE_CHARS + 1, titles[0].length)
        assertTrue(titles[0].endsWith("…"))
    }

    @Test fun content_shortTitle_unchanged() {
        assertEquals("Soup", WeekCardContent.truncate("  Soup "))
    }

    // --- renderer ---

    @Test fun render_is1080Wide_withLongTitles() {
        val long = "Very long recipe title ".repeat(10)
        val content = WeekCardContent.from("Meal plan · 1 Dec – 7 Dec", week(0 to listOf(long, long), 3 to listOf(long)))
        val bmp = WeekCardRenderer.render(content, WeekCardLabels("Spoonfile", "play.google.com/store/apps/details?id=com.postpole.spoonfile"))
        assertEquals(1080, bmp.width)
        assertTrue(bmp.height > 800)
    }

    // --- cache ---

    private fun bitmap() = Bitmap.createBitmap(20, 20, Bitmap.Config.ARGB_8888)

    @Test fun writeToCache_unwritable_throwsIOException() {
        val cache = tmp.newFolder("cache")
        File(cache, "cards").writeText("not a folder")
        try {
            RecipeCardRenderer.writeToCache(cache, bitmap(), "week-card")
            fail("expected IOException")
        } catch (_: IOException) {
        }
    }

    @Test fun writeToCache_deletesOlderCards() {
        val cache = tmp.newFolder("cache2")
        val old = RecipeCardRenderer.writeToCache(cache, bitmap())
        val file = RecipeCardRenderer.writeToCache(cache, bitmap(), "week-card")
        assertTrue(file.name.startsWith("week-card-"))
        assertFalse(old.exists())
        assertEquals(listOf(file.name), File(cache, "cards").list()!!.toList())
    }
}
