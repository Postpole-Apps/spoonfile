package com.postpole.spoonfile.ui.recipes

import com.postpole.spoonfile.R
import com.postpole.spoonfile.data.RecipeSort
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class SortLabelTest {
    @Test
    fun sortLabelRes_mapsEverySortToItsExistingLabel() {
        assertEquals(R.string.sort_recent, sortLabelRes(RecipeSort.RECENT))
        assertEquals(R.string.sort_az, sortLabelRes(RecipeSort.AZ))
        assertEquals(R.string.sort_rating, sortLabelRes(RecipeSort.RATING))
        assertEquals(R.string.sort_last_cooked, sortLabelRes(RecipeSort.LAST_COOKED))
    }

    @Test
    fun sortHeadingRes_recent_isRecipesRecent_andOthersUseTheSortLabel() {
        assertEquals(R.string.recipes_recent, sortHeadingRes(RecipeSort.RECENT))
        assertEquals(R.string.sort_az, sortHeadingRes(RecipeSort.AZ))
        assertEquals(R.string.sort_rating, sortHeadingRes(RecipeSort.RATING))
        assertEquals(R.string.sort_last_cooked, sortHeadingRes(RecipeSort.LAST_COOKED))
    }

    @Test
    fun sortLabelRes_coversEveryEnumEntry() {
        val ids = RecipeSort.entries.map { sortLabelRes(it) }
        assertEquals(RecipeSort.entries.size, ids.toSet().size)
        ids.forEach { assertNotEquals(0, it) }
    }

    @Test
    fun recipesBody_isBlankWhileNotLoaded_whateverTheLibrary() {
        assertEquals(RecipesBody.BLANK, recipesBody(loaded = false, isEmptyLibrary = false))
        assertEquals(RecipesBody.BLANK, recipesBody(loaded = false, isEmptyLibrary = true))
    }

    @Test
    fun recipesBody_afterLoad_showsEmptyStateOrList() {
        assertEquals(RecipesBody.EMPTY, recipesBody(loaded = true, isEmptyLibrary = true))
        assertEquals(RecipesBody.LIST, recipesBody(loaded = true, isEmptyLibrary = false))
    }
}
