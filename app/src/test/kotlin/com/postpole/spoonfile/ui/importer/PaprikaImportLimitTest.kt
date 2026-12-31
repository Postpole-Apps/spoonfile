package com.postpole.spoonfile.ui.importer

import android.app.Activity
import android.content.Context
import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.postpole.spoonfile.R
import com.postpole.spoonfile.analytics.Analytics
import com.postpole.spoonfile.analytics.AnalyticsEvents
import com.postpole.spoonfile.analytics.AnalyticsParams
import com.postpole.spoonfile.billing.BillingGateway
import com.postpole.spoonfile.billing.BillingProduct
import com.postpole.spoonfile.billing.BillingRepository
import com.postpole.spoonfile.billing.OwnedPurchase
import com.postpole.spoonfile.billing.ProductResult
import com.postpole.spoonfile.billing.PurchaseUpdate
import com.postpole.spoonfile.data.AppDatabase
import com.postpole.spoonfile.data.ImageStore
import com.postpole.spoonfile.data.Limits
import com.postpole.spoonfile.data.RecipeRepository
import com.postpole.spoonfile.data.SettingsRepository
import com.postpole.spoonfile.importer.paprika.PaprikaFixtures
import com.postpole.spoonfile.ui.MainViewModel
import com.postpole.spoonfile.ui.Routes
import com.postpole.spoonfile.ui.theme.SpoonfileTheme
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

private class LimitNoopGateway : BillingGateway {
    override val updates: Flow<PurchaseUpdate> = emptyFlow()
    override val disconnects: Flow<Unit> = emptyFlow()
    override suspend fun connect() = true
    override suspend fun queryProduct(product: BillingProduct): ProductResult = ProductResult.Unavailable
    override suspend fun queryPurchases(): List<OwnedPurchase>? = emptyList()
    override fun launchPurchase(activity: Activity, product: BillingProduct) = true
    override suspend fun acknowledge(token: String) = true
}

private class LimitAnalytics : Analytics {
    val events = mutableListOf<Pair<String, Map<String, Any>>>()
    override fun logEvent(name: String, params: Map<String, Any>) {
        events += name to params
    }
    override fun setUserProperty(name: String, value: String?) = Unit
    override fun logScreenView(screenName: String) = Unit
    override fun recordNonFatal(throwable: Throwable) = Unit
}

