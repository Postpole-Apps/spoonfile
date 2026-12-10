package com.postpole.spoonfile.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class IngredientMergerTest {
    private fun merge(vararg lines: String) =
        IngredientMerger.merge(lines.mapIndexed { i, t -> SourceLine(i.toLong(), t) }).map { it.text }

    @Test
    fun sameUnit_sumsQuantities() {
        assertEquals(listOf("3 onions"), merge("2 onions", "1 onion"))
        assertEquals(listOf("500 g flour"), merge("200 g flour", "300 g flour"))
    }

    @Test
    fun mergedLine_keepsFirstRecipe() {
        val out = IngredientMerger.merge(listOf(SourceLine(7, "2 onions"), SourceLine(9, "1 onion")))
        assertEquals(listOf(SourceLine(7, "3 onions")), out)
    }

    @Test
    fun differentUnits_stayApart() {
        assertEquals(listOf("1 cup flour", "200 g flour"), merge("1 cup flour", "200 g flour"))
    }

    @Test
    fun fractions_sumCorrectly() {
        assertEquals(listOf("2 cups milk"), merge("1/2 cup milk", "1 1/2 cups milk"))
        assertEquals(listOf("1 cup sugar"), merge("½ cup sugar", "½ cup sugar"))
        assertEquals(listOf("2 1/2 tsp salt"), merge("1 1/2 tsp salt", "1 tsp salt"))
    }

    @Test
    fun unparseableLines_appearOnce() {
        assertEquals(listOf("salt to taste"), merge("salt to taste", "Salt  to taste", "salt to taste"))
    }

    @Test
    fun caseAndWhitespace_areIgnored() {
        assertEquals(listOf("3 Onions"), merge("2 Onions", "1  onion "))
        assertEquals(listOf("2 Cups Flour"), merge("1 cup Flour", "1 Cups FLOUR"))
    }

    @Test
    fun rangesAndPackSizes_areNeverSummed() {
        assertEquals(listOf("2-3 onions", "1 onion"), merge("2-3 onions", "1 onion"))
        assertEquals(
            listOf("2 (14 oz) cans tomatoes", "2 (14 oz) cans tomatoes"),
            merge("2 (14 oz) cans tomatoes", "2 (14 oz) cans tomatoes"),
        )
    }

    @Test
    fun singleLines_areUnchanged_andOrderIsKept() {
        assertEquals(listOf("2  eggs", "1 leek", "pepper"), merge("2  eggs", "1 leek", "pepper"))
    }
}
