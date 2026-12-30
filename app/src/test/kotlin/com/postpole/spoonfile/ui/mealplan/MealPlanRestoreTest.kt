package com.postpole.spoonfile.ui.mealplan

import android.app.Activity
import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.postpole.spoonfile.analytics.CrashTags
import com.postpole.spoonfile.analytics.FakeCrashReporter
import com.postpole.spoonfile.analytics.NoOpAnalytics
import com.postpole.spoonfile.billing.BillingGateway
import com.postpole.spoonfile.billing.BillingProduct
import com.postpole.spoonfile.billing.BillingRepository
import com.postpole.spoonfile.billing.OwnedPurchase
import com.postpole.spoonfile.billing.ProductResult
import com.postpole.spoonfile.billing.PurchaseUpdate
import com.postpole.spoonfile.data.AppDatabase
import com.postpole.spoonfile.data.ImageStore
import com.postpole.spoonfile.data.MealPlanRepository
import com.postpole.spoonfile.data.RecipeRepository
import com.postpole.spoonfile.data.ShoppingRepository
import com.postpole.spoonfile.ui.importer.savedStateBytes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.time.LocalDate

private class IdleRestoreGateway : BillingGateway {
    override val updates: Flow<PurchaseUpdate> = emptyFlow()
    override val disconnects: Flow<Unit> = emptyFlow()
    override suspend fun connect() = true
    override suspend fun queryProduct(product: BillingProduct): ProductResult = ProductResult.Unavailable
    override suspend fun queryPurchases(): List<OwnedPurchase>? = emptyList()
    override fun launchPurchase(activity: Activity, product: BillingProduct) = true
    override suspend fun acknowledge(token: String) = true
}

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class MealPlanRestoreTest {
    @get:Rule val tmp = TemporaryFolder()

    private lateinit var db: AppDatabase
    private lateinit var scope: CoroutineScope
    private val crash = FakeCrashReporter()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java)
            .allowMainThreadQueries().build()
        scope = CoroutineScope(Dispatchers.Unconfined + Job())
    }

    @After
    fun tearDown() {
        scope.coroutineContext[Job]?.cancel()
        db.close()
        Dispatchers.resetMain()
    }

    private fun vm(handle: SavedStateHandle): MealPlanViewModel {
        val dataStore = PreferenceDataStoreFactory.create(scope = scope) { File(tmp.root, "${System.nanoTime()}.preferences_pb") }
        val billing = BillingRepository(IdleRestoreGateway(), dataStore, scope, log = {})
        val recipes = RecipeRepository(db.recipeDao(), ImageStore(File(tmp.root, "images")), Dispatchers.Unconfined)
        val plan = MealPlanRepository(db, db.mealPlanDao(), db.recipeDao(), ShoppingRepository(db.shoppingDao()))
        return MealPlanViewModel(plan, recipes, billing, NoOpAnalytics, handle = handle, crashReporter = crash)
    }

    @Test fun visibleWeekIsRestored() {
        val handle = SavedStateHandle()
        val first = vm(handle)
        first.nextWeek()
        val week = LocalDate.parse(handle.get<String>("meal_plan_week"))
        assertEquals(week, vm(handle).state.value.weekStart)
    }

    @Test fun missingStateShowsThisWeekWithPickerClosed() {
        val state = vm(SavedStateHandle()).state.value
        assertNull(state.pickerDate)
        assertEquals("", state.pickerQuery)
    }

    @Test fun malformedDatesFallBackAndAreReported() {
        val handle = SavedStateHandle(mapOf("meal_plan_week" to "garbage", "meal_plan_picker_date" to "2026-99-99"))
        val state = vm(handle).state.value
        assertNull(state.pickerDate)
        assertTrue(crash.tags.isNotEmpty())
        assertTrue(crash.tags.all { it == CrashTags.STATE_RESTORE })
    }

    @Test fun wrongTypedStateFallsBack() {
        val state = vm(SavedStateHandle(mapOf("meal_plan_week" to 5, "meal_plan_picker_query" to 1L))).state.value
        assertEquals("", state.pickerQuery)
        assertNull(state.pickerDate)
    }

    @Test fun hugePickerQueryStaysSmall() {
        val handle = SavedStateHandle()
        vm(handle).setPickerQuery("q".repeat(3_000_000))
        assertTrue(savedStateBytes(handle) < 5_000)
    }
}
