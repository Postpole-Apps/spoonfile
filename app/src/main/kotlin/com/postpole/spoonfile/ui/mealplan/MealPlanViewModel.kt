package com.postpole.spoonfile.ui.mealplan

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.postpole.spoonfile.analytics.Analytics
import com.postpole.spoonfile.analytics.CrashReporter
import com.postpole.spoonfile.analytics.CrashTags
import com.postpole.spoonfile.analytics.NoOpCrashReporter
import java.time.format.DateTimeParseException
import com.postpole.spoonfile.analytics.AnalyticsEvents
import com.postpole.spoonfile.analytics.AnalyticsParams
import com.postpole.spoonfile.billing.BillingRepository
import com.postpole.spoonfile.data.MealPlanEntryEntity
import com.postpole.spoonfile.data.MealPlanRepository
import com.postpole.spoonfile.data.MealPlanRow
import com.postpole.spoonfile.data.MoveResult
import com.postpole.spoonfile.data.RecipeEntity
import com.postpole.spoonfile.data.RecipeRepository
import com.postpole.spoonfile.pro.NoOpProPromptSignals
import com.postpole.spoonfile.pro.ProPromptSignals
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.sync.Mutex
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.WeekFields
import java.util.Locale
import javax.inject.Inject

data class MealPlanDay(val date: LocalDate, val isToday: Boolean, val entries: List<MealPlanRow>)

data class MealPlanUiState(
    /** False until the Pro entitlement has been read. */
    val entitlementKnown: Boolean = false,
    val isPro: Boolean = false,
    val weekStart: LocalDate = LocalDate.now(),
    val days: List<MealPlanDay> = emptyList(),
    /** The day the recipe picker is open for; null when it is closed. */
    val pickerDate: LocalDate? = null,
    val pickerQuery: String = "",
    val pickerRecipes: List<RecipeEntity> = emptyList(),
)

/** The latest removed meal, kept in memory so Undo survives rotation. */
data class PendingUndo(val entry: MealPlanEntryEntity, val title: String)

sealed interface MealPlanEvent {
    /** A plan action was attempted and the user is not Pro. */
    data object OpenPro : MealPlanEvent

    /** Ingredients were added to the shopping list ([count] lines; 0 when there was nothing to add). */
    data class AddedToShopping(val added: Int, val skipped: Int) : MealPlanEvent

    /** Last week's meals were copied ([count] new entries, always at least 1). */
    data class Repeated(val count: Int) : MealPlanEvent

    /** Last week has meals but all are already planned on the matching day, so nothing was written. */
    data object RepeatAlreadyPlanned : MealPlanEvent

    /** Last week has no meals, so nothing was written. */
    data object RepeatEmpty : MealPlanEvent

    /** A planned recipe was moved to [date]. */
    data class Moved(val date: LocalDate) : MealPlanEvent

    /** The target day already has the same recipe, so nothing was written. */
    data object MoveAlreadyPlanned : MealPlanEvent

    /** The user asked to share the visible week as text (Pro only). */
    data object ShareWeek : MealPlanEvent

    /** The user asked to share the visible week as an image card (Pro only, and the week has at least one meal). */
    data object ShareWeekImage : MealPlanEvent
}

