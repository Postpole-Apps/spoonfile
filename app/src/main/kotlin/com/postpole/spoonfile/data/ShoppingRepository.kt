package com.postpole.spoonfile.data

import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

/** [added] rows were inserted; [skipped] incoming non-blank lines were already on the list. */
data class AddLinesResult(val added: Int, val skipped: Int)

@Singleton
class ShoppingRepository @Inject constructor(private val dao: ShoppingDao) {
    fun observeRows(): Flow<List<ShoppingRow>> = dao.observeRows()

    /**
     * Adds already-scaled ingredient [lines] under [recipeId]. Blank lines are dropped; a line already on the
     * list for that recipe (trimmed, case-insensitive, checked rows included) or repeated earlier in this
     * call is skipped and counted in [AddLinesResult.skipped].
     */
    suspend fun addRecipeLines(recipeId: Long, lines: List<String>, now: Long = System.currentTimeMillis()): AddLinesResult {
        val clean = lines.map { it.trim() }.filter { it.isNotEmpty() }
        if (clean.isEmpty()) return AddLinesResult(0, 0)
        val seen = dao.textsForRecipe(recipeId).mapTo(HashSet()) { it.trim().lowercase() }
        val fresh = clean.filter { seen.add(it.lowercase()) }
        if (fresh.isNotEmpty()) {
            val base = dao.maxPosition() + 1
            dao.insertAll(
                fresh.mapIndexed { i, text ->
                    ShoppingItemEntity(text = text, recipeId = recipeId, position = base + i, createdAt = now)
                },
            )
        }
        return AddLinesResult(added = fresh.size, skipped = clean.size - fresh.size)
    }

    /** Adds a hand-typed item; it lands in "Other". Returns false for blank text. */
    suspend fun addByHand(text: String, now: Long = System.currentTimeMillis()): Boolean {
        val clean = text.trim()
        if (clean.isEmpty()) return false
        dao.insertAll(listOf(ShoppingItemEntity(text = clean, position = dao.maxPosition() + 1, createdAt = now)))
        return true
    }

    suspend fun setChecked(id: Long, checked: Boolean) = dao.setChecked(id, checked)

    /**
     * Replaces the text of row [id] with [text] trimmed; id, checked, recipe and position are untouched.
     * Returns false (and writes nothing) for blank text, a missing row, or text that did not change.
     */
    suspend fun updateText(id: Long, text: String): Boolean {
        val clean = text.trim()
        if (clean.isEmpty()) return false
        val row = dao.getById(id) ?: return false
        if (row.text == clean) return false
        dao.setText(id, clean)
        return true
    }

    /** Deletes one row and returns it (null if it was already gone). */
    suspend fun remove(id: Long): ShoppingItemEntity? {
        val row = dao.getById(id) ?: return null
        dao.delete(id)
        return row
    }

    /** Deletes every checked row and returns them. */
    suspend fun clearChecked(): List<ShoppingItemEntity> {
        val rows = dao.getChecked()
        if (rows.isEmpty()) return rows
        dao.deleteChecked()
        return rows
    }

    /**
     * Re-inserts [items] with their original id, position, checked and createdAt. Rows whose recipe no longer
     * exists lose their recipeId (they land in "Other"); rows whose id was reused are skipped.
     */
    suspend fun restore(items: List<ShoppingItemEntity>) {
        if (items.isEmpty()) return
        val wanted = items.mapNotNull { it.recipeId }.distinct()
        val alive = if (wanted.isEmpty()) emptySet() else dao.existingRecipeIds(wanted).toSet()
        dao.insertAllIgnore(
            items.map { if (it.recipeId != null && it.recipeId !in alive) it.copy(recipeId = null) else it },
        )
    }
}
