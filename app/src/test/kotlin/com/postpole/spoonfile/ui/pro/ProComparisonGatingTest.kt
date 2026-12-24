package com.postpole.spoonfile.ui.pro

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.postpole.spoonfile.analytics.Analytics
import com.postpole.spoonfile.ads.AdEligibility
import com.postpole.spoonfile.ads.AdInputs
import com.postpole.spoonfile.ads.AdsConfig
import com.postpole.spoonfile.billing.BillingRepository
import com.postpole.spoonfile.data.AppDatabase
import com.postpole.spoonfile.data.ImageStore
import com.postpole.spoonfile.data.Limits
import com.postpole.spoonfile.data.MealPlanRepository
import com.postpole.spoonfile.data.RecipeEntity
import com.postpole.spoonfile.data.RecipeRepository
import com.postpole.spoonfile.data.ShoppingRepository
import com.postpole.spoonfile.ui.mealplan.MealPlanEvent
import com.postpole.spoonfile.ui.mealplan.MealPlanViewModel
import com.postpole.spoonfile.ui.recipes.RecipeListUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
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
import java.io.File

/**
 * Every row of the Free vs Pro table must be backed by a real check. The `when` over [ProFeature] is
 * exhaustive, so adding a row without adding its gate check here does not compile.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class ProComparisonGatingTest {
    @get:Rule val tmp = TemporaryFolder()

    private lateinit var db: AppDatabase
    private lateinit var scope: CoroutineScope
    private lateinit var dataStore: DataStore<Preferences>

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        scope = CoroutineScope(Dispatchers.Unconfined + Job())
        dataStore = PreferenceDataStoreFactory.create(scope = scope) { File(tmp.root, "t.preferences_pb") }
    }

    @After
    fun tearDown() {
        scope.coroutineContext[Job]?.cancel()
        db.close()
        Dispatchers.resetMain()
    }

    @Test
    fun everyListedFeatureIsReallyGated() {
        val listed = proComparisonRows(removeAdsOwned = false).map { it.feature }
        assertEquals(ProFeature.entries.toSet(), listed.toSet())
        listed.forEach { feature ->
            when (feature) {
                ProFeature.RECIPES -> assertRecipeLimitIsGated()
                ProFeature.MEAL_PLAN -> assertMealPlanIsGated()
                ProFeature.ADS -> assertAdsAreGated()
            }
        }
    }

    @Test
    fun recipeRowShowsTheRealLimit() {
        val row = proComparisonRows(false).first { it.feature == ProFeature.RECIPES }
        assertEquals(Limits.FREE_RECIPE_LIMIT, row.freeArg)
    }

    @Test
    fun adsRowIsHiddenForRemoveAdsOwners() {
        assertFalse(proComparisonRows(removeAdsOwned = true).any { it.feature == ProFeature.ADS })
    }

    private fun assertRecipeLimitIsGated() = runBlocking {
        val recipes = RecipeRepository(db.recipeDao(), ImageStore(File(tmp.root, "images")), Dispatchers.Unconfined)
        repeat(Limits.FREE_RECIPE_LIMIT) {
            recipes.upsertWithChildren(RecipeEntity(uid = "u$it", title = "R$it", createdAt = 1, updatedAt = 1), emptyList(), emptyList(), emptyList())
        }
        assertFalse(recipes.canAdd(isPro = false))
        assertTrue(recipes.canAdd(isPro = true))
        assertFalse(RecipeListUiState(count = Limits.FREE_RECIPE_LIMIT, isPro = false).canAdd)
        assertTrue(RecipeListUiState(count = Limits.FREE_RECIPE_LIMIT, isPro = true).canAdd)
    }

    private fun assertMealPlanIsGated() = runBlocking {
        val recipes = RecipeRepository(db.recipeDao(), ImageStore(File(tmp.root, "images")), Dispatchers.Unconfined)
        val billing = BillingRepository(IdleGateway(), dataStore, scope, log = {})
        val shopping = ShoppingRepository(db.shoppingDao())
        val plan = MealPlanRepository(db, db.mealPlanDao(), db.recipeDao(), shopping)
        val analytics = object : Analytics {
            override fun logEvent(name: String, params: Map<String, Any>) = Unit
            override fun setUserProperty(name: String, value: String?) = Unit
            override fun logScreenView(screenName: String) = Unit
            override fun recordNonFatal(throwable: Throwable) = Unit
        }
        val vm = MealPlanViewModel(plan, recipes, billing, analytics)
        // A free user sees only an example week; any attempt to plan is refused and sent to the Pro screen.
        vm.addRecipe(java.time.LocalDate.now(), 1L)
        val event = withContext(Dispatchers.Default) { withTimeout(10_000) { vm.events.first() } }
        assertEquals(MealPlanEvent.OpenPro, event)
    }

    private fun assertAdsAreGated() {
        val inputs = AdInputs(AdsConfig(), canRequestAds = true, sdkReady = true, adsRemoved = false)
        assertTrue(AdEligibility.banners(inputs))
        assertFalse(AdEligibility.banners(inputs.copy(adsRemoved = true)))
    }
}
