package com.postpole.spoonfile.ui.recipe

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.postpole.spoonfile.analytics.AnalyticsEvents
import com.postpole.spoonfile.analytics.AnalyticsParams
import com.postpole.spoonfile.data.AppDatabase
import com.postpole.spoonfile.data.ImageStore
import com.postpole.spoonfile.data.Limits
import com.postpole.spoonfile.data.RecipeEntity
import com.postpole.spoonfile.data.RecipeRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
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
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class RecipeDetailDuplicateTest {
    @get:Rule val tmp = TemporaryFolder()

    private lateinit var db: AppDatabase
    private lateinit var scope: CoroutineScope
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var recipes: RecipeRepository
    private lateinit var analytics: RecordedAnalytics
    private lateinit var signals: CountingSignals
    private var firstId = 0L

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        scope = CoroutineScope(Dispatchers.Unconfined + Job())
        dataStore = PreferenceDataStoreFactory.create(scope = scope) { File(tmp.root, "t.preferences_pb") }
        recipes = RecipeRepository(db.recipeDao(), ImageStore(File(tmp.root, "images")), Dispatchers.Unconfined)
        analytics = RecordedAnalytics()
        signals = CountingSignals()
    }

    @After
    fun tearDown() {
        scope.coroutineContext[Job]?.cancel()
        db.close()
        Dispatchers.resetMain()
    }

    private fun seed(count: Int, image: String? = null) = runBlocking {
        repeat(count) { i ->
            val id = recipes.upsertWithChildren(
                RecipeEntity(
                    uid = "u$i",
                    title = "R$i",
                    imageFile = if (i == 0) image else null,
                    createdAt = 1,
                    updatedAt = 1,
                ),
                emptyList(),
                emptyList(),
                emptyList(),
            )
            if (i == 0) firstId = id
        }
    }

    private fun vm() =
        detailViewModel(firstId, db, recipes, dataStore, scope, analytics, signals).also { it.clock = { 42L } }

    private fun count() = runBlocking { db.recipeDao().countNow() }

    private fun setPro(value: Boolean) = runBlocking { dataStore.edit { it[booleanPreferencesKey("is_pro")] = value } }

    private class Outcome {
        val created = CopyOnWriteArrayList<Long>()
        val cap = AtomicInteger()
        val failed = AtomicInteger()
    }

    private fun RecipeDetailViewModel.run(o: Outcome) =
        duplicate({ "$it (copy)" }, { o.created += it }, { o.cap.incrementAndGet() }, { o.failed.incrementAndGet() })

    private fun awaitTrue(condition: () -> Boolean) {
        val end = System.currentTimeMillis() + 10_000
        while (!condition() && System.currentTimeMillis() < end) Thread.sleep(20)
    }

    @Test
    fun freeUser_74Recipes_duplicateCreatesOne() {
        seed(Limits.FREE_RECIPE_LIMIT - 1)
        val o = Outcome()
        vm().run(o)
        awaitTrue { o.created.size == 1 }
        assertEquals(Limits.FREE_RECIPE_LIMIT, count())
        assertEquals(1, o.created.size)
        assertEquals(0, o.cap.get())
        val copy = runBlocking { recipes.observeDetails(o.created[0]).first()!!.recipe }
        assertEquals("R0 (copy)", copy.title)
        assertEquals(42L, copy.createdAt)
        // The next attempt is at the cap.
        vm().run(o)
        awaitTrue { o.cap.get() == 1 }
        assertEquals(1, o.cap.get())
    }

    @Test
    fun freeUser_75Recipes_opensPro_recordsHardGate_noWrite() {
        seed(Limits.FREE_RECIPE_LIMIT)
        val o = Outcome()
        vm().run(o)
        awaitTrue { o.cap.get() == 1 }
        assertEquals(1, o.cap.get())
        assertTrue(o.created.isEmpty())
        assertEquals(Limits.FREE_RECIPE_LIMIT, count())
        assertEquals(1, signals.hardGates.get())
        assertEquals(0, signals.engaged.get())
    }

    @Test
    fun freeUser_76Recipes_opensPro() {
        seed(Limits.FREE_RECIPE_LIMIT + 1)
        val o = Outcome()
        vm().run(o)
        awaitTrue { o.cap.get() == 1 }
        assertEquals(1, o.cap.get())
        assertEquals(Limits.FREE_RECIPE_LIMIT + 1, count())
    }

    @Test
    fun proUser_atAnyCount_duplicates() {
        seed(Limits.FREE_RECIPE_LIMIT + 5)
        setPro(true)
        val o = Outcome()
        vm().run(o)
        awaitTrue { o.created.size == 1 }
        assertEquals(1, o.created.size)
        assertEquals(0, o.cap.get())
        assertEquals(0, signals.hardGates.get())
    }

    @Test
    fun revokedPro_over75_opensPro() {
        seed(Limits.FREE_RECIPE_LIMIT + 5)
        setPro(true)
        setPro(false)
        val o = Outcome()
        vm().run(o)
        awaitTrue { o.cap.get() == 1 }
        assertEquals(1, o.cap.get())
    }

    @Test
    fun doubleTap_createsOneCopy() {
        seed(1)
        val o = Outcome()
        val vm = vm()
        vm.run(o)
        vm.run(o)
        awaitTrue { o.created.size >= 1 }
        Thread.sleep(200)
        assertEquals(2, count())
        assertEquals(1, o.created.size)
    }

    @Test
    fun duplicate_logsRecipeDuplicatedWithHasPhoto() {
        File(tmp.root, "images").mkdirs()
        File(tmp.root, "images/p.jpg").writeBytes(byteArrayOf(1))
        seed(1, image = "p.jpg")
        val o = Outcome()
        vm().run(o)
        awaitTrue { analytics.events.any { it.first == AnalyticsEvents.RECIPE_DUPLICATED } }
        val logged = analytics.events.toList().filter { it.first == AnalyticsEvents.RECIPE_DUPLICATED }
        assertEquals(1, logged.size)
        assertEquals(mapOf<String, Any>(AnalyticsParams.HAS_PHOTO to true), logged[0].second)
    }

    @Test
    fun duplicate_recordsNoEngagedSignal() {
        // The ViewModel has no ReviewPrompter dependency; a copy must not count as an engaged milestone either.
        seed(1)
        val o = Outcome()
        vm().run(o)
        awaitTrue { o.created.size == 1 }
        assertEquals(0, signals.engaged.get())
        assertEquals(0, signals.hardGates.get())
    }
}
