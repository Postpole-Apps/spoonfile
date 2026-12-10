package com.postpole.spoonfile.domain

/** Store sections of the shopping list, in walking order. [OTHER] is always last. */
enum class Aisle { PRODUCE, DAIRY, MEAT_FISH, BAKERY, PANTRY, FROZEN, OTHER }

/**
 * Sorts shopping lines into store sections from keyword lists (one list per section, translatable string
 * arrays). Pure: nothing is stored, the section is worked out from the item text each time it is shown.
 * Matching is case-insensitive, ignores the quantity and a leading unit word, and accepts simple plurals.
 * When several sections match, the longest keyword wins ("peanut butter" is Pantry, not Dairy).
 */
class AisleClassifier(keywords: Map<Aisle, List<String>>) {
    private class Entry(val aisle: Aisle, val tokens: List<String>, val length: Int)

    private val entries: List<Entry> = Aisle.entries.filter { it != Aisle.OTHER }.flatMap { aisle ->
        keywords[aisle].orEmpty().mapNotNull { raw ->
            val tokens = tokenize(raw)
            if (tokens.isEmpty()) null else Entry(aisle, tokens, tokens.sumOf { it.length })
        }
    }

    fun classify(text: String): Aisle {
        var name = QuantityScaler.split(text).second
        // "2 cups milk" -> "milk"; the unit is a measure, not part of what is bought.
        val first = name.substringBefore(' ').lowercase().trimEnd('.')
        if (first.isNotEmpty() && QuantityScaler.isUnit(first)) name = name.substringAfter(' ', "")
        val words = tokenize(name)
        // "frozen spinach" is a freezer item whatever the food is, so Frozen wins outright.
        if (entries.any { it.aisle == Aisle.FROZEN && matches(words, it.tokens) }) return Aisle.FROZEN
        var best: Entry? = null
        for (entry in entries) {
            if (best != null && entry.length <= best.length) continue
            if (matches(words, entry.tokens)) best = entry
        }
        return best?.aisle ?: Aisle.OTHER
    }

    private fun matches(words: List<String>, keyword: List<String>): Boolean {
        if (keyword.size > words.size) return false
        for (start in 0..words.size - keyword.size) {
            var ok = true
            for (i in keyword.indices) {
                val w = words[start + i]
                val k = keyword[i]
                if (!(w == k || isPlural(w, k))) {
                    ok = false
                    break
                }
            }
            if (ok) return true
        }
        return false
    }

    private fun isPlural(word: String, keyword: String): Boolean =
        word == keyword + "s" || word == keyword + "es" || word == keyword + "n" || word == keyword + "en" ||
            (keyword.endsWith("y") && word == keyword.dropLast(1) + "ies")

    private companion object {
        val SPLIT = Regex("[^\\p{L}]+")

        fun tokenize(text: String): List<String> = text.lowercase().split(SPLIT).filter { it.isNotEmpty() }
    }
}
