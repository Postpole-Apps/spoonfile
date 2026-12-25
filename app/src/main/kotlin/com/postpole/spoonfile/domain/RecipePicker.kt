package com.postpole.spoonfile.domain

import com.postpole.spoonfile.data.RecipeEntity
import kotlin.random.Random

/** Picks the "Surprise me" recipe. Pure and on-device: stored data only, random source injectable for tests. */
object RecipePicker {
    const val RECENT_DAYS = 14
    private const val DAY_MS = 24L * 60 * 60 * 1000

    /**
     * One recipe from [recipes], or null when it is empty.
     *
     * Prefers recipes not cooked in the last [RECENT_DAYS] days (never cooked counts as not recent); when every
     * candidate was cooked recently it still returns one. When more than one recipe exists, [previousId] is never
     * returned again, so "Try another" always changes the pick.
     */
    fun pick(
        recipes: List<RecipeEntity>,
        nowMillis: Long,
        previousId: Long? = null,
        random: Random = Random.Default,
    ): RecipeEntity? {
        if (recipes.isEmpty()) return null
        val candidates = if (recipes.size > 1) recipes.filter { it.id != previousId } else recipes
        val cutoff = nowMillis - RECENT_DAYS * DAY_MS
        val preferred = candidates.filter { r -> r.lastCookedAt?.let { it < cutoff } ?: true }
        val pool = preferred.ifEmpty { candidates }
        return pool[random.nextInt(pool.size)]
    }
}
