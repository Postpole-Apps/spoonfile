package com.postpole.spoonfile.ui.importer

import android.app.Activity
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.Parcel
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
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
import com.postpole.spoonfile.importer.ocr.OcrEngine
import com.postpole.spoonfile.importer.ocr.PagePhotoReader
import com.postpole.spoonfile.importer.ocr.ScanCache
import com.postpole.spoonfile.importer.web.FetchResult
import com.postpole.spoonfile.importer.web.WebPageFetcher
import com.postpole.spoonfile.ui.mealplan.MealPlanViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.time.LocalDate

private class RoundTripGateway : BillingGateway {
    override val updates: Flow<PurchaseUpdate> = emptyFlow()
    override val disconnects: Flow<Unit> = emptyFlow()
    override suspend fun connect() = true
    override suspend fun queryProduct(product: BillingProduct): ProductResult = ProductResult.Unavailable
    override suspend fun queryPurchases(): List<OwnedPurchase>? = emptyList()
    override fun launchPurchase(activity: Activity, product: BillingProduct) = true
    override suspend fun acknowledge(token: String) = true
}

private class NeverFetcher : WebPageFetcher(OkHttpClient(), requireHttps = true, timeoutMillis = 1_000) {
    override suspend fun fetchPage(url: String): FetchResult = FetchResult.Timeout
    override suspend fun fetchImage(url: String): ByteArray? = null
}

/**
 * What the system does on process death, minus the process: the handle's saved state is written to a [Parcel],
 * read back, and a brand-new ViewModel is built over the restored handle. (`recreate()` and
 * `StateRestorationTester` keep the ViewModel alive or only cover `rememberSaveable`, so they cannot reach
 * this state.)
 */
private fun processDeath(handle: SavedStateHandle): SavedStateHandle {
    val saved = handle.savedStateProvider().saveState()
    val parcel = Parcel.obtain()
    return try {
        parcel.writeBundle(saved)
        parcel.setDataPosition(0)
        val restored: Bundle = parcel.readBundle(SavedStateHandle::class.java.classLoader)!!
        SavedStateHandle.createHandle(restored, null)
    } finally {
        parcel.recycle()
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class ProcessDeathRoundTripTest {
    @get:Rule val tmp = TemporaryFolder()

    private lateinit var db: AppDatabase
    private lateinit var scope: CoroutineScope
    private val crash = FakeCrashReporter()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        scope = CoroutineScope(Dispatchers.Unconfined + Job())
    }

    @After
    fun tearDown() {
        scope.coroutineContext[Job]?.cancel()
        db.close()
        Dispatchers.resetMain()
    }

    private fun billing() = BillingRepository(
        RoundTripGateway(),
        PreferenceDataStoreFactory.create(scope = scope) { File(tmp.root, "${System.nanoTime()}.preferences_pb") },
        scope,
        log = {},
    )

    private fun recipes() = RecipeRepository(db.recipeDao(), ImageStore(File(tmp.root, "images")), Dispatchers.Unconfined)

    private fun importVm(handle: SavedStateHandle) =
        ImportLinkViewModel(handle, recipes(), db.categoryDao(), billing(), NeverFetcher(), NoOpAnalytics, crashReporter = crash)

    private fun scanVm(handle: SavedStateHandle) = ScanViewModel(
        object : OcrEngine {
            override suspend fun recognize(uri: Uri): List<String> = emptyList()
            override fun close() = Unit
        },
        object : PagePhotoReader {
            override suspend fun read(uri: Uri): ByteArray? = null
        },
        NoOpAnalytics,
        object : ScanCache {
            override fun clear() = Unit
        },
        handle,
        crash,
    )

    private fun paprikaVm() = PaprikaImportViewModel(
        context = context,
        repository = recipes(),
        categoryDao = db.categoryDao(),
        billing = billing(),
        analytics = NoOpAnalytics,
        io = Dispatchers.Unconfined,
        crashReporter = crash,
    )

    private fun mealPlanVm(handle: SavedStateHandle): MealPlanViewModel {
        val plan = MealPlanRepository(db, db.mealPlanDao(), db.recipeDao(), ShoppingRepository(db.shoppingDao()))
        return MealPlanViewModel(plan, recipes(), billing(), NoOpAnalytics, handle = handle, crashReporter = crash)
    }

    // ---- link import ----

    @Test fun linkImport_linkTextSurvivesProcessDeath() {
        val handle = SavedStateHandle()
        importVm(handle).onInputChange("https://example.com/soup")
        val restored = importVm(processDeath(handle))
        assertEquals("https://example.com/soup", restored.input.value)
        assertEquals(ImportState.Input(), restored.state.value)
    }

    @Test fun linkImport_missingArgumentAfterProcessDeath() {
        val restored = importVm(processDeath(SavedStateHandle()))
        assertEquals("", restored.input.value)
        assertEquals(ImportState.Input(), restored.state.value)
    }

    // ---- scan ----

    @Test fun scan_linesAndRolesSurviveProcessDeath() {
        val handle = SavedStateHandle()
        scanVm(handle).startFromText("Lemon Cake\n200 g flour\n1. Mix")
        val before = scanVm(handle).state.value
        val after = scanVm(processDeath(handle)).state.value
        assertEquals(3, after.lines.size)
        assertEquals(before.lines.map { it.text to it.role }, after.lines.map { it.text to it.role })
    }

    @Test fun scan_missingArgumentAfterProcessDeath() {
        assertEquals(ScanUiState(), scanVm(processDeath(SavedStateHandle())).state.value)
    }

    // ---- Paprika import ----

    @Test fun paprika_freshViewModelLandsOnPickFile() {
        assertEquals(PaprikaState.Pick, paprikaVm().state.value)
    }

    @Test fun paprika_restoredAfterProcessDeathReturnsToPickFile() {
        // The flow saves nothing, so a restore is a brand-new ViewModel in the pick-file step.
        paprikaVm().load(Uri.fromFile(File(tmp.root, "gone.paprikarecipes")))
        assertEquals(PaprikaState.Pick, paprikaVm().state.value)
    }

    // ---- meal plan ----

    @Test fun mealPlan_weekPickerDayAndQuerySurviveProcessDeath() {
        val handle = SavedStateHandle()
        val first = mealPlanVm(handle)
        first.nextWeek()
        val day = LocalDate.now().plusWeeks(1)
        first.setPickerQuery("soup")
        // Opening the picker needs Pro, which these tests don't grant; write what a Pro session would have saved.
        handle["meal_plan_picker_date"] = day.toString()
        val state = mealPlanVm(processDeath(handle)).state.value
        assertEquals(day, state.pickerDate)
        assertEquals("soup", state.pickerQuery)
        assertEquals(LocalDate.parse(handle.get<String>("meal_plan_week")), state.weekStart)
    }

    @Test fun mealPlan_missingArgumentAfterProcessDeath() {
        val state = mealPlanVm(processDeath(SavedStateHandle())).state.value
        assertNull(state.pickerDate)
        assertEquals("", state.pickerQuery)
    }
}
