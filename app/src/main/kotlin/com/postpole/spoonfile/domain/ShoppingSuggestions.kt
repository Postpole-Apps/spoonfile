package com.postpole.spoonfile.domain

import java.util.Locale

/** Pure logic behind the Shopping list's quick-add suggestions. */
object ShoppingSuggestions {
    const val MAX = 5

    /**
     * Turns ingredient / item lines into distinct display names ("2 onions, diced" -> "onions"), case-insensitively
     * de-duplicated, keeping the first spelling seen. Done once per source change, not per keystroke.
     */
    fun candidateNames(lines: Iterable<String>): List<String> {
        val seen = HashSet<String>()
        val out = ArrayList<String>()
        for (line in lines) {
            val name = nameOf(line)
            if (name.isNotEmpty() && seen.add(name.lowercase(Locale.ROOT))) out += name
        }
        return out
    }

    /**
     * Up to [MAX] names from [candidates] (see [candidateNames]) matching what the user typed in [input], by
     * prefix of the name or of any of its words. Prefix matches come first, then alphabetical. A name already
     * on the list ([listed], raw item texts) is never suggested, and neither is the exact text already typed.
     * A quantity the user typed ("2 on") is ignored for matching.
     */
    fun suggest(input: String, candidates: List<String>, listed: Collection<String>): List<String> {
        val typed = QuantityScaler.split(input).second.lowercase(Locale.ROOT)
        if (typed.isBlank()) return emptyList()
        val onList = listed.mapTo(HashSet()) { key(nameOf(it).lowercase(Locale.ROOT)) }
        val matches = candidates.filter { name ->
            val lower = name.lowercase(Locale.ROOT)
            lower != typed && key(lower) !in onList && matchRank(lower, typed) != null
        }
        return matches
            .sortedWith(
                compareBy<String>({ matchRank(it.lowercase(Locale.ROOT), typed) }, { it.lowercase(Locale.ROOT) }),
            )
            .take(MAX)
    }

    /** The text to put in the field for a tapped [suggestion]: the quantity the user already typed is kept. */
    fun fill(input: String, suggestion: String): String {
        val quantity = QuantityScaler.split(input).first
        return if (quantity.isEmpty()) suggestion else "$quantity $suggestion"
    }

    /** 0 for a prefix of the whole name, 1 for a prefix of a later word, null for no match. */
    private fun matchRank(lowerName: String, typed: String): Int? = when {
        lowerName.startsWith(typed) -> 0
        lowerName.split(' ', '-', '/').any { it.isNotEmpty() && it.startsWith(typed) } -> 1
        else -> null
    }

    /** Light singular key so "onion" and "onions" count as the same item. */
    private fun key(lower: String): String = lower.trim().removeSuffix("es").removeSuffix("s")

    private fun nameOf(line: String): String {
        val (quantity, rest) = QuantityScaler.split(line)
        var name = rest.substringBefore(',').replace(PAREN, " ").trim()
        if (quantity.isNotEmpty()) {
            // "2 cups flour" -> "flour"; also "2 cups of flour".
            val words = name.split(WHITESPACE).toMutableList()
            if (words.size > 1 && QuantityScaler.isUnit(words[0].lowercase(Locale.ROOT).trimEnd('.'))) {
                words.removeAt(0)
                if (words.size > 1 && words[0].lowercase(Locale.ROOT) in FILLER) words.removeAt(0)
                name = words.joinToString(" ")
            }
        }
        return name.replace(WHITESPACE, " ").trim()
    }

    private val PAREN = Regex("\\([^)]*\\)")
    private val WHITESPACE = Regex("\\s+")
    private val FILLER = setOf("of", "de", "d'", "di", "del")
}
