package com.postpole.spoonfile.ui.shopping

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.AnnotatedString
import org.junit.Assert.assertEquals
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
import org.junit.After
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

    // A text field inside a real Dialog window never goes idle under Robolectric (it grabs focus and the
    // compose idle check spins), so the dialog body is tested without the window.
    private fun setField(text: String) {
        rule.onNode(hasSetTextAction()).performSemanticsAction(SemanticsActions.SetText) { it(AnnotatedString(text)) }
    }

    @Test
    fun tapOnItemText_callsOnEdit_butCheckboxDoesNot() {
        var edits = 0
        var checks = 0
        val item = ShoppingItemEntity(id = 1, text = "2 onions", createdAt = 1)
        rule.setContent {
            SpoonfileTheme { ShoppingItemRow(item, onChecked = { checks++ }, onRemove = {}, onEdit = { edits++ }) }
        }
        rule.onNodeWithText("onions").performClick()
        assertEquals(1, edits)
        rule.onNode(isToggleable()).performClick()
        assertEquals(1, edits)
        assertEquals(1, checks)
    }

    @Test
    fun editBody_opensPrefilled_andSaveSendsTheNewText() {
        var saved: String? = null
        rule.setContent { SpoonfileTheme { EditItemDialogBody("2 onions", {}, { saved = it; true }) } }
        rule.onNode(hasSetTextAction()).assertTextContains("2 onions")

        setField("3 onions")
        rule.onNodeWithText("Save").performClick()

        assertEquals("3 onions", saved)
    }

    @Test
    fun editBody_emptyTextShowsErrorAndStaysOpen_cancelDismisses() {
        var dismissed = 0
        var saves = 0
        rule.setContent { SpoonfileTheme { EditItemDialogBody("2 onions", { dismissed++ }, { saves++; false }) } }

        setField("   ")
        rule.onNodeWithText("Save").performClick()
        rule.onNodeWithText("Enter some text").assertIsDisplayed()
        assertEquals(0, dismissed)

        // Typing again clears the error.
        setField("x")
        rule.onNodeWithText("Enter some text").assertDoesNotExist()

        rule.onNodeWithText("Cancel").performClick()
        assertEquals(1, dismissed)
        assertEquals(1, saves)
    }

    @Test
    fun editBody_unchangedTextJustCloses() {
        var dismissed = 0
        var saves = 0
        rule.setContent { SpoonfileTheme { EditItemDialogBody("2 onions", { dismissed++ }, { saves++; true }) } }

        rule.onNodeWithText("Save").performClick()

        assertEquals(1, dismissed)
        assertEquals(0, saves)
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
