package com.postpole.spoonfile.ui.pro

import android.app.Activity
import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.postpole.spoonfile.billing.BillingGateway
import com.postpole.spoonfile.billing.BillingProduct
import com.postpole.spoonfile.billing.BillingRepository
import com.postpole.spoonfile.billing.OwnedPurchase
import com.postpole.spoonfile.billing.ProductResult
import com.postpole.spoonfile.billing.PurchaseUpdate
import com.postpole.spoonfile.data.AppDatabase
import com.postpole.spoonfile.data.ImageStore
import com.postpole.spoonfile.data.Limits
import com.postpole.spoonfile.data.RecipeEntity
import com.postpole.spoonfile.data.RecipeRepository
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
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

internal class IdleGateway : BillingGateway {
    override val updates: Flow<PurchaseUpdate> = emptyFlow()
    override val disconnects: Flow<Unit> = emptyFlow()
    override suspend fun connect() = true
    override suspend fun queryProduct(product: BillingProduct): ProductResult = ProductResult.Unavailable
    override suspend fun queryPurchases(): List<OwnedPurchase>? = emptyList()
    override fun launchPurchase(activity: Activity, product: BillingProduct) = true
    override suspend fun acknowledge(token: String) = true
}

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class ProViewModelTest {
    @get:Rule val tmp = TemporaryFolder()

    private lateinit var db: AppDatabase
    private lateinit var scope: CoroutineScope
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var recipes: RecipeRepository

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        scope = CoroutineScope(Dispatchers.Unconfined + Job())
        dataStore = PreferenceDataStoreFactory.create(scope = scope) { File(tmp.root, "t.preferences_pb") }
        recipes = RecipeRepository(db.recipeDao(), ImageStore(File(tmp.root, "images")), Dispatchers.Unconfined)
    }

    @After
    fun tearDown() {
        scope.coroutineContext[Job]?.cancel()
        db.close()
        Dispatchers.resetMain()
    }

    private fun newVm() = ProViewModel(
        BillingRepository(IdleGateway(), dataStore, scope, log = {}),
        recipes,
        SavedStateHandle(),
    )

    private suspend fun addRecipes(n: Int) {
        repeat(n) { recipes.upsertWithChildren(RecipeEntity(uid = "u$it", title = "R$it", createdAt = 1, updatedAt = 1), emptyList(), emptyList(), emptyList()) }
    }

    private suspend fun lineFor(vm: ProViewModel, expected: Int?): Int? = withContext(Dispatchers.Default) {
        // WhileSubscribed: collect once so the combine is running, then wait for the expected value.
        withTimeout(10_000) { vm.countLine.first { it == expected } }
    }

    @Test
    fun countLine_zeroRecipes() = runBlocking {
        val vm = newVm()
        assertEquals(0, lineFor(vm, 0))
    }

    @Test
    fun countLine_74Recipes() = runBlocking {
        addRecipes(74)
        assertEquals(74, lineFor(newVm(), 74))
    }

    @Test
    fun countLine_75Recipes() = runBlocking {
        addRecipes(75)
        assertEquals(Limits.FREE_RECIPE_LIMIT, lineFor(newVm(), 75))
    }

    @Test
    fun countLine_neverExceedsTheLimit() {
        assertEquals(75, proCountLine(isPro = false, count = 120))
    }

    @Test
    fun countLine_isHiddenForPro() = runBlocking {
        addRecipes(3)
        dataStore.edit { it[booleanPreferencesKey("is_pro")] = true }
        val vm = newVm()
        assertNull(lineFor(vm, null))
        assertNull(proCountLine(isPro = true, count = 3))
    }
}
