package com.postpole.spoonfile.ui.shopping

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.postpole.spoonfile.data.AppDatabase
import com.postpole.spoonfile.data.ImageStore
import com.postpole.spoonfile.data.IngredientEntity
import com.postpole.spoonfile.data.RecipeEntity
import com.postpole.spoonfile.data.RecipeRepository
import com.postpole.spoonfile.data.ShoppingRepository
import com.postpole.spoonfile.ui.recipe.detailViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class ShoppingListViewModelTest {
    @get:Rule val tmp = TemporaryFolder()

    private lateinit var db: AppDatabase
    private lateinit var recipes: RecipeRepository
    private lateinit var shopping: ShoppingRepository
    private lateinit var vm: ShoppingListViewModel
    private lateinit var scope: CoroutineScope

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        recipes = RecipeRepository(db.recipeDao(), ImageStore(File(tmp.root, "images")), Dispatchers.Unconfined)
        shopping = ShoppingRepository(db.shoppingDao())
        vm = ShoppingListViewModel(shopping)
        scope = CoroutineScope(Dispatchers.Unconfined + Job())
    }

    @After
    fun tearDown() {
        scope.coroutineContext[Job]?.cancel()
        db.close()
        Dispatchers.resetMain()
    }

    private suspend fun addRecipe(title: String, servings: Double?, vararg lines: String): Long =
        recipes.upsertWithChildren(
            RecipeEntity(uid = title, title = title, servings = servings, createdAt = 1, updatedAt = 1),
            lines.mapIndexed { i, t -> IngredientEntity(position = i, text = t, isHeader = t.startsWith("#")) },
            emptyList(),
            emptyList(),
        )

    private fun detailVm(recipeId: Long) =
        detailViewModel(
            recipeId,
            db,
            recipes,
            PreferenceDataStoreFactory.create(scope = scope) { File(tmp.root, "d.preferences_pb") },
            scope,
        )

    private suspend fun awaitState(predicate: (ShoppingListUiState) -> Boolean): ShoppingListUiState =
        withContext(Dispatchers.Default) { withTimeout(10_000) { vm.state.first(predicate) } }

    /** The state is `WhileSubscribed`, so keep a collector alive while the test acts. */
    private fun keepCollecting(): Job = scope.launch { vm.state.collect { } }

    private fun ShoppingListUiState.texts() = groups.map { g -> (g.title ?: "Other") to g.items.map { it.text } }

    @Test
    fun groupsFollowTheOrderRecipesWereAdded_andOtherIsLast() = runTest {
        val soup = addRecipe("Soup", 2.0, "1 onion")
        val bread = addRecipe("Bread", 4.0, "500 g flour")
        // Added by hand first, then Bread, then Soup: Other still comes last and Bread precedes Soup.
        shopping.addByHand("milk")
        shopping.addRecipeLines(bread, listOf("500 g flour", "1 tsp salt"))
        shopping.addRecipeLines(soup, listOf("1 onion"))
        shopping.addByHand("batteries")

        val job = keepCollecting()
        val state = awaitState { it.groups.size == 3 }
        assertEquals(
            listOf(
                "Bread" to listOf("500 g flour", "1 tsp salt"),
                "Soup" to listOf("1 onion"),
                "Other" to listOf("milk", "batteries"),
            ),
            state.texts(),
        )
        assertNull(state.groups.last().recipeId)
        job.cancel()
    }

    @Test
    fun addingTheSameRecipeAgainKeepsOneGroup() = runTest {
        val soup = addRecipe("Soup", 2.0, "1 onion")
        val bread = addRecipe("Bread", 4.0, "1 loaf")
        shopping.addRecipeLines(soup, listOf("1 onion"))
        shopping.addRecipeLines(bread, listOf("1 loaf"))
        shopping.addRecipeLines(soup, listOf("2 carrots"))

        val job = keepCollecting()
        val state = awaitState { it.groups.size == 2 && it.groups.first().items.size == 2 }
        assertEquals(listOf("Soup" to listOf("1 onion", "2 carrots"), "Bread" to listOf("1 loaf")), state.texts())
        job.cancel()
    }

    @Test
    fun itemsAddedByHandGoToOther_andBlankTextIsIgnored() = runTest {
        val job = keepCollecting()
        vm.addItem("  eggs  ")
        vm.addItem("   ")
        val state = awaitState { it.groups.isNotEmpty() }
        assertEquals(listOf("Other" to listOf("eggs")), state.texts())
        assertNull(state.groups.single().recipeId)
        job.cancel()
    }

    @Test
    fun checkingKeepsTheItemInPlace_andClearCheckedRemovesOnlyChecked() = runTest {
        val soup = addRecipe("Soup", 2.0, "1 onion")
        shopping.addRecipeLines(soup, listOf("1 onion", "2 carrots", "3 potatoes"))
        val job = keepCollecting()
        val items = awaitState { it.groups.isNotEmpty() }.groups.single().items

        vm.setChecked(items[0].id, true)
        val checked = awaitState { it.hasChecked }
        // Struck through in place: the order does not change when something is checked.
        assertEquals(listOf("1 onion", "2 carrots", "3 potatoes"), checked.groups.single().items.map { it.text })
        assertEquals(listOf(true, false, false), checked.groups.single().items.map { it.checked })

        vm.setChecked(items[0].id, false)
        assertFalse(awaitState { !it.hasChecked }.hasChecked)

        vm.setChecked(items[1].id, true)
        awaitState { it.hasChecked }
        vm.clearChecked()
        val cleared = awaitState { !it.hasChecked && it.groups.single().items.size == 2 }
        assertEquals(listOf("1 onion", "3 potatoes"), cleared.groups.single().items.map { it.text })
        job.cancel()
    }

    @Test
    fun clearingTheLastItemsEmptiesTheList() = runTest {
        shopping.addByHand("salt")
        val job = keepCollecting()
        val id = awaitState { it.groups.isNotEmpty() }.groups.single().items.single().id
        vm.setChecked(id, true)
        awaitState { it.hasChecked }
        vm.clearChecked()
        assertTrue(awaitState { it.isEmpty }.isEmpty)
        job.cancel()
    }

    @Test
    fun addingFromARecipeUsesQuantitiesScaledToTheServingsShown() = runTest {
        val id = addRecipe("Pancakes", 2.0, "#Batter", "1 kg flour", "1/2 tsp salt", "2 eggs", "butter")
        val detail = detailVm(id)
        val detailJob = scope.launch { detail.state.collect { } }
        withContext(Dispatchers.Default) { withTimeout(10_000) { detail.state.first { it.details != null } } }

        detail.stepServings(2) // 2 -> 4 servings: everything doubles
        val ingredients = detail.state.value.details!!.ingredients
        val everything = ingredients.map { it.id }.toSet() // includes the "Batter" heading id
        var added = -1
        detail.addToShopping(everything) { added = it.added }
        val job = keepCollecting()
        val state = awaitState { it.groups.isNotEmpty() }

        // The heading is never added; quantities are scaled.
        assertEquals(4, withContext(Dispatchers.Default) { withTimeout(10_000) { while (added < 0) kotlinx.coroutines.yield(); added } })
        assertEquals(listOf("Pancakes" to listOf("2 kg flour", "1 tsp salt", "4 eggs", "butter")), state.texts())
        job.cancel()
        detailJob.cancel()
    }

    @Test
    fun onlySelectedIngredientsAreAdded() = runTest {
        val id = addRecipe("Salad", 1.0, "2 tomatoes", "1 cucumber")
        val detail = detailVm(id)
        val detailJob = scope.launch { detail.state.collect { } }
        withContext(Dispatchers.Default) { withTimeout(10_000) { detail.state.first { it.details != null } } }
        val cucumber = detail.state.value.details!!.ingredients.single { it.text == "1 cucumber" }

        detail.addToShopping(setOf(cucumber.id)) { }
        val job = keepCollecting()
        assertEquals(listOf("Salad" to listOf("1 cucumber")), awaitState { it.groups.isNotEmpty() }.texts())
        job.cancel()
        detailJob.cancel()
    }

    @Test
    fun deletingARecipeMovesItsItemsToOther() = runTest {
        val id = addRecipe("Soup", 2.0, "1 onion")
        shopping.addRecipeLines(id, listOf("1 onion"))
        recipes.delete(id)
        val job = keepCollecting()
        val state = awaitState { it.groups.isNotEmpty() }
        assertEquals(listOf("Other" to listOf("1 onion")), state.texts())
        job.cancel()
    }

    private class RecordingAnalytics : com.postpole.spoonfile.analytics.Analytics {
        val events = java.util.concurrent.CopyOnWriteArrayList<Pair<String, Map<String, Any>>>()
        override fun logEvent(name: String, params: Map<String, Any>) { events.add(name to params) }
        override fun setUserProperty(name: String, value: String?) = Unit
        override fun logScreenView(screenName: String) = Unit
        override fun recordNonFatal(throwable: Throwable) = Unit
    }

    private suspend fun allRows() = db.shoppingDao().getAll()

    /** Room runs on its own executor, so the pending undo is set asynchronously: wait for it. */
    private suspend fun awaitPending(vm: ShoppingListViewModel = this.vm, predicate: (PendingUndo) -> Boolean = { true }) =
        withContext(Dispatchers.Default) { withTimeout(10_000) { vm.pendingUndo.first { it != null && predicate(it) }!! } }

    @Test
    fun removeItem_deletesRowAndSetsPendingUndo() = runTest {
        shopping.addByHand("eggs")
        shopping.addByHand("milk")
        val job = keepCollecting()
        val eggs = awaitState { it.groups.isNotEmpty() }.groups.single().items.first { it.text == "eggs" }
        vm.removeItem(eggs.id)
        val state = awaitState { it.groups.single().items.size == 1 }
        assertEquals(listOf("milk"), state.groups.single().items.map { it.text })
        val pending = awaitPending()
        assertEquals(UndoKind.REMOVE, pending.kind)
        assertEquals(listOf(eggs), pending.items)
        job.cancel()
    }

    @Test
    fun undoAfterRemove_restoresSameIdPositionAndGroup() = runTest {
        val soup = addRecipe("Soup", 2.0, "1 onion")
        shopping.addRecipeLines(soup, listOf("1 onion", "2 carrots", "3 potatoes"))
        val job = keepCollecting()
        val items = awaitState { it.groups.isNotEmpty() }.groups.single().items
        vm.setChecked(items[1].id, true)
        awaitState { it.hasChecked }
        val before = allRows()
        vm.removeItem(items[1].id)
        awaitState { it.groups.single().items.size == 2 }
        awaitPending()
        vm.undo()
        val state = awaitState { it.groups.single().items.size == 3 }
        assertEquals(listOf("Soup"), state.groups.map { it.title })
        assertEquals(before, allRows())
        assertNull(vm.pendingUndo.value)
        job.cancel()
    }

    @Test
    fun clearChecked_returnsRowsAndUndoRestoresAll() = runTest {
        shopping.addRecipeLines(addRecipe("Soup", 2.0, "a"), listOf("a", "b", "c"))
        shopping.addByHand("d")
        shopping.addByHand("e")
        val job = keepCollecting()
        val items = awaitState { it.groups.sumOf { g -> g.items.size } == 5 }.groups.flatMap { it.items }
        listOf("a", "c", "d").forEach { t -> vm.setChecked(items.first { it.text == t }.id, true) }
        awaitState { it.groups.sumOf { g -> g.items.count { i -> i.checked } } == 3 }
        val before = allRows()
        vm.clearChecked()
        awaitState { it.groups.sumOf { g -> g.items.size } == 2 }
        val pending = awaitPending()
        assertEquals(UndoKind.CLEAR_CHECKED, pending.kind)
        assertEquals(3, pending.items.size)
        vm.undo()
        awaitState { it.groups.sumOf { g -> g.items.size } == 5 }
        assertEquals(before, allRows())
        job.cancel()
    }

    @Test
    fun clearChecked_nothingChecked_noUndoNoEvent() = runTest {
        val analytics = RecordingAnalytics()
        val vm2 = ShoppingListViewModel(shopping, analytics)
        shopping.addByHand("eggs")
        vm2.clearChecked()
        // Nothing to observe when nothing happens, so give the launched work a moment to run.
        withContext(Dispatchers.Default) { kotlinx.coroutines.delay(300) }
        assertNull(vm2.pendingUndo.value)
        assertTrue(analytics.events.isEmpty())
        assertEquals(1, allRows().size)
    }

    @Test
    fun undo_twice_isNoOp() = runTest {
        shopping.addByHand("eggs")
        val id = allRows().single().id
        vm.removeItem(id)
        awaitPending()
        vm.undo()
        vm.undo()
        withContext(Dispatchers.Default) { withTimeout(10_000) { while (allRows().isEmpty()) kotlinx.coroutines.yield() } }
        assertEquals(1, allRows().size)
        assertNull(vm.pendingUndo.value)
    }

    @Test
    fun newRemove_replacesPendingUndo() = runTest {
        shopping.addByHand("A")
        shopping.addByHand("B")
        val (a, b) = allRows()
        vm.removeItem(a.id)
        awaitPending { it.items.single().id == a.id }
        vm.removeItem(b.id)
        awaitPending { it.items.single().id == b.id }
        vm.undo()
        withContext(Dispatchers.Default) { withTimeout(10_000) { while (allRows().isEmpty()) kotlinx.coroutines.yield() } }
        assertEquals(listOf("B"), allRows().map { it.text })
    }

    @Test
    fun undoAfterRecipeDeleted_movesRowToOther() = runTest {
        val soup = addRecipe("Soup", 2.0, "1 onion")
        shopping.addRecipeLines(soup, listOf("1 onion"))
        val job = keepCollecting()
        val row = awaitState { it.groups.isNotEmpty() }.groups.single().items.single()
        vm.removeItem(row.id)
        awaitPending()
        awaitState { it.isEmpty }
        recipes.delete(soup)
        vm.undo()
        val state = awaitState { it.groups.isNotEmpty() }
        assertEquals(listOf("Other" to listOf("1 onion")), state.texts())
        assertNull(allRows().single().recipeId)
        job.cancel()
    }

    @Test
    fun clearChecked_200Rows_restoresAllInOrder() = runTest {
        repeat(200) { shopping.addByHand("item $it") }
        allRows().forEach { shopping.setChecked(it.id, true) }
        val before = allRows()
        vm.clearChecked()
        assertEquals(200, awaitPending().items.size)
        vm.undo()
        withContext(Dispatchers.Default) { withTimeout(10_000) { while (allRows().size < 200) kotlinx.coroutines.yield() } }
        assertEquals(before, allRows())
    }

    @Test
    fun analytics_removeAndUndo_logsSourceAndCount() = runTest {
        val analytics = RecordingAnalytics()
        val vm2 = ShoppingListViewModel(shopping, analytics)
        shopping.addByHand("eggs")
        vm2.removeItem(allRows().single().id)
        awaitPending(vm2)
        vm2.undo()
        withContext(Dispatchers.Default) { withTimeout(10_000) { while (analytics.events.toList().size < 2) kotlinx.coroutines.yield() } }
        val expected = mapOf<String, Any>("source" to "row", "item_count" to 1)
        assertEquals(
            listOf("shopping_items_removed" to expected, "shopping_remove_undone" to expected),
            analytics.events.toList(),
        )
    }

    @Test
    fun shareTextListsGroupsAndCheckState() {
        val groups = listOf(
            ShoppingGroup(1, "Soup", listOf(item(1, "1 onion", checked = true), item(2, "2 carrots"))),
            ShoppingGroup(null, null, listOf(item(3, "milk"))),
        )
        assertEquals("Soup\n☑ 1 onion\n☐ 2 carrots\n\nOther\n☐ milk", shareText(groups, "Other"))
    }

    private fun suggestVm(analytics: com.postpole.spoonfile.analytics.Analytics = com.postpole.spoonfile.analytics.NoOpAnalytics) =
        ShoppingListViewModel(
            shopping,
            analytics,
            kotlinx.coroutines.flow.flowOf(false),
            { com.postpole.spoonfile.domain.AisleClassifier(emptyMap()) },
            recipes.observeIngredientTexts(),
            Dispatchers.Unconfined,
        )

    private suspend fun ShoppingListViewModel.awaitSuggestions(p: (List<String>) -> Boolean) =
        withContext(Dispatchers.Default) { withTimeout(10_000) { suggestions.first(p) } }

    @Test
    fun suggestions_followText_andExcludeListItems() = runTest {
        addRecipe("Soup", 2.0, "2 onions, diced", "1 cup oats", "#For the broth")
        val vm2 = suggestVm()
        val job = scope.launch { vm2.suggestions.collect { } }

        assertTrue(vm2.suggestions.value.isEmpty())
        vm2.onQueryChange("on")
        assertEquals(listOf("onions"), vm2.awaitSuggestions { it.isNotEmpty() })

        vm2.onQueryChange("o")
        assertEquals(listOf("oats", "onions"), vm2.awaitSuggestions { it.size == 2 })

        shopping.addByHand("3 onions")
        assertEquals(listOf("oats"), vm2.awaitSuggestions { it.size == 1 })

        vm2.onQueryChange("")
        assertTrue(vm2.awaitSuggestions { it.isEmpty() }.isEmpty())
        job.cancel()
    }

    @Test
    fun suggestions_removedItemIsSuggestedAgain() = runTest {
        val vm2 = suggestVm()
        val job = scope.launch { vm2.suggestions.collect { } }
        shopping.addByHand("dish soap")
        vm2.removeItem(allRows().single().id)
        vm2.onQueryChange("dish")
        assertEquals(listOf("dish soap"), vm2.awaitSuggestions { it.isNotEmpty() })
        job.cancel()
    }

    @Test
    fun addSuggestion_addsItem_clearsQuery_andLogsEventWithoutParams() = runTest {
        val analytics = RecordingAnalytics()
        addRecipe("Soup", 2.0, "2 onions")
        val vm2 = suggestVm(analytics)
        val job = scope.launch { vm2.suggestions.collect { } }
        vm2.onQueryChange("on")
        vm2.awaitSuggestions { it.isNotEmpty() }
        vm2.addSuggestion("onions")
        withContext(Dispatchers.Default) { withTimeout(10_000) { while (allRows().isEmpty()) kotlinx.coroutines.delay(20) } }
        assertEquals(listOf("onions"), allRows().map { it.text })
        assertTrue(vm2.awaitSuggestions { it.isEmpty() }.isEmpty())
        val tap = analytics.events.single { it.first == "shopping_suggestion_tap" }
        assertTrue(tap.second.isEmpty())
        job.cancel()
    }

    private fun aisleVm(grouping: kotlinx.coroutines.flow.Flow<Boolean>) = ShoppingListViewModel(
        shopping,
        com.postpole.spoonfile.analytics.NoOpAnalytics,
        grouping,
        { AisleKeywords.load(ApplicationProvider.getApplicationContext<Context>().resources) },
    )

    private suspend fun ShoppingListViewModel.awaitState(p: (ShoppingListUiState) -> Boolean) =
        withContext(Dispatchers.Default) { withTimeout(10_000) { state.first(p) } }

    @Test
    fun grouping_on_groupsBySectionWithOtherLast_andOffRestoresOrderWithoutRewritingPositions() = runTest {
        shopping.addByHand("batteries")
        shopping.addByHand("2 onions")
        shopping.addByHand("milk")
        shopping.addByHand("chicken thighs")
        val positionsBefore = allRows().map { it.id to it.position }
        val grouping = kotlinx.coroutines.flow.MutableStateFlow(true)
        val vm2 = aisleVm(grouping)
        val job = scope.launch { vm2.state.collect { } }

        val on = vm2.awaitState { it.groups.size == 4 }
        assertEquals(
            listOf(
                com.postpole.spoonfile.domain.Aisle.PRODUCE to listOf("2 onions"),
                com.postpole.spoonfile.domain.Aisle.DAIRY to listOf("milk"),
                com.postpole.spoonfile.domain.Aisle.MEAT_FISH to listOf("chicken thighs"),
                com.postpole.spoonfile.domain.Aisle.OTHER to listOf("batteries"),
            ),
            on.groups.map { it.aisle to it.items.map { i -> i.text } },
        )

        grouping.value = false
        val off = vm2.awaitState { it.groups.size == 1 && it.groups[0].aisle == null }
        assertEquals(listOf("batteries", "2 onions", "milk", "chicken thighs"), off.groups[0].items.map { it.text })
        assertEquals(positionsBefore, allRows().map { it.id to it.position })
        job.cancel()
    }

    @Test
    fun grouping_checkedItemsStayAndUndoRestores() = runTest {
        shopping.addByHand("milk")
        shopping.addByHand("butter")
        val grouping = kotlinx.coroutines.flow.MutableStateFlow(true)
        val vm2 = aisleVm(grouping)
        val job = scope.launch { vm2.state.collect { } }
        val id = vm2.awaitState { it.groups.sumOf { g -> g.items.size } == 2 }.groups.single().items.first().id

        vm2.setChecked(id, true)
        val checked = vm2.awaitState { it.hasChecked }
        assertEquals(1, checked.groups.size)
        assertEquals(2, checked.groups[0].items.size)

        vm2.removeItem(id)
        vm2.awaitState { it.groups.sumOf { g -> g.items.size } == 1 }
        vm2.undo()
        vm2.awaitState { it.groups.sumOf { g -> g.items.size } == 2 }
        job.cancel()
    }

    @Test
    fun shareText_usesSectionLabelsWhenGrouped() {
        val groups = listOf(
            ShoppingGroup(null, null, listOf(item(1, "milk")), com.postpole.spoonfile.domain.Aisle.DAIRY),
            ShoppingGroup(null, null, listOf(item(2, "batteries")), com.postpole.spoonfile.domain.Aisle.OTHER),
        )
        assertEquals(
            "Dairy\n☐ milk\n\nOther\n☐ batteries",
            shareText(groups, "Other") { if (it == com.postpole.spoonfile.domain.Aisle.DAIRY) "Dairy" else "Other" },
        )
    }

    private fun item(id: Long, text: String, checked: Boolean = false) =
        com.postpole.spoonfile.data.ShoppingItemEntity(id = id, text = text, checked = checked, createdAt = 1)
}
