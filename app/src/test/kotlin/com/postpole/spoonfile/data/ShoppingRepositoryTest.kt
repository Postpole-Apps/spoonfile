package com.postpole.spoonfile.data

import android.content.Context
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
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

    private suspend fun recipe(title: String): Long =
        db.recipeDao().upsertWithChildren(
            RecipeEntity(uid = title, title = title, createdAt = 1, updatedAt = 1),
            emptyList(),
            emptyList(),
            emptyList(),
        )

    private suspend fun texts() = db.shoppingDao().getAll().map { it.text }

    @Test
    fun addRecipeLines_skipsLinesAlreadyOnTheListForThatRecipe() = runBlocking {
        val soup = recipe("Soup")
        assertEquals(AddLinesResult(2, 0), repo.addRecipeLines(soup, listOf("1 onion", "2 carrots")))

        val second = repo.addRecipeLines(soup, listOf("1 onion", "2 carrots", "1 leek"))

        assertEquals(AddLinesResult(added = 1, skipped = 2), second)
        assertEquals(listOf("1 onion", "2 carrots", "1 leek"), texts())
        // Positions stay contiguous at the end.
        assertEquals(listOf(0, 1, 2), db.shoppingDao().getAll().map { it.position })
    }

    @Test
    fun addRecipeLines_allSkipped_insertsNothing() = runBlocking {
        val soup = recipe("Soup")
        repo.addRecipeLines(soup, listOf("1 onion"))

        assertEquals(AddLinesResult(0, 1), repo.addRecipeLines(soup, listOf("1 onion")))
        assertEquals(1, db.shoppingDao().getAll().size)
    }

    @Test
    fun addRecipeLines_isCaseAndTrimInsensitive() = runBlocking {
        val soup = recipe("Soup")
        repo.addRecipeLines(soup, listOf("1 onion"))

        val result = repo.addRecipeLines(soup, listOf("  1 Onion  "))

        assertEquals(AddLinesResult(0, 1), result)
        assertEquals(listOf("1 onion"), texts())
    }

    @Test
    fun addRecipeLines_doesNotSkipTheSameTextUnderADifferentRecipe() = runBlocking {
        val soup = recipe("Soup")
        val salad = recipe("Salad")
        repo.addRecipeLines(soup, listOf("salt"))
        db.shoppingDao().insertAll(listOf(ShoppingItemEntity(text = "pepper", position = 5, createdAt = 1))) // "Other"

        assertEquals(AddLinesResult(2, 0), repo.addRecipeLines(salad, listOf("salt", "pepper")))
        assertEquals(listOf(soup, null, salad, salad), db.shoppingDao().getAll().map { it.recipeId })
    }

    @Test
    fun addRecipeLines_dedupesIdenticalLinesInTheSameCall() = runBlocking {
        val soup = recipe("Soup")

        val result = repo.addRecipeLines(soup, listOf("salt", "Salt ", "", "  ", "salt"))

        assertEquals(AddLinesResult(added = 1, skipped = 2), result)
        assertEquals(listOf("salt"), texts())
    }

    @Test
    fun addRecipeLines_allowsTheLineAgainAfterItWasCleared() = runBlocking {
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

    @Test
    fun addToShopping_isAllOrNothing() = runBlocking {
        val soup = db.recipeDao().upsertWithChildren(
            RecipeEntity(uid = "soup", title = "Soup", createdAt = 1, updatedAt = 1),
            listOf(IngredientEntity(position = 0, text = "2 onions")),
            emptyList(),
            emptyList(),
        )
        val stew = db.recipeDao().upsertWithChildren(
            RecipeEntity(uid = "stew", title = "Stew", createdAt = 1, updatedAt = 1),
            listOf(IngredientEntity(position = 0, text = "1 onion")),
            emptyList(),
            emptyList(),
        )
        // A failure after the first write rolls the whole add back.
        val failed = runCatching {
            db.withTransaction {
                repo.addRecipeLines(soup, listOf("2 onions"))
                error("boom")
            }
        }
        assertEquals(true, failed.isFailure)
        assertEquals(emptyList<String>(), texts())

        val plan = MealPlanRepository(db, db.mealPlanDao(), db.recipeDao(), repo)
        assertEquals(AddLinesResult(1, 0), plan.addToShopping(listOf(soup, stew)))
        assertEquals(listOf("3 onions"), texts())
    }

    @Test
    fun addRecipeLines_blankOnlyIsAZeroResult() = runBlocking {
        val soup = recipe("Soup")

        assertEquals(AddLinesResult(0, 0), repo.addRecipeLines(soup, listOf("", "   ")))
        assertEquals(0, db.shoppingDao().getAll().size)
    }

    @Test
    fun updateText_keepsIdCheckedAndPosition_andTrims() = runBlocking {
        val soup = recipe("Soup")
        repo.addRecipeLines(soup, listOf("1 leek", "2 onions", "3 carrots"))
        val before = db.shoppingDao().getAll()
        val target = before[1]
        repo.setChecked(target.id, true)

        assertEquals(true, repo.updateText(target.id, "  3 onions  "))

        val after = db.shoppingDao().getAll()
        assertEquals(before.map { it.id }, after.map { it.id })
        assertEquals(listOf("1 leek", "3 onions", "3 carrots"), after.map { it.text })
        assertEquals(before.map { it.position }, after.map { it.position })
        assertEquals(listOf(false, true, false), after.map { it.checked })
        assertEquals(soup, after[1].recipeId)
    }

    @Test
    fun updateText_blankOrUnchangedWritesNothing() = runBlocking {
        repo.addByHand("2 onions")
        val id = db.shoppingDao().getAll().single().id

        assertEquals(false, repo.updateText(id, "   "))
        assertEquals(false, repo.updateText(id, " 2 onions "))
        assertEquals(false, repo.updateText(id + 99, "x"))
        assertEquals(listOf("2 onions"), texts())
    }
}
