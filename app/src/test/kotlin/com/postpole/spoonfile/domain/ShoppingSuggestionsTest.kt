package com.postpole.spoonfile.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ShoppingSuggestionsTest {
    private fun suggest(input: String, texts: List<String>, onList: List<String> = emptyList()) =
        ShoppingSuggestions.suggest(input, ShoppingSuggestions.candidates(texts), onList)

    @Test
    fun prefix_stripsQuantityAndPrep() {
        assertEquals(listOf("onions"), suggest("on", listOf("2 onions, diced")))
    }

    @Test
    fun prefix_isCaseInsensitive() {
        assertEquals(listOf("Olive oil"), suggest("OLI", listOf("2 tbsp Olive oil")))
    }

    @Test
    fun wordPrefix_matchesLaterWord_afterPrefixMatches() {
        val texts = listOf("red onions", "onions", "1 cup green onion")
        assertEquals(listOf("onions", "green onion", "red onions"), suggest("on", texts))
    }

    @Test
    fun plural_itemOnListHidesSingularOrPluralForm() {
        assertTrue(suggest("on", listOf("2 onions"), onList = listOf("1 onion")).isEmpty())
        assertTrue(suggest("on", listOf("1 onion"), onList = listOf("onions")).isEmpty())
    }

    @Test
    fun itemsAlreadyOnList_areNotSuggested() {
        val texts = listOf("onions", "oats")
        assertEquals(listOf("oats"), suggest("o", texts, onList = listOf("3 onions")))
    }

    @Test
    fun typedQuantity_isKept() {
        assertEquals(listOf("2 onions"), suggest("2 on", listOf("1 onion, sliced".replace("onion", "onions"))))
    }

    @Test
    fun leadingUnit_isDropped() {
        assertEquals(listOf("flour"), suggest("fl", listOf("2 cups flour")))
    }

    @Test
    fun cappedAtFive_prefixFirstThenAlphabetical() {
        val texts = listOf("apple", "apricot", "avocado", "almonds", "anise", "artichoke", "basil leaves, a bit")
        assertEquals(listOf("almonds", "anise", "apple", "apricot", "artichoke"), suggest("a", texts))
        assertEquals(5, suggest("a", texts).size)
    }

    @Test
    fun emptyOrBlankInput_givesNothing() {
        assertTrue(suggest("", listOf("onions")).isEmpty())
        assertTrue(suggest("   ", listOf("onions")).isEmpty())
        assertTrue(suggest("2", listOf("onions")).isEmpty())
    }

    @Test
    fun candidates_areDistinctIgnoringCase() {
        assertEquals(listOf("Onions"), ShoppingSuggestions.candidates(listOf("2 Onions", "3 onions, sliced")))
    }
}
