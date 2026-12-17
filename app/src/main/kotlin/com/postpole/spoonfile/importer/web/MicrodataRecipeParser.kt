package com.postpole.spoonfile.importer.web

import com.postpole.spoonfile.importer.web.RecipeMarkup.cleanInline
import com.postpole.spoonfile.importer.web.RecipeMarkup.htmlLines
import com.postpole.spoonfile.importer.web.RecipeMarkup.stripStepNumber
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import java.net.URI

/**
 * Reads a schema.org `Recipe` out of a page's microdata (`itemtype` + `itemprop`). Fallback for pages with no
 * usable JSON-LD. Pure parsing: no network, no storage.
 */
object MicrodataRecipeParser {
    private const val MAX_CATEGORIES = 12
    private const val MAX_DEPTH = 6

    private val recipeTypes = setOf("http://schema.org/recipe", "https://schema.org/recipe")
    private val stepTypes = setOf("howtostep", "howtodirection", "howtotip")
    private val sectionTypes = setOf("howtosection")

    /** Nested items that are read as part of the recipe; every other nested `itemscope` is ignored. */
    private val allowedNested = stepTypes + sectionTypes +
        setOf("imageobject", "organization", "person", "nutritioninformation", "quantitativevalue")

    private class Prop(val name: String, val el: Element, val rawName: String)

    /** The first Recipe in the HTML, or null when there is none (or it has neither ingredients nor steps). */
    fun parse(html: String, pageUrl: String): ImportedRecipe? {
        val doc = Jsoup.parse(html, pageUrl)
        val root = doc.select("[itemtype]").firstOrNull { el ->
            el.attr("itemtype").trim().split(Regex("\\s+")).any { it.trimEnd('/').lowercase() in recipeTypes }
        } ?: return null
        val props = props(root)

        fun all(vararg names: String): List<Prop> = names.firstNotNullOfOrNull { n -> props.filter { it.name == n }.ifEmpty { null } }.orEmpty()
        fun texts(vararg names: String): List<String> = all(*names).map { text(it.el) }.filter { it.isNotEmpty() }

        val ingredients = all("recipeingredient", "ingredients").flatMap { htmlLines(rawValue(it.el)) }
        val steps = all("recipeinstructions", "instructions").flatMap { stepsOf(it.el, 0) }
        if (ingredients.isEmpty() && steps.isEmpty()) return null

        val host = hostOf(pageUrl)
        val ogSite = doc.selectFirst("meta[property=og:site_name]")?.attr("content")?.let(::cleanInline)?.ifEmpty { null }
        val siteName = ogSite ?: personOrOrg(all("publisher")).firstOrNull()
        val author = personOrOrg(all("author"))
        val servingsText = all("recipeyield", "yield").map { text(it.el) }.firstOrNull { it.isNotEmpty() }

        return ImportedRecipe(
            title = texts("name").firstOrNull() ?: cleanInline(doc.title()).ifEmpty { host.orEmpty() },
            description = texts("description").firstOrNull(),
            sourceName = siteName ?: author.joinToString(", ").ifEmpty { null } ?: host,
            sourceUrl = pageUrl,
            ingredients = ingredients.map { ImportedLine(it) },
            steps = steps,
            prepMinutes = minutes(all("preptime")),
            cookMinutes = minutes(all("cooktime")),
            totalMinutes = minutes(all("totaltime")),
            servingsText = servingsText,
            servings = servingsText?.let(::leadingNumber),
            imageUrl = imageUrl(all("image"), pageUrl),
            suggestedCategories = (texts("recipecategory") + texts("recipecuisine"))
                .flatMap { it.split(',') }.map(::cleanInline).filter { it.isNotEmpty() }
                .distinctBy { it.lowercase() }.take(MAX_CATEGORIES),
            nutritionText = all("nutrition").firstNotNullOfOrNull { nutrition(it.el) },
        ).capped()
    }

    // ---- scope walking ----

    private fun typeOf(el: Element): List<String> =
        el.attr("itemtype").trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
            .map { it.trimEnd('/').substringAfterLast('/').lowercase() }

    private fun isScope(el: Element) = el.hasAttr("itemscope")

    /**
     * The microdata properties owned by [scope]: its descendants with an `itemprop`, not descending into a nested
     * `itemscope`. A nested scope with an `itemprop` is kept only when its type is one we read.
     */
    private fun props(scope: Element): List<Prop> {
        val out = mutableListOf<Prop>()
        val stack = ArrayDeque<Element>()
        scope.children().asReversed().forEach(stack::addLast)
        while (stack.isNotEmpty()) {
            val el = stack.removeLast()
            val nested = isScope(el)
            if (nested && typeOf(el).none { it in allowedNested }) continue
            if (el.hasAttr("itemprop")) {
                el.attr("itemprop").split(Regex("\\s+")).filter { it.isNotEmpty() }.forEach { out += Prop(it.lowercase(), el, it) }
            }
            if (!nested) el.children().asReversed().forEach(stack::addLast)
        }
        return out
    }

    private fun propsNamed(scope: Element, vararg names: String): List<Element> =
        props(scope).filter { it.name in names }.map { it.el }

    // ---- values ----

