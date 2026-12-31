package com.postpole.spoonfile.data

import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.postpole.spoonfile.analytics.CrashReporter
import com.postpole.spoonfile.analytics.CrashTags
import com.postpole.spoonfile.analytics.NoOpCrashReporter
import com.postpole.spoonfile.domain.CookTextSize
import com.postpole.spoonfile.domain.UnitSystem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** When to show the monthly "back up your recipes" banner on the Recipes screen. */
object BackupNudge {
    const val MIN_RECIPES = 10
    const val INTERVAL_MS = 30L * 24 * 60 * 60 * 1000

    /**
     * True when reminders are on, there are at least [MIN_RECIPES] recipes, and the last export (zip
     * backup or recipe file) is more than 30 days old or has never happened. A dismissed banner stays
     * hidden for the same 30 days.
     */
    fun shouldShow(
        remindEnabled: Boolean,
        recipeCount: Int,
        lastExportAt: Long?,
        dismissedAt: Long?,
        now: Long,
    ): Boolean {
        if (!remindEnabled || recipeCount < MIN_RECIPES) return false
        if (lastExportAt != null && now - lastExportAt <= INTERVAL_MS) return false
        if (dismissedAt != null && now - dismissedAt <= INTERVAL_MS) return false
        return true
    }
}

/**
 * Resets only the settings file to defaults when it cannot be parsed. Recipes (Room) and photos are never touched.
 * Reports once through [reporter] under a fixed tag; the exception text is never sent.
 */
fun settingsCorruptionHandler(reporter: CrashReporter): ReplaceFileCorruptionHandler<Preferences> =
    ReplaceFileCorruptionHandler { e ->
        reporter.recordNonFatal(CrashTags.SETTINGS_CORRUPT, e)
        emptyPreferences()
    }

/** The store's data, where an [IOException] on read yields defaults (empty preferences) instead of crashing. */
internal fun DataStore<Preferences>.safeData(reporter: CrashReporter): Flow<Preferences> =
    data.catch { e ->
        if (e !is IOException) throw e
        reporter.recordNonFatal(CrashTags.SETTINGS_IO, e)
        emit(emptyPreferences())
    }

@Singleton
class SettingsRepository @Inject constructor(
    private val dataStore: DataStore<Preferences>,
    crashReporter: CrashReporter = NoOpCrashReporter,
) {
    private val safeData: Flow<Preferences> = dataStore.safeData(crashReporter)

    val themeMode: Flow<ThemeMode> = safeData.map { prefs ->
        prefs[THEME_MODE]?.let { name -> ThemeMode.entries.firstOrNull { it.name == name } } ?: ThemeMode.SYSTEM
    }

    /** Time of the last "Back up now" `.zip`, or null if never. */
    val lastBackupAt: Flow<Long?> = safeData.map { it[LAST_BACKUP_AT] }

    /** Time of the last backup or recipe-file export, whichever is newer, or null if never. */
    val lastExportAt: Flow<Long?> = safeData.map { prefs ->
        listOfNotNull(prefs[LAST_BACKUP_AT], prefs[LAST_RECIPE_FILE_AT]).maxOrNull()
    }

    val remindBackup: Flow<Boolean> = safeData.map { it[REMIND_BACKUP] ?: true }

    /** True (default) when shared text ends with the "Shared from Spoonfile" line and Play link. */
    val shareFooter: Flow<Boolean> = safeData.map { it[SHARE_FOOTER] ?: true }

    val nudgeDismissedAt: Flow<Long?> = safeData.map { it[NUDGE_DISMISSED_AT] }

    /** The Recipes list sort, kept between launches. Unknown stored values read as Recent. */
    val recipeSort: Flow<RecipeSort> = safeData.map { RecipeSort.fromStored(it[RECIPE_SORT]) }

    /** True when the Recipes list is shown as a grid. */
    val recipeGrid: Flow<Boolean> = safeData.map { it[RECIPE_GRID] ?: false }

    /** How ingredient amounts are displayed; unknown stored values read as "As written". */
    val unitSystem: Flow<UnitSystem> = safeData.map { UnitSystem.fromStored(it[UNIT_SYSTEM]) }

    /** True (default) when the shopping list is grouped by store section. */
    val shoppingGroupByAisle: Flow<Boolean> = safeData.map { it[SHOPPING_GROUP_BY_AISLE] ?: true }

    /** Cook mode text size, shared across recipes; unknown stored values read as Normal. */
    val cookTextSize: Flow<CookTextSize> = safeData.map { CookTextSize.fromStored(it[COOK_TEXT_SIZE]) }

    suspend fun setCookTextSize(size: CookTextSize) {
        dataStore.edit { it[COOK_TEXT_SIZE] = size.name }
    }

    suspend fun setShoppingGroupByAisle(enabled: Boolean) {
        dataStore.edit { it[SHOPPING_GROUP_BY_AISLE] = enabled }
    }

    suspend fun setUnitSystem(system: UnitSystem) {
        dataStore.edit { it[UNIT_SYSTEM] = system.name }
    }

    suspend fun setRecipeSort(sort: RecipeSort) {
        dataStore.edit { it[RECIPE_SORT] = sort.name }
    }

    suspend fun setRecipeGrid(grid: Boolean) {
        dataStore.edit { it[RECIPE_GRID] = grid }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        dataStore.edit { it[THEME_MODE] = mode.name }
    }

    suspend fun setLastBackupAt(time: Long) {
        dataStore.edit { it[LAST_BACKUP_AT] = time }
    }

    suspend fun setLastRecipeFileAt(time: Long) {
        dataStore.edit { it[LAST_RECIPE_FILE_AT] = time }
    }

    suspend fun setRemindBackup(enabled: Boolean) {
        dataStore.edit { it[REMIND_BACKUP] = enabled }
    }

    suspend fun setShareFooter(enabled: Boolean) {
        dataStore.edit { it[SHARE_FOOTER] = enabled }
    }

    suspend fun dismissNudge(time: Long) {
        dataStore.edit { it[NUDGE_DISMISSED_AT] = time }
    }

    private companion object {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val LAST_BACKUP_AT = longPreferencesKey("last_backup_at")
        val LAST_RECIPE_FILE_AT = longPreferencesKey("last_recipe_file_at")
        val REMIND_BACKUP = booleanPreferencesKey("remind_backup")
        val SHARE_FOOTER = booleanPreferencesKey("share_footer")
        val RECIPE_SORT =stringPreferencesKey("recipe_sort")
        val UNIT_SYSTEM = stringPreferencesKey("unit_system")
        val COOK_TEXT_SIZE = stringPreferencesKey("cook_text_size")
        val SHOPPING_GROUP_BY_AISLE = booleanPreferencesKey("shopping_group_by_aisle")
        val RECIPE_GRID = booleanPreferencesKey("recipe_grid")
        val NUDGE_DISMISSED_AT =longPreferencesKey("backup_nudge_dismissed_at")
    }
}
