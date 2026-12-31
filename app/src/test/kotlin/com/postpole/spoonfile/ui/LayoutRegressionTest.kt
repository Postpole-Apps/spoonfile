package com.postpole.spoonfile.ui

import android.content.Context
import android.content.res.Configuration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.postpole.spoonfile.ui.pro.ProComparison
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import com.postpole.spoonfile.data.RecipeEntity
import com.postpole.spoonfile.data.RecipeWithDetails
import com.postpole.spoonfile.data.ShoppingItemEntity
import androidx.compose.ui.test.onNodeWithContentDescription
import com.postpole.spoonfile.domain.CookTextSize
import com.postpole.spoonfile.ui.recipe.CookFeedbackSheet
import com.postpole.spoonfile.ui.recipe.CookPage
import com.postpole.spoonfile.ui.recipe.CookPager
import com.postpole.spoonfile.ui.recipes.RecipeGridCard
import com.postpole.spoonfile.ui.recipes.RecipeRow
import com.postpole.spoonfile.ui.recipes.SurpriseMeRow
import com.postpole.spoonfile.ui.shopping.ShoppingItemRow
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.postpole.spoonfile.R
import com.postpole.spoonfile.importer.ocr.LineRole
import com.postpole.spoonfile.ui.importer.RoleGroup
import com.postpole.spoonfile.ui.importer.labelRes
import com.postpole.spoonfile.ui.recipes.AddRecipeSheetContent
import com.postpole.spoonfile.ui.recipes.CategoryTile
import com.postpole.spoonfile.ui.recipes.EmptyState
import androidx.compose.ui.test.performScrollTo
import com.postpole.spoonfile.ui.theme.SpoonfilePolygons
import com.postpole.spoonfile.ui.theme.SpoonfileTheme
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Layout regression checks for the pre-closed-testing UI fixes: category tile labels, scan role
 * labels and the add-recipe sheet footer. They run on the JVM (Robolectric) and assert on the
 * measured text layout, so a wrapped, split or clipped label fails the build.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE) // real font metrics; the legacy mode measures every glyph as ~1px
