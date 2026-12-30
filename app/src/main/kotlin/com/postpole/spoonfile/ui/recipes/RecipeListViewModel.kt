package com.postpole.spoonfile.ui.recipes

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.postpole.spoonfile.analytics.Analytics
import com.postpole.spoonfile.analytics.AnalyticsEvents
import com.postpole.spoonfile.analytics.AnalyticsParams
import com.postpole.spoonfile.analytics.EmptyStateTarget
import com.postpole.spoonfile.analytics.FilterTarget
import com.postpole.spoonfile.analytics.NoOpAnalytics
import com.postpole.spoonfile.billing.BillingRepository
import com.postpole.spoonfile.data.MealPlanRepository
import com.postpole.spoonfile.data.BackupNudge
import com.postpole.spoonfile.data.CategoryDao
import com.postpole.spoonfile.data.SettingsRepository
import com.postpole.spoonfile.data.CategoryWithCount
import com.postpole.spoonfile.data.Limits
import com.postpole.spoonfile.data.RecipeEntity
import com.postpole.spoonfile.data.RecipeRepository
import com.postpole.spoonfile.pro.NoOpProPromptSignals
import com.postpole.spoonfile.pro.ProPromptSignals
import com.postpole.spoonfile.data.RecipeSort
import com.postpole.spoonfile.domain.RecipePicker
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlin.random.Random
import javax.inject.Inject

/** The ways to start a new recipe from the Add sheet / empty state. */
enum class AddAction { PASTE_LINK, SCAN_PAGE, TYPE_IT_IN, IMPORT_FILE }

sealed interface RecipeListEvent {
    data object ShowAddSheet : RecipeListEvent

    /** The free cap is reached: send the user to the Pro screen. */
    data object OpenPro : RecipeListEvent
    data class Start(val action: AddAction) : RecipeListEvent
}

/** One of today's meal-plan entries (an entry, not a recipe: the same recipe can appear twice). */
data class TodayPlanItem(val entryId: Long, val recipeId: Long, val title: String)

data class RecipeListUiState(
    val query: String = "",
    val favoritesOnly: Boolean = false,
    val quickOnly: Boolean = false,
    val uncookedOnly: Boolean = false,
    val sort: RecipeSort = RecipeSort.RECENT,
    val grid: Boolean = false,
    val selectedCategoryId: Long? = null,
    val recipes: List<RecipeEntity> = emptyList(),
    val categories: List<CategoryWithCount> = emptyList(),
    val count: Int = 0,
    val isPro: Boolean = false,
    val loaded: Boolean = false,
    val showBackupNudge: Boolean = false,
    val todayPlan: List<TodayPlanItem> = emptyList(),
    /** Most recently cooked recipes, newest first, at most [RecipeListViewModel.COOK_AGAIN_MAX]. */
    val recentlyCooked: List<RecipeEntity> = emptyList(),
    /** The current "Surprise me" pick; null when none, or when the active filters no longer include it. */
    val pick: RecipeEntity? = null,
) {
    /** "Surprise me" needs at least two recipes in the current (filtered) list. */
    val showSurpriseMe: Boolean get() = recipes.size >= 2

    /** Free "Cook again" row: needs [RecipeListViewModel.COOK_AGAIN_MIN] cooked recipes; hidden while filtering. */
    val showCookAgain: Boolean
        get() = recentlyCooked.size >= RecipeListViewModel.COOK_AGAIN_MIN && !hasActiveFilters

    /** The Pro-only Today's plan card; hidden while searching or filtering so results start at the top. */
    val showTodayPlan: Boolean
        get() = isPro && todayPlan.isNotEmpty() && query.isBlank() && selectedCategoryId == null && !favoritesOnly && !quickOnly && !uncookedOnly

    /** First [RecipeListViewModel.MAX_CATEGORY_TILES] categories; all of them when there are that many or fewer. */
    val visibleCategories: List<CategoryWithCount> get() = categories.take(RecipeListViewModel.MAX_CATEGORY_TILES)
    val showSeeAll: Boolean get() = categories.size > RecipeListViewModel.MAX_CATEGORY_TILES
    val canAdd: Boolean get() = isPro || count < Limits.FREE_RECIPE_LIMIT
    val showCounter: Boolean get() = !isPro
    val atLimit: Boolean get() = !isPro && count >= Limits.FREE_RECIPE_LIMIT
    val isEmptyLibrary: Boolean get() = loaded && count == 0

    /** A search text, the Favourites switch, a chip or a category is narrowing the list. */
    val hasActiveFilters: Boolean
        get() = query.isNotBlank() || favoritesOnly || quickOnly || uncookedOnly || selectedCategoryId != null

    /** Show the no-results block: the library has recipes, the list loaded, and nothing is visible. */
    val showNoResults: Boolean get() = loaded && count > 0 && recipes.isEmpty()

    /** Favourites is the only thing narrowing the list. */
    val noFavouritesYet: Boolean
        get() = favoritesOnly && query.isBlank() && selectedCategoryId == null && !quickOnly && !uncookedOnly
}

