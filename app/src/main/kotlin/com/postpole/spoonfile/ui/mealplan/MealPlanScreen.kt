package com.postpole.spoonfile.ui.mealplan

import com.postpole.spoonfile.ui.share.ShareSource
import com.postpole.spoonfile.ui.share.rememberShareLauncher
import com.postpole.spoonfile.ui.share.rememberShareWeekImageLauncher
import com.postpole.spoonfile.ui.share.WeekCardContent
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.filled.Share
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.foundation.clickable
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarResult
import androidx.compose.ui.semantics.Role
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.material3.Button
import androidx.compose.ui.platform.testTag
import com.postpole.spoonfile.R
import com.postpole.spoonfile.ui.pro.ProGate
import com.postpole.spoonfile.data.MealPlanRow
import com.postpole.spoonfile.data.RecipeEntity
import com.postpole.spoonfile.ui.recipe.RecipePhoto
import com.postpole.spoonfile.ui.findActivity
import com.postpole.spoonfile.ui.showLatestSnackbar
import com.postpole.spoonfile.ui.theme.SpoonfilePolygons
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.flow.collectLatest

/**
 * The weekly meal plan (Pro). Free users see a read-only example week ([MealPlanPreview]) whose button opens
 * the Pro screen via [onOpenPro]; nothing of theirs is shown or saved.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MealPlanScreen(
    onBack: () -> Unit,
    onOpenRecipe: (Long) -> Unit,
    onCook: (Long) -> Unit,
    onOpenPro: () -> Unit,
    viewModel: MealPlanViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val emptyMessage = stringResource(R.string.meal_plan_nothing_to_shop)
    val alreadyOnListMessage = stringResource(R.string.shopping_already_on_list)
    val context = LocalContext.current
    val shareTitle = stringResource(R.string.meal_plan_share)
    val share = rememberShareLauncher()
    val currentShare by rememberUpdatedState(share)
    val shareImage = rememberShareWeekImageLauncher()
    val currentShareImage by rememberUpdatedState(shareImage)
    val dateFormat = remember { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM) }
    val weekdayFormat = remember { DateTimeFormatter.ofPattern("EEEE") }
    val currentState by rememberUpdatedState(state)
    var moveEntryId by rememberSaveable { mutableStateOf<Long?>(null) }
    val pendingUndo by viewModel.pendingUndo.collectAsStateWithLifecycle()
    LaunchedEffect(pendingUndo) {
        val pending = pendingUndo ?: return@LaunchedEffect
        val result = snackbar.showLatestSnackbar(
            context.getString(R.string.meal_plan_removed, truncateTitle(pending.title)),
            actionLabel = context.getString(R.string.meal_plan_undo),
            withDismissAction = true,
            duration = SnackbarDuration.Long,
        )
        if (result == SnackbarResult.ActionPerformed) viewModel.undoRemove() else viewModel.dismissUndo(pending)
    }
    val activity = context.findActivity()
    DisposableEffect(viewModel) {
        onDispose {
            // Rotation keeps the pending Undo; leaving the screen drops it.
            if (activity?.isChangingConfigurations != true) viewModel.clearUndo()
        }
    }
    LaunchedEffect(viewModel) {
        viewModel.events.collectLatest { event ->
            when (event) {
                MealPlanEvent.ShareWeek -> {
                    val week = currentState
                    val text = formatMealPlanShare(
                        heading = context.getString(
                            R.string.meal_plan_share_heading,
                            week.weekStart.format(dateFormat),
                            week.weekStart.plusDays(6).format(dateFormat),
                        ),
                        days = week.days.map { day -> day.date.format(weekdayFormat) to day.entries.map { it.recipeTitle } },
                        emptyLine = context.getString(R.string.meal_plan_share_empty),
                        dayLine = { weekday, titles -> context.getString(R.string.meal_plan_share_day, weekday, titles) },
                    )
                    currentShare(context.getString(R.string.nav_meal_plan), text, ShareSource.MEAL_PLAN, shareTitle)
                }
                MealPlanEvent.ShareWeekImage -> {
                    val week = currentState
                    val heading = context.getString(
                        R.string.meal_plan_share_heading,
                        week.weekStart.format(dateFormat),
                        week.weekStart.plusDays(6).format(dateFormat),
                    )
                    val card = WeekCardContent.from(
                        heading,
                        week.days.map { day -> day.date.format(weekdayFormat) to day.entries.map { it.recipeTitle } },
                    )
                    if (!card.isEmpty) currentShareImage(card, shareTitle)
                }
                MealPlanEvent.RepeatEmpty -> snackbar.showLatestSnackbar(context.getString(R.string.meal_plan_repeat_empty))
                MealPlanEvent.RepeatAlreadyPlanned -> snackbar.showLatestSnackbar(context.getString(R.string.meal_plan_repeat_already))
                is MealPlanEvent.Repeated -> snackbar.showLatestSnackbar(
                    context.resources.getQuantityString(R.plurals.meal_plan_repeated, event.count, event.count),
                )
                is MealPlanEvent.Moved -> snackbar.showLatestSnackbar(
                    context.getString(R.string.meal_plan_moved, event.date.format(weekdayFormat)),
                )
                MealPlanEvent.MoveAlreadyPlanned -> snackbar.showLatestSnackbar(context.getString(R.string.detail_meal_plan_already))
                MealPlanEvent.OpenPro -> onOpenPro()
                is MealPlanEvent.AddedToShopping -> snackbar.showLatestSnackbar(
                    when {
                        event.added > 0 -> context.resources.getQuantityString(R.plurals.meal_plan_shopping_added, event.added, event.added)
                        event.skipped > 0 -> alreadyOnListMessage
                        else -> emptyMessage
                    },
                )
            }
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.nav_meal_plan)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                actions = {
                    MealPlanShareMenu(
                        isPro = state.isPro,
                        hasMeals = state.days.any { it.entries.isNotEmpty() },
                        onShareText = viewModel::shareWeek,
                        onShareImage = viewModel::shareWeekImage,
                    )
                },
            )
        },
    ) { padding ->
        if (!state.entitlementKnown) {
            // Entitlement not read yet: show nothing rather than flash the example to a Pro user.
            Spacer(Modifier.padding(padding).fillMaxSize())
            return@Scaffold
        }
        val price by viewModel.price.collectAsStateWithLifecycle()
        MealPlanGate(isPro = state.isPro, price = price, onOpenPro = onOpenPro, modifier = Modifier.padding(padding)) {
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                WeekHeader(
                    start = state.weekStart,
                    format = dateFormat,
                    onPrevious = viewModel::previousWeek,
                    onNext = viewModel::nextWeek,
                    onThisWeek = viewModel::thisWeek,
                    onRepeat = viewModel::repeatLastWeek,
                )
            }
            item {
                val weekCd = stringResource(R.string.meal_plan_add_week_to_shopping_cd)
                TextButton(
                    onClick = viewModel::addWeekToShopping,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).semantics { contentDescription = weekCd },
                ) {
                    Text(stringResource(R.string.meal_plan_add_week_to_shopping))
                }
            }
            items(state.days, key = { it.date.toString() }) { day ->
                DayCard(
                    day = day,
                    weekday = day.date.format(weekdayFormat),
                    date = day.date.format(dateFormat),
                    viewModel = viewModel,
                    onOpenRecipe = onOpenRecipe,
                    onCook = onCook,
                    onMove = { moveEntryId = it },
                )
            }
        }
        val movingId = moveEntryId
        if (movingId != null) {
            val sourceDay = state.days.firstOrNull { day -> day.entries.any { it.entry.id == movingId } }
            if (sourceDay == null) {
                // Week changed or the entry was removed: close the sheet.
                LaunchedEffect(movingId) { moveEntryId = null }
            } else {
                MoveToDaySheet(
                    days = state.days,
                    excludeDate = sourceDay.date,
                    weekdayLabel = { it.format(weekdayFormat) },
                    dateLabel = { it.format(dateFormat) },
                    onPick = { date ->
                        moveEntryId = null
                        viewModel.move(movingId, date)
                    },
                    onDismiss = { moveEntryId = null },
                )
            }
        }
        val pickerDate = state.pickerDate
        if (pickerDate != null) {
            RecipePicker(
                query = state.pickerQuery,
                recipes = state.pickerRecipes,
                onQuery = viewModel::setPickerQuery,
                onPick = viewModel::addRecipe,
                onDismiss = viewModel::closePicker,
                viewModel = viewModel,
            )
        }
        }
    }
}

/**
 * The share button in the top bar (Pro only; nothing for free users). It opens a menu with "Share as text" and
 * "Share as image"; the image item is disabled while the week has no meals.
 */
