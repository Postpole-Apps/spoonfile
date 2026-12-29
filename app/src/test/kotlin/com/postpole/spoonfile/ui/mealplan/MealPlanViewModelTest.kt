package com.postpole.spoonfile.ui.mealplan

import android.app.Activity
import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.postpole.spoonfile.analytics.Analytics
import com.postpole.spoonfile.analytics.AnalyticsEvents
import com.postpole.spoonfile.billing.BillingGateway
import com.postpole.spoonfile.billing.BillingProduct
import com.postpole.spoonfile.billing.BillingRepository
import com.postpole.spoonfile.billing.OwnedPurchase
import com.postpole.spoonfile.billing.ProductResult
import com.postpole.spoonfile.billing.PurchaseUpdate
import com.postpole.spoonfile.data.AppDatabase
import com.postpole.spoonfile.data.IngredientEntity
import com.postpole.spoonfile.data.ImageStore
import com.postpole.spoonfile.data.MealPlanRepository
import com.postpole.spoonfile.data.RecipeEntity
import com.postpole.spoonfile.data.RecipeRepository
import com.postpole.spoonfile.data.ShoppingDao
import com.postpole.spoonfile.data.ShoppingItemEntity
import com.postpole.spoonfile.data.ShoppingRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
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
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate
import java.util.concurrent.CopyOnWriteArrayList

private class IdleBillingGateway : BillingGateway {
    override val updates: Flow<PurchaseUpdate> = emptyFlow()
    override val disconnects: Flow<Unit> = emptyFlow()
    override suspend fun connect() = true
    override suspend fun queryProduct(product: BillingProduct): ProductResult = ProductResult.Unavailable
    override suspend fun queryPurchases(): List<OwnedPurchase>? = emptyList()
    override fun launchPurchase(activity: Activity, product: BillingProduct) = true
    override suspend fun acknowledge(token: String) = true
}

