package com.postpole.spoonfile.domain

import kotlin.math.floor

/** Which units ingredient amounts are shown in. Display only; stored recipe text is never changed. */
enum class UnitSystem {
    AS_WRITTEN,
    METRIC,
    US,
    ;

    companion object {
        /** Unknown or missing stored values read as [AS_WRITTEN]. */
        fun fromStored(name: String?): UnitSystem = entries.firstOrNull { it.name == name } ?: AS_WRITTEN
    }
}

/**
 * Converts the leading amount + unit of an ingredient line between US and metric units, for display only.
 * Parsing is shared with [QuantityScaler] (`split` and `parse`). Weight and volume are never mixed, and
 * anything that cannot be read (no number, no unit, ranges, unsupported unit) comes back unchanged.
 * Call it on the already servings-scaled line.
 */
object UnitConverter {
    private enum class Kind { VOLUME, WEIGHT }

    private class Measure(val kind: Kind, val metric: Boolean, val base: Double)

    // base = millilitres for volume, grams for weight.
    private val UNITS: Map<String, Measure> = buildMap {
        fun add(base: Double, kind: Kind, metric: Boolean, vararg names: String) = names.forEach { put(it, Measure(kind, metric, base)) }
        add(4.92892, Kind.VOLUME, false, "tsp", "teaspoon", "teaspoons")
        add(14.7868, Kind.VOLUME, false, "tbsp", "tbs", "tablespoon", "tablespoons")
        add(29.5735, Kind.VOLUME, false, "floz", "fluidounce", "fluidounces")
        add(236.588, Kind.VOLUME, false, "cup", "cups")
        add(473.176, Kind.VOLUME, false, "pint", "pints", "pt")
        add(946.353, Kind.VOLUME, false, "quart", "quarts", "qt")
        add(28.3495, Kind.WEIGHT, false, "oz", "ounce", "ounces")
        add(453.592, Kind.WEIGHT, false, "lb", "lbs", "pound", "pounds")
        add(1.0, Kind.VOLUME, true, "ml", "milliliter", "milliliters", "millilitre", "millilitres")
        add(1000.0, Kind.VOLUME, true, "l", "liter", "liters", "litre", "litres")
        add(1.0, Kind.WEIGHT, true, "g", "gram", "grams")
        add(1000.0, Kind.WEIGHT, true, "kg", "kilogram", "kilograms")
    }

    /** "fl oz", "fl. oz." and "fluid ounce(s)" are two words; every other unit is one word. */
    private val UNIT_WORD = Regex("^(fl\\.?\\s*oz|fluid\\s+ounces?|[A-Za-z]+)\\.?(?=$|[^A-Za-z.])(.*)$", RegexOption.DOT_MATCHES_ALL)

    /**
     * Bulk dry goods are measured by volume in US recipes. "1 cup flour" is not turned into "240 ml flour":
     * the amount only makes sense by weight, which needs density, so these lines stay as written under Metric.
     */
    private val DRY_GOODS = setOf(
        "flour", "sugar", "cocoa", "oats", "rice", "cornmeal", "cornstarch", "semolina", "breadcrumbs",
    )

    fun convert(line: String, system: UnitSystem): String {
        if (system == UnitSystem.AS_WRITTEN) return line
        val (quantity, rest) = QuantityScaler.split(line)
        if (quantity.isEmpty()) return line
        val amount = runCatching { QuantityScaler.parse(quantity) }.getOrNull()
            ?.takeIf { it > 0 && it.isFinite() } ?: return line
        val match = UNIT_WORD.find(rest) ?: return line
        val unit = UNITS[match.groupValues[1].lowercase().replace(Regex("[.\\s]"), "")] ?: return line
        val tail = match.groupValues[2]
        val wantMetric = system == UnitSystem.METRIC
        if (unit.metric == wantMetric) return line
        val base = amount * unit.base
        return when {
            unit.kind == Kind.WEIGHT && wantMetric -> grams(base) + tail
            unit.kind == Kind.VOLUME && wantMetric ->
                if (isDryGood(tail)) line else millilitres(base) + tail
            unit.kind == Kind.WEIGHT -> ounces(base) + tail
            else -> usVolume(base) + tail
        }
    }

    /** Servings scaling first, then unit conversion. */
    fun display(line: String, scale: Double, system: UnitSystem): String =
        convert(QuantityScaler.scale(line, scale), system)

    private fun isDryGood(text: String): Boolean =
        text.lowercase().split(Regex("[^a-z]+")).any { it in DRY_GOODS }

    private fun grams(g: Double): String =
        if (g >= 1000) "${decimal(g / 1000, 2)} kg" else "${roundTo(g, 1)} g"

    /** Finer steps for small amounts: 5 ml -> 5, 237 ml -> 240, 473 ml -> 475. */
    private fun millilitres(ml: Double): String = when {
        ml >= 1000 -> "${decimal(ml / 1000, 2)} l"
        ml >= 250 -> "${roundTo(ml, 5)} ml"
        ml >= 100 -> "${roundTo(ml, 10)} ml"
        ml >= 20 -> "${roundTo(ml, 5)} ml"
        else -> "${roundTo(ml, 1)} ml"
    }

    private fun ounces(g: Double): String {
        val oz = g / 28.3495
        return if (oz >= 16) "${decimal(g / 453.592, 2)} lb" else "${decimal(oz, 1)} oz"
    }

    private fun usVolume(ml: Double): String = when {
        ml < 15 -> amountWord(ml / 4.92892, "tsp", "tsp")
        ml < 60 -> amountWord(ml / 14.7868, "tbsp", "tbsp")
        else -> amountWord(ml / 236.588, "cup", "cups")
    }

    private fun amountWord(value: Double, one: String, many: String): String {
        val shown = QuantityScaler.format(value)
        return "$shown ${if (shown == "1" || shown.startsWith("1/") || value < 1) one else many}"
    }

    private fun roundTo(value: Double, step: Int): Long {
        val rounded = floor(value / step + 0.5).toLong() * step
        return maxOf(rounded, step.toLong())
    }

    private fun decimal(value: Double, places: Int): String {
        var factor = 1.0
        repeat(places) { factor *= 10 }
        val rounded = floor(value * factor + 0.5) / factor
        return if (rounded == floor(rounded)) rounded.toLong().toString() else rounded.toString().trimEnd('0')
    }
}
