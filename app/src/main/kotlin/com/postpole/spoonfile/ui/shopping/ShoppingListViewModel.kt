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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** One block of the list. [recipeId] / [title] are null for the trailing "Other" group. */
data class ShoppingGroup(
    val recipeId: Long?,
    val title: String?,
    val items: List<ShoppingItemEntity>,
)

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

/** Plain-text version of the list for the Share sheet. */
internal fun shareText(groups: List<ShoppingGroup>, otherLabel: String): String = groups.joinToString("\n\n") { g ->
    val header = g.title ?: otherLabel
    header + "\n" + g.items.joinToString("\n") { (if (it.checked) "☑ " else "☐ ") + it.text }
}

enum class UndoKind { REMOVE, CLEAR_CHECKED }

/** The latest remove / clear that can still be undone. */
data class PendingUndo(val kind: UndoKind, val items: List<ShoppingItemEntity>)

@HiltViewModel
class ShoppingListViewModel @Inject constructor(
    private val repository: ShoppingRepository,
    private val analytics: Analytics,
) : ViewModel() {
    constructor(repository: ShoppingRepository) : this(repository, NoOpAnalytics)

    private val _pendingUndo = MutableStateFlow<PendingUndo?>(null)

    /** In memory only: dropped on process death. */
    val pendingUndo: StateFlow<PendingUndo?> = _pendingUndo

    val state: StateFlow<ShoppingListUiState> = repository.observeRows()
        .map { ShoppingListUiState(loaded = true, groups = buildGroups(it)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ShoppingListUiState())

    fun addItem(text: String) {
        viewModelScope.launch { repository.addByHand(text) }
    }

    fun setChecked(id: Long, checked: Boolean) {
        viewModelScope.launch { repository.setChecked(id, checked) }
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
