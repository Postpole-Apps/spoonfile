package com.postpole.spoonfile.exporter

/** Plain-text version of the Shopping list for the system Share sheet. */
object ShoppingListTextFormatter {
    /** One headed block of the list, already in on-screen order. [items] may include checked lines. */
    class Section(val title: String, val items: List<Item>)

    class Item(val text: String, val checked: Boolean)

    /**
     * One header line per section, then one `- item` line per unchecked item; sections are separated by a blank
     * line. Checked items and sections left empty by that are omitted. Returns "" when nothing is left, so the
     * caller can skip opening the chooser. The footer is not added here (the share launcher owns it).
     */
    fun format(sections: List<Section>): String =
        sections
            .map { s -> s to s.items.filter { !it.checked && it.text.isNotBlank() } }
            .filter { (_, items) -> items.isNotEmpty() }
            .joinToString("\n\n") { (s, items) ->
                s.title + "\n" + items.joinToString("\n") { "- " + it.text.trim() }
            }
}
