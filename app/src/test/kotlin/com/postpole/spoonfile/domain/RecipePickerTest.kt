package com.postpole.spoonfile.domain

import com.postpole.spoonfile.data.RecipeEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class RecipePickerTest {
    private val day = 24L * 60 * 60 * 1000
    private val now = 100 * day

    private fun recipe(id: Long, cookedDaysAgo: Int? = null) = RecipeEntity(
        id = id, uid = "u$id", title = "Dish $id", createdAt = 1, updatedAt = 1,
        lastCookedAt = cookedDaysAgo?.let { now - it * day },
    )

    @Test fun empty_returnsNull() {
        assertNull(RecipePicker.pick(emptyList(), now))
    }

    @Test fun singleRecipe_isReturned_evenAsPrevious() {
        val only = recipe(1, cookedDaysAgo = 1)
        assertEquals(only, RecipePicker.pick(listOf(only), now, previousId = 1))
    }

    @Test fun recencyPreference_eightCookedYesterday_picksFromTheOtherTwo() {
        val list = (1L..8L).map { recipe(it, cookedDaysAgo = 1) } + recipe(9, cookedDaysAgo = 30) + recipe(10)
        repeat(200) { seed ->
            val id = RecipePicker.pick(list, now, random = Random(seed))!!.id
            assertTrue("picked $id", id == 9L || id == 10L)
        }
    }

    @Test fun allCookedRecently_stillReturnsOne() {
        val list = (1L..5L).map { recipe(it, cookedDaysAgo = 2) }
        assertTrue(RecipePicker.pick(list, now, random = Random(1)) in list)
    }

    @Test fun fourteenDayBoundary_exactlyFourteenDaysAgoCountsAsNotRecent() {
        val older = recipe(1, cookedDaysAgo = 15)
        val recent = recipe(2, cookedDaysAgo = 13)
        repeat(50) { assertEquals(older, RecipePicker.pick(listOf(older, recent), now, random = Random(it))) }
    }

    @Test fun filteredList_onlyPicksFromTheGivenRecipes() {
        val filtered = listOf(recipe(3), recipe(4, cookedDaysAgo = 1))
        repeat(50) { assertTrue(RecipePicker.pick(filtered, now, random = Random(it))!!.id in setOf(3L, 4L)) }
    }

    @Test fun reRoll_neverRepeatsThePrevious() {
        val list = listOf(recipe(1), recipe(2), recipe(3))
        repeat(300) { seed ->
            assertNotEquals(2L, RecipePicker.pick(list, now, previousId = 2, random = Random(seed))!!.id)
        }
    }

    @Test fun reRoll_withTwoRecipes_alwaysSwitches() {
        val list = listOf(recipe(1, cookedDaysAgo = 40), recipe(2, cookedDaysAgo = 1))
        // The only preferred recipe is the previous one: the pick still has to change.
        repeat(50) { assertEquals(2L, RecipePicker.pick(list, now, previousId = 1, random = Random(it))!!.id) }
    }
}