@Composable
internal fun MealPlanShareMenu(
    isPro: Boolean,
    hasMeals: Boolean,
    onShareText: () -> Unit,
    onShareImage: () -> Unit,
) {
    if (!isPro) return
    var open by remember { mutableStateOf(false) }
    IconButton(onClick = { open = true }) {
        Icon(Icons.Filled.Share, contentDescription = stringResource(R.string.meal_plan_share))
    }
    DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
        DropdownMenuItem(
            text = { Text(stringResource(R.string.meal_plan_share_as_text)) },
            onClick = { open = false; onShareText() },
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.detail_share_image)) },
            enabled = hasMeals,
            onClick = { open = false; onShareImage() },
        )
    }
}

/** Pro users get [content] (the real plan); free users get the read-only [MealPlanPreview]. Uses [ProGate] unchanged. */
@Composable
internal fun MealPlanGate(
    isPro: Boolean,
    price: String?,
    onOpenPro: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    ProGate(
        isPro = isPro,
        onUpgrade = onOpenPro,
        locked = { MealPlanPreview(price = price, onUnlock = onOpenPro, modifier = modifier) },
        content = content,
    )
}

private val previewMeals = listOf(
    R.string.meal_plan_preview_meal_1,
    R.string.meal_plan_preview_meal_2,
    R.string.meal_plan_preview_meal_3,
    R.string.meal_plan_preview_meal_4,
    R.string.meal_plan_preview_meal_5,
    R.string.meal_plan_preview_meal_6,
    R.string.meal_plan_preview_meal_7,
)

