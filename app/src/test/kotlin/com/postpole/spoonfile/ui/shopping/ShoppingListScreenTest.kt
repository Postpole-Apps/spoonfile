package com.postpole.spoonfile.ui.shopping

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.postpole.spoonfile.data.AppDatabase
import com.postpole.spoonfile.data.ShoppingItemEntity
import com.postpole.spoonfile.data.ShoppingRepository
import com.postpole.spoonfile.ui.theme.SpoonfileTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.runBlocking
import androidx.compose.ui.test.assertIsNotEnabled
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ShoppingListScreenTest {
    @get:Rule val rule = createComposeRule()

    private lateinit var db: AppDatabase
    private lateinit var vm: ShoppingListViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        vm = ShoppingListViewModel(ShoppingRepository(db.shoppingDao()))
    }

    @After
    fun tearDown() {
        db.close()
        Dispatchers.resetMain()
    }

    private fun show(text: String, fontScale: Float = 1f) {
        runBlocking { db.shoppingDao().insertAll(listOf(ShoppingItemEntity(text = text, createdAt = 1))) }
        rule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                SpoonfileTheme { ShoppingListScreen(onBack = {}, viewModel = vm, banner = {}, share = { _, _, _, _ -> }) }
            }
        }
    }

    @Test
    fun overflowMenu_shareList_firesCallbackOnce_withUncheckedItemsOnly() {
        runBlocking {
            db.shoppingDao().insertAll(
                listOf(
                    ShoppingItemEntity(text = "2 eggs", createdAt = 1),
                    ShoppingItemEntity(text = "milk", checked = true, createdAt = 2),
                ),
            )
        }
        val shared = mutableListOf<String>()
        rule.setContent {
            SpoonfileTheme {
                ShoppingListScreen(onBack = {}, viewModel = vm, banner = {}, share = { _, text, _, _ -> shared += text })
            }
        }
        rule.onNodeWithContentDescription("More").performClick()
        rule.onNodeWithText("Share list").assertIsDisplayed().performClick()
        rule.waitForIdle()
        assertEquals(1, shared.size)
        assertTrue(shared.single().contains("- 2 eggs"))
        assertFalse(shared.single().contains("milk"))
    }

    @Test
    fun overflowMenu_shareList_disabledWhenEverythingIsChecked() {
        runBlocking { db.shoppingDao().insertAll(listOf(ShoppingItemEntity(text = "milk", checked = true, createdAt = 1))) }
        val shared = mutableListOf<String>()
        rule.setContent {
            SpoonfileTheme {
                ShoppingListScreen(onBack = {}, viewModel = vm, banner = {}, share = { _, text, _, _ -> shared += text })
            }
        }
        rule.onNodeWithContentDescription("More").performClick()
        rule.onNodeWithText("Share list").assertIsNotEnabled().performClick()
        rule.waitForIdle()
        assertTrue(shared.isEmpty())
    }

    @Test
    fun removeButton_hasContentDescriptionWithItemText() {
        show("2 eggs")
        rule.onNodeWithContentDescription("Remove 2 eggs").assertHasClickAction()
    }

    @Test
    fun removeButton_isAtLeast48dp() {
        show("2 eggs")
        rule.onNodeWithContentDescription("Remove 2 eggs").assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun fontScale2_longItem_removeButtonStillVisible() {
        val long = "2 very long ingredient description that keeps going and going well past one line of text"
        show(long, fontScale = 2f)
        rule.onNodeWithContentDescription("Remove $long").assertIsDisplayed()
    }

    @Test
    fun fontScale2_sectionHeaders_areHeadingsAndItemsStayReachable() {
        runBlocking {
            db.shoppingDao().insertAll(
                listOf(
                    ShoppingItemEntity(text = "2 onions", createdAt = 1),
                    ShoppingItemEntity(text = "milk", createdAt = 2),
                    ShoppingItemEntity(text = "batteries", createdAt = 3),
                ),
            )
        }
        val grouped = ShoppingListViewModel(
            ShoppingRepository(db.shoppingDao()),
            com.postpole.spoonfile.analytics.NoOpAnalytics,
            kotlinx.coroutines.flow.flowOf(true),
            { AisleKeywords.load(ApplicationProvider.getApplicationContext<Context>().resources) },
        )
        rule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                SpoonfileTheme { ShoppingListScreen(onBack = {}, viewModel = grouped, banner = {}, share = { _, _, _, _ -> }) }
            }
        }
        rule.waitUntil(10_000) { rule.onAllNodesWithText("Produce").fetchSemanticsNodes().isNotEmpty() }
        listOf("Produce", "Dairy and eggs", "Other").forEach { header ->
            rule.onNodeWithText(header).assertIsDisplayed()
            rule.onNode(
                androidx.compose.ui.test.hasText(header) and
                    androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.Heading),
            ).assertExists()
        }
        rule.onNodeWithContentDescription("Remove batteries").assertIsDisplayed()
    }

    @Test
    fun tappingSuggestion_addsItem_andRowIsAtLeast48dp() {
        val withSuggestions = ShoppingListViewModel(
            ShoppingRepository(db.shoppingDao()),
            com.postpole.spoonfile.analytics.NoOpAnalytics,
            kotlinx.coroutines.flow.flowOf(false),
            { com.postpole.spoonfile.domain.AisleClassifier(emptyMap()) },
            kotlinx.coroutines.flow.flowOf(listOf("2 onions, diced")),
            Dispatchers.Unconfined,
        )
        rule.setContent {
            SpoonfileTheme {
                ShoppingListScreen(onBack = {}, viewModel = withSuggestions, banner = {}, share = { _, _, _, _ -> })
            }
        }
        rule.onNodeWithText("Add an item").performTextInput("on")
        rule.waitUntil(10_000) { rule.onAllNodesWithContentDescription("Add onions to the list").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithContentDescription("Add onions to the list").assertHeightIsAtLeast(48.dp).performClick()
        rule.waitUntil(10_000) { rule.onAllNodesWithContentDescription("Remove onions").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithContentDescription("Remove onions").assertIsDisplayed()
        rule.onAllNodesWithContentDescription("Add onions to the list").assertCountEquals(0)
    }

    @Test
    fun removeThenUndo_itemReturns() {
        show("2 eggs")
        rule.onNodeWithContentDescription("Remove 2 eggs").performClick()
        // The remove runs on Room's executor, so wait for the snackbar rather than assuming it is instant.
        rule.waitUntil(10_000) { rule.onAllNodesWithText("2 eggs removed").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("2 eggs removed").assertIsDisplayed()
        rule.onNodeWithText("Undo").performClick()
        rule.waitUntil(10_000) { rule.onAllNodesWithContentDescription("Remove 2 eggs").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithContentDescription("Remove 2 eggs").assertIsDisplayed()
    }
}
