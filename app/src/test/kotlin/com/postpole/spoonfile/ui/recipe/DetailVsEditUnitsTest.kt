package com.postpole.spoonfile.ui.recipe

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.postpole.spoonfile.data.AppDatabase
import com.postpole.spoonfile.data.ImageStore
import com.postpole.spoonfile.data.IngredientEntity
import com.postpole.spoonfile.data.RecipeEntity
import com.postpole.spoonfile.data.RecipeRepository
import com.postpole.spoonfile.data.SettingsRepository
import com.postpole.spoonfile.domain.UnitSystem
import com.postpole.spoonfile.ui.theme.SpoonfileTheme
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
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * With Metric selected the recipe detail shows the converted line, while the Edit form (fed from the same stored
 * recipe) still shows the original text, and the stored text is unchanged.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
class DetailVsEditUnitsTest {
    @get:Rule val tmp = TemporaryFolder()
    @get:Rule val rule = createComposeRule()

    private lateinit var db: AppDatabase
    private lateinit var scope: CoroutineScope
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var recipes: RecipeRepository
    private var recipeId = 0L

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        scope = CoroutineScope(Dispatchers.Unconfined + Job())
        dataStore = PreferenceDataStoreFactory.create(scope = scope) { File(tmp.root, "t.preferences_pb") }
        recipes = RecipeRepository(db.recipeDao(), ImageStore(File(tmp.root, "images")), Dispatchers.Unconfined)
        recipeId = runBlocking {
            recipes.upsertWithChildren(
                RecipeEntity(uid = "u1", title = "Pancakes", createdAt = 1, updatedAt = 1),
                listOf(IngredientEntity(position = 0, text = "2 cups milk")),
                emptyList(),
                emptyList(),
            )
        }
    }

    @After
    fun tearDown() {
        scope.coroutineContext[Job]?.cancel()
        db.close()
        Dispatchers.resetMain()
    }

    private fun showDetail(units: UnitSystem) {
        runBlocking { SettingsRepository(dataStore).setUnitSystem(units) }
        val vm = detailViewModel(recipeId, db, recipes, dataStore, scope)
        // first() subscribes, so the WhileSubscribed state flow goes live; wait for the recipe and units to load.
        val state = runBlocking { vm.state.first { !it.loading && it.units == units } }
        rule.setContent { SpoonfileTheme { DetailContent(state, vm) } }
    }

    private fun showEditForm() {
        val details = runBlocking { recipes.observeDetails(recipeId).first() }!!
        val form = RecipeEditForm(
            title = details.recipe.title,
            ingredients = details.ingredients.joinToString("\n") { it.text },
            loaded = true,
        )
        rule.setContent {
            SpoonfileTheme {
                Column {
                    RecipeFormFields(
                        form = form,
                        categories = emptyList(),
                        onEdit = {},
                        onTitle = {},
                        onRating = {},
                        onToggleCategory = {},
                        onCreateCategory = {},
                    )
                }
            }
        }
    }

    @Test fun metric_detailShowsConvertedLine() {
        showDetail(UnitSystem.METRIC)
        rule.onNodeWithText("475 ml milk").assertExists()
        rule.onNodeWithText("2 cups milk").assertDoesNotExist()
    }

    @Test fun metric_editShowsStoredText() {
        runBlocking { SettingsRepository(dataStore).setUnitSystem(UnitSystem.METRIC) }
        showEditForm()
        rule.onNodeWithText("2 cups milk").assertExists()
        rule.onNodeWithText("475 ml milk").assertDoesNotExist()
    }

    @Test fun metric_storedTextIsUnchanged() {
        showDetail(UnitSystem.METRIC)
        val stored = runBlocking { recipes.observeDetails(recipeId).first() }!!.ingredients.map { it.text }
        assertEquals(listOf("2 cups milk"), stored)
    }
}
