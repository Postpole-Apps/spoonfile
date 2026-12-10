package com.postpole.spoonfile.domain

/** One ingredient line and the recipe it came from. */
data class SourceLine(val recipeId: Long, val text: String)

/**
 * Combines ingredient lines from several recipes: lines with the same normalized name and unit have their
 * quantities summed ("2 onions" + "1 onion" -> "3 onions"). Reuses [QuantityScaler] for parsing. Units are
 * never converted; lines with a different unit, a range, a bracketed pack size or no readable quantity are
 * never summed. Lines without any quantity ("salt to taste") are collapsed only when identical.
 * A merged line takes the recipe of its first occurrence; the output keeps first-occurrence order.
 */
object IngredientMerger {
    private val RANGE = Regex("[-–—]|\\sto\\s", RegexOption.IGNORE_CASE)
    private val SPACES = Regex("\\s+")

    private class Group(val first: SourceLine) {
        var total = 0.0
        var count = 0
        var unit = ""
        var longUnit = ""
        var longest = ""
        var shortest = ""
    }

    private class Parsed(val key: String, val amount: Double, val unit: String, val name: String)

    fun merge(lines: List<SourceLine>): List<SourceLine> {
        val groups = ArrayList<Group>()
        val byKey = HashMap<String, Group>()
        for (line in lines) {
            val text = line.text.trim()
            if (text.isEmpty()) continue
            val parsed = parse(text)
            val key = parsed?.key ?: if (QuantityScaler.split(text).first.isEmpty()) "T:" + normalize(text) else null
            val existing = key?.let { byKey[it] }
            if (existing == null) {
                val g = Group(SourceLine(line.recipeId, text))
                if (parsed != null) {
                    g.total = parsed.amount
                    g.count = 1
                    g.unit = parsed.unit
                    g.longUnit = parsed.unit
                    g.longest = parsed.name
                    g.shortest = parsed.name
                }
                groups += g
                if (key != null) byKey[key] = g
            } else if (parsed != null) {
                existing.total += parsed.amount
                existing.count++
                if (parsed.unit.length > existing.longUnit.length) existing.longUnit = parsed.unit
                if (parsed.unit.length < existing.unit.length) existing.unit = parsed.unit
                if (parsed.name.length > existing.longest.length) existing.longest = parsed.name
                if (parsed.name.length < existing.shortest.length) existing.shortest = parsed.name
            }
        }
        return groups.map { g ->
            if (g.count < 2) {
                g.first
            } else {
                val name = if (g.total > 1.0 + 1e-9) g.longest else g.shortest
                val chosen = if (g.total > 1.0 + 1e-9) g.longUnit else g.unit
                val unit = if (chosen.isEmpty()) "" else "$chosen "
                g.first.copy(text = QuantityScaler.format(g.total) + " " + unit + name)
            }
        }
    }

    private fun parse(text: String): Parsed? {
        val (qty, rest) = QuantityScaler.split(text)
        if (qty.isEmpty() || RANGE.containsMatchIn(qty) || rest.isEmpty() || rest.startsWith("(")) return null
        val amount = runCatching { QuantityScaler.parse(qty) }.getOrNull()?.takeIf { it > 0 && it.isFinite() } ?: return null
        val words = rest.split(SPACES)
        val firstWord = words.first().lowercase().trimEnd('.')
        val isUnit = QuantityScaler.isUnit(firstWord)
        val unit = if (isUnit) words.first() else ""
        val nameWords = if (isUnit) words.drop(1) else words
        if (nameWords.isEmpty() || !nameWords.first().first().isLetter()) return null
        val name = nameWords.joinToString(" ")
        val unitKey = if (isUnit) singular(firstWord, 3) else ""
        val keyWords = nameWords.map { it.lowercase().trimEnd('.', ',') }
        val nameKey = (keyWords.dropLast(1) + singular(keyWords.last(), 4)).joinToString(" ")
        return Parsed("Q:$unitKey|$nameKey", amount, unit, name)
    }

    private fun normalize(text: String) = text.lowercase().trim().replace(SPACES, " ")

    private fun singular(word: String, minLength: Int) =
        if (word.length >= minLength + 2 && word.endsWith("oes")) word.dropLast(2) else if (word.length >= minLength && word.endsWith("s") && !word.endsWith("ss")) word.dropLast(1) else word
}