/** A free user's import that passes the free limit: counts, no writes past 75, and the "See Pro" analytics. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class PaprikaImportLimitTest {
    @get:Rule val tmp = TemporaryFolder()

    private lateinit var db: AppDatabase
    private lateinit var scope: CoroutineScope
    private val analytics = LimitAnalytics()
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

    private fun viewModel(): PaprikaImportViewModel {
        val dataStore = PreferenceDataStoreFactory.create(scope = scope) { File(tmp.root, "prefs.preferences_pb") }
        return PaprikaImportViewModel(
            context = context,
            repository = RecipeRepository(db.recipeDao(), ImageStore(File(tmp.root, "images")), Dispatchers.Unconfined),
            categoryDao = db.categoryDao(),
            billing = BillingRepository(LimitNoopGateway(), dataStore, scope, log = {}),
            analytics = analytics,
            io = Dispatchers.Unconfined,
        )
    }

    private fun await(vm: PaprikaImportViewModel, done: (PaprikaState) -> Boolean) =
        runBlocking { withTimeout(30_000) { vm.state.first(done) } }

    private fun archive(count: Int): Uri {
        val entries = (0 until count).map {
            PaprikaFixtures.recipe("Secret Recipe $it.paprikarecipe", PaprikaFixtures.recipeJson("Secret Recipe $it", "uid-$it"))
        }
        return Uri.fromFile(File(tmp.root, "big.paprikarecipes").apply { writeBytes(PaprikaFixtures.zip(entries)) })
    }

    @Test fun archiveOverTheLimit_importsExactly75_andReportsTheRest() {
        val vm = viewModel()
        vm.load(archive(212))
        await(vm) { it is PaprikaState.Preview }
        vm.import()
        val done = await(vm) { it is PaprikaState.Done } as PaprikaState.Done
        assertEquals(Limits.FREE_RECIPE_LIMIT, runBlocking { db.recipeDao().countNow() })
        assertEquals(75, done.summary.imported)
        assertEquals(137, done.summary.limitSkipped)
        assertEquals(212, done.summary.limitTotal)
    }

    @Test fun importAnalytics_carryNoRecipeText() {
        val vm = viewModel()
        vm.load(archive(80))
        await(vm) { it is PaprikaState.Preview }
        vm.import()
        await(vm) { it is PaprikaState.Done }
        val values = analytics.events.flatMap { (name, params) -> listOf(name) + params.keys + params.values.map { it.toString() } }
        assertTrue(values.none { it.contains("Secret") })
    }

    @Test fun proScreenView_carriesImportLimitTrigger_andNothingElse() {
        assertEquals("import_limit", PaprikaImportViewModel.IMPORT_LIMIT_TRIGGER)
        val main = MainViewModel(SettingsRepository(PreferenceDataStoreFactory.create(scope = scope) { File(tmp.root, "s.preferences_pb") }), analytics)
        main.onScreen(Routes.PRO, PaprikaImportViewModel.IMPORT_LIMIT_TRIGGER)
        val (name, params) = analytics.events.single { it.first == AnalyticsEvents.PRO_SCREEN_VIEW }
        assertEquals(mapOf<String, Any>(AnalyticsParams.TRIGGER to "import_limit"), params)
        assertEquals(AnalyticsEvents.PRO_SCREEN_VIEW, name)
    }

    @Test fun limitSkipped_isZeroForProAndWhenEverythingFits() {
        val items = (0 until 10).map { PaprikaItem(it, "R$it", duplicate = false, hasPhoto = false) }
        assertEquals(0, limitSkippedCount(items, (0 until 10).toSet(), isPro = false, remaining = 10))
        assertEquals(0, limitSkippedCount(items, (0 until 10).toSet(), isPro = true, remaining = Int.MAX_VALUE))
        assertEquals(5, limitSkippedCount(items, (0 until 5).toSet(), isPro = false, remaining = 5))
        // Unticking by choice with free slots left is not the limit's doing.
        assertEquals(0, limitSkippedCount(items, (0 until 3).toSet(), isPro = false, remaining = 5))
    }

    @Test fun limitSkipped_doesNotCountDuplicates() {
        val items = (0 until 10).map { PaprikaItem(it, "R$it", duplicate = it < 2, hasPhoto = false) }
        // 8 new recipes, 5 slots: 3 are held back; the 2 duplicates are counted elsewhere.
        assertEquals(3, limitSkippedCount(items, (2 until 7).toSet(), isPro = false, remaining = 5))
    }
}

/** The result dialog shows the "See Pro" button only when some recipes were held back by the limit. */
@RunWith(RobolectricTestRunner::class)
class PaprikaImportLimitUiTest {
    @get:Rule val rule = createComposeRule()

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private fun summary(limitSkipped: Int) = PaprikaSummary(
        imported = 75, skipped = limitSkipped, duplicatesSkipped = 0, unreadable = emptyMap(), saveFailed = 0, limitSkipped = limitSkipped,
    )

    @Test fun countLineAndButton_showWhenSomeWereSkipped_andTheButtonOpensPro() {
        var opened = 0
        rule.setContent { SpoonfileTheme { SummaryDialog(summary(137), onDone = {}, onSeePro = { opened++ }) } }
        rule.onNodeWithText(context.getString(R.string.file_summary_limit, 75, 212)).assertIsDisplayed()
        rule.onNodeWithText(context.getString(R.string.file_see_pro)).assertIsDisplayed().performClick()
        assertEquals(1, opened)
    }

    @Test fun countLineAndButton_hiddenWhenNothingWasHeldBack() {
        rule.setContent { SpoonfileTheme { SummaryDialog(summary(0), onDone = {}) } }
        rule.onNodeWithText(context.getString(R.string.file_see_pro)).assertDoesNotExist()
        rule.onNodeWithText(context.getString(R.string.file_summary_limit, 75, 75)).assertDoesNotExist()
    }
}