private class RecordingAnalytics : Analytics {
    // Appended from Room/Unconfined threads and read from the test thread.
    val events = CopyOnWriteArrayList<Pair<String, Map<String, Any>>>()
    override fun logEvent(name: String, params: Map<String, Any>) {
        events += name to params
    }
    override fun setUserProperty(name: String, value: String?) = Unit
    override fun logScreenView(screenName: String) = Unit
    override fun recordNonFatal(throwable: Throwable) = Unit
}

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class MealPlanViewModelTest {
    @get:Rule val tmp = TemporaryFolder()

    private lateinit var db: AppDatabase
    private lateinit var scope: CoroutineScope
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var recipes: RecipeRepository
    private lateinit var analytics: RecordingAnalytics
    private lateinit var vm: MealPlanViewModel
    private var recipeId = 0L

    private val monday = LocalDate.of(2026, 11, 23)

    @Before
    fun setUp() = kotlinx.coroutines.runBlocking {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        scope = CoroutineScope(Dispatchers.Unconfined + Job())
        dataStore = PreferenceDataStoreFactory.create(scope = scope) { File(tmp.root, "t.preferences_pb") }
        recipes = RecipeRepository(db.recipeDao(), ImageStore(File(tmp.root, "images")), Dispatchers.Unconfined)
        analytics = RecordingAnalytics()
        recipeId = recipes.upsertWithChildren(
            RecipeEntity(uid = "u1", title = "Soup", createdAt = 1, updatedAt = 1),
            listOf(IngredientEntity(position = 0, text = "2 tomatoes")),
            emptyList(),
            emptyList(),
        )
    }

    @After
    fun tearDown() {
        scope.coroutineContext[Job]?.cancel()
        db.close()
        Dispatchers.resetMain()
    }

    private fun newVm(): MealPlanViewModel {
        val billing = BillingRepository(IdleBillingGateway(), dataStore, scope, log = {})
        val shopping = ShoppingRepository(db.shoppingDao())
        val plan = MealPlanRepository(db, db.mealPlanDao(), db.recipeDao(), shopping)
        return MealPlanViewModel(plan, recipes, billing, analytics).also {
            it.today = { monday.plusDays(2) } // a Wednesday
            it.firstDayOfWeek = DayOfWeek.MONDAY
            it.thisWeek()
        }.also { vm = it }
    }

    private suspend fun makePro() = dataStore.edit { it[booleanPreferencesKey("is_pro")] = true }

    private suspend fun awaitState(predicate: (MealPlanUiState) -> Boolean): MealPlanUiState =
        withContext(Dispatchers.Default) { withTimeout(10_000) { vm.state.first(predicate) } }

    /** Analytics are logged asynchronously; poll a snapshot (bounded, 10 s) until [predicate] holds. */
    private suspend fun awaitEvents(predicate: (List<Pair<String, Map<String, Any>>>) -> Boolean) {
        withContext(Dispatchers.Default) {
            withTimeout(10_000) {
                while (!predicate(analytics.events.toList())) kotlinx.coroutines.delay(10)
            }
        }
    }

    private fun List<Pair<String, Map<String, Any>>>.countOf(name: String) = count { it.first == name }

    @Test
    fun freeUser_cannotWriteAnything() = runTest {
        newVm()
        awaitState { it.entitlementKnown }
        assertFalse(vm.state.value.isPro)

        vm.openPicker(monday)
        vm.addRecipe(monday, recipeId)
        vm.remove(1)
        vm.addEntryToShopping(recipeId)

        assertEquals(0, db.mealPlanDao().getAll().size)
        assertEquals(0, db.shoppingDao().getAll().size)
        assertEquals(null, vm.state.value.pickerDate)
        assertEquals(MealPlanEvent.OpenPro, vm.events.first())
        assertTrue(analytics.events.none { it.first == AnalyticsEvents.MEAL_PLAN_ADD || it.first == AnalyticsEvents.MEAL_PLAN_VIEW })
    }

    @Test
    fun freeUser_isNotRedirected_seesNoPlan_andNothingIsWritten() = runTest {
        // A row that exists (for example from a restored backup) is not shown to a free user.
        db.mealPlanDao().insert(com.postpole.spoonfile.data.MealPlanEntryEntity(date = "2026-11-25", recipeId = recipeId, createdAt = 1))
        val shoppingBefore = db.shoppingDao().getAll().size
        newVm()
        val state = awaitState { it.entitlementKnown }
        assertFalse(state.isPro)
        assertTrue(state.days.all { it.entries.isEmpty() })
        // The example week is shown instead of a redirect: no event, no writes, no plan analytics.
        assertNull(withContext(Dispatchers.Default) { kotlinx.coroutines.withTimeoutOrNull(300) { vm.events.first() } })
        assertEquals(1, db.mealPlanDao().getAll().size)
        assertEquals(shoppingBefore, db.shoppingDao().getAll().size)
        assertTrue(analytics.events.isEmpty())
    }

    @Test
    fun proUser_plansAWeekAndTodayIsMarked() = runTest {
        makePro()
        newVm()
        awaitState { it.isPro }

        vm.addRecipe(monday.plusDays(2), recipeId)
        vm.addRecipe(monday.plusDays(2), recipeId)
        val state = awaitState { s -> s.days.sumOf { it.entries.size } == 2 }
        // The view event (after a database read) and both add events are logged asynchronously;
        // wait for them instead of racing them.
        awaitEvents { it.countOf(AnalyticsEvents.MEAL_PLAN_VIEW) >= 1 && it.countOf(AnalyticsEvents.MEAL_PLAN_ADD) >= 2 }

        assertEquals(7, state.days.size)
        assertEquals(monday, state.weekStart)
        assertEquals(listOf(monday.plusDays(2)), state.days.filter { it.isToday }.map { it.date })
        assertEquals(2, state.days[2].entries.size)
        assertEquals(1, analytics.events.count { it.first == AnalyticsEvents.MEAL_PLAN_VIEW })
        assertEquals(2, analytics.events.count { it.first == AnalyticsEvents.MEAL_PLAN_ADD })
        assertTrue(analytics.events.all { (_, params) -> params.keys.all { it == "item_count" } })
    }

    @Test
    fun proUser_picksARecipeForTheOpenDay_andNavigatesWeeks() = runTest {
        makePro()
        newVm()
        awaitState { it.isPro }

        vm.openPicker(monday)
        awaitState { it.pickerDate == monday && it.pickerRecipes.size == 1 }
        vm.setPickerQuery("tomato") // matches ingredient text
        awaitState { it.pickerRecipes.size == 1 }
        vm.setPickerQuery("zzz")
        awaitState { it.pickerRecipes.isEmpty() }
        vm.setPickerQuery("")
        awaitState { it.pickerRecipes.size == 1 }
        vm.addRecipe(recipeId)
        awaitState { it.pickerDate == null && it.days[0].entries.size == 1 }

        vm.nextWeek()
        val next = awaitState { it.weekStart == monday.plusWeeks(1) }
        assertTrue(next.days.all { it.entries.isEmpty() })
        vm.previousWeek()
        assertEquals(1, awaitState { it.weekStart == monday && it.days[0].entries.size == 1 }.days[0].entries.size)
    }

    @Test
    fun proUser_addsADayToTheShoppingList_andEmptyDayIsANoOp() = runTest {
        makePro()
        newVm()
        awaitState { it.isPro }
        vm.addRecipe(monday, recipeId)
        val state = awaitState { it.days[0].entries.size == 1 }

        vm.addDayToShopping(state.days[1]) // empty day: nothing happens
        assertEquals(0, db.shoppingDao().getAll().size)

        vm.addDayToShopping(state.days[0])
        assertEquals(MealPlanEvent.AddedToShopping(1, 0), vm.events.first())
        assertEquals(listOf("2 tomatoes"), db.shoppingDao().getAll().map { it.text })
        assertEquals(1, analytics.events.count { it.first == AnalyticsEvents.MEAL_PLAN_SHOP })
    }

    private suspend fun proWithPlan(vararg dayRecipes: Pair<Int, Long>): MealPlanUiState {
        makePro()
        dayRecipes.forEach { (d, id) -> planEntry(monday.plusDays(d.toLong()), id) }
        newVm()
        return awaitState { s -> s.isPro && s.days.sumOf { it.entries.size } == dayRecipes.size }
    }

    @Test
    fun addWeekToShopping_oneRecipePerDay() = runTest {
        val other = recipes.upsertWithChildren(
            RecipeEntity(uid = "u2", title = "Stew", createdAt = 1, updatedAt = 1),
            listOf(IngredientEntity(position = 0, text = "1 onion")), emptyList(), emptyList(),
        )
        proWithPlan(1 to other, 0 to recipeId)

        vm.addWeekToShopping()

        assertEquals(MealPlanEvent.AddedToShopping(2, 0), vm.events.first())
        assertEquals(listOf("2 tomatoes", "1 onion"), db.shoppingDao().getAll().map { it.text })
        awaitEvents { it.countOf(AnalyticsEvents.MEAL_PLAN_SHOP) >= 1 }
        val shop = analytics.events.filter { it.first == AnalyticsEvents.MEAL_PLAN_SHOP }
        assertEquals(1, shop.size)
        assertEquals(2, shop.single().second["item_count"])
    }

    @Test
    fun addWeekToShopping_overlappingIngredients_areMerged() = runTest {
        val other = recipes.upsertWithChildren(
            RecipeEntity(uid = "u2", title = "Stew", createdAt = 1, updatedAt = 1),
            listOf(
                IngredientEntity(position = 0, text = "1 tomato"),
                IngredientEntity(position = 1, text = "1 cup flour"),
                IngredientEntity(position = 2, text = "salt to taste"),
            ),
            emptyList(), emptyList(),
        )
        val third = recipes.upsertWithChildren(
            RecipeEntity(uid = "u3", title = "Bread", createdAt = 1, updatedAt = 1),
            listOf(
                IngredientEntity(position = 0, text = "200 g flour"),
                IngredientEntity(position = 1, text = "Salt to taste"),
            ),
            emptyList(), emptyList(),
        )
        proWithPlan(0 to recipeId, 1 to other, 2 to third)

        vm.addWeekToShopping()

        assertEquals(MealPlanEvent.AddedToShopping(4, 0), vm.events.first())
        assertEquals(
            listOf("3 tomatoes", "1 cup flour", "salt to taste", "200 g flour"),
            db.shoppingDao().getAll().map { it.text },
        )
    }

    @Test
    fun addWeekToShopping_sameRecipeOnTwoDays_addsIngredientsOnce() = runTest {
        proWithPlan(0 to recipeId, 4 to recipeId)

        vm.addWeekToShopping()

        assertEquals(MealPlanEvent.AddedToShopping(1, 1), vm.events.first())
        assertEquals(listOf("2 tomatoes"), db.shoppingDao().getAll().map { it.text })
    }

    @Test
    fun addWeekToShopping_allAlreadyOnTheList_reportsSkippedNotEmpty() = runTest {
        proWithPlan(0 to recipeId)
        vm.addWeekToShopping()
        assertEquals(MealPlanEvent.AddedToShopping(1, 0), vm.events.first())

        vm.addWeekToShopping()

        val event = vm.events.first()
        assertEquals(MealPlanEvent.AddedToShopping(0, 1), event)
        assertNotEquals(MealPlanEvent.AddedToShopping(0, 0), event)
        assertEquals(1, db.shoppingDao().getAll().size)
        awaitEvents { it.countOf(AnalyticsEvents.MEAL_PLAN_SHOP) >= 2 }
        val counts = analytics.events.filter { it.first == AnalyticsEvents.MEAL_PLAN_SHOP }.map { it.second["item_count"] }
        assertEquals(listOf<Any?>(1, 0), counts)
    }

    @Test
    fun addWeekToShopping_emptyWeek_writesNothing() = runTest {
        proWithPlan()

        vm.addWeekToShopping()

        assertEquals(MealPlanEvent.AddedToShopping(0, 0), vm.events.first())
        assertEquals(0, db.shoppingDao().getAll().size)
        assertTrue(analytics.events.none { it.first == AnalyticsEvents.MEAL_PLAN_SHOP })
    }

    @Test
    fun addWeekToShopping_onlyHeaderLines_writesNothing() = runTest {
        val headers = recipes.upsertWithChildren(
            RecipeEntity(uid = "u4", title = "Sections", createdAt = 1, updatedAt = 1),
            listOf(IngredientEntity(position = 0, text = "For the sauce", isHeader = true)), emptyList(), emptyList(),
        )
        proWithPlan(0 to headers, 2 to headers)

        vm.addWeekToShopping()

        assertEquals(MealPlanEvent.AddedToShopping(0, 0), vm.events.first())
        assertEquals(0, db.shoppingDao().getAll().size)
    }

    @Test
    fun addWeekToShopping_requiresPro() = runTest {
        planEntry(monday, recipeId)
        newVm()
        awaitState { it.entitlementKnown }

        vm.addWeekToShopping()

        assertEquals(MealPlanEvent.OpenPro, vm.events.first())
        assertEquals(0, db.shoppingDao().getAll().size)
        assertTrue(analytics.events.none { it.first == AnalyticsEvents.MEAL_PLAN_SHOP })
    }

    private suspend fun planEntry(date: LocalDate, id: Long) =
        db.mealPlanDao().insert(com.postpole.spoonfile.data.MealPlanEntryEntity(date = date.toString(), recipeId = id, createdAt = 1))

    private suspend fun awaitEventNamed(name: String) {
        withContext(Dispatchers.Default) {
            withTimeout(10_000) { while (analytics.events.none { it.first == name }) kotlinx.coroutines.yield() }
        }
    }

    @Test
    fun removeRow_deletesAndSendsRemovedEventWithEntryAndTitle() = runTest {
        makePro()
        planEntry(monday, recipeId)
        newVm()
        val row = awaitState { it.isPro && it.days[0].entries.size == 1 }.days[0].entries[0]

        vm.remove(row)

        assertEquals(PendingUndo(row.entry, "Soup"), vm.pendingUndo.first { it != null })
        assertEquals(0, db.mealPlanDao().getAll().size)
    }

    @Test
    fun undoRemove_putsEntryBack_inSamePosition() = runTest {
        makePro()
        planEntry(monday, recipeId)
        val id = planEntry(monday, recipeId)
        planEntry(monday, recipeId)
        newVm()
        val rows = awaitState { it.isPro && it.days[0].entries.size == 3 }.days[0].entries
        val target = rows[1]

        vm.remove(target)
        awaitState { it.days[0].entries.size == 2 }
        vm.pendingUndo.first { it != null }
        vm.undoRemove()
        assertNull(vm.pendingUndo.value)
        vm.undoRemove() // a second undo is a no-op

        val back = awaitState { it.days[0].entries.size == 3 }.days[0].entries
        assertEquals(rows.map { it.entry }, back.map { it.entry })
        assertEquals(id, back[1].entry.id)
    }

    @Test
    fun secondRemoval_replacesPendingUndo_andClearUndoDropsIt() = runTest {
        makePro()
        planEntry(monday, recipeId)
        planEntry(monday.plusDays(1), recipeId)
        newVm()
        val state = awaitState { it.isPro && it.days[0].entries.size == 1 && it.days[1].entries.size == 1 }
        val first = state.days[0].entries[0]
        val second = state.days[1].entries[0]

        vm.remove(first)
        assertEquals(first.entry, vm.pendingUndo.first { it != null }!!.entry)
        vm.remove(second)
        assertEquals(second.entry, vm.pendingUndo.first { it?.entry == second.entry }!!.entry)

        vm.clearUndo()
        assertNull(vm.pendingUndo.value)
    }

    @Test
    fun undoRemove_afterRecipeDeleted_doesNothing() = runTest {
        makePro()
        planEntry(monday, recipeId)
        newVm()
        val row = awaitState { it.isPro && it.days[0].entries.size == 1 }.days[0].entries[0]
        vm.remove(row)
        vm.pendingUndo.first { it != null }
        db.recipeDao().delete(recipeId)

        vm.undoRemove()

        assertEquals(0, db.mealPlanDao().getAll().size)
        assertTrue(analytics.events.none { it.first == AnalyticsEvents.MEAL_PLAN_REMOVE_UNDO })
    }

    @Test
    fun move_toOtherDay_sendsMoved_andEntryShowsOnThatDay() = runTest {
        makePro()
        val id = planEntry(monday, recipeId)
        newVm()
        awaitState { it.isPro && it.days[0].entries.size == 1 }

        vm.move(id, monday.plusDays(4))

        assertEquals(MealPlanEvent.Moved(monday.plusDays(4)), vm.events.first())
        val state = awaitState { it.days[4].entries.size == 1 }
        assertEquals(0, state.days[0].entries.size)
    }

    @Test
    fun move_toDayWithSameRecipe_sendsAlreadyPlanned() = runTest {
        makePro()
        val id = planEntry(monday, recipeId)
        planEntry(monday.plusDays(1), recipeId)
        newVm()
        awaitState { it.isPro && it.days[0].entries.size == 1 }

        vm.move(id, monday.plusDays(1))

        assertEquals(MealPlanEvent.MoveAlreadyPlanned, vm.events.first())
        assertEquals(monday.toString(), db.mealPlanDao().getById(id)!!.date)
    }

    @Test
    fun move_freeUser_opensProAndWritesNothing() = runTest {
        val id = planEntry(monday, recipeId)
        newVm()
        awaitState { it.entitlementKnown }

        vm.move(id, monday.plusDays(1))

        assertEquals(MealPlanEvent.OpenPro, vm.events.first())
        assertEquals(monday.toString(), db.mealPlanDao().getById(id)!!.date)
    }

    @Test
    fun removeRow_freeUser_opensProAndWritesNothing() = runTest {
        val id = planEntry(monday, recipeId)
        newVm()
        awaitState { it.entitlementKnown }

        vm.remove(com.postpole.spoonfile.data.MealPlanRow(db.mealPlanDao().getById(id)!!, "Soup", null))

        assertEquals(MealPlanEvent.OpenPro, vm.events.first())
        assertEquals(1, db.mealPlanDao().getAll().size)
    }

    @Test
    fun undoRemove_freeUser_opensProAndWritesNothing() = runTest {
        newVm()
        awaitState { it.entitlementKnown }

        vm.undoRemove()

        assertEquals(MealPlanEvent.OpenPro, vm.events.first())
        assertEquals(0, db.mealPlanDao().getAll().size)
    }

    @Test
    fun move_logsMealPlanMove_withNoParams() = runTest {
        makePro()
        val id = planEntry(monday, recipeId)
        newVm()
        awaitState { it.isPro && it.days[0].entries.size == 1 }

        vm.move(id, monday.plusDays(1))
        awaitEventNamed(AnalyticsEvents.MEAL_PLAN_MOVE)

        val logged = analytics.events.filter { it.first == AnalyticsEvents.MEAL_PLAN_MOVE }
        assertEquals(1, logged.size)
        assertTrue(logged[0].second.isEmpty())
    }

    @Test
    fun undoRemove_logsRemoveUndo_withNoParams() = runTest {
        makePro()
        planEntry(monday, recipeId)
        newVm()
        val row = awaitState { it.isPro && it.days[0].entries.size == 1 }.days[0].entries[0]
        vm.remove(row)
        vm.pendingUndo.first { it != null }

        vm.undoRemove()
        awaitEventNamed(AnalyticsEvents.MEAL_PLAN_REMOVE_UNDO)

        val logged = analytics.events.filter { it.first == AnalyticsEvents.MEAL_PLAN_REMOVE_UNDO }
        assertEquals(1, logged.size)
        assertTrue(logged[0].second.isEmpty())
    }

    @Test
    fun repeatLastWeek_copiesOntoMatchingDays_skipsDuplicates_andKeepsThisWeek() = runTest {
        makePro()
        val other = recipes.upsertWithChildren(RecipeEntity(uid = "u2", title = "Stew", createdAt = 1, updatedAt = 1), emptyList(), emptyList(), emptyList())
        val lastMonday = monday.minusWeeks(1)
        planEntry(lastMonday, recipeId)
        planEntry(lastMonday, other)
        planEntry(lastMonday.plusDays(3), recipeId)
        planEntry(monday, recipeId) // already planned this week: must be skipped, not duplicated
        newVm()
        awaitState { it.isPro }

        vm.repeatLastWeek()

        assertEquals(MealPlanEvent.Repeated(2), vm.events.first())
        val state = awaitState { s -> s.days.sumOf { it.entries.size } == 3 }
        assertEquals(listOf(recipeId, other), state.days[0].entries.map { it.entry.recipeId })
        assertEquals(listOf(recipeId), state.days[3].entries.map { it.entry.recipeId })
        awaitEvents { it.countOf(AnalyticsEvents.MEAL_PLAN_ADD) >= 1 }
        val adds = analytics.events.filter { it.first == AnalyticsEvents.MEAL_PLAN_ADD }
        assertEquals(1, adds.size)
        assertEquals(2, adds.single().second["item_count"])
    }

    @Test
    fun repeatLastWeek_emptyLastWeek_writesNothing() = runTest {
        makePro()
        newVm()
        awaitState { it.isPro }

        vm.repeatLastWeek()

        assertEquals(MealPlanEvent.RepeatEmpty, vm.events.first())
        assertEquals(0, db.mealPlanDao().getAll().size)
        assertTrue(analytics.events.none { it.first == AnalyticsEvents.MEAL_PLAN_ADD })
    }

    @Test
    fun repeatLastWeek_allAlreadyPlanned_showsAlreadyPlannedMessage_notCopiedZero() = runTest {
        makePro()
        planEntry(monday.minusDays(7), recipeId)
        planEntry(monday, recipeId)
        newVm()
        awaitState { it.isPro }

        vm.repeatLastWeek()

        assertEquals(MealPlanEvent.RepeatAlreadyPlanned, vm.events.first())
        assertEquals(2, db.mealPlanDao().getAll().size)
        assertTrue(analytics.events.none { it.first == AnalyticsEvents.MEAL_PLAN_ADD })
    }

    @Test
    fun copyWeek_concurrentCalls_produceNoDuplicates() = runTest {
        val other = recipes.upsertWithChildren(RecipeEntity(uid = "u2", title = "Stew", createdAt = 1, updatedAt = 1), emptyList(), emptyList(), emptyList())
        planEntry(monday.minusDays(7), recipeId)
        planEntry(monday.minusDays(7), other)
        val plan = MealPlanRepository(db, db.mealPlanDao(), db.recipeDao(), ShoppingRepository(db.shoppingDao()))

        val results = withContext(Dispatchers.Default) {
            List(8) { async { plan.copyWeek(monday.minusWeeks(1), monday, now = 5) } }.awaitAll()
        }

        assertEquals(2, results.sumOf { it.copied })
        val thisWeek = db.mealPlanDao().getAll().filter { it.date == monday.toString() }
        assertEquals(listOf(recipeId, other), thisWeek.map { it.recipeId })
        assertEquals(listOf(0, 1), thisWeek.map { it.position })
    }

    @Test
    fun addWeekToShopping_secondTapWhileWriteInFlight_isIgnored() = runTest {
        makePro()
        planEntry(monday, recipeId)
        val gate = CompletableDeferred<Unit>()
        val real = db.shoppingDao()
        val gated = object : ShoppingDao by real {
            override suspend fun insertAll(items: List<ShoppingItemEntity>) {
                gate.await() // hold the first write in flight
                real.insertAll(items)
            }
        }
        val billing = BillingRepository(IdleBillingGateway(), dataStore, scope, log = {})
        val plan = MealPlanRepository(db, db.mealPlanDao(), db.recipeDao(), ShoppingRepository(gated))
        vm = MealPlanViewModel(plan, recipes, billing, analytics).also {
            it.today = { monday.plusDays(2) }
            it.firstDayOfWeek = DayOfWeek.MONDAY
            it.thisWeek()
        }
        awaitState { it.isPro && it.days.any { d -> d.entries.isNotEmpty() } }

        vm.addWeekToShopping()
        vm.addWeekToShopping() // ignored: first write still in flight
        gate.complete(Unit)

        assertEquals(MealPlanEvent.AddedToShopping(1, 0), vm.events.first())
        assertEquals(1, db.shoppingDao().getAll().size)

        // The guard is released afterwards: a later tap runs again (the line is now already listed).
        vm.addWeekToShopping()
        assertEquals(MealPlanEvent.AddedToShopping(0, 1), vm.events.first())
        assertEquals(1, db.shoppingDao().getAll().size)
    }

    @Test
    fun repeatLastWeek_rapidDoubleTap_sameAsOne() = runTest {
        makePro()
        planEntry(monday.minusDays(7), recipeId)
        newVm()
        awaitState { it.isPro }

        vm.repeatLastWeek()
        vm.repeatLastWeek()

        assertEquals(MealPlanEvent.Repeated(1), vm.events.first())
        assertEquals(1, db.mealPlanDao().getAll().count { it.date == monday.toString() })
    }

    @Test
    fun repeatLastWeek_deletedRecipesAreOmitted() = runTest {
        makePro()
        val gone = recipes.upsertWithChildren(RecipeEntity(uid = "u3", title = "Gone", createdAt = 1, updatedAt = 1), emptyList(), emptyList(), emptyList())
        planEntry(monday.minusDays(7), gone)
        planEntry(monday.minusDays(7), recipeId)
        db.recipeDao().delete(gone) // ON DELETE CASCADE removes the plan entry
        newVm()
        awaitState { it.isPro }

        vm.repeatLastWeek()

        assertEquals(MealPlanEvent.Repeated(1), vm.events.first())
        assertEquals(listOf(recipeId), db.mealPlanDao().getAll().filter { it.date == monday.toString() }.map { it.recipeId })
    }

    @Test
    fun repeatLastWeek_andShare_requirePro() = runTest {
        planEntry(monday.minusDays(7), recipeId)
        newVm()
        awaitState { it.entitlementKnown }

        vm.repeatLastWeek()
        vm.shareWeek()

        assertEquals(1, db.mealPlanDao().getAll().size)
        assertEquals(MealPlanEvent.OpenPro, vm.events.first())
        assertTrue(analytics.events.none { it.first == AnalyticsEvents.MEAL_PLAN_ADD })
    }

    @Test
    fun shareWeek_asPro_sendsShareEvent() = runTest {
        makePro()
        newVm()
        awaitState { it.isPro }
        vm.shareWeek()
        assertEquals(MealPlanEvent.ShareWeek, vm.events.first())
    }

    @Test
    fun shareWeekImage_asPro_withMeals_sendsEvent() = runTest {
        makePro()
        planEntry(monday, recipeId)
        newVm()
        awaitState { it.isPro && it.days.any { d -> d.entries.isNotEmpty() } }
        vm.shareWeekImage()
        assertEquals(MealPlanEvent.ShareWeekImage, vm.events.first())
    }

    @Test
    fun shareWeekImage_free_opensPro() = runTest {
        planEntry(monday, recipeId)
        newVm()
        awaitState { it.entitlementKnown }
        vm.shareWeekImage()
        assertEquals(MealPlanEvent.OpenPro, vm.events.first())
    }

    @Test
    fun shareText_emptyWeek_isHeadingAndEmptyLine() {
        val text = formatMealPlanShare("Plan", listOf("Monday" to emptyList(), "Tuesday" to emptyList()), "Nothing") { d, t -> "$d: $t" }
        assertEquals("Plan\nNothing", text)
    }

    @Test
    fun shareText_oneRecipePerDay_omitsEmptyDays() {
        val days = listOf("Monday" to listOf("Soup"), "Tuesday" to emptyList(), "Wednesday" to listOf("Stew"))
        assertEquals("Plan\nMonday: Soup\nWednesday: Stew", formatMealPlanShare("Plan", days, "Nothing") { d, t -> "$d: $t" })
    }

    @Test
    fun shareText_severalRecipesOnOneDay_areJoinedInOrder() {
        val days = listOf("Monday" to listOf("Soup", "Stew", "Pie"))
        assertEquals("Plan\nMonday: Soup, Stew, Pie", formatMealPlanShare("Plan", days, "Nothing") { d, t -> "$d: $t" })
    }

    @Test
    fun weekStart_followsTheFirstDayOfTheWeek() {
        val wednesday = LocalDate.of(2026, 11, 25)
        assertEquals(LocalDate.of(2026, 11, 23), weekStartOf(wednesday, DayOfWeek.MONDAY))
        assertEquals(LocalDate.of(2026, 11, 22), weekStartOf(wednesday, DayOfWeek.SUNDAY))
        assertEquals(LocalDate.of(2026, 11, 21), weekStartOf(wednesday, DayOfWeek.SATURDAY))
        assertEquals(wednesday, weekStartOf(wednesday, DayOfWeek.WEDNESDAY))
    }
}
