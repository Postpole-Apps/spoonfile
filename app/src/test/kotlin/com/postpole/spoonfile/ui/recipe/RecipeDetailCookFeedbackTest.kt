package com.postpole.spoonfile.ui.recipe

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.postpole.spoonfile.analytics.AnalyticsEvents
import com.postpole.spoonfile.analytics.AnalyticsParams
import com.postpole.spoonfile.data.AppDatabase
import com.postpole.spoonfile.data.ImageStore
import com.postpole.spoonfile.data.IngredientEntity
import com.postpole.spoonfile.data.RecipeEntity
import com.postpole.spoonfile.data.RecipeRepository
import com.postpole.spoonfile.data.SettingsRepository
import com.postpole.spoonfile.data.StepEntity
import com.postpole.spoonfile.ui.share.ShareSource
import com.postpole.spoonfile.ui.share.ShareViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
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
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class RecipeDetailCookFeedbackTest {
    @get:Rule val tmp = TemporaryFolder()

    private lateinit var db: AppDatabase
    private lateinit var scope: CoroutineScope
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var recipes: RecipeRepository
    private lateinit var analytics: RecordedAnalytics
    private lateinit var signals: CountingSignals
    private var recipeId = 0L

    private val day = LocalDate.of(2026, 11, 26)
    private val format: (String, String) -> String = { d, n -> "$d: $n" }

    @Before
    fun setUp() = kotlinx.coroutines.runBlocking {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        scope = CoroutineScope(Dispatchers.Unconfined + Job())
        dataStore = PreferenceDataStoreFactory.create(scope = scope) { File(tmp.root, "t.preferences_pb") }
        recipes = RecipeRepository(db.recipeDao(), ImageStore(File(tmp.root, "images")), Dispatchers.Unconfined)
        analytics = RecordedAnalytics()
        signals = CountingSignals()
        recipeId = recipes.upsertWithChildren(
            RecipeEntity(uid = "u1", title = "Soup", notes = "Old note", rating = 2, createdAt = 1, updatedAt = 111),
            listOf(IngredientEntity(position = 0, text = "1 onion")),
            listOf(StepEntity(position = 0, text = "Chop")),
            emptyList(),
        )
    }

    @After
    fun tearDown() {
        scope.coroutineContext[Job]?.cancel()
        db.close()
        Dispatchers.resetMain()
    }

    private fun newVm() = detailViewModel(recipeId, db, recipes, dataStore, scope, analytics, signals).also { it.today = { day } }

    private suspend fun RecipeDetailViewModel.save(rating: Int, note: String) {
        val done = CompletableDeferred<Unit>()
        saveCookFeedback(rating, note, format) { done.complete(Unit) }
        withContext(Dispatchers.Default) { withTimeout(10_000) { done.await() } }
    }

    private suspend fun details() = recipes.observeDetails(recipeId).first()!!

    private fun events(name: String) = analytics.events.toList().filter { it.first == name }

    @Test
    fun saveCookFeedback_setsRatingAndAppendsNote_keepsUpdatedAtAndChildren() = runTest {
        val vm = newVm()
        recipes.markCooked(recipeId, 5_000)
        val before = details()
        vm.save(4, "less salt")

        val after = details()
        val date = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).format(day)
        assertEquals(4, after.recipe.rating)
        assertEquals("Old note\n\n$date: less salt", after.recipe.notes)
        assertEquals(before.recipe.updatedAt, after.recipe.updatedAt)
        assertEquals(5_000L, after.recipe.lastCookedAt)
        assertEquals(before.ingredients.map { it.id }, after.ingredients.map { it.id })
        assertEquals(before.steps.map { it.id }, after.steps.map { it.id })
        val saved = events(AnalyticsEvents.COOK_FEEDBACK_SAVED)
        assertEquals(1, saved.size)
        assertEquals("rating_and_note", saved[0].second[AnalyticsParams.FIELDS])
    }

    @Test
    fun saveCookFeedback_noChange_noWriteNoEvent() = runTest {
        val vm = newVm()
        val before = details().recipe
        vm.save(2, "   ")

        assertEquals(before, details().recipe)
        assertTrue(events(AnalyticsEvents.COOK_FEEDBACK_SAVED).isEmpty())
    }

    @Test
    fun saveCookFeedback_ratingOutOfRange_isClamped() = runTest {
        val vm = newVm()
        vm.save(7, "")
        assertEquals(5, details().recipe.rating)
        vm.save(-1, "")
        assertEquals(0, details().recipe.rating)
        assertEquals(listOf("rating", "rating"), events(AnalyticsEvents.COOK_FEEDBACK_SAVED).map { it.second[AnalyticsParams.FIELDS] })
    }

    @Test
    fun skipCookFeedback_logsMethod() = runTest {
        val vm = newVm()
        vm.skipCookFeedback("skip")
        vm.skipCookFeedback("swipe")

        val methods = events(AnalyticsEvents.COOK_FEEDBACK_SKIPPED).map { it.second[AnalyticsParams.METHOD] }
        assertEquals(listOf("skip", "swipe"), methods)
        assertEquals(2, details().recipe.rating)
    }

    @Test
    fun sharingFromFeedback_neitherSavesNorSkips_andLogsOnlyTheShareEvent() = runTest {
        val vm = newVm()
        val before = details().recipe
        val shareVm = ShareViewModel(SettingsRepository(dataStore), analytics)

        shareVm.prepareImage("Cooked with Spoonfile")

        assertEquals(before, details().recipe)
        assertTrue(events(AnalyticsEvents.COOK_FEEDBACK_SAVED).isEmpty())
        assertTrue(events(AnalyticsEvents.COOK_FEEDBACK_SKIPPED).isEmpty())
        val logged = analytics.events.toList()
        assertEquals(listOf(AnalyticsEvents.SHARE), logged.map { it.first })
        assertEquals(ShareSource.RECIPE_IMAGE.id, logged.single().second[AnalyticsParams.CONTENT_TYPE])
        assertEquals(setOf(AnalyticsParams.CONTENT_TYPE, AnalyticsParams.FOOTER), logged.single().second.keys)

        // The sheet can still be saved afterwards.
        vm.save(5, "great")
        assertEquals(5, details().recipe.rating)
    }

    @Test
    fun onCookCompleted_stillRecordsEngagedOnce() = runTest {
        val vm = newVm()
        vm.onCookCompleted()
        vm.save(5, "great")

        assertEquals(1, signals.engaged.get())
        assertTrue(details().recipe.lastCookedAt != null)
    }
}
