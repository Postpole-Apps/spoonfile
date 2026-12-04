package com.postpole.spoonfile.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ShoppingRepositoryTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: ShoppingRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        repo = ShoppingRepository(db.shoppingDao())
    }

    @After
    fun tearDown() = db.close()

    private suspend fun recipe(title: String) = db.recipeDao().upsertWithChildren(
        RecipeEntity(uid = title, title = title, createdAt = 1, updatedAt = 1),
        emptyList(), emptyList(), emptyList(),
    )

    private suspend fun texts() = db.shoppingDao().getAll().map { it.text }

    @Test
    fun addRecipeLines_skipsLinesAlreadyOnTheListForThatRecipe() = runTest {
        val soup = recipe("Soup")
        repo.addRecipeLines(soup, listOf("1 onion", "2 carrots"))

        val again = repo.addRecipeLines(soup, listOf("1 onion", "2 carrots", "3 potatoes"))

        assertEquals(AddLinesResult(added = 1, skipped = 2), again)
        assertEquals(listOf("1 onion", "2 carrots", "3 potatoes"), texts())
        assertEquals(listOf(0, 1, 2), db.shoppingDao().getAll().map { it.position })
        assertEquals(AddLinesResult(0, 2), repo.addRecipeLines(soup, listOf("1 onion", "2 carrots")))
    }

    @Test
    fun addRecipeLines_isCaseAndTrimInsensitive() = runTest {
        val soup = recipe("Soup")
        repo.addRecipeLines(soup, listOf("1 onion"))

        val result = repo.addRecipeLines(soup, listOf("  1 Onion ", "   "))

        assertEquals(AddLinesResult(added = 0, skipped = 1), result)
        assertEquals(listOf("1 onion"), texts())
    }

    @Test
    fun addRecipeLines_doesNotSkipTheSameTextUnderADifferentRecipe() = runTest {
        val soup = recipe("Soup")
        val bread = recipe("Bread")
        repo.addRecipeLines(soup, listOf("salt"))
        repo.addByHand("salt")

        val result = repo.addRecipeLines(bread, listOf("salt"))

        assertEquals(AddLinesResult(added = 1, skipped = 0), result)
        assertEquals(listOf(soup, null, bread), db.shoppingDao().getAll().map { it.recipeId })
    }

    @Test
    fun addRecipeLines_dedupesIdenticalLinesInTheSameCall() = runTest {
        val soup = recipe("Soup")

        val result = repo.addRecipeLines(soup, listOf("salt", " Salt", "pepper"))

        assertEquals(AddLinesResult(added = 2, skipped = 1), result)
        assertEquals(listOf("salt", "pepper"), texts())
    }

    @Test
    fun addRecipeLines_allowsTheLineAgainAfterItWasCleared() = runTest {
        val soup = recipe("Soup")
        repo.addRecipeLines(soup, listOf("1 onion"))
        val row = db.shoppingDao().getAll().single()
        repo.setChecked(row.id, true)

        // A checked row still counts as on the list.
        assertEquals(AddLinesResult(0, 1), repo.addRecipeLines(soup, listOf("1 onion")))

        repo.clearChecked()
        assertEquals(AddLinesResult(1, 0), repo.addRecipeLines(soup, listOf("1 onion")))
        assertEquals(listOf("1 onion"), texts())
    }
}
