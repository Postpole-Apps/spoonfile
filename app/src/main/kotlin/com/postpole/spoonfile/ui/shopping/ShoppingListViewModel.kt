package com.postpole.spoonfile.ui.shopping

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.postpole.spoonfile.analytics.Analytics
import com.postpole.spoonfile.analytics.AnalyticsEvents
import com.postpole.spoonfile.analytics.AnalyticsParams
import com.postpole.spoonfile.analytics.NoOpAnalytics
import com.postpole.spoonfile.analytics.ShoppingRemoveSource
import com.postpole.spoonfile.data.ShoppingItemEntity
import com.postpole.spoonfile.data.ShoppingRepository
import com.postpole.spoonfile.data.ShoppingRow
import dagger.hilt.android.lifecycle.HiltViewModel
import android.content.Context
import com.postpole.spoonfile.data.RecipeRepository
import com.postpole.spoonfile.data.SettingsRepository
import com.postpole.spoonfile.domain.ShoppingSuggestions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn
import com.postpole.spoonfile.domain.Aisle
import com.postpole.spoonfile.domain.AisleClassifier
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * One block of the list. [recipeId] / [title] are null for the trailing "Other" group. When the list is
 * grouped by store section, [aisle] is set instead and [recipeId] / [title] are null.
 */
data class ShoppingGroup(
    val recipeId: Long?,
    val title: String?,
    val items: List<ShoppingItemEntity>,
    val aisle: Aisle? = null,
) {
    /** Stable key for the group header in the lazy list. */
    val key: String get() = if (aisle != null) "a${aisle.name}" else "h$recipeId"
}

data class ShoppingListUiState(
    val loaded: Boolean = false,
    val groups: List<ShoppingGroup> = emptyList(),
) {
    val hasChecked: Boolean get() = groups.any { g -> g.items.any { it.checked } }
    val isEmpty: Boolean get() = groups.isEmpty()
}

/**
 * Recipe groups follow the order their recipes were first added to the list; hand-added items (and items
 * whose recipe was deleted) go last under "Other". Checked items stay where they are until cleared.
 */
internal fun buildGroups(rows: List<ShoppingRow>): List<ShoppingGroup> {
    val byRecipe = LinkedHashMap<Long, MutableList<ShoppingRow>>()
    val other = mutableListOf<ShoppingRow>()
    // Rows arrive ordered by id, so the first row of a recipe fixes that recipe's place.
    for (row in rows.sortedBy { it.item.id }) {
        val recipeId = row.item.recipeId
        if (recipeId == null || row.recipeTitle == null) other += row else byRecipe.getOrPut(recipeId) { mutableListOf() } += row
    }
    val inOrder = compareBy<ShoppingRow>({ it.item.position }, { it.item.id })
    val groups = byRecipe.map { (id, list) ->
        ShoppingGroup(id, list.first().recipeTitle, list.sortedWith(inOrder).map { it.item })
    }
    return if (other.isEmpty()) groups else groups + ShoppingGroup(null, null, other.sortedWith(inOrder).map { it.item })
}

/**
 * Store-section view of the list: one group per [Aisle] in walking order with "Other" last, empty sections
 * omitted. Items keep the order they were added in. Nothing is written back, so switching grouping off
 * restores the recipe view exactly.
 */
internal fun buildAisleGroups(rows: List<ShoppingRow>, classifier: AisleClassifier): List<ShoppingGroup> =
    rows.map { it.item }
        .sortedBy { it.id }
        .groupBy { classifier.classify(it.text) }
        .entries
        .sortedBy { it.key.ordinal }
        .map { (aisle, items) -> ShoppingGroup(null, null, items, aisle) }

/** Plain-text version of the list for the Share sheet. */
internal fun shareText(
    groups: List<ShoppingGroup>,
    otherLabel: String,
    aisleLabel: (Aisle) -> String = { otherLabel },
): String = groups.joinToString("\n\n") { g ->
    val header = g.aisle?.let(aisleLabel) ?: g.title ?: otherLabel
    header + "\n" + g.items.joinToString("\n") { (if (it.checked) "☑ " else "☐ ") + it.text }
}

enum class UndoKind { REMOVE, CLEAR_CHECKED }

/** The latest remove / clear that can still be undone. */
data class PendingUndo(val kind: UndoKind, val items: List<ShoppingItemEntity>)