    /** content, then datetime, then the element's markup (for line splitting). */
    private fun rawValue(el: Element): String = el.attr("content").takeIf { it.isNotBlank() }
        ?: el.attr("datetime").takeIf { it.isNotBlank() }
        ?: el.html()

    private fun text(el: Element): String = cleanInline(rawValue(el))

    private fun urlValue(el: Element): String? =
        listOf("content", "src", "href", "datetime").firstNotNullOfOrNull { el.attr(it).trim().ifEmpty { null } }
            ?: text(el).ifEmpty { null }

    private fun personOrOrg(props: List<Prop>): List<String> = props.mapNotNull { p ->
        val name = if (isScope(p.el)) propsNamed(p.el, "name").map(::text).firstOrNull { it.isNotEmpty() } else text(p.el)
        name?.ifEmpty { null }
    }

    private fun minutes(props: List<Prop>): Int? = props.firstNotNullOfOrNull { p ->
        if (isScope(p.el)) {
            val inner = propsNamed(p.el, "maxvalue", "value", "minvalue").map(::text).firstOrNull { it.isNotEmpty() }
            inner?.let { IsoDuration.parseMinutes(it) ?: IsoDuration.validMinutes(it.toDoubleOrNull()?.toLong()) }
        } else {
            IsoDuration.parseMinutes(rawValue(p.el).let(::cleanInline))
        }
    }

    private fun leadingNumber(text: String): Double? =
        Regex("""^\s*(\d+(?:[.,]\d+)?)""").find(text)?.groupValues?.get(1)?.replace(',', '.')?.toDoubleOrNull()?.takeIf { it > 0 }

    private fun nutrition(el: Element): String? {
        if (!isScope(el)) return null
        val parts = props(el).filter { it.name != "type" }.mapNotNull {
            val value = text(it.el)
            if (value.isEmpty()) null else "${nutritionLabel(it.rawName)}: $value"
        }
        return parts.joinToString(", ").ifEmpty { null }
    }

    /** `saturatedFatContent` → "saturated fat". */
    private fun nutritionLabel(key: String): String =
        key.removeSuffix("Content").replace(Regex("([a-z])([A-Z])"), "$1 $2").lowercase()

    // ---- images ----

    private fun imageUrl(props: List<Prop>, pageUrl: String): String? {
        val candidates = mutableListOf<Pair<String, Int?>>()
        for (p in props) {
            if (isScope(p.el)) {
                val url = propsNamed(p.el, "url", "contenturl").firstNotNullOfOrNull(::urlValue) ?: continue
                val width = propsNamed(p.el, "width").map(::text).firstNotNullOfOrNull { it.filter(Char::isDigit).toIntOrNull() }
                candidates += url to width?.takeIf { it > 0 }
            } else {
                val url = urlValue(p.el) ?: continue
                candidates += url to p.el.attr("width").filter(Char::isDigit).toIntOrNull()?.takeIf { it > 0 }
            }
        }
        val best = candidates.filter { it.second != null }.maxByOrNull { it.second!! } ?: candidates.firstOrNull()
        return best?.first?.let { resolve(pageUrl, it) }
    }

    private fun resolve(base: String, ref: String): String? = try {
        URI(base).resolve(ref.replace(" ", "%20")).toString()
    } catch (_: Exception) {
        null
    }

    private fun hostOf(url: String): String? = try {
        URI(url).host?.removePrefix("www.")
    } catch (_: java.net.URISyntaxException) {
        null
    }

    // ---- instructions ----

    private fun stepsOf(el: Element, depth: Int): List<ImportedLine> {
        if (depth > MAX_DEPTH) return emptyList()
        val types = typeOf(el)
        return when {
            isScope(el) && types.any { it in sectionTypes } -> buildList {
                propsNamed(el, "name").map(::text).firstOrNull { it.isNotEmpty() }?.let { add(ImportedLine(it, isHeader = true)) }
                propsNamed(el, "itemlistelement").forEach { addAll(stepsOf(it, depth + 1)) }
            }
            isScope(el) && types.any { it in stepTypes } -> listOfNotNull(step(el)?.let { ImportedLine(it) })
            isScope(el) -> emptyList()
            else -> {
                val nestedItems = propsNamed(el, "itemlistelement")
                if (nestedItems.isNotEmpty()) nestedItems.flatMap { stepsOf(it, depth + 1) }
                else htmlLines(rawValue(el)).map(::stripStepNumber).filter { it.isNotEmpty() }.map { ImportedLine(it) }
            }
        }
    }

    /** A HowToStep: its `text`, led by its `name` only when that name is not just the start of the text. */
    private fun step(el: Element): String? {
        val textProps = propsNamed(el, "text")
        val nameProps = propsNamed(el, "name")
        val body = if (textProps.isEmpty() && nameProps.isEmpty()) listOf(rawValue(el)) else textProps.map(::rawValue)
        val text = body.flatMap(::htmlLines).map(::stripStepNumber).filter { it.isNotEmpty() }.joinToString(" ")
        val name = stripStepNumber(nameProps.joinToString(" ") { text(it) }.trim())
        val full = when {
            text.isEmpty() -> name
            name.isEmpty() || text.startsWith(name, ignoreCase = true) || name.startsWith(text, ignoreCase = true) -> text
            else -> "$name: $text"
        }
        return full.ifEmpty { null }
    }
}
