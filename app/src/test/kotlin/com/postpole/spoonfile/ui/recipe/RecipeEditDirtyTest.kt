package com.postpole.spoonfile.ui.recipe

import android.app.Activity
import android.content.Context
import android.os.Bundle
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.postpole.spoonfile.billing.BillingGateway
import com.postpole.spoonfile.billing.BillingRepository
import com.postpole.spoonfile.billing.OwnedPurchase
import com.postpole.spoonfile.billing.ProductResult
import com.postpole.spoonfile.billing.PurchaseUpdate
import com.postpole.spoonfile.data.AppDatabase
import com.postpole.spoonfile.data.ImageStore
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
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

private class DirtyNoopGateway : BillingGateway {
    override val updates: Flow<PurchaseUpdate> = emptyFlow()
    override val disconnects: Flow<Unit> = emptyFlow()
    override suspend fun connect() = true
    override suspend fun queryProduct(product: com.postpole.spoonfile.billing.BillingProduct): ProductResult = ProductResult.Unavailable
    override suspend fun queryPurchases(): List<OwnedPurchase>? = emptyList()
    override fun launchPurchase(activity: Activity, product: com.postpole.spoonfile.billing.BillingProduct) = true
    override suspend fun acknowledge(token: String) = true
}

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class RecipeEditDirtyTest {
    @get:Rule val tmp = TemporaryFolder()

    private lateinit var db: AppDatabase
    private lateinit var repo: RecipeRepository
    private lateinit var scope: CoroutineScope
    private lateinit var billing: BillingRepository

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        repo = RecipeRepository(db.recipeDao(), ImageStore(File(tmp.root, "images")), Dispatchers.Unconfined)
        scope = CoroutineScope(Dispatchers.Unconfined + Job())
        val dataStore = PreferenceDataStoreFactory.create(scope = scope) { File(tmp.root, "t.preferences_pb") }
        billing = BillingRepository(DirtyNoopGateway(), dataStore, scope, log = {})
    }

    @After
    fun tearDown() {
        scope.coroutineContext[Job]?.cancel()
        db.close()
        Dispatchers.resetMain()
    }

    private fun newVm(handle: SavedStateHandle) = RecipeEditViewModel(handle, repo, db.categoryDao(), billing)

    private suspend fun seed(): Long {
        val dir = File(tmp.root, "images").also { it.mkdirs() }
        val file = File(dir, "photo.jpg").also { it.writeText("x") }
        return repo.upsertWithChildren(
            RecipeEntity(uid = "orig", title = "Original", imageFile = file.name, createdAt = 5, updatedAt = 5),
            emptyList(), emptyList(), emptyList(),
        )
    }

    @Test
    fun newRecipeStartsCleanAndTitleChangeIsDirty() = runBlocking {
        val vm = newVm(SavedStateHandle())
        assertFalse(vm.isDirty.value)
        vm.setTitle("Soup")
        assertTrue(vm.isDirty.value)
        vm.setTitle("")
        assertFalse(vm.isDirty.value)
    }

    @Test
    fun existingRecipeIsDirtyOnlyAfterAChange() = runBlocking {
        val id = seed()
        val vm = newVm(SavedStateHandle(mapOf("id" to id)))
        withTimeout(5_000) { vm.form.first { it.loaded } }
        assertFalse(vm.isDirty.value)
        vm.setTitle("Changed")
        withTimeout(5_000) { vm.isDirty.first { it } }
        assertTrue(vm.isDirty.value)
    }

    @Test
    fun restoredDraftOfExistingRecipeIsDirtyAgainstDatabase() = runBlocking {
        val id = seed()
        val handle = SavedStateHandle(mapOf("id" to id)).apply {
            set(
                "edit_draft",
                Bundle().apply {
                    putString("title", "Edited")
                    putString("image", "photo.jpg")
                },
            )
        }
        val vm = newVm(handle)
        withTimeout(5_000) { vm.form.first { it.loaded } }
        withTimeout(5_000) { vm.isDirty.first { it } }
        assertTrue(vm.isDirty.value)
    }

    @Test
    fun contentEqualsIgnoresTitleErrorLoadedAndSaving() {
        val a = RecipeEditForm(title = "T")
        val b = a.copy(titleError = true, loaded = true, saving = true)
        assertTrue(a.contentEquals(b))
        assertFalse(a.contentEquals(a.copy(rating = 3)))
        assertFalse(a.contentEquals(a.copy(categoryIds = setOf(1L))))
    }

    @Test
    fun discardOnCleanFormStillKeepsSavedPhoto() = runBlocking {
        val id = seed()
        val vm = newVm(SavedStateHandle(mapOf("id" to id)))
        withTimeout(5_000) { vm.form.first { it.loaded } }
        assertFalse(vm.isDirty.value)
        vm.discard {}
        assertTrue(File(tmp.root, "images/photo.jpg").exists())
    }
}
