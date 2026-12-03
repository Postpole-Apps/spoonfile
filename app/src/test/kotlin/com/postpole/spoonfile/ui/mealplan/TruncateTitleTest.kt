package com.postpole.spoonfile.ui.mealplan

import org.junit.Assert.assertEquals
import org.junit.Test

class TruncateTitleTest {
    @Test fun truncateTitle_under40_isUnchanged() {
        assertEquals("Pancakes", truncateTitle("Pancakes"))
    }

    @Test fun truncateTitle_exactly40_isUnchanged() {
        val title = "a".repeat(40)
        assertEquals(title, truncateTitle(title))
    }

    @Test fun truncateTitle_41_isCutWithEllipsis() {
        assertEquals("a".repeat(40) + "…", truncateTitle("a".repeat(41)))
    }
}
