package com.postpole.spoonfile.ui.settings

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
import com.postpole.spoonfile.data.BackupRepository
import com.postpole.spoonfile.data.ImageStore
import com.postpole.spoonfile.data.RecipeRepository
import com.postpole.spoonfile.data.SettingsRepository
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

private class ExportNoopGateway : BillingGateway {
    override val updates: Flow<PurchaseUpdate> = emptyFlow()
    override val disconnects: Flow<Unit> = emptyFlow()
    override suspend fun connect() = true
    override suspend fun queryProduct(product: BillingProduct): ProductResult = ProductResult.Unavailable
    override suspend fun queryPurchases(): List<OwnedPurchase>? = emptyList()
    override fun launchPurchase(activity: Activity, product: BillingProduct) = true
    override suspend fun acknowledge(token: String) = true
}

/** A failed export shows the snackbar and records one `backup_export` non-fatal that carries no file name. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class ExportFailureTest {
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

    private fun viewModel(): SettingsViewModel {
        val dataStore = PreferenceDataStoreFactory.create(scope = scope) { File(tmp.root, "prefs.preferences_pb") }
        val images = ImageStore(File(tmp.root, "images"))
        return SettingsViewModel(
            BillingRepository(ExportNoopGateway(), dataStore, scope, log = {}),
            SettingsRepository(dataStore),
            BackupRepository(db, images),
            RecipeRepository(db.recipeDao(), images, Dispatchers.Unconfined),
            NoOpAnalytics,
            crash,
        )
    }

    private fun failingUri() = Uri.fromFile(File(tmp.root, "no-such-dir/Grandma Secret Pie.zip"))

    @Test fun recipeFileExportFailure_recordsOneBackupExportNonFatal_withNoFileName() = runBlocking {
        val vm = viewModel()
        vm.exportRecipeFile(ApplicationProvider.getApplicationContext<Context>().contentResolver, failingUri())
        assertEquals(SettingsEvent.ExportFailed, withTimeout(10_000) { vm.events.first() })
        assertEquals(listOf(CrashTags.BACKUP_EXPORT), crash.tags)
        val sent = mutableListOf<Throwable>()
        SanitizingCrashReporter { sent += it }.recordNonFatal(crash.tags.single(), crash.reports.single().second)
        val header = sent.single().stackTraceToString().substringBefore("\n\tat ")
        assertTrue(header.startsWith("com.postpole.spoonfile.analytics.CaughtFailure: backup_export: "))
        assertFalse(header.contains("Grandma") || header.contains("no-such-dir"))
    }

    @Test fun successfulExportRecordsNothing() = runBlocking {
        val vm = viewModel()
        val ok = Uri.fromFile(File(tmp.newFolder("out"), "recipes.zip"))
        vm.exportRecipeFile(ApplicationProvider.getApplicationContext<Context>().contentResolver, ok)
        assertTrue(withTimeout(10_000) { vm.events.first() } is SettingsEvent.Exported)
        assertTrue(crash.reports.isEmpty())
    }
}
