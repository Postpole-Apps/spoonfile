package com.postpole.spoonfile.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
class MealPlanDaoTest {
    private lateinit var db: AppDatabase
    private lateinit var plan: MealPlanRepository
    private lateinit var shopping: ShoppingRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        shopping = ShoppingRepository(db.shoppingDao())
        plan = MealPlanRepository(db, db.mealPlanDao(), db.recipeDao(), shopping)
    }

    @After
    fun tearDown() = db.close()

    private suspend fun recipe(title: String, vararg ingredients: String): Long =
        db.recipeDao().upsertWithChildren(
            RecipeEntity(uid = title, title = title, createdAt = 1, updatedAt = 1),
            listOf(IngredientEntity(position = 0, text = "For the sauce", isHeader = true)) +
                ingredients.map { IngredientEntity(position = 0, text = it) },
            emptyList(),
            emptyList(),
        )

    private val monday = LocalDate.of(2026, 11, 23)

    private suspend fun week(from: LocalDate = monday) = plan.observeRange(from, from.plusDays(6)).first()

    @Test
    fun add_ordersEntriesWithinADayAndAllowsDuplicates() = runBlocking {
        val soup = recipe("Soup")
        val salad = recipe("Salad")
        plan.add(monday, soup)
        plan.add(monday, salad)
        plan.add(monday, soup)

        val rows = week()
        assertEquals(listOf("Soup", "Salad", "Soup"), rows.map { it.recipeTitle })
        assertEquals(listOf(0, 1, 2), rows.map { it.entry.position })
        assertEquals(listOf("2026-11-23"), rows.map { it.entry.date }.distinct())
    }

    @Test
    fun observeRange_returnsOnlyThatWeekInDayOrder() = runBlocking {
        val soup = recipe("Soup")
        plan.add(monday.plusDays(7), soup) // next week
        plan.add(monday.plusDays(2), soup)
        plan.add(monday.minusDays(1), soup) // previous week
        plan.add(monday, soup)
        plan.add(monday.plusDays(6), soup)

        assertEquals(
            listOf("2026-11-23", "2026-11-25", "2026-11-29"),
            week().map { it.entry.date },
        )
        assertEquals(listOf("2026-11-30"), week(monday.plusDays(7)).map { it.entry.date })
    }

    @Test
    fun remove_deletesOnlyThatEntry() = runBlocking {
        val soup = recipe("Soup")
        val first = plan.add(monday, soup)
        plan.add(monday, soup)

        plan.remove(first)

        assertEquals(1, week().size)
    }

    @Test
    fun deletingARecipe_cascadesItsPlanEntries() = runBlocking {
        val soup = recipe("Soup")
        val salad = recipe("Salad")
        plan.add(monday, soup)
        plan.add(monday.plusDays(1), soup)
        plan.add(monday, salad)

        db.recipeDao().delete(soup)

        assertEquals(listOf("Salad"), week().map { it.recipeTitle })
        assertEquals(1, db.mealPlanDao().getAll().size)
    }

    @Test
    fun deletingARecipe_stillKeepsItsShoppingItems() = runBlocking {
        val soup = recipe("Soup", "2 tomatoes")
        shopping.addRecipeLines(soup, listOf("2 tomatoes"))
        plan.add(monday, soup)

        db.recipeDao().delete(soup)

        val items = db.shoppingDao().getAll()
        assertEquals(listOf("2 tomatoes"), items.map { it.text })
        assertEquals(listOf<Long?>(null), items.map { it.recipeId })
    }

    @Test
    fun addToShopping_groupsByRecipeAtDefaultServingsAndSkipsHeaders() = runBlocking {
        val soup = recipe("Soup", "2 tomatoes", "1 onion")
        val salad = recipe("Salad", "1 lettuce")

        val added = plan.addToShopping(listOf(soup, salad))

        assertEquals(AddLinesResult(added = 3, skipped = 0), added)
        val rows = db.shoppingDao().getAll()
        assertEquals(listOf("2 tomatoes", "1 onion", "1 lettuce"), rows.map { it.text })
        assertEquals(listOf(soup, soup, salad), rows.map { it.recipeId })
    }

    @Test
    fun addToShopping_withNothingToAddIsZero() = runBlocking {
        assertEquals(AddLinesResult(0, 0), plan.addToShopping(emptyList()))
        assertEquals(AddLinesResult(0, 0), plan.addToShopping(listOf(recipe("Empty"))))
    }

    @Test
    fun addToShopping_secondTimeSkipsEverythingAndReportsSkipped() = runBlocking {
        val soup = recipe("Soup", "2 tomatoes", "1 onion")
        val salad = recipe("Salad", "1 lettuce")
        plan.addToShopping(listOf(soup, salad))

        val again = plan.addToShopping(listOf(soup, salad))

        assertEquals(AddLinesResult(added = 0, skipped = 3), again)
        assertEquals(3, db.shoppingDao().getAll().size)
    }

    @Test
    fun addToShopping_concurrentCalls_giveContiguousNonDuplicatePositions() = runBlocking {
        val recipes = List(8) { i -> recipe("Soup $i", "2 tomatoes", "1 onion", "1 lettuce") }

        val results = withContext(Dispatchers.Default) {
            recipes.map { id -> async { plan.addToShopping(listOf(id)) } }.awaitAll()
        }

        assertEquals(List(8) { AddLinesResult(3, 0) }, results)
        val rows = db.shoppingDao().getAll()
        assertEquals(24, rows.size)
        assertEquals((0 until 24).toList(), rows.map { it.position }.sorted())
        // Each call's three lines stay together, in order.
        rows.sortedBy { it.position }.chunked(3).forEach { chunk ->
            assertEquals(listOf("2 tomatoes", "1 onion", "1 lettuce"), chunk.map { it.text })
        }
    }

    @Test
    fun addToShopping_concurrentCallsForTheSameRecipe_insertOnce() = runBlocking {
        val soup = recipe("Soup", "2 tomatoes", "1 onion")

        val results = withContext(Dispatchers.Default) {
            List(8) { async { plan.addToShopping(listOf(soup)) } }.awaitAll()
        }

        assertEquals(2, results.sumOf { it.added })
        assertEquals(14, results.sumOf { it.skipped })
        assertEquals(2, db.shoppingDao().getAll().size)
    }

    @Test
    fun addToShopping_failurePartwayRollsBackEveryRow() = runBlocking {
        val soup = recipe("Soup", "2 tomatoes")
        val salad = recipe("Salad", "1 lettuce")
        val real = db.shoppingDao()
        var inserts = 0
        val failing = object : ShoppingDao by real {
            override suspend fun insertAll(items: List<ShoppingItemEntity>) {
                if (++inserts == 2) error("boom")
                real.insertAll(items)
            }
        }
        val flaky = MealPlanRepository(db, db.mealPlanDao(), db.recipeDao(), ShoppingRepository(failing))

        val thrown = runCatching { flaky.addToShopping(listOf(soup, salad)) }.exceptionOrNull()

        assertEquals("boom", thrown?.message)
        assertEquals(0, real.getAll().size)
    }

    @Test
    fun move_appendsToEndOfTargetDay() = runBlocking {
        val soup = recipe("Soup")
        val salad = recipe("Salad")
        val stew = recipe("Stew")
        val moving = plan.add(monday, soup)
        plan.add(monday.plusDays(1), salad)
        plan.add(monday.plusDays(1), stew)

        assertEquals(MoveResult.MOVED, plan.move(moving, monday.plusDays(1)))

        assertEquals(listOf("Salad", "Stew", "Soup"), week().filter { it.entry.date == monday.plusDays(1).toString() }.map { it.recipeTitle })
        assertEquals(0, week().count { it.entry.date == monday.toString() })
    }

    @Test
    fun move_keepsIdAndCreatedAt() = runBlocking {
        val soup = recipe("Soup")
        val id = plan.add(monday, soup, now = 777)

        plan.move(id, monday.plusDays(3))

        val moved = db.mealPlanDao().getById(id)!!
        assertEquals(id, moved.id)
        assertEquals(777L, moved.createdAt)
        assertEquals(monday.plusDays(3).toString(), moved.date)
    }

    @Test
    fun move_sameDay_isUnchanged() = runBlocking {
        val id = plan.add(monday, recipe("Soup"))

        assertEquals(MoveResult.UNCHANGED, plan.move(id, monday))
        assertEquals(1, week().size)
    }

    @Test
    fun move_missingEntry_isUnchanged() = runBlocking {
        assertEquals(MoveResult.UNCHANGED, plan.move(12345, monday))
        assertEquals(0, db.mealPlanDao().getAll().size)
    }

    @Test
    fun move_sameRecipeAlreadyOnTargetDay_isAlreadyPlanned_andWritesNothing() = runBlocking {
        val soup = recipe("Soup")
        val id = plan.add(monday, soup)
        plan.add(monday.plusDays(1), soup)
        val before = db.mealPlanDao().getAll()

        assertEquals(MoveResult.ALREADY_PLANNED, plan.move(id, monday.plusDays(1)))

        assertEquals(before, db.mealPlanDao().getAll())
    }

    @Test
    fun move_sameRecipeTwiceOnSourceDay_movesOnlyOne() = runBlocking {
        val soup = recipe("Soup")
        val first = plan.add(monday, soup)
        val second = plan.add(monday, soup)

        assertEquals(MoveResult.MOVED, plan.move(first, monday.plusDays(1)))

        assertEquals(monday.plusDays(1).toString(), db.mealPlanDao().getById(first)!!.date)
        assertEquals(monday.toString(), db.mealPlanDao().getById(second)!!.date)
    }

    @Test
    fun restore_putsBackSameIdDayPositionAndCreatedAt() = runBlocking {
        val soup = recipe("Soup")
        plan.add(monday, soup, now = 5)
        val id = plan.add(monday, soup, now = 9)
        plan.add(monday, soup, now = 11)
        val entry = db.mealPlanDao().getById(id)!!

        plan.remove(id)
        assertEquals(true, plan.restore(entry))

        assertEquals(entry, db.mealPlanDao().getById(id))
        assertEquals(listOf(5L, 9L, 11L), week().map { it.entry.createdAt })
    }

    @Test
    fun restore_afterRecipeDeleted_returnsFalse_andDoesNotThrow() = runBlocking {
        val soup = recipe("Soup")
        val id = plan.add(monday, soup)
        val entry = db.mealPlanDao().getById(id)!!

        plan.remove(id)
        db.recipeDao().delete(soup)

        assertEquals(false, plan.restore(entry))
        assertEquals(0, db.mealPlanDao().getAll().size)
    }
}