/** First day of the week containing [date] under [firstDay]. */
internal fun weekStartOf(date: LocalDate, firstDay: DayOfWeek): LocalDate {
    val back = (date.dayOfWeek.value - firstDay.value + 7) % 7
    return date.minusDays(back.toLong())
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class MealPlanViewModel @Inject constructor(
    private val plan: MealPlanRepository,
    private val recipes: RecipeRepository,
    private val billing: BillingRepository,
    private val analytics: Analytics,
    private val proPrompts: ProPromptSignals = NoOpProPromptSignals,
    private val handle: SavedStateHandle = SavedStateHandle(),
    private val crashReporter: CrashReporter = NoOpCrashReporter,
) : ViewModel() {

    /** Overridable in tests. */
    internal var today: () -> LocalDate = { LocalDate.now() }
    internal var firstDayOfWeek: DayOfWeek = WeekFields.of(Locale.getDefault()).firstDayOfWeek

    // The visible week, the open picker day and its search text survive process death (a few short strings).
    // Anything missing, malformed or stale falls back to this week with the picker closed.
    private val weekStart = MutableStateFlow(restoreDate(KEY_WEEK)?.let { weekStartOf(it, firstDayOfWeek) } ?: weekStartOf(today(), firstDayOfWeek))
    private val pickerDate = MutableStateFlow(restoreDate(KEY_PICKER_DATE))
    private val pickerQuery = MutableStateFlow(restoreString(KEY_PICKER_QUERY).take(MAX_QUERY))

    private fun restoreString(key: String): String = try {
        handle.get<String>(key).orEmpty()
    } catch (e: Exception) {
        crashReporter.recordNonFatal(CrashTags.STATE_RESTORE, e)
        ""
    }

    private fun restoreDate(key: String): LocalDate? {
        val text = restoreString(key)
        if (text.isEmpty()) return null
        return try {
            LocalDate.parse(text)
        } catch (e: DateTimeParseException) {
            crashReporter.recordNonFatal(CrashTags.STATE_RESTORE, e)
            null
        }
    }

    init {
        viewModelScope.launch { weekStart.collect { handle[KEY_WEEK] = it.toString() } }
        viewModelScope.launch { pickerDate.collect { handle[KEY_PICKER_DATE] = it?.toString() } }
        viewModelScope.launch { pickerQuery.collect { handle[KEY_PICKER_QUERY] = it.take(MAX_QUERY) } }
    }

    private val entries: Flow<List<MealPlanRow>> = combine(weekStart, billing.isProOrUnknown) { start, pro -> start to pro }
        .flatMapLatest { (start, pro) ->
            // A free user never sees (or edits) a plan.
            if (pro == true) plan.observeRange(start, start.plusDays(6)) else flowOf(emptyList())
        }

    private val pickerList: Flow<List<RecipeEntity>> = combine(pickerDate, pickerQuery) { d, q -> d to q }
        .flatMapLatest { (d, q) -> if (d == null) flowOf(emptyList()) else recipes.observeList(query = q) }

    val state: StateFlow<MealPlanUiState> = combine(
        weekStart,
        entries,
        billing.isProOrUnknown,
        combine(pickerDate, pickerQuery) { d, q -> d to q },
        pickerList,
    ) { start, rows, pro, (pDate, pQuery), pList ->
        val now = today()
        MealPlanUiState(
            entitlementKnown = pro != null,
            isPro = pro == true,
            weekStart = start,
            days = List(7) { i ->
                val date = start.plusDays(i.toLong())
                MealPlanDay(date, date == now, rows.filter { it.entry.date == date.toString() })
            },
            pickerDate = pDate,
            pickerQuery = pQuery,
            pickerRecipes = pList,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MealPlanUiState(weekStart = weekStart.value, pickerDate = pickerDate.value, pickerQuery = pickerQuery.value))

    private val _pendingUndo = MutableStateFlow<PendingUndo?>(null)

    /** The removal Undo is offered for; only the latest removal, cleared on Undo, dismissal or leaving the screen. */
    val pendingUndo: StateFlow<PendingUndo?> = _pendingUndo

    private val _events = Channel<MealPlanEvent>(Channel.BUFFERED)
    val events: Flow<MealPlanEvent> = _events.receiveAsFlow()

    init {
        viewModelScope.launch {
            if (billing.isProOrUnknown.filterNotNull().first()) {
                val count = plan.observeRange(weekStart.value, weekStart.value.plusDays(6)).first().size
                analytics.logEvent(AnalyticsEvents.MEAL_PLAN_VIEW, mapOf(AnalyticsParams.ITEM_COUNT to count))
            } else {
                // A free user sees a read-only example week (no redirect); the screen's button opens Pro.
                proPrompts.recordHardGate()
            }
        }
    }

    /** The localized Play price, or null until it loads. Only ever shown, never hard-coded. */
    val price: StateFlow<String?> = billing.price

    suspend fun loadPhoto(name: String, maxEdge: Int): ImageBitmap? = recipes.loadPhoto(name, maxEdge)?.asImageBitmap()

    fun previousWeek() = weekStart.update { it.minusWeeks(1) }

    fun nextWeek() = weekStart.update { it.plusWeeks(1) }

    fun thisWeek() {
        weekStart.value = weekStartOf(today(), firstDayOfWeek)
    }

    fun openPicker(date: LocalDate) {
        if (!requirePro()) return
        pickerQuery.value = ""
        pickerDate.value = date
    }

    fun closePicker() {
        pickerDate.value = null
    }

    fun setPickerQuery(query: String) {
        pickerQuery.value = query
    }

    /** Plans [recipeId] on the day the picker was opened for. Does nothing unless the user is Pro. */
    fun addRecipe(recipeId: Long) {
        val date = pickerDate.value ?: return
        addRecipe(date, recipeId)
        pickerDate.value = null
    }

    /** Plans [recipeId] on [date]. Does nothing (and sends the user to Pro) unless the user is Pro. */
    fun addRecipe(date: LocalDate, recipeId: Long) {
        if (!requirePro()) return
        viewModelScope.launch {
            plan.add(date, recipeId)
            analytics.logEvent(AnalyticsEvents.MEAL_PLAN_ADD)
        }
    }

    private val copyLock = Mutex()

    /**
     * Copies last week's meals onto the visible week, skipping recipes already planned on that day. A tap
     * while a copy is running is ignored, so two rapid taps give the same result as one.
     */
    fun repeatLastWeek() {
        if (!requirePro()) return
        if (!copyLock.tryLock()) return
        viewModelScope.launch {
            try {
                val start = weekStart.value
                val result = plan.copyWeek(start.minusWeeks(1), start)
                when {
                    result.sourceCount == 0 -> _events.send(MealPlanEvent.RepeatEmpty)
                    result.copied == 0 -> _events.send(MealPlanEvent.RepeatAlreadyPlanned)
                    else -> {
                        analytics.logEvent(AnalyticsEvents.MEAL_PLAN_ADD, mapOf(AnalyticsParams.ITEM_COUNT to result.copied))
                        _events.send(MealPlanEvent.Repeated(result.copied))
                    }
                }
            } finally {
                copyLock.unlock()
            }
        }
    }

    /** Asks the screen to open the share chooser for the visible week. Does nothing unless the user is Pro. */
    fun shareWeek() {
        if (!requirePro()) return
        _events.trySend(MealPlanEvent.ShareWeek)
    }

    /** Asks the screen to share the visible week as an image. Does nothing unless the user is Pro and the week has a meal. */
    fun shareWeekImage() {
        if (!requirePro()) return
        if (state.value.days.all { it.entries.isEmpty() }) return
        _events.trySend(MealPlanEvent.ShareWeekImage)
    }

    fun remove(entryId: Long) {
        if (!requirePro()) return
        viewModelScope.launch { plan.remove(entryId) }
    }

    /** Removes [row]'s entry, then offers Undo through [pendingUndo] (replacing any earlier one). */
    fun remove(row: MealPlanRow) {
        if (!requirePro()) return
        viewModelScope.launch {
            plan.remove(row.entry.id)
            _pendingUndo.value = PendingUndo(row.entry, row.recipeTitle)
        }
    }

    /**
     * Puts the pending removed entry back where it was, once. Quietly does nothing if there is none or its
     * recipe is gone.
     */
    fun undoRemove() {
        if (!requirePro()) return
        val pending = _pendingUndo.getAndUpdate { null } ?: return
        viewModelScope.launch {
            if (plan.restore(pending.entry)) analytics.logEvent(AnalyticsEvents.MEAL_PLAN_REMOVE_UNDO)
        }
    }

    /** Drops the pending Undo (leaving the screen). */
    fun clearUndo() {
        _pendingUndo.value = null
    }

    /** Drops [pending] when its snackbar went away unused, unless a newer removal has replaced it. */
    fun dismissUndo(pending: PendingUndo) {
        _pendingUndo.compareAndSet(pending, null)
    }

    /** Moves entry [entryId] to the end of day [to]. */
    fun move(entryId: Long, to: LocalDate) {
        if (!requirePro()) return
        viewModelScope.launch {
            when (plan.move(entryId, to)) {
                MoveResult.MOVED -> {
                    analytics.logEvent(AnalyticsEvents.MEAL_PLAN_MOVE)
                    _events.send(MealPlanEvent.Moved(to))
                }
                MoveResult.ALREADY_PLANNED -> _events.send(MealPlanEvent.MoveAlreadyPlanned)
                MoveResult.UNCHANGED -> Unit
            }
        }
    }

    /** Adds one planned recipe's ingredients to the shopping list at default servings. */
    fun addEntryToShopping(recipeId: Long) = shop(listOf(recipeId))

    /** Adds every recipe planned on [day] (in order) to the shopping list at default servings. */
    fun addDayToShopping(day: MealPlanDay) = shop(day.entries.map { it.entry.recipeId })

    /**
     * Adds every planned recipe in the visible week (day, then position; repeats kept) to the shopping
     * list at default servings. An empty week writes nothing and reports 0 lines.
     */
    fun addWeekToShopping() {
        if (!requirePro()) return
        val recipeIds = state.value.days.flatMap { day -> day.entries.map { it.entry.recipeId } }
        if (recipeIds.isEmpty()) {
            _events.trySend(MealPlanEvent.AddedToShopping(0, 0))
            return
        }
        shop(recipeIds)
    }

    private fun shop(recipeIds: List<Long>) {
        if (recipeIds.isEmpty() || !requirePro()) return
        if (!shopLock.tryLock()) return // a write is already in flight: ignore the tap
        // ATOMIC: the body always starts, so the lock is released even if the scope is cancelled first.
        viewModelScope.launch(start = CoroutineStart.ATOMIC) {
            try {
                val result = plan.addToShopping(recipeIds)
                analytics.logEvent(AnalyticsEvents.MEAL_PLAN_SHOP, mapOf(AnalyticsParams.ITEM_COUNT to result.added))
                _events.send(MealPlanEvent.AddedToShopping(result.added, result.skipped))
            } finally {
                shopLock.unlock()
            }
        }
    }

    private val shopLock = Mutex()

    private fun requirePro(): Boolean {
        if (billing.isPro.value) return true
        viewModelScope.launch { proPrompts.recordHardGate() }
        _events.trySend(MealPlanEvent.OpenPro)
        return false
    }

    private companion object {
        const val KEY_WEEK = "meal_plan_week"
        const val KEY_PICKER_DATE = "meal_plan_picker_date"
        const val KEY_PICKER_QUERY = "meal_plan_picker_query"
        const val MAX_QUERY = 200
    }
}
