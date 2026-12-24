package com.postpole.spoonfile.ui.settings

import android.app.Activity
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.os.ParcelFileDescriptor
import org.robolectric.Robolectric
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
    private lateinit var settingsRepo: SettingsRepository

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
        settingsRepo = SettingsRepository(dataStore)
        return SettingsViewModel(
            BillingRepository(ExportNoopGateway(), dataStore, scope, log = {}),
            settingsRepo,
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

    /** A document provider whose file is always full, so every write throws. */
    class BrokenPipeProvider : ContentProvider() {
        override fun onCreate() = true
        override fun query(u: Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?): Cursor? = null
        override fun getType(u: Uri): String? = null
        override fun insert(u: Uri, v: ContentValues?): Uri? = null
        override fun delete(u: Uri, s: String?, a: Array<String>?) = 0
        override fun update(u: Uri, v: ContentValues?, s: String?, a: Array<String>?) = 0
        // /dev/full accepts the open and answers every write with ENOSPC: a real "disk full".
        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor =
            ParcelFileDescriptor.open(File("/dev/full"), ParcelFileDescriptor.MODE_WRITE_ONLY)
    }

    @Test fun failedBackup_keepsLastBackupAt_reportsOnce_andShowsTheExistingMessage() = runBlocking {
        org.junit.Assume.assumeTrue(File("/dev/full").exists())
        Robolectric.buildContentProvider(BrokenPipeProvider::class.java).create("spoonfile.test.broken")
        val vm = viewModel()
        vm.backUpNow(
            ApplicationProvider.getApplicationContext<Context>().contentResolver,
            Uri.parse("content://spoonfile.test.broken/backup.zip"),
        )
        assertEquals(SettingsEvent.ExportFailed, withTimeout(10_000) { vm.events.first() })
        assertNull(settingsRepo.lastBackupAt.first())
        assertEquals(listOf(CrashTags.BACKUP_EXPORT), crash.tags)
    }

    @Test fun discardPartialExport_removesTheFile_andNeverThrows() {
        val partial = tmp.newFile("partial.zip").apply { writeText("PK") }
        val resolver = ApplicationProvider.getApplicationContext<Context>().contentResolver
        discardPartialExport(resolver, Uri.fromFile(partial))
        assertFalse(partial.exists())
        discardPartialExport(resolver, Uri.fromFile(partial))
        discardPartialExport(resolver, Uri.parse("content://nobody.home/x"))
    }

    @Test fun successfulBackup_setsLastBackupAt() = runBlocking {
        val vm = viewModel()
        val target = File(tmp.newFolder("ok-backups"), "spoonfile.zip")
        vm.backUpNow(ApplicationProvider.getApplicationContext<Context>().contentResolver, Uri.fromFile(target))
        assertTrue(withTimeout(10_000) { vm.events.first() } is SettingsEvent.Exported)
        assertTrue(target.length() > 0)
        assertNotNull(settingsRepo.lastBackupAt.first())
    }

    @Test fun successfulExportRecordsNothing() = runBlocking {
        val vm = viewModel()
        val ok = Uri.fromFile(File(tmp.newFolder("out"), "recipes.zip"))
        vm.exportRecipeFile(ApplicationProvider.getApplicationContext<Context>().contentResolver, ok)
        assertTrue(withTimeout(10_000) { vm.events.first() } is SettingsEvent.Exported)
        assertTrue(crash.reports.isEmpty())
    }
}
