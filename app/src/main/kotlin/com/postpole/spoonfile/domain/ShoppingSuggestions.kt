package com.postpole.spoonfile.domain

/**
 * Quick-add suggestions for the Shopping list's add field. Pure functions: nothing here touches the database.
 * [candidates] is the (slower) step run when the source texts change; [suggest] is the cheap per-keystroke step.
 */
object ShoppingSuggestions {
    const val MAX = 5

    private val LEADING_FILLER = setOf("of", "de", "du", "des", "di", "da", "del", "d'")

    /**
     * Distinct item names from ingredient / shopping [texts]: quantity, a leading unit, brackets and anything
     * after a comma are dropped ("2 cups onions, diced" -> "onions"). First spelling wins; sorted for stability.
     */
    fun candidates(texts: Iterable<String>): List<String> {
        val byKey = LinkedHashMap<String, String>()
        for (text in texts) {
            val name = nameOf(text)
            if (name.isNotEmpty()) byKey.getOrPut(name.lowercase()) { name }
        }
        return byKey.values.sortedBy { it.lowercase() }
    }

    /**
     * Up to [MAX] suggestions for [input], from [candidates] that are not already in [onList] (compared ignoring
     * case and a trailing "s", so "onion" on the list hides "onions"). Matching is by case-insensitive prefix or
     * word prefix; prefix matches come first, then alphabetical. A quantity the user typed ("2 on") is kept
     * ("2 onions"). Empty input gives no suggestions.
     */
    fun suggest(input: String, candidates: List<String>, onList: Collection<String>): List<String> {
        val (quantity, typed) = QuantityScaler.split(input)
        val query = typed.lowercase()
        if (query.isEmpty()) return emptyList()
        val listed = onList.mapTo(HashSet()) { key(nameOf(it)) }
        val prefix = ArrayList<String>()
        val inWord = ArrayList<String>()
        for (name in candidates) {
            val lower = name.lowercase()
            val bucket = when {
                lower.startsWith(query) -> prefix
                lower.contains(" $query") -> inWord
                else -> continue
            }
            if (key(name) in listed) continue
            bucket += name
            if (prefix.size >= MAX) break
        }
        val order = compareBy<String> { it.lowercase() }
        val result = prefix.sortedWith(order) + inWord.sortedWith(order)
        return result.take(MAX).map { if (quantity.isEmpty()) it else "$quantity $it" }
    }

    private fun key(name: String): String = name.lowercase().trimEnd('s')

    private fun nameOf(text: String): String {
        var name = QuantityScaler.split(text).second
        name = name.replace(Regex("\\([^)]*\\)"), " ").substringBefore(',').trim()
        val first = name.substringBefore(' ').lowercase().trimEnd('.')
        if (name.contains(' ') && QuantityScaler.isUnit(first)) name = name.substringAfter(' ').trim()
        val next = name.substringBefore(' ').lowercase()
        if (name.contains(' ') && next in LEADING_FILLER) name = name.substringAfter(' ').trim()
        return name.replace(Regex("\\s+"), " ")
    }
}
