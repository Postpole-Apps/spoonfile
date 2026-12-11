package com.postpole.spoonfile.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.postpole.spoonfile.domain.CookTextSize
import com.postpole.spoonfile.domain.UnitSystem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SettingsRepositoryTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val scopes = mutableListOf<CoroutineScope>()

    private fun openStore(file: File): DataStore<Preferences> {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scopes += scope
        return PreferenceDataStoreFactory.create(scope = scope) { file }
    }

    /** Closes the "running app" so the same file can be opened again, like a process restart. */
    private suspend fun restart() {
        scopes.forEach { it.coroutineContext[Job]!!.cancelAndJoin() }
        scopes.clear()
    }

    @After
    fun tearDown() = runBlocking { restart() }

    @Test
    fun shareFooter_defaultsToTrue() = runBlocking {
        val repo = SettingsRepository(openStore(File(tmp.root, "prefs.preferences_pb")))
        assertEquals(true, repo.shareFooter.first())
    }

    @Test
    fun shareFooter_persistsFalse() = runBlocking {
        val file = File(tmp.root, "prefs.preferences_pb")
        SettingsRepository(openStore(file)).setShareFooter(false)
        restart()
        assertEquals(false, SettingsRepository(openStore(file)).shareFooter.first())
    }

    @Test
    fun defaultThemeIsSystemWhenNothingIsStored() = runBlocking {
        val repo = SettingsRepository(openStore(File(tmp.root, "prefs.preferences_pb")))
        assertEquals(ThemeMode.SYSTEM, repo.themeMode.first())
    }

    @Test
    fun recipeSort_defaultsToRecent() = runBlocking {
        val repo = SettingsRepository(openStore(File(tmp.root, "prefs.preferences_pb")))
        assertEquals(RecipeSort.RECENT, repo.recipeSort.first())
    }

    @Test
    fun recipeSort_savedSortSurvivesARestart() = runBlocking {
        val file = File(tmp.root, "prefs.preferences_pb")
        for (sort in RecipeSort.entries) {
            SettingsRepository(openStore(file)).setRecipeSort(sort)
            restart()
            assertEquals(sort, SettingsRepository(openStore(file)).recipeSort.first())
            restart()
        }
    }

    @Test
    fun recipeSort_unknownStoredValue_fallsBackToRecent() = runBlocking {
        val store = openStore(File(tmp.root, "prefs.preferences_pb"))
        val repo = SettingsRepository(store)
        for (bad in listOf("BOGUS", "")) {
            store.edit { it[stringPreferencesKey("recipe_sort")] = bad }
            assertEquals(RecipeSort.RECENT, repo.recipeSort.first())
        }
    }

    @Test
    fun recipeGrid_defaultsToFalse() = runBlocking {
        val repo = SettingsRepository(openStore(File(tmp.root, "prefs.preferences_pb")))
        assertEquals(false, repo.recipeGrid.first())
    }

    @Test
    fun recipeGrid_savedValueSurvivesARestart() = runBlocking {
        val file = File(tmp.root, "prefs.preferences_pb")
        SettingsRepository(openStore(file)).setRecipeGrid(true)
        restart()
        assertEquals(true, SettingsRepository(openStore(file)).recipeGrid.first())
    }

    @Test
    fun shoppingGroupByAisle_defaultsToTrue() = runBlocking {
        val repo = SettingsRepository(openStore(File(tmp.root, "prefs.preferences_pb")))
        assertEquals(true, repo.shoppingGroupByAisle.first())
    }

    @Test
    fun shoppingGroupByAisle_offSurvivesARestart() = runBlocking {
        val file = File(tmp.root, "prefs.preferences_pb")
        SettingsRepository(openStore(file)).setShoppingGroupByAisle(false)
        restart()
        assertEquals(false, SettingsRepository(openStore(file)).shoppingGroupByAisle.first())
    }

    @Test
    fun unitSystem_defaultsToAsWritten() = runBlocking {
        val repo = SettingsRepository(openStore(File(tmp.root, "prefs.preferences_pb")))
        assertEquals(UnitSystem.AS_WRITTEN, repo.unitSystem.first())
    }

    @Test
    fun unitSystem_savedChoiceSurvivesARestart() = runBlocking {
        val file = File(tmp.root, "prefs.preferences_pb")
        for (system in UnitSystem.entries) {
            SettingsRepository(openStore(file)).setUnitSystem(system)
            restart()
            assertEquals(system, SettingsRepository(openStore(file)).unitSystem.first())
            restart()
        }
    }

    @Test
    fun unitSystem_unknownStoredValue_fallsBackToAsWritten() = runBlocking {
        val store = openStore(File(tmp.root, "prefs.preferences_pb"))
        val repo = SettingsRepository(store)
        for (bad in listOf("BOGUS", "")) {
            store.edit { it[stringPreferencesKey("unit_system")] = bad }
            assertEquals(UnitSystem.AS_WRITTEN, repo.unitSystem.first())
        }
    }

    @Test
    fun cookTextSize_defaultsToNormal() = runBlocking {
        val repo = SettingsRepository(openStore(File(tmp.root, "prefs.preferences_pb")))
        assertEquals(CookTextSize.NORMAL, repo.cookTextSize.first())
    }

    @Test
    fun cookTextSize_savedChoiceSurvivesARestart() = runBlocking {
        val file = File(tmp.root, "prefs.preferences_pb")
        for (size in CookTextSize.entries) {
            SettingsRepository(openStore(file)).setCookTextSize(size)
            restart()
            assertEquals(size, SettingsRepository(openStore(file)).cookTextSize.first())
            restart()
        }
    }

    @Test
    fun cookTextSize_unknownStoredValue_fallsBackToNormal() = runBlocking {
        val store = openStore(File(tmp.root, "prefs.preferences_pb"))
        val repo = SettingsRepository(store)
        for (bad in listOf("BOGUS", "")) {
            store.edit { it[stringPreferencesKey("cook_text_size")] = bad }
            assertEquals(CookTextSize.NORMAL, repo.cookTextSize.first())
        }
    }

    @Test
    fun savedThemeSurvivesARestart()= runBlocking {
        val file = File(tmp.root, "prefs.preferences_pb")
        for (mode in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) {
            SettingsRepository(openStore(file)).setThemeMode(mode)
            restart()
            assertEquals(mode, SettingsRepository(openStore(file)).themeMode.first())
            restart()
        }
    }
}
