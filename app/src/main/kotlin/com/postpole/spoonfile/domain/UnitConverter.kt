package com.postpole.spoonfile.domain

import kotlin.math.floor

/** How ingredient amounts are shown. Only the display changes; stored text is never rewritten. */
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
 * Converts the leading quantity and unit of an ingredient line between US and metric measures, at display
 * time only. It reuses [QuantityScaler.split] and [QuantityScaler.parse], so there is one quantity parser.
 *
 * Volume converts to volume and weight to weight, never across ("1 cup flour" is not turned into grams).
 * Anything that cannot be read safely (no quantity, no unit, an unsupported unit, a range) is returned as
 * written. A cup of a common dry ingredient (flour, sugar ...) also stays in cups under [UnitSystem.METRIC]:
 * metric cooks weigh those, and an amount in ml would be a guess.
 */
object UnitConverter {
    private enum class Kind { VOLUME, WEIGHT }

    private class Measure(val kind: Kind, val metric: Boolean, val perBase: Double)

    // Base units: millilitres for volume, grams for weight.
    private val MEASURES: Map<String, Measure> = buildMap {
        fun put(m: Measure, vararg names: String) = names.forEach { put(it, m) }
        put(Measure(Kind.VOLUME, false, 4.92892), "tsp", "teaspoon", "teaspoons")
        put(Measure(Kind.VOLUME, false, 14.7868), "tbsp", "tbs", "tablespoon", "tablespoons")
        put(Measure(Kind.VOLUME, false, 29.5735), "floz", "fl.oz", "fluidounce", "fluidounces")
        put(Measure(Kind.VOLUME, false, 236.588), "cup", "cups")
        put(Measure(Kind.VOLUME, false, 473.176), "pint", "pints")
        put(Measure(Kind.VOLUME, false, 946.353), "quart", "quarts")
        put(Measure(Kind.WEIGHT, false, 28.3495), "oz", "ounce", "ounces")
        put(Measure(Kind.WEIGHT, false, 453.592), "lb", "lbs", "pound", "pounds")
        put(Measure(Kind.VOLUME, true, 1.0), "ml")
        put(Measure(Kind.VOLUME, true, 1000.0), "l", "liter", "liters", "litre", "litres")
        put(Measure(Kind.WEIGHT, true, 1.0), "g", "gram", "grams")
        put(Measure(Kind.WEIGHT, true, 1000.0), "kg")
    }

    private val DRY_INGREDIENTS = setOf(
        "flour", "sugar", "cocoa", "cornstarch", "cornmeal", "oats", "oatmeal", "rice", "breadcrumbs",
        "semolina", "couscous", "quinoa", "salt",
    )

    private const val OZ_PER_LB = 16.0
    private const val G_PER_OZ = 28.3495
    private const val ML_PER_CUP = 236.588
    private const val ML_PER_TBSP = 14.7868
    private const val ML_PER_TSP = 4.92892
    private const val TSP_LIMIT_ML = 15.0
    private const val TBSP_LIMIT_ML = 45.0

    /** [line] (already scaled for servings) shown in [system]. */
    fun convert(line: String, system: UnitSystem): String {
        if (system == UnitSystem.AS_WRITTEN) return line
        val (qty, rest) = QuantityScaler.split(line)
        if (qty.isEmpty()) return line
        val amount = runCatching { QuantityScaler.parse(qty) }.getOrNull() ?: return line
        if (!amount.isFinite() || amount <= 0.0) return line

        val (unitName, afterUnit) = readUnit(rest) ?: return line
        val measure = MEASURES[unitName] ?: return line
        // US shows metric measures as US ones, Metric shows US measures as metric ones; the rest stays.
        if (measure.metric == (system == UnitSystem.METRIC)) return line
        if (system == UnitSystem.METRIC && unitName in CUP_NAMES && isDry(afterUnit)) return line

        val base = amount * measure.perBase
        val shown = when (system) {
            UnitSystem.METRIC -> if (measure.kind == Kind.VOLUME) metricVolume(base) else metricWeight(base)
            else -> if (measure.kind == Kind.VOLUME) usVolume(base) else usWeight(base)
        } ?: return line
        return shown + afterUnit
    }

    /** The unit word at the start of [rest] and what follows it ("cups milk" -> "cups" to " milk"). */
    private fun readUnit(rest: String): Pair<String, String>? {
        val word = rest.takeWhile { it.isLetter() || it == '.' }
        if (word.isEmpty()) return null
        var name = word.lowercase()
        var end = word.length
        // "fl oz" / "fl. oz" / "fluid ounce(s)" are two words.
        if (name.trimEnd('.') == "fl" || name == "fluid") {
            val next = rest.substring(end).trimStart().takeWhile { it.isLetter() || it == '.' }
            val joined = name.trimEnd('.') + next.lowercase()
            if (next.isEmpty() || joined.trimEnd('.') !in MEASURES) return null
            end = rest.indexOf(next, end) + next.length
            name = joined
        }
        // A trailing dot belongs to the abbreviation ("tbsp.", "oz."), not to the next word.
        return name.trimEnd('.') to rest.substring(end)
    }

    private fun isDry(afterUnit: String): Boolean =
        afterUnit.lowercase().split(Regex("[^a-z]+")).any { it in DRY_INGREDIENTS }

    private val CUP_NAMES = setOf("cup", "cups")

    private fun metricVolume(ml: Double): String? {
        if (ml >= 1000.0) return "${decimal(ml / 1000.0, 2)} l"
        val rounded = if (ml >= 100.0) floor(ml / 5 + 0.5) * 5 else floor(ml + 0.5)
        return if (rounded <= 0.0) null else "${rounded.toLong()} ml"
    }

    private fun metricWeight(g: Double): String? {
        if (g >= 1000.0) return "${decimal(g / 1000.0, 2)} kg"
        val rounded = floor(g + 0.5)
        return if (rounded <= 0.0) null else "${rounded.toLong()} g"
    }

    private fun usVolume(ml: Double): String? {
        val (value, unit) = when {
            ml < TSP_LIMIT_ML -> nearest(ml / ML_PER_TSP, 0.25) to "tsp"
            ml < TBSP_LIMIT_ML -> nearest(ml / ML_PER_TBSP, 0.25) to "tbsp"
            else -> nearest(ml / ML_PER_CUP, 0.125) to "cup"
        }
        if (value <= 0.0) return null
        return "${QuantityScaler.format(value)} ${if (unit == "cup" && value > 1.0) "cups" else unit}"
    }

    private fun usWeight(g: Double): String? {
        val oz = g / G_PER_OZ
        return if (oz >= OZ_PER_LB) "${decimal(oz / OZ_PER_LB, 2)} lb" else "${decimal(oz, 1)} oz".takeIf { oz >= 0.05 }
    }

    private fun nearest(value: Double, step: Double): Double = floor(value / step + 0.5) * step

    /** Up to [places] decimals, trailing zeros dropped ("8.8", "2.2", "3"). */
    private fun decimal(value: Double, places: Int): String {
        var factor = 1.0
        repeat(places) { factor *= 10 }
        val scaled = floor(value * factor + 0.5) / factor
        val text = String.format(java.util.Locale.ROOT, "%.${places}f", scaled)
        return text.trimEnd('0').trimEnd('.')
    }
}
