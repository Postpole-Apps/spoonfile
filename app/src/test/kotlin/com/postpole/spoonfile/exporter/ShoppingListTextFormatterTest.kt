package com.postpole.spoonfile.exporter

import com.postpole.spoonfile.exporter.ShoppingListTextFormatter.Item
import com.postpole.spoonfile.exporter.ShoppingListTextFormatter.Section
import com.postpole.spoonfile.ui.share.ShareFooter
import com.postpole.spoonfile.ui.share.ShareSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ShoppingListTextFormatterTest {
    private fun i(text: String, checked: Boolean = false) = Item(text, checked)

    @Test
    fun threeSections_areHeadedAndInOrder() {
        val text = ShoppingListTextFormatter.format(
            listOf(
                Section("Produce", listOf(i("2 apples"), i("1 onion"))),
                Section("Dairy", listOf(i("milk"))),
                Section("Other", listOf(i("batteries"))),
            ),
        )
        assertEquals("Produce\n- 2 apples\n- 1 onion\n\nDairy\n- milk\n\nOther\n- batteries", text)
    }

    @Test
    fun checkedItemsAreLeftOut_andEmptiedSectionsDropped() {
        val text = ShoppingListTextFormatter.format(
            listOf(
                Section("Produce", listOf(i("apples", checked = true), i("pears"))),
                Section("Dairy", listOf(i("milk", checked = true))),
            ),
        )
        assertEquals("Produce\n- pears", text)
    }

    @Test
    fun nothingToShare_returnsEmptyString() {
        assertEquals("", ShoppingListTextFormatter.format(emptyList()))
        assertEquals("", ShoppingListTextFormatter.format(listOf(Section("Dairy", listOf(i("milk", true))))))
        assertEquals("", ShoppingListTextFormatter.format(listOf(Section("Dairy", emptyList()))))
    }

    @Test
    fun longNamesAreKeptInFull() {
        val long = "x".repeat(500)
        val text = ShoppingListTextFormatter.format(listOf(Section("Other", listOf(i(long)))))
        assertEquals("Other\n- $long", text)
    }

    @Test
    fun footer_onlyWhenAppended() {
        val body = ShoppingListTextFormatter.format(listOf(Section("Dairy", listOf(i("milk")))))
        // Footer off: the share launcher sends the formatter output unchanged.
        assertEquals("Dairy\n- milk", body)
        val link = ShareFooter.link("com.postpole.spoonfile", ShareSource.SHOPPING_LIST)
        val withFooter = ShareFooter.append(body, "Shared from Spoonfile", link)
        assertEquals("Dairy\n- milk\n\nShared from Spoonfile\n$link", withFooter)
        assertTrue(link.endsWith("shopping_list"))
    }
}
