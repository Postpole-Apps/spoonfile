package com.postpole.spoonfile.ui.recipe

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.postpole.spoonfile.data.AppDatabase
import com.postpole.spoonfile.data.ImageStore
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class RecipeDetailDeleteUndoTest {
    @get:Rule val tmp = TemporaryFolder()

    private lateinit var db: AppDatabase
    private lateinit var scope: CoroutineScope
    private lateinit var recipes: RecipeRepository
    private lateinit var images: File
    private lateinit var vm1: RecipeDetailViewModel
    private lateinit var vm2: RecipeDetailViewModel
    private lateinit var photo1: File
    private var id1 = 0L
    private var id2 = 0L

    @Before
    fun setUp() = runBlocking {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        scope = CoroutineScope(Dispatchers.Unconfined + Job())
        val dataStore = PreferenceDataStoreFactory.create(scope = scope) { File(tmp.root, "t.preferences_pb") }
        images = File(tmp.root, "images").also { it.mkdirs() }
        recipes = RecipeRepository(db.recipeDao(), ImageStore(images), Dispatchers.Unconfined)
        photo1 = File(images, "one.jpg").also { it.writeText("x") }
        id1 = recipes.upsertWithChildren(
            RecipeEntity(uid = "1", title = "One", imageFile = photo1.name, createdAt = 1, updatedAt = 1),
            emptyList(), emptyList(), emptyList(),
        )
        id2 = recipes.upsertWithChildren(
            RecipeEntity(uid = "2", title = "Two", createdAt = 1, updatedAt = 1),
            emptyList(), emptyList(), emptyList(),
        )
        vm1 = detailViewModel(id1, db, recipes, dataStore, scope)
        vm2 = detailViewModel(id2, db, recipes, dataStore, scope)
    }

    @After
    fun tearDown() {
        scope.coroutineContext[Job]?.cancel()
        db.close()
        Dispatchers.resetMain()
    }

    @Test
    fun confirmedDelete_leavesScreenButRemovesNothingYet() = runBlocking {
        var left = 0
        vm1.delete { left++ }

        assertEquals(1, left)
        assertEquals(id1, recipes.pendingDelete.value)
        assertNotNull(recipes.observeDetails(id1).first())
        assertTrue(photo1.exists())
    }

    @Test
    fun undo_keepsEverythingAsBefore() = runBlocking {
        val before = recipes.observeDetails(id1).first()
        vm1.delete {}
        recipes.undoDelete(id1)
        recipes.commitDelete(id1)

        assertEquals(before, recipes.observeDetails(id1).first())
        assertTrue(photo1.exists())
        assertNull(recipes.pendingDelete.value)
    }

    @Test
    fun commitAfterTimeout_removesRowAndPhoto() = runBlocking {
        vm1.delete {}
        recipes.commitDelete(id1)

        assertNull(recipes.observeDetails(id1).first())
        assertFalse(photo1.exists())
    }

    @Test
    fun secondDelete_commitsTheFirst() = runBlocking {
        vm1.delete {}
        vm2.delete {}

        // The view model launches the commit; Room finishes it on its own executor.
        kotlinx.coroutines.withTimeout(5_000) {
            while (recipes.observeDetails(id1).first() != null) kotlinx.coroutines.delay(10)
        }
        assertNull(recipes.observeDetails(id1).first())
        assertFalse(photo1.exists())
        assertNotNull(recipes.observeDetails(id2).first())
        assertEquals(id2, recipes.pendingDelete.value)
    }
}
