package com.postpole.spoonfile.pro

import android.app.Activity
import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.postpole.spoonfile.ads.AdsController
import com.postpole.spoonfile.ads.ConsentManager
import com.postpole.spoonfile.ads.StaticAdsConfig
import com.postpole.spoonfile.analytics.Analytics
import com.postpole.spoonfile.billing.BillingGateway
import com.postpole.spoonfile.billing.BillingProduct
import com.postpole.spoonfile.billing.BillingRepository
import com.postpole.spoonfile.billing.OwnedPurchase
import com.postpole.spoonfile.billing.ProductResult
import com.postpole.spoonfile.billing.PurchaseUpdate
import com.postpole.spoonfile.data.AppDatabase
import com.postpole.spoonfile.data.ImageStore
import com.postpole.spoonfile.data.RecipeEntity
import com.postpole.spoonfile.data.RecipeRepository
import com.postpole.spoonfile.data.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList

private class IdleGateway : BillingGateway {
    override val updates: Flow<PurchaseUpdate> = emptyFlow()
    override val disconnects: Flow<Unit> = emptyFlow()
    override suspend fun connect() = true
    override suspend fun queryProduct(product: BillingProduct): ProductResult = ProductResult.Unavailable
    override suspend fun queryPurchases(): List<OwnedPurchase>? = emptyList()
    override fun launchPurchase(activity: Activity, product: BillingProduct) = true
    override suspend fun acknowledge(token: String) = true
}

private class RecordingAnalytics : Analytics {
    val events = CopyOnWriteArrayList<Pair<String, Map<String, Any>>>()
    override fun logEvent(name: String, params: Map<String, Any>) {
        events.add(name to params)
    }
    override fun setUserProperty(name: String, value: String?) = Unit
    override fun logScreenView(screenName: String) = Unit
    override fun recordNonFatal(throwable: Throwable) = Unit
}

/** Drives the real controller over an in-memory database; stamps are placed days away from the 7-day cutoff. */
@RunWith(RobolectricTestRunner::class)
class ProPromptControllerTest {
    @get:Rule val tmp = TemporaryFolder()

    private val day = ProPromptPolicy.DAY_MS
    private lateinit var db: AppDatabase
    private lateinit var scope: CoroutineScope
    private lateinit var controller: ProPromptController
    private val analytics = RecordingAnalytics()

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        scope = CoroutineScope(Dispatchers.Unconfined + Job())
        val dataStore = PreferenceDataStoreFactory.create(scope = scope) { File(tmp.root, "t.preferences_pb") }
        // Session 2, so cards are allowed.
        runBlocking { dataStore.edit { it[intPreferencesKey("ads_session_count")] = 2 } }
        val billing = BillingRepository(IdleGateway(), dataStore, scope, log = {})
        controller = ProPromptController(
            ads = AdsController(context, StaticAdsConfig(), ConsentManager(), billing, dataStore),
            billing = billing,
            recipes = RecipeRepository(db.recipeDao(), ImageStore(File(tmp.root, "images")), Dispatchers.Unconfined),
            settings = SettingsRepository(dataStore),
            repository = ProPromptRepository(dataStore, clock = { System.currentTimeMillis() }),
            configSource = StaticProPromptConfig(),
            analytics = analytics,
        )
    }

    @After
    fun tearDown() {
        db.close()
        scope.cancel()
    }

    private fun addCooked(uid: String, lastCookedAt: Long?) = runBlocking {
        db.recipeDao().upsertWithChildren(
            RecipeEntity(uid = uid, title = uid, createdAt = 1, updatedAt = 1, lastCookedAt = lastCookedAt),
            emptyList(), emptyList(), emptyList(),
        )
    }

    @Test
    fun onListArrival_passesCookedLast7DaysFromTheRepository() = runBlocking {
        val now = System.currentTimeMillis()
        addCooked("a", now - 1 * day)
        addCooked("b", now - 3 * day)
        addCooked("c", now - 6 * day)
        addCooked("old", now - 8 * day)

        assertTrue(controller.onListArrival(atRestPoint = true))

        assertEquals(ProPromptTrigger.COOKED_WEEK, controller.active.value)
        assertEquals("pro_prompt_shown", analytics.events.single().first)
        assertEquals("cooked_week", analytics.events.single().second["trigger"])
    }

    @Test
    fun onListArrival_eightDayOldStamp_doesNotCount() = runBlocking {
        val now = System.currentTimeMillis()
        addCooked("a", now - 1 * day)
        addCooked("b", now - 3 * day)
        addCooked("old", now - 8 * day)

        assertFalse(controller.onListArrival(atRestPoint = true))
        assertNull(controller.active.value)
    }

    @Test
    fun onListArrival_cookedCountFailure_doesNotCrashAndShowsNoCookedCard() = runBlocking {
        val now = System.currentTimeMillis()
        addCooked("a", now - 1 * day)
        addCooked("b", now - 2 * day)
        addCooked("c", now - 3 * day)
        // Break only the cooked-count query: the plain recipe count still works.
        db.openHelper.writableDatabase.execSQL("ALTER TABLE `recipes` RENAME COLUMN `lastCookedAt` TO `renamed`")

        assertFalse(controller.onListArrival(atRestPoint = true))

        assertNull(controller.active.value)
        assertTrue(analytics.events.isEmpty())
    }
}
