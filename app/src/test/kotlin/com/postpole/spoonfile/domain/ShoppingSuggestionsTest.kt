package com.postpole.spoonfile.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ShoppingSuggestionsTest {
    private fun suggest(input: String, lines: List<String>, listed: List<String> = emptyList()) =
        ShoppingSuggestions.suggest(input, ShoppingSuggestions.candidateNames(lines), listed)

    @Test
    fun prefix_matchesAndStripsQuantityAndPrep() {
        assertEquals(listOf("onions"), suggest("on", listOf("2 onions, diced")))
    }

    @Test
    fun wordPrefix_matchesLaterWord_afterPrefixMatches() {
        val lines = listOf("green onion", "onion powder", "salt")
        assertEquals(listOf("onion powder", "green onion"), suggest("on", lines))
    }

    @Test
    fun quantityAndUnitAreStripped() {
        assertEquals(listOf("flour"), suggest("fl", listOf("2 cups flour", "1 1/2 cups of flour")))
    }

    @Test
    fun bracketsDropped() {
        assertEquals(listOf("butter"), suggest("bu", listOf("1 stick (113 g) butter, softened")))
    }

    @Test
    fun typedQuantityIsIgnoredForMatching() {
        assertEquals(listOf("onions"), suggest("2 on", listOf("onions")))
    }

    @Test
    fun plural_listedSingularExcludesPluralCandidate() {
        assertTrue(suggest("on", listOf("2 onions"), listed = listOf("1 onion")).isEmpty())
    }

    @Test
    fun plural_typedSingularStillSuggestsPlural() {
        assertEquals(listOf("onions"), suggest("onion", listOf("2 onions")))
    }

    @Test
    fun itemsAlreadyListedAreExcluded() {
        assertEquals(listOf("oats"), suggest("o", listOf("onions", "oats"), listed = listOf("2 onions")))
    }

    @Test
    fun exactTypedTextIsNotSuggested() {
        assertTrue(suggest("milk", listOf("milk")).isEmpty())
    }

    @Test
    fun capAtFive_prefixFirstThenAlphabetical() {
        val lines = listOf("apple", "avocado", "almonds", "artichoke", "asparagus", "apricot", "red apple")
        assertEquals(
            listOf("almonds", "apple", "apricot", "artichoke", "asparagus"),
            suggest("a", lines),
        )
    }

    @Test
    fun caseInsensitive_andDeduplicated() {
        assertEquals(listOf("Onions"), suggest("ON", listOf("2 Onions", "3 onions", "ONIONS")))
    }

    @Test
    fun emptyOrBlankInput_noSuggestions() {
        assertTrue(suggest("", listOf("onions")).isEmpty())
        assertTrue(suggest("   ", listOf("onions")).isEmpty())
        assertTrue(suggest("2", listOf("onions")).isEmpty())
    }

    @Test
    fun fill_keepsTypedQuantity() {
        assertEquals("2 onions", ShoppingSuggestions.fill("2 on", "onions"))
        assertEquals("onions", ShoppingSuggestions.fill("on", "onions"))
    }
}