/**
 * Minutes for the "Under 30 min" chip: `totalMinutes`, else prep + cook when at least one is known.
 * Null (or zero) means no time at all; such a recipe is never guessed into "quick".
 */
internal fun RecipeEntity.knownMinutes(): Int? {
    val minutes = totalMinutes ?: if (prepMinutes == null && cookMinutes == null) null else (prepMinutes ?: 0) + (cookMinutes ?: 0)
    return minutes?.takeIf { it > 0 }
}

internal fun RecipeEntity.isQuick(): Boolean = knownMinutes()?.let { it <= RecipeListViewModel.QUICK_MAX_MINUTES } ?: false

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class RecipeListViewModel @Inject constructor(
    private val repository: RecipeRepository,
    categoryDao: CategoryDao,
    billing: BillingRepository,
    private val settings: SettingsRepository,
    private val proPrompts: ProPromptSignals = NoOpProPromptSignals,
    private val mealPlan: MealPlanRepository,
    private val analytics: Analytics = NoOpAnalytics,
) : ViewModel() {

    /** Today's date; replaceable in tests. Replacing it re-seeds [todayDate] so the new clock applies at once. */
    internal var today: () -> LocalDate = { LocalDate.now() }
        set(value) {
            field = value
            todayDate.value = value()
        }

    private val todayDate = MutableStateFlow(today())

    /**
     * Re-reads the date when the list returns to the front, so the card rolls over after midnight.
     * A list left open across midnight updates on the next resume (no timer).
     */
    fun onResume() {
        todayDate.value = today()
    }

    /** Free, revoked or unknown entitlement: always empty and the plan table is never queried. */
    private val todayPlan: Flow<List<TodayPlanItem>> = combine(todayDate, billing.isProOrUnknown) { d, pro -> d to pro }
        .flatMapLatest { (d, pro) ->
            if (pro == true) mealPlan.observeRange(d, d) else flowOf(emptyList())
        }
        .map { rows -> rows.map { TodayPlanItem(it.entry.id, it.entry.recipeId, it.recipeTitle) } }

    private data class Filters(
        val query: String = "",
        val favoritesOnly: Boolean = false,
        val sort: RecipeSort = RecipeSort.RECENT,
        val grid: Boolean = false,
        val categoryId: Long? = null,
        val quickOnly: Boolean = false,
        val uncookedOnly: Boolean = false,
        val restored: Boolean = false,
        val sortTouched: Boolean = false,
        val gridTouched: Boolean = false,
    )

    private val filters = MutableStateFlow(Filters())

    init {
        viewModelScope.launch {
            var savedSort = RecipeSort.RECENT
            var savedGrid = false
            try {
                savedSort = settings.recipeSort.first()
                savedGrid = settings.recipeGrid.first()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                savedSort = RecipeSort.RECENT
                savedGrid = false
            }
            filters.update {
                it.copy(
                    sort = if (it.sortTouched) it.sort else savedSort,
                    grid = if (it.gridTouched) it.grid else savedGrid,
                    restored = true,
                )
            }
        }
    }

    private val recipes = filters.flatMapLatest { f ->
        repository.observeList(f.query, f.categoryId, f.favoritesOnly, f.sort).map { list ->
            list.filter { (!f.quickOnly || it.isQuick()) && (!f.uncookedOnly || it.lastCookedAt == null) }
        }
    }

    /** The monthly backup reminder: evaluated when the list is shown, not on a timer. */
    private val showBackupNudge: Flow<Boolean> = combine(
        settings.remindBackup,
        repository.count(),
        settings.lastExportAt,
        settings.nudgeDismissedAt,
    ) { remind, count, lastExport, dismissed ->
        BackupNudge.shouldShow(remind, count, lastExport, dismissed, System.currentTimeMillis())
    }

    private val base = combine(
        filters,
        recipes,
        categoryDao.observeAllWithCounts(),
        repository.count(),
        billing.isPro,
    ) { f, list, categories, count, isPro ->
        RecipeListUiState(
            query = f.query,
            favoritesOnly = f.favoritesOnly,
            quickOnly = f.quickOnly,
            uncookedOnly = f.uncookedOnly,
            sort = f.sort,
            grid = f.grid,
            selectedCategoryId = f.categoryId,
            recipes = list,
            categories = categories,
            count = count,
            isPro = isPro,
            loaded = f.restored,
        )
    }

    private val recentlyCooked = repository.observeRecentlyCooked(COOK_AGAIN_MAX)

    private val pickedId = MutableStateFlow<Long?>(null)

    /** Random source and clock for "Surprise me"; replaceable in tests. */
    internal var random: Random = Random.Default
    internal var nowMillis: () -> Long = { System.currentTimeMillis() }

    val state: StateFlow<RecipeListUiState> = combine(base, showBackupNudge, todayPlan, recentlyCooked, pickedId) { s, nudge, plan, cooked, picked ->
        s.copy(
            showBackupNudge = nudge,
            todayPlan = plan,
            recentlyCooked = cooked,
            pick = picked?.let { id -> s.recipes.firstOrNull { it.id == id } },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RecipeListUiState())

    /** A tap on the Today's plan card; [target] is a `TodayPlanTarget` value. */
    fun onTodayPlanTap(target: String) {
        analytics.logEvent(AnalyticsEvents.TODAY_PLAN_TAP, mapOf(AnalyticsParams.TARGET to target))
    }

    /** A tap on a "Cook again" card. Logs no recipe data. */
    fun onCookAgainTap() {
        analytics.logEvent(AnalyticsEvents.COOK_AGAIN_TAP)
    }

    /**
     * "Surprise me" / "Try another": picks from the current filtered list, never the same recipe twice in a row.
     * Logs `recipe_pick` (no params) only when a pick was made.
     */
    fun onSurpriseMe() {
        val current = state.value
        if (!current.showSurpriseMe) return
        val picked = RecipePicker.pick(current.recipes, nowMillis(), current.pick?.id, random) ?: return
        pickedId.value = picked.id
        analytics.logEvent(AnalyticsEvents.RECIPE_PICK)
    }

    fun dismissBackupNudge() {
        viewModelScope.launch { settings.dismissNudge(System.currentTimeMillis()) }
    }

    private val _events = Channel<RecipeListEvent>(Channel.BUFFERED)
    val events: Flow<RecipeListEvent> = _events.receiveAsFlow()

    suspend fun loadPhoto(name: String, maxEdge: Int): ImageBitmap? = repository.loadPhoto(name, maxEdge)?.asImageBitmap()

    /** The recipe whose delete is waiting for Undo (hidden from the list; still stored and still counted). */
    val pendingDelete: StateFlow<Long?> = repository.pendingDelete

    /** Undo was tapped: the delete is cancelled and the recipe is back untouched. */
    fun undoDelete(id: Long) {
        repository.undoDelete(id)
    }

    /** The Undo window ended (timeout, dismissal or leaving the list): removes row and photo for good. */
    fun commitDelete(id: Long) {
        viewModelScope.launch { repository.commitDelete(id) }
    }

    fun setQuery(query: String) = filters.update { it.copy(query = query) }

    fun toggleFavoritesOnly() = filters.update { it.copy(favoritesOnly = !it.favoritesOnly) }

    /** "Under 30 min" chip. Logs `filter_used` only when it is switched on. */
    fun toggleQuickOnly() {
        val on = !filters.value.quickOnly
        filters.update { it.copy(quickOnly = on) }
        if (on) analytics.logEvent(AnalyticsEvents.FILTER_USED, mapOf(AnalyticsParams.TARGET to FilterTarget.QUICK))
    }

    /** "Not cooked yet" chip. Logs `filter_used` only when it is switched on. */
    fun toggleUncookedOnly() {
        val on = !filters.value.uncookedOnly
        filters.update { it.copy(uncookedOnly = on) }
        if (on) analytics.logEvent(AnalyticsEvents.FILTER_USED, mapOf(AnalyticsParams.TARGET to FilterTarget.UNCOOKED))
    }

    fun setSort(sort: RecipeSort) {
        filters.update { it.copy(sort = sort, sortTouched = true) }
        viewModelScope.launch { settings.setRecipeSort(sort) }
    }

    fun toggleGrid() {
        filters.update { it.copy(grid = !it.grid, gridTouched = true) }
        val grid = filters.value.grid
        viewModelScope.launch { settings.setRecipeGrid(grid) }
    }

    /** Tapping the selected category again clears the filter. */
    /** Clears the search text, the Favourites switch, the two chips and the category. Sort and List/Grid are kept. */
    fun clearFilters() = filters.update {
        it.copy(query = "", favoritesOnly = false, quickOnly = false, uncookedOnly = false, categoryId = null)
    }

    fun selectCategory(id: Long?) = filters.update { it.copy(categoryId = if (it.categoryId == id) null else id) }

    /** FAB / counter-free entry: opens the Add sheet, or Pro when the free cap is reached. */
    fun onAddRequested() {
        if (state.value.canAdd) _events.trySend(RecipeListEvent.ShowAddSheet) else openProFromCap()
    }

    /** A row in the Add sheet (or an empty-state button). Anything that creates a recipe respects the cap. */
    fun onAddAction(action: AddAction) {
        if (state.value.canAdd) _events.trySend(RecipeListEvent.Start(action)) else openProFromCap()
    }

    /** A first-run empty-state button: logs `empty_state_action` (target only, no user data), then starts [action]. */
    fun onEmptyStateAction(action: AddAction) {
        val target = when (action) {
            AddAction.PASTE_LINK -> EmptyStateTarget.LINK
            AddAction.SCAN_PAGE -> EmptyStateTarget.SCAN
            AddAction.IMPORT_FILE -> EmptyStateTarget.PAPRIKA
            AddAction.TYPE_IT_IN -> EmptyStateTarget.MANUAL
        }
        analytics.logEvent(AnalyticsEvents.EMPTY_STATE_ACTION, mapOf(AnalyticsParams.TARGET to target))
        onAddAction(action)
    }

    /** The top-bar counter was tapped: logs the tap; the screen then opens Pro with [METER_TRIGGER]. */
    fun onMeterTap() = analytics.logEvent(AnalyticsEvents.PRO_METER_TAP)

    /** The free cap is a hard gate: it also starts the 48 h quiet period for automatic Pro prompts. */
    private fun openProFromCap() {
        viewModelScope.launch { proPrompts.recordHardGate() }
        _events.trySend(RecipeListEvent.OpenPro)
    }

    private inline fun MutableStateFlow<Filters>.update(transform: (Filters) -> Filters) {
        value = transform(value)
    }

    companion object {
        /** Pro-screen trigger for entries from the top-bar counter. */
        const val METER_TRIGGER = "pro_meter"
        const val MAX_CATEGORY_TILES = 6
        const val QUICK_MAX_MINUTES = 30
        const val COOK_AGAIN_MIN = 3
        const val COOK_AGAIN_MAX = 8
    }
}
