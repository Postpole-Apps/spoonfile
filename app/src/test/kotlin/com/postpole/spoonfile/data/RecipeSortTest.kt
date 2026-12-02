package com.postpole.spoonfile.data

import org.junit.Assert.assertEquals
import org.junit.Test

class RecipeSortTest {
    @Test
    fun fromStored_null_isRecent() = assertEquals(RecipeSort.RECENT, RecipeSort.fromStored(null))

    @Test
    fun fromStored_empty_isRecent() = assertEquals(RecipeSort.RECENT, RecipeSort.fromStored(""))

    @Test
    fun fromStored_unknown_isRecent() = assertEquals(RecipeSort.RECENT, RecipeSort.fromStored("BOGUS"))

    @Test
    fun fromStored_eachName_roundTrips() {
        for (sort in RecipeSort.entries) assertEquals(sort, RecipeSort.fromStored(sort.name))
    }
}
