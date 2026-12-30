package com.postpole.spoonfile.ui

import android.app.Activity
import android.content.Context
import android.net.Uri
import android.os.Parcel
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
import com.postpole.spoonfile.importer.ocr.LineRole
import com.postpole.spoonfile.importer.ocr.OcrEngine
import com.postpole.spoonfile.importer.ocr.PagePhotoReader
import com.postpole.spoonfile.importer.ocr.ScanCache
import com.postpole.spoonfile.importer.web.FetchResult
import com.postpole.spoonfile.importer.web.WebPageFetcher
import com.postpole.spoonfile.ui.importer.ImportLinkViewModel
import com.postpole.spoonfile.ui.importer.ImportState
import com.postpole.spoonfile.ui.importer.PaprikaImportViewModel
import com.postpole.spoonfile.ui.importer.PaprikaState
import com.postpole.spoonfile.ui.importer.ScanViewModel
import com.postpole.spoonfile.ui.mealplan.MealPlanViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import okhttp3.OkHttpClient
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
import java.time.temporal.WeekFields
import java.util.Locale
import java.time.LocalDate

private class IdleGateway : BillingGateway {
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

private class IdleOcr : OcrEngine {
    override suspend fun recognize(uri: Uri): List<String> = emptyList()
    override fun close() = Unit
}

private class IdleReader : PagePhotoReader {
    override suspend fun read(uri: Uri): ByteArray? = null
}

private class IdleCache : ScanCache {
    override fun clear() = Unit
}

/**
 * A process death rebuilds each ViewModel from a [SavedStateHandle]. Every flow either keeps its small state or
 * lands on its start screen, never throws on missing, stale or wrong-typed data, and stays far below the 1 MB
 * saved-state limit even for the worst-case input.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class StateRestorationTest {
    @get:Rule val tmp = TemporaryFolder()

    private lateinit var db: AppDatabase
    private lateinit var scope: CoroutineScope
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val crash = FakeCrashReporter()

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
        IdleGateway(),
        PreferenceDataStoreFactory.create(scope = scope) { File(tmp.root, "${System.nanoTime()}.preferences_pb") },
        scope,
        log = {},
    )

    private fun recipes() = RecipeRepository(db.recipeDao(), ImageStore(File(tmp.root, "images")), Dispatchers.Unconfined)

    private fun importLink(handle: SavedStateHandle) = ImportLinkViewModel(
        handle, recipes(), db.categoryDao(), billing(), NeverFetcher(), NoOpAnalytics, crashReporter = crash,
    )

    private fun scan(handle: SavedStateHandle) =
        ScanViewModel(IdleOcr(), IdleReader(), NoOpAnalytics, IdleCache(), handle, crash)

    private fun mealPlan(handle: SavedStateHandle): MealPlanViewModel {
        val plan = MealPlanRepository(db, db.mealPlanDao(), db.recipeDao(), ShoppingRepository(db.shoppingDao()))
        return MealPlanViewModel(plan, recipes(), billing(), NoOpAnalytics, savedState = handle, crashReporter = crash)
            // `state` only updates while someone collects it, as the screen does.
            .also { vm -> scope.launch { vm.state.collect { } } }
    }

    private val localeFirstDay = WeekFields.of(Locale.getDefault()).firstDayOfWeek

    private fun savedSize(handle: SavedStateHandle): Int {
        val parcel = Parcel.obtain()
        try {
            parcel.writeBundle(handle.savedStateProvider().saveState())
            return parcel.dataSize()
        } finally {
            parcel.recycle()
        }
    }

    /** What the system keeps and hands back after the process dies. */
    private fun survive(handle: SavedStateHandle): SavedStateHandle {
        val bundle = handle.savedStateProvider().saveState()
        val parcel = Parcel.obtain()
        try {
            parcel.writeBundle(bundle)
            parcel.setDataPosition(0)
            return SavedStateHandle.createHandle(parcel.readBundle(javaClass.classLoader), null)
        } finally {
            parcel.recycle()
        }
    }

    // ---- link import ----

    @Test fun linkImportKeepsItsTextBoxes() {
        val handle = SavedStateHandle()
        val vm = importLink(handle)
        vm.onInputChange("https://example.com/soup")
        vm.onPastedTextChange("Soup\n2 tomatoes")

        val restored = importLink(survive(handle))
        assertEquals("https://example.com/soup", restored.input.value)
        assertEquals("Soup\n2 tomatoes", restored.pastedText.value)
        assertEquals(ImportState.Input(), restored.state.value)
    }

    @Test fun linkImportWithNothingSavedStartsEmpty() {
        val vm = importLink(SavedStateHandle())
        assertEquals("", vm.input.value)
        assertEquals(ImportState.Input(), vm.state.value)
    }

    @Test fun linkImportWithWrongTypedStateStartsEmptyAndReports() {
        val vm = importLink(SavedStateHandle(mapOf("import_link_input" to 42, "url" to 7L)))
        assertEquals("", vm.input.value)
        assertEquals(ImportState.Input(), vm.state.value)
        assertTrue(crash.tags.isNotEmpty() && crash.tags.all { it == CrashTags.STATE_RESTORE })
    }

