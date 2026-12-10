package com.postpole.spoonfile.ui.share

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import com.postpole.spoonfile.data.IngredientEntity
import com.postpole.spoonfile.data.RecipeEntity
import com.postpole.spoonfile.data.RecipeWithDetails
import java.io.File
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class RecipeCardRendererTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    private val labels = RecipeCardLabels(
        servings = "Servings",
        total = "Total",
        minutes = { "$it min" },
        more = { "+$it more" },
        footer = "Spoonfile",
    )

    private fun details(
        title: String = "Soup",
        ingredients: List<IngredientEntity> = emptyList(),
        imageFile: String? = null,
        servings: Double? = null,
        servingsText: String? = null,
        totalMinutes: Int? = null,
    ) = RecipeWithDetails(
        recipe = RecipeEntity(
            uid = "u", title = title, createdAt = 0, updatedAt = 0,
            imageFile = imageFile, servings = servings, servingsText = servingsText, totalMinutes = totalMinutes,
        ),
        ingredients = ingredients,
        steps = emptyList(),
        categories = emptyList(),
    )

    private fun ings(n: Int) = (1..n).map { IngredientEntity(position = it, text = "item $it") }

    // --- card content ---

    @Test fun content_sixIngredients_noMore() {
        val c = RecipeCardContent.from(details(ingredients = ings(6)))
        assertEquals(6, c.ingredients.size)
        assertEquals(0, c.moreCount)
    }

    @Test fun content_capsAtSix_andCountsRest() {
        val c = RecipeCardContent.from(details(ingredients = ings(10)))
        assertEquals((1..6).map { "item $it" }, c.ingredients)
        assertEquals(4, c.moreCount)
    }

    @Test fun content_skipsHeadersAndBlankLines() {
        val lines = listOf(
            IngredientEntity(position = 0, text = "For the sauce", isHeader = true),
            IngredientEntity(position = 1, text = "  "),
            IngredientEntity(position = 2, text = " salt "),
        )
        val c = RecipeCardContent.from(details(ingredients = lines))
        assertEquals(listOf("salt"), c.ingredients)
        assertEquals(0, c.moreCount)
    }

    @Test fun content_missingFields() {
        val c = RecipeCardContent.from(details())
        assertNull(c.servings)
        assertNull(c.totalMinutes)
        assertTrue(c.ingredients.isEmpty())
        assertEquals(0, c.moreCount)
    }

    @Test fun content_servingsAndTime() {
        assertEquals("4", RecipeCardContent.from(details(servings = 4.0)).servings)
        assertEquals("2.5", RecipeCardContent.from(details(servings = 2.5)).servings)
        assertEquals("Serves 6", RecipeCardContent.from(details(servings = 4.0, servingsText = "Serves 6")).servings)
        assertEquals(45, RecipeCardContent.from(details(totalMinutes = 45)).totalMinutes)
    }

    // --- rendering ---

    @Test fun render_fixedWidth_noPhoto_noIngredients_veryLongTitle() = runBlocking {
        val bmp = RecipeCardRenderer.renderRecipe(details(title = "Long ".repeat(500)), labels) { null }
        assertEquals(RecipeCardRenderer.WIDTH, bmp.width)
        assertTrue(bmp.height > 0)
    }

    @Test fun render_fullCard() = runBlocking {
        val bmp = RecipeCardRenderer.renderRecipe(
            details(ingredients = ings(9), servings = 4.0, totalMinutes = 30), labels,
        ) { null }
        assertEquals(RecipeCardRenderer.WIDTH, bmp.width)
    }

    @Test fun photo_loads_cardIsTallerThanWithout() = runBlocking {
        val photo = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888)
        val withPhoto = RecipeCardRenderer.renderRecipe(details(imageFile = "p.jpg"), labels) { photo }
        val without = RecipeCardRenderer.renderRecipe(details(), labels) { null }
        assertTrue(withPhoto.height > without.height)
    }

    @Test fun photo_missingOrUnreadable_fallsBackToCardWithoutOne() = runBlocking {
        val without = RecipeCardRenderer.renderRecipe(details(imageFile = "gone.jpg"), labels) { null }
        val security = RecipeCardRenderer.renderRecipe(details(imageFile = "p.jpg"), labels) { throw SecurityException("revoked") }
        val io = RecipeCardRenderer.renderRecipe(details(imageFile = "p.jpg"), labels) { throw IOException("unreadable") }
        val plain = RecipeCardRenderer.renderRecipe(details(), labels) { error("must not load") }
        assertEquals(plain.height, without.height)
        assertEquals(plain.height, security.height)
        assertEquals(plain.height, io.height)
    }

    // --- cache files ---

    @Test fun writeToCache_deletesStaleCards() {
        val cache = File(context.cacheDir, "test-" + System.nanoTime()).apply { mkdirs() }
        val bmp = Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888)
        val first = RecipeCardRenderer.writeToCache(cache, bmp)
        File(cache, "cards/old.png").writeBytes(byteArrayOf(1))
        val second = RecipeCardRenderer.writeToCache(cache, bmp)
        val third = RecipeCardRenderer.writeToCache(cache, bmp)
        val remaining = File(cache, "cards").listFiles().orEmpty().toList()
        assertEquals(listOf(third), remaining)
        assertTrue(third.length() > 0)
        assertTrue(!first.exists() || first == third)
        assertTrue(!second.exists() || second == third)
    }

    // --- share intent ---

    @Test fun shareIntent_isPng_contentUri_withReadGrant() {
        val file = RecipeCardRenderer.writeToCache(context.cacheDir, Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888))
        val uri = RecipeCardRenderer.uriFor(context, file)
        val intent = RecipeCardRenderer.shareIntent(uri, "Soup", "Shared from Spoonfile\nhttps://play")
        assertEquals(Intent.ACTION_SEND, intent.action)
        assertEquals("image/png", intent.type)
        assertEquals("content", uri.scheme)
        assertEquals(uri, intent.getParcelableExtra(Intent.EXTRA_STREAM, android.net.Uri::class.java))
        assertTrue(intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        assertEquals("Shared from Spoonfile\nhttps://play", intent.getStringExtra(Intent.EXTRA_TEXT))

        // FileProvider caches its path roots per process, so the no-text case reuses this test's URI.
        assertTrue(!RecipeCardRenderer.shareIntent(uri, "Soup", null).hasExtra(Intent.EXTRA_TEXT))
    }
}
