package com.postpole.spoonfile.ui.share

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShareFooterTest {
    private val id = "com.postpole.spoonfile"
    private val base = "https://play.google.com/store/apps/details?id=$id" +
        "&referrer=utm_source%3Dspoonfile%26utm_medium%3Dshare%26utm_campaign%3D"

    @Test fun link_recipe_isExactUrl() {
        assertEquals(base + "recipe", ShareFooter.link(id, ShareSource.RECIPE))
    }

    @Test fun link_shoppingList_isExactUrl() {
        assertEquals(base + "shopping_list", ShareFooter.link(id, ShareSource.SHOPPING_LIST))
    }

    @Test fun link_mealPlan_isExactUrl() {
        assertEquals(base + "meal_plan", ShareFooter.link(id, ShareSource.MEAL_PLAN))
    }

    @Test fun link_containsNoPriceOrCurrency() {
        ShareSource.entries.forEach { source ->
            val link = ShareFooter.link(id, source)
            assertFalse(Regex("[0-9]+[.,][0-9]{2}").containsMatchIn(link))
            listOf("₹", "$", "€", "£").forEach { assertFalse(link.contains(it)) }
        }
    }

    @Test fun append_addsBlankLineFooterAndLink() {
        assertEquals(
            "Pancakes\n1 egg\n\nShared from Spoonfile\nhttps://example.com/x",
            ShareFooter.append("Pancakes\n1 egg", "Shared from Spoonfile", "https://example.com/x"),
        )
    }

    @Test fun append_trimsTrailingWhitespaceOnce() {
        assertEquals(
            "Pancakes\n\nFooter\nlink",
            ShareFooter.append("Pancakes \n\n  \n", "Footer", "link"),
        )
    }

    @Test fun append_blankText_returnsUnchanged() {
        assertEquals("", ShareFooter.append("", "Footer", "link"))
        assertEquals(" \n ", ShareFooter.append(" \n ", "Footer", "link"))
    }

    @Test fun append_neverChangesTheOriginalBody() {
        val body = "  Title\n\nStep 1\n\tStep 2  \n"
        val result = ShareFooter.append(body, "Footer", "link")
        assertTrue(result.startsWith(body.trimEnd()))
    }
}