@HiltViewModel
class ShoppingListViewModel internal constructor(
    private val repository: ShoppingRepository,
    private val analytics: Analytics,
    private val groupByAisle: Flow<Boolean>,
    private val classifier: () -> AisleClassifier,
    private val ingredientTexts: Flow<List<String>> = flowOf(emptyList()),
) : ViewModel() {
    @Inject
    constructor(
        repository: ShoppingRepository,
        analytics: Analytics,
        settings: SettingsRepository,
        @ApplicationContext context: Context,
        recipes: RecipeRepository,
    ) : this(
        repository,
        analytics,
        settings.shoppingGroupByAisle,
        { AisleKeywords.load(context.resources) },
        recipes.observeIngredientTexts(),
    )

    /** Recipe grouping (grouping off), as before this feature. */
    constructor(repository: ShoppingRepository, analytics: Analytics) :
        this(repository, analytics, flowOf(false), { AisleClassifier(emptyMap()) })

    constructor(repository: ShoppingRepository) : this(repository, NoOpAnalytics)

    private val _pendingUndo = MutableStateFlow<PendingUndo?>(null)

    /** In memory only: dropped on process death. */
    val pendingUndo: StateFlow<PendingUndo?> = _pendingUndo

    val state: StateFlow<ShoppingListUiState> = combine(repository.observeRows(), groupByAisle) { rows, aisles ->
        val groups = if (aisles) buildAisleGroups(rows, classifier()) else buildGroups(rows)
        ShoppingListUiState(loaded = true, groups = groups)
    }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ShoppingListUiState())

    private val query = MutableStateFlow("")

    /** Reports what is typed in the add-item field; drives [suggestions]. */
    fun onQueryChange(text: String) {
        query.value = text
    }

    /**
     * Up to 5 names for the current text: from saved recipes' ingredients and recently removed items (the
     * in-memory Undo), minus anything already on the list. Matching runs off the main thread.
     */
    val suggestions: StateFlow<List<String>> = combine(
        query,
        combine(ingredientTexts, _pendingUndo) { texts, undo ->
            ShoppingSuggestions.candidateNames(texts + undo?.items?.map { it.text }.orEmpty())
        },
        repository.observeRows(),
    ) { q, names, rows -> ShoppingSuggestions.suggest(q, names, rows.map { it.item.text }) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** A suggestion was tapped (the screen fills the field). No item text is logged. */
    fun onSuggestionTap() {
        analytics.logEvent(AnalyticsEvents.SHOPPING_SUGGESTION_TAP)
    }

    fun addItem(text: String) {
        viewModelScope.launch { repository.addByHand(text) }
    }

    fun setChecked(id: Long, checked: Boolean) {
        viewModelScope.launch { repository.setChecked(id, checked) }
    }

    /**
     * Saves edited text. Returns false (and writes nothing) when the trimmed text is empty; unchanged text is a
     * successful no-op.
     */
    fun editItem(item: ShoppingItemEntity, newText: String): Boolean {
        val clean = newText.trim()
        if (clean.isEmpty()) return false
        if (clean != item.text) viewModelScope.launch { repository.updateText(item.id, clean) }
        return true
    }

    fun removeItem(id: Long) {
        viewModelScope.launch {
            val row = repository.remove(id) ?: return@launch
            _pendingUndo.value = PendingUndo(UndoKind.REMOVE, listOf(row))
            log(AnalyticsEvents.SHOPPING_ITEMS_REMOVED, ShoppingRemoveSource.ROW, 1)
        }
    }

    fun clearChecked() {
        viewModelScope.launch {
            val rows = repository.clearChecked()
            if (rows.isEmpty()) return@launch
            _pendingUndo.value = PendingUndo(UndoKind.CLEAR_CHECKED, rows)
            log(AnalyticsEvents.SHOPPING_ITEMS_REMOVED, ShoppingRemoveSource.CLEAR_CHECKED, rows.size)
        }
    }

    fun undo() {
        val pending = _pendingUndo.getAndUpdate { null } ?: return
        viewModelScope.launch {
            repository.restore(pending.items)
            val source =
                if (pending.kind == UndoKind.REMOVE) ShoppingRemoveSource.ROW else ShoppingRemoveSource.CLEAR_CHECKED
            log(AnalyticsEvents.SHOPPING_REMOVE_UNDONE, source, pending.items.size)
        }
    }

    fun clearUndo() {
        _pendingUndo.value = null
    }

    private fun log(event: String, source: String, count: Int) {
        analytics.logEvent(event, mapOf(AnalyticsParams.SOURCE to source, AnalyticsParams.ITEM_COUNT to count))
    }
}
