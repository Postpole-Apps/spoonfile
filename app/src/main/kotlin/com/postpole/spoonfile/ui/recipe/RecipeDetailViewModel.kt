package com.postpole.spoonfile.ui.recipe

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.postpole.spoonfile.analytics.Analytics
import com.postpole.spoonfile.analytics.AnalyticsEvents
import com.postpole.spoonfile.analytics.AnalyticsParams
import com.postpole.spoonfile.analytics.CookFeedbackDismissMethod
import com.postpole.spoonfile.billing.BillingRepository
import com.postpole.spoonfile.data.AddLinesResult
import com.postpole.spoonfile.data.MealPlanRepository
import com.postpole.spoonfile.data.RecipeRepository
import com.postpole.spoonfile.pro.NoOpProPromptSignals
import com.postpole.spoonfile.pro.ProPromptSignals
import com.postpole.spoonfile.data.RecipeWithDetails
import com.postpole.spoonfile.data.ShoppingRepository
import com.postpole.spoonfile.data.SettingsRepository
import com.postpole.spoonfile.domain.CookTextSize
import com.postpole.spoonfile.domain.QuantityScaler
import com.postpole.spoonfile.domain.UnitConverter
import com.postpole.spoonfile.domain.UnitSystem
import com.postpole.spoonfile.ui.mealplan.weekStartOf
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.temporal.WeekFields
import java.util.Locale
import javax.inject.Inject

data class RecipeDetailUiState(
    val loading: Boolean = true,
    val details: RecipeWithDetails? = null,
    /** Servings currently shown; null when the recipe has no numeric servings. */
    val servings: Double? = null,
    /** How ingredient amounts are displayed (display only; stored text never changes). */
    val units: UnitSystem = UnitSystem.AS_WRITTEN,
    /** Cook mode text size level (remembered across recipes). */
    val cookTextSize: CookTextSize = CookTextSize.NORMAL,
) {
    /** An ingredient line as shown: scaled for the servings first, then converted to [units]. */
    fun ingredientLine(text: String): String = UnitConverter.convert(QuantityScaler.scale(text, scale), units)

    /** Factor applied to every ingredient quantity (1.0 when servings are unchanged or unknown). */
    val scale: Double
        get() {
            val base = details?.recipe?.servings
            return if (base != null && base > 0 && servings != null) servings / base else 1.0
        }
}

sealed interface RecipeDetailEvent {
    /** Adding to the meal plan is a Pro feature and the user is not Pro. */
    data object OpenPro : RecipeDetailEvent

    /** A Pro user tapped "Add to meal plan": show the day picker. */
    data object PickMealPlanDay : RecipeDetailEvent

    /** A free user tapped "Add to meal plan": show the example-week demo sheet (nothing is written). */
    data object ShowMealPlanDemo : RecipeDetailEvent

    /** The recipe was planned on [date]. */
    data class AddedToMealPlan(val date: LocalDate) : RecipeDetailEvent

    /** The recipe is already planned on that day, so nothing was written. */
    data object AlreadyInMealPlan : RecipeDetailEvent
}

