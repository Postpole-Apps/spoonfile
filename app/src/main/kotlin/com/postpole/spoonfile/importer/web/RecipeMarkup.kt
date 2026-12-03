package com.postpole.spoonfile.importer.web

import org.jsoup.parser.Parser

/** Text cleanup shared by the JSON-LD and microdata recipe parsers. */
internal object RecipeMarkup {
    private val breakTags = Regex("""<\s*/?\s*(?:br|li|p|div|ul|ol)\b[^>]*>""", RegexOption.IGNORE_CASE)
    private val anyTag = Regex("""<[^>]*>""")
    private val whitespace = Regex("""\s+""")
    private val stepNumber = Regex("""^(?:step\s*\d+\s*[.:)\-]?|\d+\s*[.)])(?!\d)\s*""", RegexOption.IGNORE_CASE)

    /** HTML-ish text as clean lines: breaks at newlines, `<li>`, `<p>`, `<br>`; tags stripped, entities decoded. */
    fun htmlLines(raw: String): List<String> {
        if (raw.isBlank()) return emptyList()
        val withBreaks = breakTags.replace(raw, "\n")
        val text = Parser.unescapeEntities(anyTag.replace(withBreaks, ""), false)
        return text.split('\n', '\r').map { whitespace.replace(it.replace(' ', ' '), " ").trim() }.filter { it.isNotEmpty() }
    }

    fun cleanInline(raw: String): String = htmlLines(raw).joinToString(" ")

    fun stripStepNumber(line: String): String = stepNumber.replaceFirst(line, "").trim()
}
