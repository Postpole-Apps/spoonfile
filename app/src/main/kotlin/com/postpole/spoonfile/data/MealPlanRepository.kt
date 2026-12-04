package com.postpole.spoonfile.data

import android.database.sqlite.SQLiteConstraintException
import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

/** [sourceCount] entries existed in the source week; [copied] new ones were written. */
data class CopyWeekResult(val sourceCount: Int, val copied: Int)

@Singleton
class MealPlanRepository @Inject constructor(
    private val db: AppDatabase,
    private val dao: MealPlanDao,
    private val recipes: RecipeDao,
    private val shopping: ShoppingRepository,
) {
    /** Entries for [from]..[to] (inclusive), ordered by day then position. */
    fun observeRange(from: LocalDate, to: LocalDate): Flow<List<MealPlanRow>> =
        dao.observeRange(from.toString(), to.toString())

    /** Appends [recipeId] to the end of [date]. Returns the new entry's id. */
    suspend fun add(date: LocalDate, recipeId: Long, now: Long = System.currentTimeMillis()): Long {
        val key = date.toString()
        return dao.insert(
            MealPlanEntryEntity(date = key, recipeId = recipeId, position = dao.maxPosition(key) + 1, createdAt = now),
        )
    }

    /** See [MealPlanDao.copyWeek]: runs inside a single Room transaction. */
    suspend fun copyWeek(fromStart: LocalDate, toStart: LocalDate, now: Long = System.currentTimeMillis()): CopyWeekResult =
        dao.copyWeek(fromStart, toStart, now)

    suspend fun remove(entryId: Long) = dao.delete(entryId)

    /**
     * Puts a removed [entry] back with its original id, day, position and createdAt. Returns false (and
     * writes nothing) when its recipe was deleted in the meantime.
     */
    suspend fun restore(entry: MealPlanEntryEntity): Boolean = try {
        dao.insert(entry)
        true
    } catch (e: SQLiteConstraintException) {
        false
    }

    /** See [MealPlanDao.move]: one Room transaction. */
    suspend fun move(entryId: Long, to: LocalDate): MoveResult = dao.move(entryId, to.toString())

    /**
     * Adds the ingredients (default servings, headers skipped) of each of [recipeIds], in order, to the
     * shopping list, grouped by recipe through [ShoppingRepository.addRecipeLines]. Returns how many lines
     * were added and how many were skipped because they were already on the list for that recipe.
     */
    suspend fun addToShopping(recipeIds: List<Long>, now: Long = System.currentTimeMillis()): AddLinesResult {
        val ingredients = recipes.allIngredients().filter { !it.isHeader }.groupBy { it.recipeId }
        // One transaction: every recipe's lines are added or none are, and concurrent calls are
        // serialised so positions stay contiguous.
        return db.withTransaction {
            var added = 0
            var skipped = 0
            for (id in recipeIds) {
                val result = shopping.addRecipeLines(id, ingredients[id].orEmpty().map { it.text }, now)
                added += result.added
                skipped += result.skipped
            }
            AddLinesResult(added, skipped)
        }
    }
}
