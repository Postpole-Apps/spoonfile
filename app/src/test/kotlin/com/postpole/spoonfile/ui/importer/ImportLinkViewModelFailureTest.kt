package com.postpole.spoonfile.ui.importer

import android.app.Activity
import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.postpole.spoonfile.analytics.CrashReporter
import com.postpole.spoonfile.analytics.CrashTags
import com.postpole.spoonfile.analytics.FakeCrashReporter
import com.postpole.spoonfile.analytics.NoOpAnalytics
import com.postpole.spoonfile.analytics.NoOpCrashReporter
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
import com.postpole.spoonfile.importer.web.FetchResult
import com.postpole.spoonfile.importer.web.WebPageFetcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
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
import java.io.IOException

private class FailureNoopGateway : BillingGateway {
    override val updates: Flow<PurchaseUpdate> = emptyFlow()
    override val disconnects: Flow<Unit> = emptyFlow()
    override suspend fun connect() = true
    override suspend fun queryProduct(product: BillingProduct): ProductResult = ProductResult.Unavailable
    override suspend fun queryPurchases(): List<OwnedPurchase>? = emptyList()
    override fun launchPurchase(activity: Activity, product: BillingProduct) = true
    override suspend fun acknowledge(token: String) = true
}

/** A fetcher that answers with whatever the test hands it, or throws. */
private class ScriptedFetcher(private val answer: () -> FetchResult) :
    WebPageFetcher(OkHttpClient(), requireHttps = true, timeoutMillis = 1_000) {
    override suspend fun fetchPage(url: String): FetchResult = answer()
    override suspend fun fetchImage(url: String): ByteArray? = null
}

/** Every way a link can fail ends in a handled state, never an exception out of the ViewModel. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class ImportLinkViewModelFailureTest {
    @get:Rule val tmp = TemporaryFolder()

    private lateinit var db: AppDatabase
    private lateinit var scope: CoroutineScope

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

    private fun stateFor(crash: CrashReporter = NoOpCrashReporter, answer: () -> FetchResult): ImportState {
        val dataStore = PreferenceDataStoreFactory.create(scope = scope) { File(tmp.root, "${System.nanoTime()}.preferences_pb") }
        val vm = ImportLinkViewModel(
            SavedStateHandle(),
            RecipeRepository(db.recipeDao(), ImageStore(File(tmp.root, "images")), Dispatchers.Unconfined),
            db.categoryDao(),
            BillingRepository(FailureNoopGateway(), dataStore, scope, log = {}),
            ScriptedFetcher(answer),
            NoOpAnalytics,
            crashReporter = crash,
        )
        vm.onInputChange("https://example.com/recipe")
        vm.submit()
        // The saved-copy lookup (Room executor) and the parse (Dispatchers.Default) finish on other threads.
        return runBlocking {
            withTimeout(10_000) { vm.state.first { it != ImportState.Checking && it != ImportState.Loading } }
        }
    }

    private fun page(html: String) = FetchResult.Page(html, "https://example.com/recipe")

    @Test fun httpErrorCanBeRetried() = assertEquals(ImportState.LoadFailed(true), stateFor { FetchResult.HttpError(500) })

    @Test fun notFoundCanBeRetried() = assertEquals(ImportState.LoadFailed(true), stateFor { FetchResult.HttpError(404) })

    @Test fun timeoutCanBeRetried() = assertEquals(ImportState.LoadFailed(true), stateFor { FetchResult.Timeout })

    @Test fun oversizeCannotBeRetried() = assertEquals(ImportState.LoadFailed(false), stateFor { FetchResult.TooBig })

    @Test fun insecureCannotBeRetried() = assertEquals(ImportState.LoadFailed(false), stateFor { FetchResult.Insecure })

    @Test fun nonHtmlIsNoRecipe() = assertEquals(ImportState.NoRecipe, stateFor { FetchResult.NotHtml })

    @Test fun loginWallPageIsNoRecipe() =
        assertEquals(ImportState.NoRecipe, stateFor { page("<html><body><form>Please sign in</form></body></html>") })

    @Test fun malformedJsonLdIsNoRecipe() =
        assertEquals(ImportState.NoRecipe, stateFor { page("""<script type="application/ld+json">{"@type":"Recipe",</script>""") })

    @Test fun deeplyNestedJsonLdIsNoRecipe() = assertEquals(
        ImportState.NoRecipe,
        stateFor { page("""<script type="application/ld+json">${"[".repeat(100_000)}</script>""") },
    )

    @Test fun hostilePageStillPreviewsWhenItHasARecipe() {
        val state = stateFor {
            page("""<script type="application/ld+json">{"@type":"Recipe","name":"${"x".repeat(100_000)}","recipeIngredient":"1 egg"}</script>""")
        }
        assertTrue(state is ImportState.Preview)
    }

    @Test fun unexpectedExceptionsBecomeALoadError() {
        assertEquals(ImportState.LoadFailed(true), stateFor { throw IOException("boom") })
        assertEquals(ImportState.LoadFailed(true), stateFor { throw IllegalStateException("boom") })
        assertEquals(ImportState.LoadFailed(true), stateFor { throw NullPointerException() })
    }

    @Test fun unexpectedExceptionRecordsOneImportLinkNonFatal_withNoUserText() {
        val crash = FakeCrashReporter()
        val title = "Grandma Secret Pie"
        val url = "https://example.com/recipe"
        val state = stateFor(crash) { throw IllegalStateException("failed on $title at $url") }
        assertEquals(ImportState.LoadFailed(true), state)
        assertEquals(listOf(CrashTags.IMPORT_LINK), crash.tags)
        // What reaches Crashlytics is built by the real reporter: no message text survives.
        val sent = mutableListOf<Throwable>()
        SanitizingCrashReporter { sent += it }.recordNonFatal(crash.tags.single(), crash.reports.single().second)
        val text = sent.single().message.orEmpty() + sent.single().stackTraceToString().substringBefore("\n\tat ")
        assertTrue(!text.contains(title) && !text.contains(url))
    }

    @Test fun expectedFailuresRecordNothing() {
        val crash = FakeCrashReporter()
        stateFor(crash) { FetchResult.HttpError(404) }
        stateFor(crash) { FetchResult.Timeout }
        assertTrue(crash.reports.isEmpty())
    }
}
