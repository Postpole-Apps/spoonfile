package com.postpole.spoonfile.importer.web

/** One ingredient or step; a header is a section heading ("For the sauce"). */
data class ImportedLine(val text: String, val isHeader: Boolean = false)

/** A recipe read from a web page. Nothing here is saved until the user confirms the preview. */
data class ImportedRecipe(
    val title: String,
    val description: String? = null,
    val sourceName: String? = null,
    val sourceUrl: String,
    val ingredients: List<ImportedLine> = emptyList(),
    val steps: List<ImportedLine> = emptyList(),
    val prepMinutes: Int? = null,
    val cookMinutes: Int? = null,
    val totalMinutes: Int? = null,
    val servingsText: String? = null,
    val servings: Double? = null,
    val imageUrl: String? = null,
    /** From recipeCategory / recipeCuisine. Offered in the preview but never ticked for the user. */
    val suggestedCategories: List<String> = emptyList(),
    val nutritionText: String? = null,
)

/** Limits applied to every imported recipe so a hostile page cannot flood the preview or the database. */
internal object ImportLimits {
    const val MAX_TITLE = 300
    const val MAX_LINE = 2_000
    const val MAX_TEXT = 5_000
    const val MAX_LINES = 500
    const val MAX_CATEGORY = 60
    const val MAX_URL = 2_000
}

/** A copy with every text field and list cut to [ImportLimits]. Both parsers apply it. */
internal fun ImportedRecipe.capped(): ImportedRecipe {
    fun String.cut(n: Int) = if (length <= n) this else take(n).trimEnd()
    fun List<ImportedLine>.cutLines() = take(ImportLimits.MAX_LINES).map { it.copy(text = it.text.cut(ImportLimits.MAX_LINE)) }
    return copy(
        title = title.cut(ImportLimits.MAX_TITLE),
        description = description?.cut(ImportLimits.MAX_TEXT),
        sourceName = sourceName?.cut(ImportLimits.MAX_TITLE),
        sourceUrl = sourceUrl.cut(ImportLimits.MAX_URL),
        ingredients = ingredients.cutLines(),
        steps = steps.cutLines(),
        servingsText = servingsText?.cut(ImportLimits.MAX_TITLE),
        imageUrl = imageUrl?.takeIf { it.length <= ImportLimits.MAX_URL },
        suggestedCategories = suggestedCategories.map { it.cut(ImportLimits.MAX_CATEGORY) },
        nutritionText = nutritionText?.cut(ImportLimits.MAX_TEXT),
    )
}
