package com.postpole.spoonfile.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class RecipeRepositoryDuplicateTest {
    @get:Rule val tmp = TemporaryFolder()

    private lateinit var db: AppDatabase
    private lateinit var images: ImageStore
    private lateinit var repo: RecipeRepository

    private val copySuffix: (String) -> String = { "$it (copy)" }

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        images = ImageStore(File(tmp.root, "images"))
        repo = RecipeRepository(db.recipeDao(), images, Dispatchers.Unconfined)
    }

    @After
    fun tearDown() = db.close()

    private fun photo(name: String = "orig.jpg"): String {
        images.dir.mkdirs()
        File(images.dir, name).writeBytes(byteArrayOf(1, 2, 3, 4))
        return name
    }

    private fun seed(title: String = "Soup", image: String? = null): Long = runBlocking {
        val cat = db.categoryDao().getOrCreate("Dinner")
        repo.upsertWithChildren(
            RecipeEntity(
                uid = "u1",
                title = title,
                description = "d",
                servingsText = "4",
                servings = 4.0,
                prepMinutes = 5,
                cookMinutes = 10,
                totalMinutes = 15,
                notes = "n",
                nutritionText = "nu",
                sourceName = "Site",
                sourceUrl = "https://x.test/a",
                imageFile = image,
                rating = 4,
                favorite = true,
                origin = RecipeOrigin.WEB,
                createdAt = 1,
                updatedAt = 2,
                lastCookedAt = 3,
            ),
            listOf(
                IngredientEntity(position = 0, text = "For the broth", isHeader = true),
                IngredientEntity(position = 1, text = "2 carrots"),
            ),
            listOf(StepEntity(position = 0, text = "Chop"), StepEntity(position = 1, text = "Boil")),
            listOf(cat),
        )
    }

    private fun details(id: Long) = runBlocking { repo.observeDetails(id).first()!! }

    @Test
    fun duplicate_copiesTextIngredientsStepsCategories_newUidAndIds() = runBlocking {
        val src = seed()
        val newId = repo.duplicate(src, copySuffix, now = 100)!!
        val a = details(src)
        val b = details(newId)

        assertNotEquals(src, newId)
        assertNotEquals(a.recipe.uid, b.recipe.uid)
        assertEquals("Soup (copy)", b.recipe.title)
        assertEquals(
            a.recipe.copy(
                id = b.recipe.id,
                uid = b.recipe.uid,
                title = b.recipe.title,
                rating = 0,
                favorite = false,
                lastCookedAt = null,
                createdAt = 100,
                updatedAt = 100,
            ),
            b.recipe,
        )
        assertEquals(
            a.ingredients.map { Triple(it.position, it.text, it.isHeader) },
            b.ingredients.map { Triple(it.position, it.text, it.isHeader) },
        )
        assertEquals(a.steps.map { it.position to it.text }, b.steps.map { it.position to it.text })
        assertTrue(b.ingredients.map { it.id }.intersect(a.ingredients.map { it.id }.toSet()).isEmpty())
        assertTrue(b.steps.map { it.id }.intersect(a.steps.map { it.id }.toSet()).isEmpty())
        assertEquals(a.categories.map { it.id }, b.categories.map { it.id })
        assertEquals("Site", b.recipe.sourceName)
        assertEquals(RecipeOrigin.WEB, b.recipe.origin)
    }

    @Test
    fun duplicate_resetsRatingFavoriteLastCooked_setsTimestampsFromNow() = runBlocking {
        val newId = repo.duplicate(seed(), { it }, now = 555)!!
        val r = details(newId).recipe
        assertEquals(0, r.rating)
        assertFalse(r.favorite)
        assertNull(r.lastCookedAt)
        assertEquals(555L, r.createdAt)
        assertEquals(555L, r.updatedAt)
    }

    @Test
    fun duplicate_copiesPhotoToNewFile_deletingOriginalKeepsCopy() = runBlocking {
        val src = seed(image = photo())
        val newId = repo.duplicate(src, { it }, now = 1)!!
        val copyName = details(newId).recipe.imageFile
        assertNotNull(copyName)
        assertNotEquals("orig.jpg", copyName)
        assertTrue(File(images.dir, copyName!!).isFile)

        repo.delete(src)
        assertFalse(File(images.dir, "orig.jpg").exists())
        assertTrue(File(images.dir, copyName).isFile)
        assertEquals(listOf<Byte>(1, 2, 3, 4), File(images.dir, copyName).readBytes().toList())
    }

    @Test
    fun duplicate_missingPhotoFile_copyHasNoPhoto() = runBlocking {
        val src = seed(image = "gone.jpg")
        val newId = repo.duplicate(src, { it }, now = 1)!!
        assertNull(details(newId).recipe.imageFile)
    }

    @Test
    fun duplicate_titleIsFormattedAndCappedAt200() = runBlocking {
        val src = seed(title = "x".repeat(300))
        val newId = repo.duplicate(src, copySuffix, now = 1)!!
        assertEquals("x".repeat(200), details(newId).recipe.title)
    }

    @Test
    fun duplicate_unknownId_returnsNull() = runBlocking {
        assertNull(repo.duplicate(999, { it }, now = 1))
    }
}
