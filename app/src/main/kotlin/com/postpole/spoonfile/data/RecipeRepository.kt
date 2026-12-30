package com.postpole.spoonfile.data

import com.postpole.spoonfile.analytics.CrashReporter
import com.postpole.spoonfile.analytics.CrashTags
import com.postpole.spoonfile.analytics.NoOpCrashReporter
import com.postpole.spoonfile.di.IoDispatcher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.withContext
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max

@Singleton
class RecipeRepository @Inject constructor(
    private val dao: RecipeDao,
    private val images: ImageStore,
    @IoDispatcher private val io: CoroutineDispatcher = Dispatchers.IO,
    private val crashReporter: CrashReporter = NoOpCrashReporter,
) {
    private fun reportImage(t: Throwable) = crashReporter.recordNonFatal(CrashTags.IMAGE_LOAD, t)

    /** [query] is matched literally: `%`, `_` and `\` are escaped before reaching the DAO's LIKE. */
    fun observeList(
        query: String = "",
        categoryId: Long? = null,
        favoritesOnly: Boolean = false,
        sort: RecipeSort = RecipeSort.RECENT,
    ): Flow<List<RecipeEntity>> =
        combine(dao.observeList(escapeLike(query.trim()), categoryId, favoritesOnly, sort), pending) { list, hidden ->
            if (hidden == null) list else list.filterNot { it.id == hidden }
        }

    fun observeDetails(id: Long): Flow<RecipeWithDetails?> = dao.observeDetails(id)

    fun count(): Flow<Int> = dao.count()

    /** Up to [limit] recipes with a `lastCookedAt`, newest first. */
    fun observeRecentlyCooked(limit: Int): Flow<List<RecipeEntity>> = dao.observeRecentlyCooked(limit)

    /** Every ingredient line of every saved recipe (headers excluded). */
    fun observeIngredientTexts(): Flow<List<String>> = dao.observeIngredientTexts()

    suspend fun allDetails():List<RecipeWithDetails> = dao.allDetails().map { it.ordered() }

    /** The stored photo file for [name], or null when it no longer exists. */
    fun photoFile(name: String): java.io.File? = images.resolve(name).takeIf { it.isFile }

    suspend fun getByUid(uid: String): RecipeEntity? = dao.getByUid(uid)

    suspend fun dedupeKeys(): List<DedupeKey> = dao.dedupeKeys()

    suspend fun findBySourceUrl(url: String): RecipeEntity? = dao.findBySourceUrl(url)

    /** One transaction; removes the previous photo file if the recipe's photo was replaced or cleared. */
    suspend fun upsertWithChildren(
        recipe: RecipeEntity,
        ingredients: List<IngredientEntity>,
        steps: List<StepEntity>,
        categoryIds: List<Long>,
    ): Long {
        val previous = if (recipe.id != 0L) dao.getById(recipe.id) else dao.getByUid(recipe.uid)
        val id = dao.upsertWithChildren(recipe, ingredients, steps, categoryIds)
        previous?.imageFile?.takeIf { it != recipe.imageFile }?.let { deleteImage(it) }
        return id
    }

    /**
     * Copies recipe [id] (text, source, ingredients, steps, categories and a separate photo file) into a new recipe
     * titled `titleFormat(title)` capped at [TITLE_MAX]. Rating, favourite and last-cooked are reset. Null if the
     * recipe is gone. The recipe-count cap is the caller's job.
     */
    suspend fun duplicate(id: Long, titleFormat: (String) -> String, now: Long): Long? = withContext(io) {
        val source = dao.observeDetails(id).first() ?: return@withContext null
        val r = source.recipe
        val photo = r.imageFile?.let(images::copy)
        val copy = r.copy(
            id = 0,
            uid = UUID.randomUUID().toString(),
            title = titleFormat(r.title).take(TITLE_MAX),
            imageFile = photo,
            rating = 0,
            favorite = false,
            lastCookedAt = null,
            createdAt = now,
            updatedAt = now,
        )
        try {
            upsertWithChildren(
                copy,
                source.ingredients.map { it.copy(id = 0, recipeId = 0) },
                source.steps.map { it.copy(id = 0, recipeId = 0) },
                source.categories.map { it.id },
            )
        } catch (e: Exception) {
            photo?.let { images.delete(it) }
            throw e
        }
    }

    /** Records that Cook mode was finished for [id]. One timestamp (overwrites); does not touch `updatedAt`. */
    suspend fun countCookedSince(sinceMillis: Long): Int = dao.countCookedSince(sinceMillis)

    suspend fun markCooked(id: Long, nowMillis: Long = System.currentTimeMillis()) = dao.markCooked(id, nowMillis)

    /** Cook mode feedback: sets only rating and notes. Does not touch `updatedAt`, `lastCookedAt` or children. */
    suspend fun saveCookFeedback(id: Long, rating: Int, notes: String?) = dao.setRatingAndNotes(id, rating, notes)

    /** Deletes the recipe (children cascade) and its photo file. */
    suspend fun delete(id: Long) {
        val image = dao.getById(id)?.imageFile
        dao.delete(id)
        image?.let { deleteImage(it) }
    }

    private val pending = MutableStateFlow<Long?>(null)

    /** The recipe whose delete is waiting for Undo: hidden from [observeList], but row and photo still exist. */
    val pendingDelete: StateFlow<Long?> = pending

    /**
     * Starts a delete that can still be undone: only hides recipe [id] from the list. Nothing is removed until
     * [commitDelete]. A delete already waiting for another recipe is committed now (one Undo at a time).
     */
    suspend fun scheduleDelete(id: Long) {
        val previous = pending.getAndUpdate { id }
        if (previous != null && previous != id) commitSafely(previous)
    }

    /** Cancels the waiting delete of [id]. Nothing was removed, so nothing is re-inserted. */
    fun undoDelete(id: Long): Boolean = pending.compareAndSet(id, null)

    /** Removes row and photo of [id] if its delete is still waiting; a no-op after Undo or an earlier commit. */
    suspend fun commitDelete(id: Long) {
        if (pending.compareAndSet(id, null)) commitSafely(id)
    }

    /** Never throws: a failure is reported with a fixed tag, and the recipe then simply still exists. */
    private suspend fun commitSafely(id: Long) {
        try {
            // Not cancellable: a cancel between the row and the photo would leave a half-deleted recipe.
            withContext(NonCancellable) { delete(id) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            crashReporter.recordNonFatal(CrashTags.RECIPE_DELETE, e)
        }
    }

    /**
     * Decodes, downsamples and stores a photo off the main thread; returns the stored file name, or null when the
     * write fails (disk full, read-only): the caller keeps the recipe without the photo. An undecodable image still
     * throws [IllegalArgumentException].
     */
    suspend fun savePhoto(bytes: ByteArray): String? = withContext(io) { saveOrNull { images.save(bytes) } }

    private inline fun saveOrNull(save: () -> String?): String? = try {
        save()
    } catch (e: java.io.IOException) {
        crashReporter.recordNonFatal(CrashTags.IMAGE_SAVE, e)
        null
    }

    /** Reads the stream (e.g. a Photo Picker uri) and stores it as a photo, all on the IO dispatcher. Null if unreadable. */
    suspend fun savePhotoFrom(open: () -> java.io.InputStream?): String? = withContext(io) {
        try {
            loadOrPlaceholder(::reportImage) { open()?.use { saveOrNull { images.save(it.readBytes()) } } }
        } catch (_: java.io.IOException) {
            // Reading the source failed (not a write problem): same outcome, no photo.
            null
        }
    }

    /** Removes a stored photo file, off the main thread. */
    suspend fun deleteImage(name: String) {
        withContext(io) { images.delete(name) }
    }

    /** Loads a stored photo for display, downsampled to about [maxEdge] px, off the main thread. */
    suspend fun loadPhoto(name: String, maxEdge: Int): android.graphics.Bitmap? =
        withContext(io) { loadOrPlaceholder(::reportImage) { images.decode(name, maxEdge) } }

    suspend fun remainingSlots(isPro: Boolean): Int =
        if (isPro) Int.MAX_VALUE else max(0, Limits.FREE_RECIPE_LIMIT - dao.countNow())

    suspend fun canAdd(isPro: Boolean, n: Int = 1): Boolean = remainingSlots(isPro) >= n

    companion object {
        const val TITLE_MAX = 200

        /** Escapes backslash, `%` and `_` so text matches literally under `LIKE ... ESCAPE '\'`. */
        fun escapeLike(query: String): String =
            query.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
    }
}
