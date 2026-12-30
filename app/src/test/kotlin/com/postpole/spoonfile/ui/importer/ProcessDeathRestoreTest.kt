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
import com.postpole.spoonfile.data.RecipeRepository
import com.postpole.spoonfile.importer.ocr.LineRole
import com.postpole.spoonfile.importer.ocr.OcrEngine
import com.postpole.spoonfile.importer.ocr.PagePhotoReader
import com.postpole.spoonfile.importer.ocr.ScanCache
import com.postpole.spoonfile.importer.web.FetchResult
import com.postpole.spoonfile.importer.web.WebPageFetcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

private class RestoreGateway : BillingGateway {
    override val updates: Flow<PurchaseUpdate> = emptyFlow()
    override val disconnects: Flow<Unit> = emptyFlow()
    override suspend fun connect() = true
    override suspend fun queryProduct(product: BillingProduct): ProductResult = ProductResult.Unavailable
    override suspend fun queryPurchases(): List<OwnedPurchase>? = emptyList()
    override fun launchPurchase(activity: Activity, product: BillingProduct) = true
    override suspend fun acknowledge(token: String) = true
}

private class CountingFetcher : WebPageFetcher(OkHttpClient(), requireHttps = true, timeoutMillis = 1_000) {
    var fetches = 0
    override suspend fun fetchPage(url: String): FetchResult {
        fetches++
        return FetchResult.Timeout
    }
    override suspend fun fetchImage(url: String): ByteArray? = null
}

/** The serialized size of everything in [handle], the way the system would write it into the saved-state bundle. */
fun savedStateBytes(handle: SavedStateHandle): Int {
    val bundle = Bundle()
    handle.keys().forEach { key ->
        when (val v = handle.get<Any>(key)) {
            is String -> bundle.putString(key, v)
            is Boolean -> bundle.putBoolean(key, v)
            is Long -> bundle.putLong(key, v)
            is LongArray -> bundle.putLongArray(key, v)
            is ArrayList<*> -> bundle.putStringArrayList(key, ArrayList(v.filterIsInstance<String>()))
            else -> Unit
        }
    }
    val parcel = Parcel.obtain()
    return try {
        parcel.writeBundle(bundle)
        parcel.dataSize()
    } finally {
        parcel.recycle()
    }
}

/** Process death: the restored flows keep a little state, or start over, and never throw. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class ProcessDeathRestoreTest {
    @get:Rule val tmp = TemporaryFolder()

    private lateinit var db: AppDatabase
    private lateinit var scope: CoroutineScope
    private val crash = FakeCrashReporter()
    private val fetcher = CountingFetcher()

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

    private fun importVm(handle: SavedStateHandle): ImportLinkViewModel {
        val dataStore = PreferenceDataStoreFactory.create(scope = scope) { File(tmp.root, "${System.nanoTime()}.preferences_pb") }
        return ImportLinkViewModel(
            handle,
            RecipeRepository(db.recipeDao(), ImageStore(File(tmp.root, "images")), Dispatchers.Unconfined),
            db.categoryDao(),
            BillingRepository(RestoreGateway(), dataStore, scope, log = {}),
            fetcher,
            NoOpAnalytics,
            crashReporter = crash,
        )
    }

    private val ocr = object : OcrEngine {
        override suspend fun recognize(uri: Uri): List<String> = emptyList()
        override fun close() = Unit
    }
    private val reader = object : PagePhotoReader {
        override suspend fun read(uri: Uri): ByteArray? = null
    }
    private val cache = object : ScanCache {
        override fun clear() = Unit
    }

    private fun scanVm(handle: SavedStateHandle) = ScanViewModel(ocr, reader, NoOpAnalytics, cache, handle, crash)

    // ---- import link ----

    @Test fun linkTextIsKeptAndCapped() {
        val handle = SavedStateHandle()
        importVm(handle).onInputChange("x".repeat(5_000_000))
        assertEquals(2_048, importVm(handle).input.value.length)
        assertTrue(savedStateBytes(handle) < 20_000)
    }

    @Test fun restoredLinkFlowStartsAtTheLinkBox() {
        val vm = importVm(SavedStateHandle(mapOf("import_link_input" to "https://example.com/a")))
        assertEquals("https://example.com/a", vm.input.value)
        assertEquals(ImportState.Input(), vm.state.value)
        assertEquals(0, fetcher.fetches)
    }

    @Test fun missingArgumentIsSafe() {
        val vm = importVm(SavedStateHandle())
        assertEquals("", vm.input.value)
        assertEquals(ImportState.Input(), vm.state.value)
    }

    @Test fun wrongTypedStateIsIgnoredAndReported() {
        val vm = importVm(SavedStateHandle(mapOf("import_link_input" to 42, "url" to 7)))
        assertEquals("", vm.input.value)
        assertEquals(ImportState.Input(), vm.state.value)
        assertTrue(crash.tags.isNotEmpty())
        assertTrue(crash.tags.all { it == CrashTags.STATE_RESTORE })
    }

    @Test fun sharedLinkIsFetchedOnlyOnce() {
        val handle = SavedStateHandle(mapOf("url" to "https://example.com/r"))
        importVm(handle)
        // The saved-copy lookup runs on Room's executor, so wait for the fetch to start.
        runBlocking { withTimeout(10_000) { while (fetcher.fetches < 1) delay(10) } }
        val restored = importVm(handle) // the same route argument comes back after process death
        assertEquals(ImportState.Input(), restored.state.value)
        runBlocking { delay(200) }
        assertEquals(1, fetcher.fetches)
    }

    // ---- scan cleanup ----

    @Test fun staleScanStateStartsOver() {
        val handle = SavedStateHandle(
            mapOf(
                "scan_line_ids" to longArrayOf(1, 2),
                "scan_line_texts" to arrayListOf("only one"),
                "scan_line_roles" to arrayListOf("TITLE", "STEP"),
            ),
        )
        assertEquals(ScanUiState(), scanVm(handle).state.value)
    }

    @Test fun wrongTypedScanStateStartsOverAndIsReported() {
        val handle = SavedStateHandle(mapOf("scan_line_ids" to "not an array", "scan_next_id" to "x"))
        assertEquals(ScanUiState(), scanVm(handle).state.value)
        assertTrue(crash.tags.isNotEmpty())
        assertTrue(crash.tags.all { it == CrashTags.STATE_RESTORE })
    }

    @Test fun unknownRoleBecomesNote() {
        val handle = SavedStateHandle(
            mapOf(
                "scan_line_ids" to longArrayOf(0),
                "scan_line_texts" to arrayListOf("flour"),
                "scan_line_roles" to arrayListOf("GONE"),
            ),
        )
        assertEquals(LineRole.NOTE, scanVm(handle).state.value.lines.single().role)
    }

    @Test fun worstCaseScanTextStaysFarBelowTheBundleLimit() {
        val handle = SavedStateHandle()
        scanVm(handle).startFromText((1..2_000).joinToString("\n") { "line $it " + "y".repeat(2_000) })
        assertTrue(savedStateBytes(handle) < 100_000)
        assertEquals(ScanUiState(), scanVm(handle).state.value)
    }

    @Test fun normalScanTextIsRestored() {
        val handle = SavedStateHandle()
        scanVm(handle).startFromText("Lemon Cake\n200 g flour\n1. Mix")
        assertEquals(3, scanVm(handle).state.value.lines.size)
        assertTrue(savedStateBytes(handle) < 50_000)
    }
}
