package com.postpole.spoonfile.ui.recipe

import com.postpole.spoonfile.analytics.CookFeedbackFields
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** Pure helpers for the Cook mode "How did it go?" sheet. */
internal object CookFeedback {
    const val NOTE_MAX = 500

    /**
     * Appends a dated entry for [note] to [existing], after a blank line when [existing] is not blank.
     * A blank [note] returns [existing] unchanged. Existing text is never rewritten.
     */
    fun mergedNotes(
        existing: String?,
        note: String,
        date: LocalDate,
        entryFormat: (date: String, note: String) -> String,
        dateFormatter: DateTimeFormatter,
    ): String? {
        val trimmed = note.trim().take(NOTE_MAX)
        if (trimmed.isBlank()) return existing
        val entry = entryFormat(dateFormatter.format(date), trimmed)
        return if (existing.isNullOrBlank()) entry else existing + "\n\n" + entry
    }

    /** The `fields` analytics value, or null when there is nothing to save. */
    fun fieldsValue(ratingChanged: Boolean, noteAdded: Boolean): String? = when {
        ratingChanged && noteAdded -> CookFeedbackFields.RATING_AND_NOTE
        ratingChanged -> CookFeedbackFields.RATING
        noteAdded -> CookFeedbackFields.NOTE
        else -> null
    }
}
