package com.postpole.spoonfile.ui.shopping

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.postpole.spoonfile.analytics.Analytics
import com.postpole.spoonfile.data.AppDatabase
import com.postpole.spoonfile.data.ImageStore
import com.postpole.spoonfile.data.IngredientEntity
import com.postpole.spoonfile.data.RecipeEntity
import com.postpole.spoonfile.data.RecipeRepository
import com.postpole.spoonfile.data.ShoppingRepository
import com.postpole.spoonfile.domain.AisleClassifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class ShoppingSuggestionsViewModelTest {
    @get:Rule val tmp = TemporaryFolder()

    private lateinit var db: AppDatabase
    private lateinit var recipes: RecipeRepository
    private lateinit var shopping: ShoppingRepository
    private lateinit var vm: ShoppingListViewModel
    private lateinit var scope: CoroutineScope
    private val events = CopyOnWriteArrayList<Pair<String, Map<String, Any>>>()

    private val analytics = object : Analytics {
        override fun logEvent(name: String, params: Map<String, Any>) {
            events.add(name to params)
        }
        override fun setUserProperty(name: String, value: String?) = Unit
        override fun logScreenView(screenName: String) = Unit
        override fun recordNonFatal(throwable: Throwable) = Unit
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        recipes = RecipeRepository(db.recipeDao(), ImageStore(File(tmp.root, "images")), Dispatchers.Unconfined)
        shopping = ShoppingRepository(db.shoppingDao())
        vm = ShoppingListViewModel(
            shopping,
            analytics,
            flowOf(false),
            { AisleClassifier(emptyMap()) },
            recipes.observeIngredientTexts(),
        )
        scope = CoroutineScope(Dispatchers.Unconfined + Job())
        scope.launch { vm.suggestions.collect { } }
    }

    @After
    fun tearDown() {
        scope.coroutineContext[Job]?.cancel()
        db.close()
        Dispatchers.resetMain()
    }

    private suspend fun addRecipe(title: String, vararg lines: String) =
        recipes.upsertWithChildren(
            RecipeEntity(uid = title, title = title, servings = 2.0, createdAt = 1, updatedAt = 1),
            lines.mapIndexed { i, t -> IngredientEntity(position = i, text = t, isHeader = t.startsWith("#")) },
            emptyList(),
            emptyList(),
        )

    private suspend fun awaitSuggestions(p: (List<String>) -> Boolean) =
        withContext(Dispatchers.Default) { withTimeout(10_000) { vm.suggestions.first(p) } }

    @Test
    fun suggestions_followTheText_andEmptyHidesThem() = runTest {
        addRecipe("Soup", "# Veg", "2 onions, diced", "1 carrot")
        vm.onQueryChange("on")
        assertEquals(listOf("onions"), awaitSuggestions { it.isNotEmpty() })
        vm.onQueryChange("ca")
        assertEquals(listOf("carrot"), awaitSuggestions { it == listOf("carrot") })
        vm.onQueryChange("")
        assertEquals(emptyList<String>(), awaitSuggestions { it.isEmpty() })
    }

    @Test
    fun suggestions_excludeItemsOnTheList_andReturnWhenRemoved() = runTest {
        addRecipe("Soup", "2 onions", "1 oat bar")
        shopping.addByHand("1 onion")
        vm.onQueryChange("o")
        assertEquals(listOf("oat bar"), awaitSuggestions { "onions" !in it && it.isNotEmpty() })
        vm.removeItem(db.shoppingDao().getAll().single().id)
        // The removed item (and the recipe's onions) are suggested again.
        assertEquals(listOf("oat bar", "onion", "onions"), awaitSuggestions { "onion" in it })
    }

    @Test
    fun suggestionTap_logsEventWithNoParams() {
        vm.onSuggestionTap()
        assertEquals(listOf("shopping_suggestion_tap" to emptyMap<String, Any>()), events.toList())
    }
}
