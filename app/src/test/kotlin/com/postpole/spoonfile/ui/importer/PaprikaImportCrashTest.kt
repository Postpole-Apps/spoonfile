package com.postpole.spoonfile.ui.importer

import android.app.Activity
import android.content.Context
import android.net.Uri
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.postpole.spoonfile.analytics.CrashTags
import com.postpole.spoonfile.analytics.FakeCrashReporter
import com.postpole.spoonfile.analytics.NoOpAnalytics
import com.postpole.spoonfile.analytics.SanitizingCrashReporter
import com.postpole.spoonfile.billing.BillingGateway
import com.postpole.spoonfile.billing.BillingProduct
import com.postpole.spoonfile.billing.BillingRepository
import com.postpole.spoonfile.billing.OwnedPurchase
import com.postpole.spoonfile.billing.ProductResult
import com.postpole.spoonfile.billing.PurchaseUpdate
import com.postpole.spoonfile.data.AppDatabase
import com.postpole.spoonfile.data.ImageStore
import com.postpole.spoonfile.data.RecipeRepository
import com.postpole.spoonfile.importer.paprika.PaprikaFixtures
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

private class PaprikaNoopGateway : BillingGateway {
    override val updates: Flow<PurchaseUpdate> = emptyFlow()
    override val disconnects: Flow<Unit> = emptyFlow()
    override suspend fun connect() = true
    override suspend fun queryProduct(product: BillingProduct): ProductResult = ProductResult.Unavailable
    override suspend fun queryPurchases(): List<OwnedPurchase>? = emptyList()
    override fun launchPurchase(activity: Activity, product: BillingProduct) = true
    override suspend fun acknowledge(token: String) = true
}

/** The recipe-file import records `import_paprika` for real failures only, and never any file or recipe text. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class PaprikaImportCrashTest {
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

    private fun viewModel(): PaprikaImportViewModel {
        val dataStore = PreferenceDataStoreFactory.create(scope = scope) { File(tmp.root, "prefs.preferences_pb") }
        return PaprikaImportViewModel(
            context = context,
            repository = RecipeRepository(db.recipeDao(), ImageStore(File(tmp.root, "images")), Dispatchers.Unconfined),
            categoryDao = db.categoryDao(),
            billing = BillingRepository(PaprikaNoopGateway(), dataStore, scope, log = {}),
            analytics = NoOpAnalytics,
            io = Dispatchers.Unconfined,
            crashReporter = crash,
        )
    }

    private fun await(vm: PaprikaImportViewModel, done: (PaprikaState) -> Boolean) =
        runBlocking { withTimeout(10_000) { vm.state.first(done) } }

    private fun sanitizedHeader(): String {
        val sent = mutableListOf<Throwable>()
        SanitizingCrashReporter { sent += it }.recordNonFatal(crash.tags.first(), crash.reports.first().second)
        return sent.single().stackTraceToString().substringBefore("\n\tat ")
    }

    @Test fun unreadableFile_recordsOneImportPaprikaNonFatal_withNoFileName() {
        val vm = viewModel()
        vm.load(Uri.fromFile(File(tmp.root, "Grandma Secret Pie.paprikarecipes")))
        assertEquals(PaprikaState.Error(PaprikaError.UNREADABLE), await(vm) { it is PaprikaState.Error })
        assertEquals(listOf(CrashTags.IMPORT_PAPRIKA), crash.tags)
        assertFalse(sanitizedHeader().contains("Grandma"))
    }

    @Test fun wrongFileType_isTheUsersMistake_andRecordsNothing() {
        val file = File(tmp.root, "photo.paprikarecipes").apply { writeText("this is not a zip") }
        val vm = viewModel()
        vm.load(Uri.fromFile(file))
        assertEquals(PaprikaState.Error(PaprikaError.NOT_ZIP), await(vm) { it is PaprikaState.Error })
        assertTrue(crash.reports.isEmpty())
    }

    @Test fun fileThatVanishesBeforeImport_recordsImportPaprikaNonFatal() {
        val file = File(tmp.root, "Grandma Secret Pie.paprikarecipes").apply { writeBytes(PaprikaFixtures.flat()) }
        val vm = viewModel()
        vm.load(Uri.fromFile(file))
        await(vm) { it is PaprikaState.Preview }
        assertTrue(crash.reports.isEmpty())
        file.delete()
        vm.import()
        await(vm) { it is PaprikaState.Done }
        assertEquals(listOf(CrashTags.IMPORT_PAPRIKA), crash.tags)
        assertFalse(sanitizedHeader().contains("Grandma"))
    }
}