class LayoutRegressionTest {
    @get:Rule val rule = createComposeRule()

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private fun layoutOf(node: SemanticsNode): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
        return results.first()
    }

    private fun assertShownInFull(text: String) {
        val node = rule.onNodeWithText(text).fetchSemanticsNode()
        val layout = layoutOf(node)
        assertEquals("'$text' must stay on one line", 1, layout.lineCount)
        // softWrap=false lays text out unbounded, so compare the real text width with the space it was given.
        assertFalse("'$text' must not overflow vertically", layout.didOverflowHeight)
        assertTrue(
            "'$text' (${layout.multiParagraph.maxIntrinsicWidth}px) must fit its ${layout.layoutInput.constraints.maxWidth}px slot",
            layout.multiParagraph.maxIntrinsicWidth <= layout.layoutInput.constraints.maxWidth,
        )
        assertEquals("'$text' must not be truncated", text.length, layout.getLineEnd(0, visibleEnd = true))
    }

    private fun withFontScale(scale: Float, content: @Composable () -> Unit) {
        rule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = scale)) {
                SpoonfileTheme(darkTheme = false) { content() }
            }
        }
    }

    // 1. Category tiles

    private fun breakfastTile(scale: Float) {
        withFontScale(scale) {
            CategoryTile(label = "Breakfast", shape = SpoonfilePolygons.categoryTiles[0], selected = false, onClick = {})
        }
        assertShownInFull("Breakfast")
    }

    @Test fun categoryTile_breakfastIsOneUnsplitLine_at1x() = breakfastTile(1.0f)

    @Test fun categoryTile_breakfastIsOneUnsplitLine_at1_3x() = breakfastTile(1.3f)

    @Test fun categoryTile_longLabelEllipsizesOnOneLine_neverWraps() {
        withFontScale(1.0f) {
            CategoryTile(label = "Slow cooker weeknight dinners", shape = SpoonfilePolygons.categoryTiles[0], selected = true, onClick = {})
        }
        val layout = layoutOf(rule.onNodeWithText("Slow cooker weeknight dinners").fetchSemanticsNode())
        assertEquals(1, layout.lineCount)
    }

    // 3. Scan role labels

    private fun roleLabels(scale: Float) {
        withFontScale(scale) {
            Box(Modifier.size(width = 360.dp, height = 300.dp)) { RoleGroup(LineRole.INGREDIENT) {} }
        }
        LineRole.entries.forEach { assertShownInFull(context.getString(it.labelRes())) }
    }

    @Test fun roleGroup_everyLabelShowsInFull_at1x() = roleLabels(1.0f)

    @Test fun roleGroup_everyLabelShowsInFull_at1_3x() = roleLabels(1.3f)

    @Test fun roleGroup_labelsFitInsideTheirContainer() {
        withFontScale(1.3f) {
            Box(Modifier.size(width = 360.dp, height = 300.dp)) { RoleGroup(LineRole.TITLE) {} }
        }
        val rootRight = rule.onRoot().fetchSemanticsNode().boundsInRoot.right
        LineRole.entries.forEach {
            val bounds = rule.onNodeWithText(context.getString(it.labelRes())).fetchSemanticsNode().boundsInRoot
            assertTrue("${it.name} label starts inside the screen", bounds.left >= 0f)
            assertTrue("${it.name} label ends inside the screen", bounds.right <= rootRight)
        }
    }

    // 4. Add-recipe sheet

    @Test fun addSheet_footerSitsAboveNavigationBar() {
        val inset = 48.dp
        rule.setContent {
            SpoonfileTheme(darkTheme = false) {
                Box(Modifier.size(width = 360.dp, height = 900.dp), contentAlignment = Alignment.BottomStart) {
                    AddRecipeSheetContent(onAction = {}, insets = WindowInsets(bottom = inset))
                }
            }
        }
        val footer = rule.onNodeWithText(context.getString(R.string.add_privacy)).fetchSemanticsNode()
        val rootHeight = rule.onRoot().fetchSemanticsNode().boundsInRoot.bottom
        val insetPx = with(rule.density) { inset.toPx() }
        assertTrue(
            "footer bottom ${footer.boundsInRoot.bottom} must be above ${rootHeight - insetPx}",
            footer.boundsInRoot.bottom <= rootHeight - insetPx,
        )
    }

    @Test fun addSheet_defaultInsetsAreTheNavigationBars() {
        // Smoke check that the default parameter composes (no inset on the JVM, so it just renders).
        rule.setContent { SpoonfileTheme(darkTheme = false) { AddRecipeSheetContent(onAction = {}) } }
        rule.onNodeWithText(context.getString(R.string.add_privacy)).assertExists()
    }

    // 5. Large system font (fontScale 2.0): nothing clipped or unreachable

    private fun assertInsideScreen(node: SemanticsNode, what: String) {
        val root = rule.onRoot().fetchSemanticsNode().boundsInRoot
        val b = node.boundsInRoot
        assertTrue("$what must have size ($b)", b.width > 0f && b.height > 0f)
        assertTrue("$what must sit inside the screen width ($b in $root)", b.left >= 0f && b.right <= root.right + 0.5f)
    }

    private fun assertTitleComplete(text: String) {
        val node = rule.onNodeWithText(text).assertIsDisplayed().fetchSemanticsNode()
        val layout = layoutOf(node)
        assertFalse("'$text' must not be ellipsized", (0 until layout.lineCount).any { layout.isLineEllipsized(it) })
        assertEquals("'$text' must not be truncated", text.length, layout.getLineEnd(layout.lineCount - 1, visibleEnd = true))
        assertInsideScreen(node, text)
    }

    private val sampleRecipe = RecipeEntity(
        id = 1, uid = "u", title = "Lemon ricotta pancakes", cookMinutes = 20, rating = 4, favorite = true,
        createdAt = 0, updatedAt = 0,
    )

    @Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
    @Test fun recipeRow_titleShowsAtFontScale2() {
        withFontScale(2.0f) {
            Box(Modifier.size(width = 360.dp, height = 600.dp)) { RecipeRow(sampleRecipe, { _, _ -> null }, {}) }
        }
        assertTitleComplete("Lemon ricotta pancakes")
    }

    @Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
    @Test fun recipeDeletedSnackbar_messageAndUndoReachableAtFontScale2() {
        withFontScale(2.0f) {
            Box(Modifier.size(width = 360.dp, height = 600.dp)) {
                val host = androidx.compose.runtime.remember { androidx.compose.material3.SnackbarHostState() }
                com.postpole.spoonfile.ui.recipes.RecipeDeletedSnackbarEffect(1L, host, {}, {})
                androidx.compose.material3.SnackbarHost(host, Modifier.align(Alignment.BottomCenter))
            }
        }
        rule.onNodeWithText(context.getString(R.string.recipe_deleted)).assertIsDisplayed()
        val undo = rule.onNodeWithText(context.getString(R.string.recipe_deleted_undo)).assertIsDisplayed().fetchSemanticsNode()
        assertInsideScreen(undo, "Undo")
    }

    @Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
    @Test fun surpriseMe_actionShowsInFullAtFontScale2() {
        withFontScale(2.0f) {
            Box(Modifier.size(width = 360.dp, height = 600.dp)) { SurpriseMeRow(5, null, {}, {}) }
        }
        assertTitleComplete(context.getString(R.string.recipes_surprise_me))
    }

    @Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
    @Test fun surpriseMe_resultCardShowsInFullAtFontScale2() {
        withFontScale(2.0f) {
            Box(Modifier.size(width = 360.dp, height = 600.dp)) { SurpriseMeRow(5, sampleRecipe, {}, {}) }
        }
        assertTitleComplete("Lemon ricotta pancakes")
        assertTitleComplete(context.getString(R.string.recipes_surprise_another))
    }

    @Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
    @Test fun proComparison_wrapsWithoutClippingAtFontScale2() {
        withFontScale(2.0f) {
            Box(Modifier.size(width = 360.dp, height = 800.dp)) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    ProComparison(removeAdsOwned = false, recipeCount = 68)
                }
            }
        }
        listOf(
            context.getString(R.string.pro_compare_count, 68, 75),
            context.getString(R.string.pro_compare_recipes_free, 75),
            context.getString(R.string.pro_compare_recipes_pro),
            context.getString(R.string.pro_compare_meal_plan),
            context.getString(R.string.pro_compare_not_included),
            context.getString(R.string.pro_compare_ads_free),
            context.getString(R.string.pro_compare_never_locked),
        ).forEach { text ->
            rule.onNodeWithText(text).performScrollTo().assertIsDisplayed()
            val node = rule.onNodeWithText(text).fetchSemanticsNode()
            assertInsideScreen(node, text)
            val layout = layoutOf(node)
            assertFalse("'$text' must not be ellipsized", (0 until layout.lineCount).any { layout.isLineEllipsized(it) })
        }
    }

    @Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
    @Test fun emptyState_actionsAndPrivacyLineShowAtFontScale2() {
        withFontScale(2.0f) {
            Box(Modifier.size(width = 360.dp, height = 800.dp)) { EmptyState({}, {}, {}, {}) }
        }
        // The column scrolls, so a label that is lower down is reached by scrolling to it, and must never be clipped sideways.
        listOf(R.string.empty_paste_link, R.string.empty_scan, R.string.empty_import_file, R.string.empty_write_own).forEach { res ->
            val text = context.getString(res)
            rule.onNodeWithText(text).performScrollTo().assertIsDisplayed()
            val node = rule.onNodeWithText(text).fetchSemanticsNode()
            assertInsideScreen(node, text)
            val layout = layoutOf(node)
            assertFalse("'$text' must not be ellipsized", (0 until layout.lineCount).any { layout.isLineEllipsized(it) })
        }
        rule.onNodeWithText(context.getString(R.string.empty_privacy)).performScrollTo().assertIsDisplayed()
    }

    @Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
    @Test fun recipeGridCard_titleShowsAtFontScale2() {
        withFontScale(2.0f) {
            Box(Modifier.size(width = 180.dp, height = 600.dp)) { RecipeGridCard(sampleRecipe.copy(title = "Pancakes"), { _, _ -> null }, {}) }
        }
        assertTitleComplete("Pancakes")
    }

    @Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
    @Test fun cookMode_stepAndButtonsShowAtFontScale2() {
        val details = RecipeWithDetails(sampleRecipe, emptyList(), emptyList(), emptyList())
        val pages = listOf(CookPage(1, "Whisk the eggs", null), CookPage(2, "Fold in the ricotta", null))
        rule.mainClock.autoAdvance = true
        withFontScale(2.0f) {
            Box(Modifier.size(width = 360.dp, height = 740.dp)) {
                CookPager(details, pages, 1.0, Color.White, Color.Black, {}, {}, { _, _ -> }, {})
            }
        }
        rule.onNodeWithText("Whisk the eggs").assertIsDisplayed()
        listOf(R.string.cook_next, R.string.cook_ingredients, R.string.cook_back).forEach { res ->
            val node = rule.onNodeWithText(context.getString(res)).assertIsDisplayed().fetchSemanticsNode()
            assertInsideScreen(node, context.getString(res))
            val layout = layoutOf(node)
            assertFalse("button label must not be ellipsized", (0 until layout.lineCount).any { layout.isLineEllipsized(it) })
        }
        // 48dp touch target is kept.
        val next = rule.onNodeWithText(context.getString(R.string.cook_next)).fetchSemanticsNode()
        val minPx = with(rule.density) { 48.dp.toPx() }
        assertTrue("Next button stays at least 48dp tall", next.boundsInRoot.height >= minPx)
    }

    @Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
    @Test fun cookMode_largestTextSize_longStepScrollsAndButtonsShowAtFontScale2() {
        val details = RecipeWithDetails(sampleRecipe, emptyList(), emptyList(), emptyList())
        val longStep = (1..40).joinToString(" ") { "Stir gently until the sauce thickens." }
        val pages = listOf(CookPage(1, longStep, null), CookPage(2, "Fold in the ricotta", null))
        rule.mainClock.autoAdvance = true
        withFontScale(2.0f) {
            Box(Modifier.size(width = 360.dp, height = 740.dp)) {
                CookPager(
                    details, pages, 1.0, Color.White, Color.Black, {}, {}, { _, _ -> }, {},
                    textSize = CookTextSize.LARGEST,
                )
            }
        }
        listOf(R.string.cook_next, R.string.cook_ingredients, R.string.cook_back).forEach { res ->
            val node = rule.onNodeWithText(context.getString(res)).assertIsDisplayed().fetchSemanticsNode()
            assertInsideScreen(node, context.getString(res))
        }
        val size = context.getString(R.string.cook_text_size_cd, context.getString(R.string.cook_text_size_largest))
        val control = rule.onNodeWithContentDescription(size).assertIsDisplayed().fetchSemanticsNode()
        val minPx = with(rule.density) { 48.dp.toPx() }
        assertTrue("text size control stays at least 48dp tall", control.boundsInRoot.height >= minPx)
        assertTrue("text size control stays at least 48dp wide", control.boundsInRoot.width >= minPx)
    }

    @Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
    @Test fun cookFeedbackSheet_shareButtonShowsInFullAtFontScale2() {
        withFontScale(2.0f) { CookFeedbackSheet(5, { _, _ -> }, {}, {}) }
        val label = context.getString(R.string.cook_feedback_share)
        val node = rule.onNodeWithText(label).performScrollTo().assertIsDisplayed().fetchSemanticsNode()
        val layout = layoutOf(node)
        assertFalse("share label must not be ellipsized", (0 until layout.lineCount).any { layout.isLineEllipsized(it) })
        val minPx = with(rule.density) { 48.dp.toPx() }
        assertTrue("share button stays at least 48dp tall", node.boundsInRoot.height >= minPx)
    }

    @Config(sdk = [34], qualifiers = "w840dp-h900dp-xhdpi")
    @Test fun cookMode_wide_stepAndButtonsShowAtFontScale2() {
        val details = RecipeWithDetails(sampleRecipe, emptyList(), emptyList(), emptyList())
        val pages = listOf(CookPage(1, "Whisk the eggs", null), CookPage(2, "Fold in the ricotta", null))
        rule.mainClock.autoAdvance = true
        withFontScale(2.0f) {
            Box(Modifier.size(width = 840.dp, height = 900.dp)) {
                CookPager(details, pages, 1.0, Color.White, Color.Black, {}, {}, { _, _ -> }, {})
            }
        }
        rule.onNodeWithText("Whisk the eggs").assertIsDisplayed()
        listOf(R.string.cook_next, R.string.cook_back).forEach { res ->
            val node = rule.onNodeWithText(context.getString(res)).assertIsDisplayed().fetchSemanticsNode()
            assertInsideScreen(node, context.getString(res))
            val layout = layoutOf(node)
            assertFalse("button label must not be ellipsized", (0 until layout.lineCount).any { layout.isLineEllipsized(it) })
        }
        val size = context.getString(R.string.cook_text_size_cd, context.getString(R.string.cook_text_size_normal))
        assertInsideScreen(rule.onNodeWithContentDescription(size).assertIsDisplayed().fetchSemanticsNode(), "text size control")
    }

    @Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
    @Test fun shoppingItemRow_checkboxAndTextShowAtFontScale2() {
        val item = ShoppingItemEntity(id = 1, text = "2 cups all-purpose flour, sifted", createdAt = 0)
        withFontScale(2.0f) {
            Box(Modifier.size(width = 360.dp, height = 600.dp)) { ShoppingItemRow(item, {}, {}) }
        }
        val checkbox = rule.onNode(isToggleable()).assertIsDisplayed().fetchSemanticsNode()
        assertInsideScreen(checkbox, "checkbox")
        val nameNode = rule.onNodeWithText("flour, sifted", substring = true).fetchSemanticsNode()
        val nameLayout = layoutOf(nameNode)
        assertTrue(
            "item name must be visible: bounds=${nameNode.boundsInRoot} root=${rule.onRoot().fetchSemanticsNode().boundsInRoot} lines=${nameLayout.lineCount}",
            nameNode.boundsInRoot.width > 0f && nameNode.boundsInRoot.height > 0f,
        )
        assertEquals("item name must show in full", nameLayout.layoutInput.text.length, nameLayout.getLineEnd(nameLayout.lineCount - 1, visibleEnd = true))
        val remove = rule.onNodeWithContentDescription("Remove ${item.text}").assertIsDisplayed().fetchSemanticsNode()
        assertInsideScreen(remove, "remove button")
        val minPx = with(rule.density) { 48.dp.toPx() }
        assertTrue("remove target stays 48dp", remove.boundsInRoot.height >= minPx && remove.boundsInRoot.width >= minPx)
    }

    @Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
    @Test fun lastTimeCard_fitsAtFontScale2() {
        withFontScale(2.0f) {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                com.postpole.spoonfile.ui.recipe.LastTimeCard(
                    com.postpole.spoonfile.ui.recipe.LastTime(4, "Nov 3: less salt and a little more lemon juice " + "next time ".repeat(30)),
                )
            }
        }
        val card = rule.onNodeWithTag("last_time_card").fetchSemanticsNode()
        assertInsideScreen(card, "last time card")
        rule.onNodeWithText(context.getString(R.string.last_time_show_more)).assertIsDisplayed()
    }

    @Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
    @Test fun mealPlanPreview_labelAndCtaShowAtFontScale2() {
        withFontScale(2.0f) {
            Box(Modifier.size(width = 360.dp, height = 800.dp)) {
                com.postpole.spoonfile.ui.mealplan.MealPlanPreview(price = "\$9.99", onUnlock = {})
            }
        }
        rule.onNodeWithText(context.getString(R.string.meal_plan_preview_label)).assertIsDisplayed()
        val cta = context.getString(R.string.pro_buy, "\$9.99")
        val node = rule.onNodeWithText(cta).assertIsDisplayed().fetchSemanticsNode()
        assertInsideScreen(node, cta)
        val layout = layoutOf(node)
        assertFalse("'$cta' must not be ellipsized", (0 until layout.lineCount).any { layout.isLineEllipsized(it) })
    }

    @Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
    @Test fun mealPlanDemoSheet_pitchAndCtaReachableAtFontScale2() {
        withFontScale(2.0f) {
            com.postpole.spoonfile.ui.recipe.MealPlanDemoSheet(title = "Lemon soup", onSeePro = {}, onDismiss = {})
        }
        val pitch = context.getString(R.string.detail_meal_plan_demo_pitch)
        rule.onNodeWithText(pitch).assertIsDisplayed()
        val cta = context.getString(R.string.pro_prompt_see_pro)
        // The sheet is its own window, so onRoot() is ambiguous; assertIsDisplayed checks the node is on screen.
        rule.onNodeWithText(cta).assertIsDisplayed()
    }

    @Test fun addSheetCopy_isTheSameSentenceInAllFourLocales() {
        val expected = mapOf(
            "en" to "Your data is stored on your device",
            "de" to "Deine Daten werden auf deinem Gerät gespeichert",
            "fr" to "Vos données sont stockées sur votre appareil",
            "es" to "Tus datos se almacenan en tu dispositivo",
        )
        expected.forEach { (tag, text) ->
            val config = Configuration(context.resources.configuration).apply { setLocale(Locale.forLanguageTag(tag)) }
            assertEquals(tag, text, context.createConfigurationContext(config).getString(R.string.add_privacy))
        }
    }

    @Test fun importLimitResult_countLineAndSeeProButtonAreReadable_at2x() {
        withFontScale(2.0f) {
            com.postpole.spoonfile.ui.importer.SummaryDialog(
                com.postpole.spoonfile.ui.importer.PaprikaSummary(
                    imported = 75, skipped = 137, duplicatesSkipped = 0, unreadable = emptyMap(), saveFailed = 0, limitSkipped = 137,
                ),
                onDone = {},
            )
        }
        rule.onNodeWithText(context.getString(R.string.file_summary_limit, 75, 212)).assertIsDisplayed()
        rule.onNodeWithText(context.getString(R.string.file_see_pro)).assertIsDisplayed()
    }
}
