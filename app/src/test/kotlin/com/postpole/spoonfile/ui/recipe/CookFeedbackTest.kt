package com.postpole.spoonfile.ui.recipe

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

class CookFeedbackTest {
    private val date = LocalDate.of(2026, 11, 26)
    private val formatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(Locale.UK)
    private val format: (String, String) -> String = { d, n -> "$d: $n" }

    @Test
    fun mergedNotes_blankNote_returnsExistingUnchanged() {
        assertEquals("old", CookFeedback.mergedNotes("old", "   ", date, format, formatter))
        assertNull(CookFeedback.mergedNotes(null, "", date, format, formatter))
    }

    @Test
    fun mergedNotes_nullExisting_returnsEntryOnly() {
        assertEquals("26 Nov 2026: less salt", CookFeedback.mergedNotes(null, "  less salt ", date, format, formatter))
        assertEquals("26 Nov 2026: x", CookFeedback.mergedNotes("  ", "x", date, format, formatter))
    }

    @Test
    fun mergedNotes_existingText_appendsAfterBlankLine() {
        val existing = "Line one\n  keep  spacing \n"
        val result = CookFeedback.mergedNotes(existing, "more", date, format, formatter)!!
        assertTrue(result.startsWith(existing))
        assertEquals(existing + "\n\n26 Nov 2026: more", result)
    }

    @Test
    fun mergedNotes_capsNoteAt500() {
        val plain: (String, String) -> String = { _, n -> n }
        assertEquals(500, CookFeedback.mergedNotes(null, "a".repeat(501), date, plain, formatter)!!.length)
        assertEquals(500, CookFeedback.mergedNotes(null, "a".repeat(500), date, plain, formatter)!!.length)
    }

    @Test
    fun mergedNotes_usesInjectedDateAndFormat() {
        val result = CookFeedback.mergedNotes(null, "ok", date, { d, n -> "[$d] $n" }, formatter)
        assertEquals("[26 Nov 2026] ok", result)
    }

    @Test
    fun fieldsValue_allFourCombinations() {
        assertEquals("rating_and_note", CookFeedback.fieldsValue(true, true))
        assertEquals("rating", CookFeedback.fieldsValue(true, false))
        assertEquals("note", CookFeedback.fieldsValue(false, true))
        assertNull(CookFeedback.fieldsValue(false, false))
    }
}
