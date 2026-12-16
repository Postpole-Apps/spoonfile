package com.postpole.spoonfile.ui.recipe

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.postpole.spoonfile.R
import com.postpole.spoonfile.data.AppDatabase
import com.postpole.spoonfile.data.ImageStore
import com.postpole.spoonfile.data.IngredientEntity
import com.postpole.spoonfile.data.RecipeEntity
import com.postpole.spoonfile.data.RecipeRepository
import com.postpole.spoonfile.data.RecipeWithDetails
import com.postpole.spoonfile.data.StepEntity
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
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Tablet / landscape layouts: two columns on recipe detail and a side panel in Cook mode at 600dp or wider. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WideLayoutTest {
    @get:Rule val tmp = TemporaryFolder()
    @get:Rule val rule = createComposeRule()

    private lateinit var db: AppDatabase
    private lateinit var scope: CoroutineScope
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var recipes: RecipeRepository
    private var recipeId = 0L
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        scope = CoroutineScope(Dispatchers.Unconfined + Job())
        dataStore = PreferenceDataStoreFactory.create(scope = scope) { File(tmp.root, "t.preferences_pb") }
        recipes = RecipeRepository(db.recipeDao(), ImageStore(File(tmp.root, "images")), Dispatchers.Unconfined)
        recipeId = runBlocking {
            recipes.upsertWithChildren(
                RecipeEntity(uid = "u1", title = "Pancakes", createdAt = 1, updatedAt = 1),
                listOf(IngredientEntity(position = 0, text = "2 cups milk")),
                listOf(StepEntity(position = 0, text = "Whisk the batter")),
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

    private fun showDetail() {
        val vm = detailViewModel(recipeId, db, recipes, dataStore, scope)
        val state = runBlocking { vm.state.first { !it.loading } }
        rule.setContent { SpoonfileTheme { DetailContent(state, vm) } }
    }

    private val cookDetails = RecipeWithDetails(
        RecipeEntity(id = 1, uid = "u", title = "Pancakes", createdAt = 0, updatedAt = 0),
        listOf(IngredientEntity(id = 1, position = 0, text = "2 cups milk")),
        listOf(StepEntity(id = 1, position = 0, text = "Whisk the eggs")),
        emptyList(),
    )
    private val cookPages = listOf(CookPage(1, "Whisk the eggs", null), CookPage(2, "Fold in the ricotta", null))

    private fun showCook() {
        rule.setContent {
            SpoonfileTheme(darkTheme = false) {
                CookPager(cookDetails, cookPages, 1.0, Color.White, Color.Black, {}, {}, { _, _ -> }, {})
            }
        }
    }

    private fun assertCookButtonsShown() {
        listOf(R.string.cook_next, R.string.cook_ingredients, R.string.cook_back).forEach {
            rule.onNodeWithText(context.getString(it)).assertIsDisplayed()
        }
    }

    @Config(sdk = [34], qualifiers = "w840dp-h900dp")
    @Test fun detail_wide_showsIngredientsAndStepsAsTwoColumns() {
        showDetail()
        rule.onNodeWithTag(DETAIL_INGREDIENTS_COLUMN).assertIsDisplayed()
        rule.onNodeWithTag(DETAIL_STEPS_COLUMN).assertIsDisplayed()
        rule.onNodeWithText("2 cups milk").assertIsDisplayed()
        rule.onNodeWithText("Whisk the batter").assertIsDisplayed()
    }

    @Config(sdk = [34], qualifiers = "w360dp-h800dp")
    @Test fun detail_narrow_keepsTheSingleColumn() {
        showDetail()
        rule.onNodeWithTag(DETAIL_INGREDIENTS_COLUMN).assertDoesNotExist()
        rule.onNodeWithTag(DETAIL_STEPS_COLUMN).assertDoesNotExist()
        rule.onNodeWithText("2 cups milk").assertIsDisplayed()
    }

    @Config(sdk = [34], qualifiers = "w840dp-h900dp")
    @Test fun cook_wide_ingredientsOpenAsASidePanelAndButtonsStayShown() {
        showCook()
        rule.onNodeWithTag(COOK_INGREDIENTS_PANEL).assertDoesNotExist()
        rule.onNodeWithText(context.getString(R.string.cook_ingredients)).performClick()
        rule.onNodeWithTag(COOK_INGREDIENTS_PANEL).assertIsDisplayed()
        rule.onNodeWithText("2 cups milk").assertIsDisplayed()
        rule.onNodeWithText("Whisk the eggs").assertIsDisplayed()
        assertCookButtonsShown()
    }

    @Config(sdk = [34], qualifiers = "w360dp-h800dp")
    @Test fun cook_narrow_ingredientsStayInTheSheet() {
        showCook()
        rule.onNodeWithText(context.getString(R.string.cook_ingredients)).performClick()
        rule.onNodeWithTag(COOK_INGREDIENTS_PANEL).assertDoesNotExist()
        rule.onNodeWithText("2 cups milk").assertIsDisplayed()
    }
}
