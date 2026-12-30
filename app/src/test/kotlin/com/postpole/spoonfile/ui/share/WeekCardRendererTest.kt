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

    private val labels = WeekCardLabels("Spoonfile", "—")
    private val week = listOf("Montag", "Dienstag", "Mittwoch", "Donnerstag", "Freitag", "Samstag", "Sonntag")

    private fun content(long: Boolean = false) = WeekCardContent.from(
        "Meal plan · 30 Nov – 6 Dec",
        week.mapIndexed { i, d -> d to if (i < 5) listOf(if (long) "Very long title ".repeat(30) else "Soup $i") else emptyList() },
    )

    @Test fun render_is1080Wide_withPositiveHeight() {
        val bmp = WeekCardRenderer.render(content(), labels)
        assertEquals(1080, bmp.width)
        assertTrue(bmp.height > 0)
    }

    @Test fun render_longTitles_keepWidth_andDoNotThrow() {
        assertEquals(1080, WeekCardRenderer.render(content(long = true), labels).width)
    }

    @Test fun writeToCache_removesOlderCards() {
        val bmp = Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888)
        RecipeCardRenderer.writeToCache(tmp.root, bmp, prefix = "week-card")
        Thread.sleep(2)
        val second = RecipeCardRenderer.writeToCache(tmp.root, bmp, prefix = "week-card")
        assertEquals(listOf(second.name), File(tmp.root, "cards").list()!!.toList())
    }

    @Test fun writeToCache_blockedFolder_throwsIOException() {
        val blocked = tmp.newFile("blocked")
        try {
            RecipeCardRenderer.writeToCache(blocked, Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888), prefix = "week-card")
            fail("expected IOException")
        } catch (_: IOException) {
        }
    }
}