/** Index (0 = Monday) of the example day that shows [exampleWeekItems]' `sampleTitle`. */
private const val SAMPLE_DAY_INDEX = 2

/**
 * The read-only example week as list items, shared by [MealPlanPreview] and the recipe detail demo sheet. Static
 * localized text only. When [sampleTitle] is given it replaces one sample day's meal; nothing is stored.
 */
internal fun LazyListScope.exampleWeekItems(sampleTitle: String? = null) {
    val locale = java.util.Locale.getDefault()
    item {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                stringResource(R.string.meal_plan_preview_label),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(stringResource(R.string.meal_plan_preview_intro), style = MaterialTheme.typography.bodyLarge)
        }
    }
    items(7) { i ->
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    java.time.DayOfWeek.of(i + 1).getDisplayName(java.time.format.TextStyle.FULL, locale),
                    style = MaterialTheme.typography.titleMedium,
                )
                if (i == SAMPLE_DAY_INDEX && sampleTitle != null) {
                    Text(
                        truncateTitle(sampleTitle),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.testTag("example_week_sample"),
                    )
                } else {
                    Text(stringResource(previewMeals[i]), style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
    item {
        Text(
            stringResource(R.string.meal_plan_preview_never_locked),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * What a free user sees: a read-only example week built from static localized text (not their recipes, nothing
 * stored). No row is clickable; the only action is [onUnlock]. [price] is the Play price string, or null.
 */
@Composable
internal fun MealPlanPreview(price: String?, onUnlock: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize().testTag("meal_plan_preview")) {
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            exampleWeekItems()
        }
        Button(
            onClick = onUnlock,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).heightIn(min = 48.dp),
        ) {
            // The price only ever comes from Play; until it loads, no price is shown.
            Text(price?.let { stringResource(R.string.pro_buy, it) } ?: stringResource(R.string.pro_buy_no_price))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WeekHeader(
    start: LocalDate,
    format: DateTimeFormatter,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onThisWeek: () -> Unit,
    onRepeat: () -> Unit,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onPrevious) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = stringResource(R.string.meal_plan_previous_week))
        }
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                stringResource(R.string.meal_plan_week_range, start.format(format), start.plusDays(6).format(format)),
                style = MaterialTheme.typography.titleMedium,
            )
            FlowRow(horizontalArrangement = Arrangement.Center, verticalArrangement = Arrangement.Center) {
                TextButton(onClick = onThisWeek, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.meal_plan_this_week))
                }
                val repeatCd = stringResource(R.string.meal_plan_repeat_week_cd)
                TextButton(
                    onClick = onRepeat,
                    modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = repeatCd },
                ) {
                    Text(stringResource(R.string.meal_plan_repeat_week))
                }
            }
        }
        IconButton(onClick = onNext) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = stringResource(R.string.meal_plan_next_week))
        }
    }
}