    @Test fun linkImportWorstCaseStateStaysSmall() {
        val handle = SavedStateHandle()
        val vm = importLink(handle)
        vm.onInputChange("x".repeat(5_000_000))
        vm.onPastedTextChange("y".repeat(5_000_000))
        assertTrue("saved ${savedSize(handle)} bytes", savedSize(handle) < 200_000)
    }

    // ---- page scan and cleanup ----

    @Test fun scanKeepsItsLinesAndRoles() {
        val handle = SavedStateHandle()
        val vm = scan(handle)
        vm.startFromText("Lemon Cake\n200 g flour\n1. Mix the flour")
        val id = vm.state.value.lines[1].id
        vm.setRole(id, LineRole.NOTE)

        val restored = scan(survive(handle))
        assertEquals(vm.state.value.lines, restored.state.value.lines)
        assertEquals(LineRole.NOTE, restored.state.value.lines[1].role)
    }

    @Test fun scanWithNothingSavedStartsAtTheFirstStep() {
        assertTrue(scan(SavedStateHandle()).state.value.lines.isEmpty())
    }

    @Test fun scanWithPartialStateStartsAtTheFirstStep() {
        // Ids without their texts and roles (a half-written or stale save).
        val vm = scan(SavedStateHandle(mapOf("scan_line_ids" to longArrayOf(1, 2))))
        assertTrue(vm.state.value.lines.isEmpty())
        assertTrue(vm.state.value.pages.isEmpty())
    }

    @Test fun scanWithWrongTypedStateStartsAtTheFirstStepAndReports() {
        val vm = scan(SavedStateHandle(mapOf("scan_line_ids" to "nope", "scan_next_id" to "x")))
        assertTrue(vm.state.value.lines.isEmpty())
        assertEquals(listOf(CrashTags.STATE_RESTORE), crash.tags.distinct())
    }

    @Test fun scanWorstCaseStateStaysSmall() {
        val handle = SavedStateHandle()
        val vm = scan(handle)
        vm.startFromText((1..5_000).joinToString("\n") { "z".repeat(5_000) + it })
        assertTrue("saved ${savedSize(handle)} bytes", savedSize(handle) < 300_000)
    }

    // ---- recipe-file import ----

    @Test fun fileImportAlwaysStartsAtThePickStep() {
        val vm = PaprikaImportViewModel(
            context = context,
            repository = recipes(),
            categoryDao = db.categoryDao(),
            billing = billing(),
            analytics = NoOpAnalytics,
            io = Dispatchers.Unconfined,
            crashReporter = crash,
        )
        // Nothing of the preview (rows, ticks, file) is saved, so a rebuilt screen is the start screen.
        assertEquals(PaprikaState.Pick, vm.state.value)
        vm.import() // no file chosen: a quiet no-op, not a crash
        assertEquals(PaprikaState.Pick, vm.state.value)
    }

    // ---- meal plan ----

    @Test fun mealPlanKeepsTheVisibleWeek() {
        val handle = SavedStateHandle()
        val vm = mealPlan(handle)
        vm.previousWeek()
        vm.previousWeek()
        val week = vm.state.value.weekStart
        assertTrue(week.isBefore(LocalDate.now().minusWeeks(1)))

        assertEquals(week, mealPlan(survive(handle)).state.value.weekStart)
    }

    @Test fun mealPlanWithNothingSavedShowsThisWeek() {
        val vm = mealPlan(SavedStateHandle())
        assertNull(vm.state.value.pickerDate)
        assertEquals(localeFirstDay, vm.state.value.weekStart.dayOfWeek)
    }

    @Test fun mealPlanWithStaleStateFallsBackToThisWeek() {
        val vm = mealPlan(
            SavedStateHandle(mapOf("meal_plan_week" to "not-a-date", "meal_plan_picker_date" to "2026-13-45")),
        )
        assertEquals(localeFirstDay, vm.state.value.weekStart.dayOfWeek)
        assertNull(vm.state.value.pickerDate)
        assertEquals(listOf(CrashTags.STATE_RESTORE), crash.tags.distinct())
    }

    @Test fun mealPlanWithWrongTypedStateFallsBackToThisWeek() {
        val vm = mealPlan(SavedStateHandle(mapOf("meal_plan_week" to 5, "meal_plan_picker_query" to 9)))
        assertEquals(localeFirstDay, vm.state.value.weekStart.dayOfWeek)
    }

    @Test fun mealPlanPickerClosesWhenTheUserIsNotPro() {
        val vm = mealPlan(
            SavedStateHandle(
                mapOf("meal_plan_picker_date" to LocalDate.of(2026, 11, 25).toString(), "meal_plan_picker_query" to "soup"),
            ),
        )
        assertNull(vm.state.value.pickerDate)
        assertEquals("", vm.state.value.pickerQuery)
    }

    @Test fun mealPlanWorstCaseStateStaysSmall() {
        val handle = SavedStateHandle()
        val vm = mealPlan(handle)
        vm.setPickerQuery("q".repeat(5_000_000))
        assertTrue("saved ${savedSize(handle)} bytes", savedSize(handle) < 10_000)
    }
}