@HiltViewModel
class RecipeDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: RecipeRepository,
    private val shopping: ShoppingRepository,
    private val mealPlan: MealPlanRepository,
    private val billing: BillingRepository,
    private val analytics: Analytics,
    private val settings: SettingsRepository,
    private val proPrompts: ProPromptSignals = NoOpProPromptSignals,
) : ViewModel() {
    val recipeId: Long = savedStateHandle.get<Long>("id") ?: 0L

    /** Overridable in tests. */
    internal var today: () -> LocalDate = { LocalDate.now() }
    internal var clock: () -> Long = System::currentTimeMillis
    private var duplicating = false
    internal var firstDayOfWeek: DayOfWeek = WeekFields.of(Locale.getDefault()).firstDayOfWeek

    private val _events = Channel<RecipeDetailEvent>(Channel.BUFFERED)
    val events: Flow<RecipeDetailEvent> = _events.receiveAsFlow()

    private val servingsOverride = MutableStateFlow<Double?>(null)

    val state: StateFlow<RecipeDetailUiState> = combine(
        repository.observeDetails(recipeId),
        servingsOverride,
        settings.unitSystem,
        settings.cookTextSize,
    ) { details, override, units, textSize ->
        RecipeDetailUiState(
            loading = false,
            details = details,
            servings = override ?: details?.recipe?.servings,
            units = units,
            cookTextSize = textSize,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RecipeDetailUiState())

    /** Remembers the Cook mode text size for all recipes and logs the chosen level (no recipe data). */
    fun setCookTextSize(size: CookTextSize) {
        viewModelScope.launch {
            settings.setCookTextSize(size)
            analytics.logEvent(AnalyticsEvents.COOK_TEXT_SIZE, mapOf(AnalyticsParams.VALUE to size.analyticsValue))
        }
    }

    suspend fun loadPhoto(name: String, maxEdge: Int): ImageBitmap? = repository.loadPhoto(name, maxEdge)?.asImageBitmap()

    fun stepServings(delta: Int) {
        val current = shownServings(state.value) ?: return
        servingsOverride.value = (current + delta).coerceAtLeast(1.0)
    }

    /**
     * Servings shown now. Reads [servingsOverride] directly because [state] is a stateIn flow whose value
     * can lag a just-made change.
     */
    private fun shownServings(current: RecipeDetailUiState): Double? =
        servingsOverride.value ?: current.details?.recipe?.servings

    /** Adds the chosen ingredients to the shopping list using the quantities for the servings shown now. */
    fun addToShopping(ingredientIds: Set<Long>, onAdded: (AddLinesResult) -> Unit) {
        val current = state.value
        val details = current.details ?: return
        val scale = current.copy(servings = shownServings(current)).scale
        val lines = details.ingredients
            .filter { !it.isHeader && it.id in ingredientIds }
            .map { QuantityScaler.scale(it.text, scale) }
        viewModelScope.launch { onAdded(shopping.addRecipeLines(recipeId, lines)) }
    }

    /** The 7 days of the week containing today, using the same week start as the meal plan. */
    fun weekDays(): List<LocalDate> {
        val start = weekStartOf(today(), firstDayOfWeek)
        return List(7) { start.plusDays(it.toLong()) }
    }

    /**
     * The "Add to meal plan" tap. Waits for the entitlement to be known; Pro users get the day picker, free users the
     * demo sheet. Writes nothing and logs nothing.
     */
    fun requestAddToMealPlan() {
        viewModelScope.launch {
            if (billing.isProOrUnknown.filterNotNull().first()) {
                _events.send(RecipeDetailEvent.PickMealPlanDay)
            } else {
                proPrompts.recordHardGate()
                _events.send(RecipeDetailEvent.ShowMealPlanDemo)
            }
        }
    }

    /**
     * Plans this recipe on [date]. Waits for the entitlement to be known; a free user writes nothing and is
     * sent to Pro. A recipe already planned on [date] is not added twice.
     */
    fun addToMealPlan(date: LocalDate) {
        viewModelScope.launch {
            if (!billing.isProOrUnknown.filterNotNull().first()) {
                proPrompts.recordHardGate()
                _events.send(RecipeDetailEvent.OpenPro)
                return@launch
            }
            if (mealPlan.observeRange(date, date).first().any { it.entry.recipeId == recipeId }) {
                _events.send(RecipeDetailEvent.AlreadyInMealPlan)
                return@launch
            }
            mealPlan.add(date, recipeId)
            analytics.logEvent(AnalyticsEvents.MEAL_PLAN_ADD)
            _events.send(RecipeDetailEvent.AddedToMealPlan(date))
        }
    }

    /**
     * Copies this recipe and calls [onCreated] with the new id. At the recipe cap this takes the same hard-gate path
     * as a new recipe ([onCapReached]); a double tap makes one copy. Not a save milestone, so no engaged/review signal.
     */
    fun duplicate(titleFormat: (String) -> String, onCreated: (Long) -> Unit, onCapReached: () -> Unit, onFailed: () -> Unit) {
        if (duplicating) return
        duplicating = true
        viewModelScope.launch {
            try {
                if (!repository.canAdd(billing.isPro.value)) {
                    proPrompts.recordHardGate()
                    onCapReached()
                    return@launch
                }
                val newId = repository.duplicate(recipeId, titleFormat, clock())
                if (newId == null) {
                    onFailed()
                    return@launch
                }
                val hasPhoto = repository.observeDetails(newId).first()?.recipe?.imageFile != null
                analytics.logEvent(AnalyticsEvents.RECIPE_DUPLICATED, mapOf(AnalyticsParams.HAS_PHOTO to hasPhoto))
                onCreated(newId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                analytics.recordNonFatal(e)
                onFailed()
            } finally {
                duplicating = false
            }
        }
    }

    /** Cook mode was finished with "Done" on the last step. */
    suspend fun onCookCompleted() {
        repository.markCooked(recipeId, System.currentTimeMillis())
        proPrompts.recordEngaged()
    }

    /**
     * Saves the rating and appends a dated note from the Cook mode feedback sheet, then calls [onDone].
     * Nothing is written (and no event logged) when the rating is unchanged and the note is blank.
     * Only rating and notes are touched, so `updatedAt` and `lastCookedAt` stay as they are.
     */
    fun saveCookFeedback(rating: Int, note: String, entryFormat: (String, String) -> String, onDone: () -> Unit) {
        viewModelScope.launch {
            val recipe = repository.observeDetails(recipeId).first()?.recipe
            if (recipe != null) {
                val newRating = rating.coerceIn(MIN_RATING, MAX_RATING)
                val merged = CookFeedback.mergedNotes(
                    recipe.notes,
                    note,
                    today(),
                    entryFormat,
                    DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM),
                )
                val fields = CookFeedback.fieldsValue(newRating != recipe.rating, merged != recipe.notes)
                if (fields != null) {
                    repository.saveCookFeedback(recipeId, newRating, merged)
                    analytics.logEvent(AnalyticsEvents.COOK_FEEDBACK_SAVED, mapOf(AnalyticsParams.FIELDS to fields))
                }
            }
            onDone()
        }
    }

    /** The feedback sheet was closed without saving. [method] is a [CookFeedbackDismissMethod] value. */
    fun skipCookFeedback(method: String) {
        analytics.logEvent(AnalyticsEvents.COOK_FEEDBACK_SKIPPED, mapOf(AnalyticsParams.METHOD to method))
    }

    fun toggleFavorite() = update { it.copy(favorite = !it.favorite) }

    /** Rating is always kept within 0..5. */
    fun setRating(rating: Int) = update { it.copy(rating = rating.coerceIn(MIN_RATING, MAX_RATING)) }

    /**
     * Confirmed delete: hides the recipe, then calls [onDone] to leave this screen. Row and photo are removed later,
     * when the list's Undo snackbar times out or is dismissed (see [RecipeRepository.commitDelete]).
     */
    fun delete(onDone: () -> Unit) {
        viewModelScope.launch {
            try {
                repository.scheduleDelete(recipeId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                analytics.recordNonFatal(e)
            }
            onDone()
        }
    }

    private fun update(change: (com.postpole.spoonfile.data.RecipeEntity) -> com.postpole.spoonfile.data.RecipeEntity) {
        val details = state.value.details ?: return
        viewModelScope.launch {
            repository.upsertWithChildren(
                change(details.recipe),
                details.ingredients,
                details.steps,
                details.categories.map { it.id },
            )
        }
    }

    companion object {
        const val MIN_RATING = 0
        const val MAX_RATING = 5

        /** `trigger` of the Pro screen view opened from the demo sheet (the existing `pro_screen_view` event). */
        const val DEMO_PRO_TRIGGER = "detail_meal_plan"
    }
}