@Composable
private fun DayCard(
    day: MealPlanDay,
    weekday: String,
    date: String,
    viewModel: MealPlanViewModel,
    onOpenRecipe: (Long) -> Unit,
    onCook: (Long) -> Unit,
    onMove: (Long) -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = if (day.isToday) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(weekday, style = MaterialTheme.typography.titleMedium)
                    Text(date, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (day.isToday) {
                    Text(stringResource(R.string.meal_plan_today), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                }
            }
            if (day.entries.isEmpty()) {
                Text(
                    stringResource(R.string.meal_plan_day_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                day.entries.forEach { row ->
                    EntryRow(row, viewModel, onOpenRecipe, onCook, onMove)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { viewModel.openPicker(day.date) }) {
                    Text(stringResource(R.string.meal_plan_add_recipe))
                }
            }
            if (day.entries.isNotEmpty()) {
                TextButton(onClick = { viewModel.addDayToShopping(day) }) {
                    Text(stringResource(R.string.meal_plan_add_day_to_shopping))
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EntryRow(
    row: MealPlanRow,
    viewModel: MealPlanViewModel,
    onOpenRecipe: (Long) -> Unit,
    onCook: (Long) -> Unit,
    onMove: (Long) -> Unit,
) {
    Surface(
        onClick = { onOpenRecipe(row.entry.recipeId) },
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RecipePhoto(
                    imageFile = row.imageFile,
                    load = viewModel::loadPhoto,
                    shape = SpoonfilePolygons.thumbnail,
                    modifier = Modifier.size(48.dp),
                    maxEdge = 160,
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    row.recipeTitle,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(0.dp)) {
                TextButton(onClick = { onCook(row.entry.recipeId) }) { Text(stringResource(R.string.detail_cook_mode)) }
                TextButton(onClick = { viewModel.addEntryToShopping(row.entry.recipeId) }) {
                    Text(stringResource(R.string.meal_plan_add_to_shopping))
                }
                TextButton(onClick = { viewModel.remove(row) }) { Text(stringResource(R.string.meal_plan_remove)) }
                val moveCd = stringResource(R.string.meal_plan_move_cd, row.recipeTitle)
                TextButton(onClick = { onMove(row.entry.id) }, modifier = Modifier.semantics { contentDescription = moveCd }) {
                    Text(stringResource(R.string.meal_plan_move))
                }
            }
        }
    }
}

/** [title] cut to [max] characters plus an ellipsis when longer. */
internal fun truncateTitle(title: String, max: Int = 40): String =
    if (title.length <= max) title else title.take(max) + "…"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MoveToDaySheet(
    days: List<MealPlanDay>,
    excludeDate: LocalDate,
    weekdayLabel: (LocalDate) -> String,
    dateLabel: (LocalDate) -> String,
    onPick: (LocalDate) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Text(
            stringResource(R.string.meal_plan_move_title),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
        )
        MoveToDaySheetContent(days, excludeDate, weekdayLabel, dateLabel, onPick)
    }
}

/** One row per day other than [excludeDate], in week order. Scrolls when the rows do not fit. */
@Composable
internal fun MoveToDaySheetContent(
    days: List<MealPlanDay>,
    excludeDate: LocalDate,
    weekdayLabel: (LocalDate) -> String,
    dateLabel: (LocalDate) -> String,
    onPick: (LocalDate) -> Unit,
) {
    LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(bottom = 16.dp)) {
        items(days.filter { it.date != excludeDate }, key = { it.date.toString() }) { day ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .clickable(role = Role.Button) { onPick(day.date) }
                    .padding(horizontal = 24.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(weekdayLabel(day.date), style = MaterialTheme.typography.titleMedium)
                    Text(
                        dateLabel(day.date),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (day.isToday) {
                    Text(
                        stringResource(R.string.meal_plan_today),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RecipePicker(
    query: String,
    recipes: List<RecipeEntity>,
    onQuery: (String) -> Unit,
    onPick: (Long) -> Unit,
    onDismiss: () -> Unit,
    viewModel: MealPlanViewModel,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.meal_plan_pick_title), style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(
                value = query,
                onValueChange = onQuery,
                singleLine = true,
                label = { Text(stringResource(R.string.recipes_search_hint)) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { onQuery("") }) {
                            Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.close))
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
            if (recipes.isEmpty()) {
                Text(stringResource(R.string.meal_plan_pick_empty), modifier = Modifier.padding(vertical = 16.dp))
            }
            LazyColumn(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(recipes, key = { it.id }) { recipe ->
                    Surface(
                        onClick = { onPick(recipe.id) },
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            RecipePhoto(
                                imageFile = recipe.imageFile,
                                load = viewModel::loadPhoto,
                                shape = SpoonfilePolygons.thumbnail,
                                modifier = Modifier.size(48.dp),
                                maxEdge = 160,
                            )
                            Spacer(Modifier.width(12.dp))
                            Text(recipe.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            Spacer(Modifier.size(16.dp))
        }
    }
}
