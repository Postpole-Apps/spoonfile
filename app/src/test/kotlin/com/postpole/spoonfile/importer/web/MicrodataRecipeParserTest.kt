package com.postpole.spoonfile.importer.web

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MicrodataRecipeParserTest {
    private val pageUrl = "https://www.example.com/r/1"

    private fun page(body: String, head: String = "") =
        "<html><head><title>Page title</title>$head</head><body>$body</body></html>"

    private fun recipe(body: String, head: String = "") =
        checkNotNull(MicrodataRecipeParser.parse(page(body, head), pageUrl)) { "no recipe" }

    private fun recipeDiv(inner: String, type: String = "https://schema.org/Recipe") =
        """<div itemscope itemtype="$type">$inner</div>"""

    private val basicInner = """
        <h1 itemprop="name">Plain Pancakes</h1>
        <p itemprop="description">Fluffy &amp; quick.</p>
        <span itemprop="recipeIngredient">1 cup flour</span>
        <span itemprop="recipeIngredient">1 egg</span>
        <div itemprop="recipeInstructions">Mix everything.</div>
        <div itemprop="recipeInstructions">Fry in a pan.</div>
        <span itemprop="recipeYield">4 servings</span>
        <time itemprop="prepTime" datetime="PT1H">1 hour</time>
    """

    @Test
    fun basicRecipeFields() {
        val r = recipe(recipeDiv(basicInner))
        assertEquals("Plain Pancakes", r.title)
        assertEquals("Fluffy & quick.", r.description)
        assertEquals(listOf("1 cup flour", "1 egg"), r.ingredients.map { it.text })
        assertEquals(listOf("Mix everything.", "Fry in a pan."), r.steps.map { it.text })
        assertEquals("4 servings", r.servingsText)
        assertEquals(4.0, r.servings!!, 0.0)
        assertEquals(60, r.prepMinutes)
        assertEquals(pageUrl, r.sourceUrl)
        assertEquals("example.com", r.sourceName)
    }

    @Test
    fun httpItemtypeWithTrailingSlashStillMatches() {
        assertNotNull(MicrodataRecipeParser.parse(page(recipeDiv(basicInner, "http://schema.org/Recipe/")), pageUrl))
        assertNotNull(MicrodataRecipeParser.parse(page(recipeDiv(basicInner, "HTTPS://Schema.org/RECIPE")), pageUrl))
    }

    @Test
    fun typeListIncludesRecipeAmongOthers() {
        val html = page(recipeDiv(basicInner, "https://schema.org/Recipe https://schema.org/NewsArticle"))
        assertEquals("Plain Pancakes", MicrodataRecipeParser.parse(html, pageUrl)!!.title)
    }

    @Test
    fun howToSectionsBecomeHeadersFollowedByTheirSteps() {
        val r = recipe(
            recipeDiv(
                """
                <span itemprop="recipeIngredient">1 egg</span>
                <div itemprop="recipeInstructions" itemscope itemtype="https://schema.org/HowToSection">
                  <h3 itemprop="name">Batter</h3>
                  <div itemprop="itemListElement" itemscope itemtype="https://schema.org/HowToStep">
                    <span itemprop="text">Whisk.</span>
                  </div>
                </div>
                <div itemprop="recipeInstructions" itemscope itemtype="https://schema.org/HowToSection">
                  <h3 itemprop="name">Cook</h3>
                  <div itemprop="itemListElement" itemscope itemtype="https://schema.org/HowToStep">
                    <span itemprop="name">Heat</span><span itemprop="text">Fry until golden.</span>
                  </div>
                </div>
                """,
            ),
        )
        assertEquals(listOf("Batter", "Whisk.", "Cook", "Heat: Fry until golden."), r.steps.map { it.text })
        assertEquals(listOf(true, false, true, false), r.steps.map { it.isHeader })
    }

    @Test
    fun stringInstructionsSplitAndDropLeadingNumbers() {
        val r = recipe(
            recipeDiv(
                """<span itemprop="recipeIngredient">1 egg</span>
                <div itemprop="recipeInstructions"><ol><li>1. Mix.</li><li>Step 2: Bake.</li></ol></div>""",
            ),
        )
        assertEquals(listOf("Mix.", "Bake."), r.steps.map { it.text })
    }

    @Test
    fun widestImageIsResolvedAgainstThePage() {
        val r = recipe(
            recipeDiv(
                basicInner + """
                <img itemprop="image" src="/small.jpg" width="100">
                <img itemprop="image" src="big.jpg" width="800">
                """,
            ),
        )
        assertEquals("https://www.example.com/r/big.jpg", r.imageUrl)
        val meta = recipe(recipeDiv(basicInner + """<meta itemprop="image" content="/a.jpg">"""))
        assertEquals("https://www.example.com/a.jpg", meta.imageUrl)
    }

    @Test
    fun nutritionTextAndSuggestedCategories() {
        val r = recipe(
            recipeDiv(
                basicInner + """
                <span itemprop="recipeCategory">Breakfast, Brunch</span>
                <span itemprop="recipeCuisine">breakfast</span>
                <div itemprop="nutrition" itemscope itemtype="https://schema.org/NutritionInformation">
                  <span itemprop="calories">320 kcal</span>
                  <span itemprop="saturatedFatContent">2 g</span>
                </div>
                """,
            ),
        )
        assertEquals("calories: 320 kcal, saturated fat: 2 g", r.nutritionText)
        assertEquals(listOf("Breakfast", "Brunch"), r.suggestedCategories)
    }

    @Test
    fun siteNameFromOpenGraphThenPublisherThenHost() {
        val publisher = """
            <div itemprop="publisher" itemscope itemtype="https://schema.org/Organization">
              <span itemprop="name">Pub Kitchen</span></div>
            <span itemprop="author" itemscope itemtype="https://schema.org/Person"><span itemprop="name">Ann</span></span>
        """
        val og = recipe(recipeDiv(basicInner + publisher), """<meta property="og:site_name" content="OG Site">""")
        assertEquals("OG Site", og.sourceName)
        assertEquals("Pub Kitchen", recipe(recipeDiv(basicInner + publisher)).sourceName)
        val authorOnly = recipe(recipeDiv(basicInner + """<span itemprop="author">Ann</span>"""))
        assertEquals("Ann", authorOnly.sourceName)
        assertEquals("example.com", recipe(recipeDiv(basicInner)).sourceName)
    }

    @Test
    fun nestedReviewItemDoesNotReplaceTheTitle() {
        val r = recipe(
            recipeDiv(
                """
                <div itemprop="review" itemscope itemtype="https://schema.org/Review">
                  <span itemprop="name">Great stuff</span>
                  <span itemprop="recipeIngredient">review ingredient</span>
                </div>
                """ + basicInner,
            ),
        )
        assertEquals("Plain Pancakes", r.title)
        assertEquals(listOf("1 cup flour", "1 egg"), r.ingredients.map { it.text })
    }

    @Test
    fun recipeWithNoIngredientsOrStepsIsNotARecipe() {
        assertNull(MicrodataRecipeParser.parse(page(recipeDiv("""<h1 itemprop="name">Empty</h1>""")), pageUrl))
    }

    @Test
    fun pageWithoutRecipeGivesNull() {
        assertNull(MicrodataRecipeParser.parse(page("<p>Hello</p>"), pageUrl))
        assertNull(MicrodataRecipeParser.parse(page(recipeDiv(basicInner, "https://schema.org/Menu")), pageUrl))
        assertNull(MicrodataRecipeParser.parse(page(recipeDiv(basicInner, "https://schema.org/Article")), pageUrl))
    }

    @Test
    fun brokenMarkupDoesNotThrow() {
        val html = """<div itemscope itemtype="https://schema.org/Recipe"><span itemprop="recipeIngredient">1 egg
            <div itemprop="recipeInstructions" itemscope itemtype="https://schema.org/HowToSection"><b itemprop="itemListElement"
            <<>>&bogus; <img itemprop="image" src="http://[bad">"""
        val r = MicrodataRecipeParser.parse(html, pageUrl)
        assertTrue(r == null || r.ingredients.isNotEmpty())
        assertNull(MicrodataRecipeParser.parse("", pageUrl))
    }
}
