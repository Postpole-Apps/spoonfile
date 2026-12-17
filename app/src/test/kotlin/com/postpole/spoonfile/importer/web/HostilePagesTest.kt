package com.postpole.spoonfile.importer.web

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Awkward pages: whatever the input, the parsers return a recipe or null and never throw. */
@RunWith(RobolectricTestRunner::class)
class HostilePagesTest {
    private val url = "https://example.com/r"

    private fun ld(json: String) = """<html><head><script type="application/ld+json">$json</script></head></html>"""

    private fun jsonLd(json: String) = JsonLdRecipeParser.parse(ld(json), url)

    @Test
    fun malformedJsonIsSkipped() {
        assertNull(jsonLd("""{"@type":"Recipe","name":"x","recipeIngredient":["a""""))
        assertNull(jsonLd("{{{{ not json"))
        assertNull(jsonLd(""))
    }

    @Test
    fun deeplyNestedJsonDoesNotOverflowTheStack() {
        val deep = "[".repeat(200_000) + "]".repeat(200_000)
        assertNull(jsonLd(deep))
    }

    @Test
    fun wrongTypesAreIgnored() {
        // Numbers read as text (see ingredientAsObjectOrNumberDoesNotThrow); booleans, objects and nulls are ignored.
        assertNull(jsonLd("""{"@type":"Recipe","name":true,"recipeIngredient":false,"recipeInstructions":false}"""))
        assertNull(jsonLd("""{"@type":"Recipe","name":null,"recipeIngredient":null,"recipeInstructions":null}"""))
        val r = jsonLd("""{"@type":"Recipe","name":["a"],"recipeIngredient":"1 egg","recipeInstructions":{"text":5},"prepTime":{"a":1},"image":42,"author":7,"nutrition":"x"}""")
        assertNotNull(r)
        assertEquals(listOf("1 egg"), r!!.ingredients.map { it.text })
    }

    @Test
    fun ingredientAsObjectOrNumberDoesNotThrow() {
        assertNull(jsonLd("""{"@type":"Recipe","name":"x","recipeIngredient":{"a":"b"}}"""))
        val r = jsonLd("""{"@type":"Recipe","name":"x","recipeIngredient":3.5}""")
        assertEquals(listOf("3.5"), r!!.ingredients.map { it.text })
    }

    @Test
    fun emptyArraysAndGraphs() {
        assertNull(jsonLd("[]"))
        assertNull(jsonLd("""{"@graph":[]}"""))
        assertNull(jsonLd("""{"@type":"Recipe","recipeIngredient":[],"recipeInstructions":[]}"""))
        assertNull(jsonLd("""{"@graph":[[],[[]],{"@graph":[null]}]}"""))
    }

    @Test
    fun selfNestedGraphStopsAtTheDepthLimit() {
        val nested = "{\"@graph\":".repeat(100) + "[]" + "}".repeat(100)
        assertNull(jsonLd(nested))
    }

    @Test
    fun hugeListsAreCapped() {
        val items = (1..5_000).joinToString(",") { "\"ingredient $it\"" }
        val steps = (1..5_000).joinToString(",") { "\"Stir the pot for $it minutes\"" }
        val r = jsonLd("""{"@type":"Recipe","name":"x","recipeIngredient":[$items],"recipeInstructions":[$steps]}""")!!
        assertEquals(ImportLimits.MAX_LINES, r.ingredients.size)
        assertEquals(ImportLimits.MAX_LINES, r.steps.size)
        assertEquals("ingredient 1", r.ingredients.first().text)
    }

    @Test
    fun longStringsAreCut() {
        val long = "x".repeat(200_000)
        val r = jsonLd("""{"@type":"Recipe","name":"$long","description":"$long","recipeIngredient":["$long"],"recipeInstructions":"$long","recipeYield":"$long"}""")!!
        assertEquals(ImportLimits.MAX_TITLE, r.title.length)
        assertEquals(ImportLimits.MAX_TEXT, r.description!!.length)
        assertEquals(ImportLimits.MAX_LINE, r.ingredients.single().text.length)
        assertEquals(ImportLimits.MAX_LINE, r.steps.single().text.length)
        assertTrue(r.servingsText!!.length <= ImportLimits.MAX_TITLE)
    }

    @Test
    fun badDurationsReadAsNothing() {
        val r = jsonLd(
            """{"@type":"Recipe","name":"x","recipeIngredient":["a"],
               "prepTime":"PT-5M","cookTime":"PT99999999999999999999H","totalTime":"P1000000000000000000D",
               "recipeYield":-3}""",
        )!!
        assertNull(r.prepMinutes)
        assertNull(r.cookMinutes)
        assertNull(r.totalMinutes)
    }

    @Test
    fun durationsNeverThrow() {
        listOf("NaN", "Infinity", "-1", "PT", "P", "PTM", "PT1.5.5H", "PT\u0000M", "9".repeat(100) + "H", "PT" + "9".repeat(100) + "M")
            .forEach { IsoDuration.parseMinutes(it) }
        assertNull(IsoDuration.validMinutes(Double.NaN.toLong()))
        assertNull(IsoDuration.validMinutes(-4))
    }

    @Test
    fun invalidUtf8IsReplacedNotThrown() {
        val bytes = "<html><script type=\"application/ld+json\">{\"@type\":\"Recipe\",\"name\":\"Caf".toByteArray() +
            byteArrayOf(0xC3.toByte(), 0x28, 0xFF.toByte()) +
            "\",\"recipeIngredient\":[\"1 egg\"]}</script></html>".toByteArray()
        val r = JsonLdRecipeParser.parse(String(bytes, Charsets.UTF_8), url)
        assertNotNull(r)
        assertEquals(listOf("1 egg"), r!!.ingredients.map { it.text })
    }

    @Test
    fun microdataWithHugeAndBrokenMarkupDoesNotThrow() {
        val items = (1..5_000).joinToString("") { """<li itemprop="recipeIngredient">item $it</li>""" }
        val html = """<div itemscope itemtype="https://schema.org/Recipe"><h1 itemprop="name">${"t".repeat(50_000)}</h1>$items
            <time itemprop="prepTime" datetime="PT-9M"></time><div itemscope itemprop="image"></div>"""
        val r = MicrodataRecipeParser.parse(html, url)!!
        assertEquals(ImportLimits.MAX_LINES, r.ingredients.size)
        assertEquals(ImportLimits.MAX_TITLE, r.title.length)
        assertNull(r.prepMinutes)
    }

    @Test
    fun garbageHtmlGivesNull() {
        assertNull(JsonLdRecipeParser.parse("", url))
        assertNull(MicrodataRecipeParser.parse("", url))
        assertNull(MicrodataRecipeParser.parse("<<<>>>&&&;<div itemtype=", url))
        assertNull(JsonLdRecipeParser.parse("\u0000￿<script type=application/ld+json>", url))
    }
}
