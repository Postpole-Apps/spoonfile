package com.postpole.spoonfile.ui.recipes

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import com.postpole.spoonfile.ui.findActivity
import com.postpole.spoonfile.ui.showLatestSnackbar
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.compose.ui.res.pluralStringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.postpole.spoonfile.BuildConfig
import com.postpole.spoonfile.R
import com.postpole.spoonfile.ads.AdBanner
import com.postpole.spoonfile.analytics.ProPromptDismissMethod
import com.postpole.spoonfile.analytics.TodayPlanTarget
import com.postpole.spoonfile.pro.ProPromptTrigger
import com.postpole.spoonfile.pro.ProPromptViewModel
import com.postpole.spoonfile.data.CategoryWithCount
import com.postpole.spoonfile.data.Limits
import com.postpole.spoonfile.data.RecipeEntity
import com.postpole.spoonfile.data.RecipeSort
import com.postpole.spoonfile.ui.recipe.lastCookedText
import com.postpole.spoonfile.ui.recipe.BottomFade
import com.postpole.spoonfile.ui.recipe.isWideLayout
import com.postpole.spoonfile.ui.recipe.RecipePhoto
import com.postpole.spoonfile.ui.recipe.connectedShape
import com.postpole.spoonfile.ui.theme.ConnectedGap
import com.postpole.spoonfile.ui.theme.FabShape
import com.postpole.spoonfile.ui.theme.SpoonfilePolygons

@StringRes
internal fun sortLabelRes(sort: RecipeSort): Int = when (sort) {
    RecipeSort.RECENT -> R.string.sort_recent
    RecipeSort.AZ -> R.string.sort_az
    RecipeSort.RATING -> R.string.sort_rating
    RecipeSort.LAST_COOKED -> R.string.sort_last_cooked
}

@StringRes
internal fun sortHeadingRes(sort: RecipeSort): Int =
    if (sort == RecipeSort.RECENT) R.string.recipes_recent else sortLabelRes(sort)

/**
 * Shows "Recipe deleted" with Undo while [pendingId] is set. Undo calls [onUndo] once; the snackbar timing out or
 * being dismissed calls [onCommit] once. A new [pendingId] replaces the snackbar (the repository commits the old one).
 */
@Composable
internal fun RecipeDeletedSnackbarEffect(
    pendingId: Long?,
    snackbar: SnackbarHostState,
    onUndo: (Long) -> Unit,
    onCommit: (Long) -> Unit,
) {
    val message = stringResource(R.string.recipe_deleted)
    val undo = stringResource(R.string.recipe_deleted_undo)
    LaunchedEffect(pendingId) {
        val id = pendingId ?: return@LaunchedEffect
        val result = snackbar.showLatestSnackbar(message, undo, duration = SnackbarDuration.Long)
        if (result == SnackbarResult.ActionPerformed) onUndo(id) else onCommit(id)
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RecipeListScreen(
    onOpenRecipe: (Long) -> Unit,
    onNewRecipe: () -> Unit,
    onPasteLink: () -> Unit,
    onScanPage: () -> Unit,
    onImportFile: () -> Unit,
    onOpenShopping: () -> Unit,
    onOpenMealPlan: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenPro: () -> Unit,
    /** Opens the Pro screen from an automatic prompt; the argument is the `auto_<trigger>` value. */
    onOpenAutoPro: (String) -> Unit,
    onOpenCook: (Long) -> Unit = {},
    viewModel: RecipeListViewModel = hiltViewModel(),
    promptViewModel: ProPromptViewModel = hiltViewModel(),
) {
    // Rolls the Today's plan card over to the new day when the app returns to the front.
    LifecycleResumeEffect(Unit) {
        viewModel.onResume()
        onPauseOrDispose { }
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val activePrompt by promptViewModel.active.collectAsStateWithLifecycle()
    val proPrice by promptViewModel.price.collectAsStateWithLifecycle()
    val openFromPrompt = { promptViewModel.onCtaTap()?.let { onOpenAutoPro(it.proScreenTrigger) } }
    var showAddSheet by rememberSaveable { mutableStateOf(false) }
    var showCategories by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                RecipeListEvent.ShowAddSheet -> showAddSheet = true
                RecipeListEvent.OpenPro -> {
                    showAddSheet = false
                    onOpenPro()
                }
                is RecipeListEvent.Start -> {
                    showAddSheet = false
                    when (event.action) {
                        AddAction.PASTE_LINK -> onPasteLink()
                        AddAction.SCAN_PAGE -> onScanPage()
                        AddAction.TYPE_IT_IN -> onNewRecipe()
                        AddAction.IMPORT_FILE -> onImportFile()
                    }
                }
            }
        }
    }

    // True only while the banner actually occupies the bottom slot (false after no-fill / ads off / Pro).
    var showBanner by remember { mutableStateOf(false) }

    // A recipe deleted from its detail page: Undo until the snackbar goes away, then it is removed for good.
    val snackbar = remember { SnackbarHostState() }
    val pendingDelete by viewModel.pendingDelete.collectAsStateWithLifecycle()
    val context = LocalContext.current
    RecipeDeletedSnackbarEffect(pendingDelete, snackbar, onUndo = viewModel::undoDelete, onCommit = viewModel::commitDelete)
    val activity = context.findActivity()
    DisposableEffect(viewModel) {
        onDispose {
            // Rotation keeps the pending delete; leaving the list commits it.
            if (activity?.isChangingConfigurations != true) {
                viewModel.pendingDelete.value?.let { viewModel.commitDelete(it) }
            }
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        // Reserved slot under the list: the banner never overlays rows, the toolbar or the FAB, and sits
        // above the navigation bar.
        bottomBar = {
            AdBanner(
                BuildConfig.AD_UNIT_BANNER_RECIPES,
                contentModifier = Modifier.navigationBarsPadding(),
                onOccupiedChange = { showBanner = it },
            )
        },
        topBar = {
            TopAppBar(
                title = {
                    if (state.showCounter) {
                        val text = stringResource(R.string.recipes_counter, state.count, Limits.FREE_RECIPE_LIMIT)
                        val cd = stringResource(R.string.recipes_counter_cd, state.count, Limits.FREE_RECIPE_LIMIT)
                        val tone = if (state.atLimit) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                        Text(
                            text,
                            style = MaterialTheme.typography.titleMedium,
                            color = tone,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clickable {
                                    viewModel.onMeterTap()
                                    onOpenAutoPro(RecipeListViewModel.METER_TRIGGER)
                                }
                                .wrapContentHeight(Alignment.CenterVertically)
                                .padding(vertical = 8.dp, horizontal = 4.dp)
                                .semantics { contentDescription = cd },
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onOpenShopping) {
                        Icon(painterResource(R.drawable.ic_cart), contentDescription = stringResource(R.string.nav_shopping_list))
                    }
                    IconButton(onClick = onOpenMealPlan) {
                        Icon(Icons.Filled.DateRange, contentDescription = stringResource(R.string.nav_meal_plan))
                    }
                    TextButton(onClick = onOpenPro) { Text(stringResource(R.string.nav_pro)) }
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Filled.Settings, contentDescription = stringResource(R.string.nav_settings))
                    }
                },
            )
        },
    ) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(padding)
                // With a banner the bar below already owns the navigation-bar inset, so the toolbar and FAB
                // (which pad for it themselves) must not add it a second time.
                .then(if (showBanner) Modifier.consumeWindowInsets(WindowInsets.navigationBars) else Modifier),
        ) {
            // Blank until the saved Sort / List-Grid are applied, so the default Recent / List never flashes.
            val body = recipesBody(state.loaded, state.isEmptyLibrary)
            if (body == RecipesBody.EMPTY) {
                EmptyState(
                    onPasteLink = { viewModel.onEmptyStateAction(AddAction.PASTE_LINK) },
                    onScan = { viewModel.onEmptyStateAction(AddAction.SCAN_PAGE) },
                    onImport = { viewModel.onEmptyStateAction(AddAction.IMPORT_FILE) },
                    onWriteOwn = { viewModel.onEmptyStateAction(AddAction.TYPE_IT_IN) },
                )
            } else if (body == RecipesBody.LIST) {
                RecipeGrid(
                    state,
                    viewModel,
                    onOpenRecipe,
                    onOpenPro,
                    onOpenSettings,
                    onOpenCook,
                    onOpenMealPlan,
                    onSeeAll = { showCategories = true },
                    // Never alongside the limit or backup banners.
                    proCard = activePrompt?.takeIf { it.isRecipesCard() && !state.atLimit && !state.showBackupNudge }?.let {
                        ProCardUi(
                            price = proPrice,
                            onSeePro = { openFromPrompt() },
                            onNotNow = { promptViewModel.onDismissed(ProPromptDismissMethod.NOT_NOW) },
                            trigger = it,
                        )
                    },
                )
            }

            BottomFade(height = 140.dp, modifier = Modifier.align(Alignment.BottomCenter))

            HorizontalFloatingToolbar(
                expanded = true,
                colors = FloatingToolbarDefaults.vibrantFloatingToolbarColors(),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .navigationBarsPadding()
                    .padding(start = 16.dp, bottom = 30.dp)
                    .height(64.dp),
                content = { ListToolbar(state, viewModel) },
            )
            FloatingActionButton(
                onClick = viewModel::onAddRequested,
                shape = FabShape,
                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(end = 16.dp, bottom = 30.dp)
                    .size(72.dp),
            ) {
                Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.fab_add_recipe), modifier = Modifier.size(32.dp))
            }
        }
    }

    if (activePrompt == ProPromptTrigger.COOK_OR_SAVE_MILESTONE) {
        ProPromptSheet(
            price = proPrice,
            onUnlock = { openFromPrompt() },
            onDismiss = promptViewModel::onDismissed,
        )
    }
    if (showAddSheet) {
        AddRecipeSheet(
            onDismiss = { showAddSheet = false },
            onAction = viewModel::onAddAction,
        )
    }
    if (showCategories) {
        CategoriesSheet(
            categories = state.categories,
            selectedId = state.selectedCategoryId,
            onDismiss = { showCategories = false },
            onSelect = {
                viewModel.selectCategory(it)
                showCategories = false
            },
        )
    }
}

@Composable
private fun ListToolbar(state: RecipeListUiState, viewModel: RecipeListViewModel) {
    var sortMenu by rememberSaveable { mutableStateOf(false) }
    IconButton(onClick = viewModel::toggleGrid) {
        if (state.grid) {
            Icon(Icons.Filled.List, contentDescription = stringResource(R.string.toolbar_list))
        } else {
            Icon(painterResource(R.drawable.ic_grid), contentDescription = stringResource(R.string.toolbar_grid))
        }
    }
    IconButton(onClick = viewModel::toggleFavoritesOnly) {
        Icon(
            if (state.favoritesOnly) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
            contentDescription = stringResource(R.string.toolbar_favorites),
        )
    }
    Box {
        IconButton(onClick = { sortMenu = true }) {
            Icon(painterResource(R.drawable.ic_sort), contentDescription = stringResource(R.string.toolbar_sort))
        }
        DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
            RecipeSort.entries.map { it to sortLabelRes(it) }.forEach { (sort, label) ->
                DropdownMenuItem(
                    text = { Text(stringResource(label)) },
                    onClick = {
                        viewModel.setSort(sort)
                        sortMenu = false
                    },
                    trailingIcon = if (state.sort == sort) {
                        { Icon(Icons.Filled.Star, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    } else {
                        null
                    },
                )
            }
        }
    }
}

@Composable
private fun RecipeGrid(
    state: RecipeListUiState,
    viewModel: RecipeListViewModel,
    onOpenRecipe: (Long) -> Unit,
    onOpenPro: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenCook: (Long) -> Unit,
    onOpenMealPlan: () -> Unit,
    onSeeAll: () -> Unit,
    proCard: ProCardUi?,
) {
    val full: LazyGridItemSpanScope.() -> GridItemSpan = { GridItemSpan(maxLineSpan) }
    val wide = isWideLayout()
    LazyVerticalGrid(
        // Phones keep 2 / 1 columns; from 600dp up the cells adapt so the grid fills a tablet width.
        columns = when {
            !wide -> GridCells.Fixed(if (state.grid) 2 else 1)
            state.grid -> GridCells.Adaptive(minSize = 170.dp)
            else -> GridCells.Adaptive(minSize = 360.dp)
        },
        modifier = Modifier.fillMaxSize(),
        // Room so the last rows can scroll clear of the floating toolbar and its fade.
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 170.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(span = full) {
            Text(
                stringResource(R.string.recipes_title),
                style = MaterialTheme.typography.displayLarge,
            )
        }
        item(span = full) {
            RecipeSearchField(state.query, viewModel::setQuery)
        }
        item(span = full) {
            RecipeFilterChips(
                quickOnly = state.quickOnly,
                uncookedOnly = state.uncookedOnly,
                onQuick = viewModel::toggleQuickOnly,
                onUncooked = viewModel::toggleUncookedOnly,
            )
        }
        if (state.showTodayPlan) {
            item(span = full, key = "today-plan") {
                TodayPlanCard(
                    items = state.todayPlan,
                    onOpenRecipe = {
                        viewModel.onTodayPlanTap(TodayPlanTarget.RECIPE)
                        onOpenRecipe(it)
                    },
                    onCook = {
                        viewModel.onTodayPlanTap(TodayPlanTarget.COOK)
                        onOpenCook(it)
                    },
                    onSeeWeek = {
                        viewModel.onTodayPlanTap(TodayPlanTarget.WEEK)
                        onOpenMealPlan()
                    },
                )
            }
        }
        if (state.showSurpriseMe) {
            item(span = full, key = "surprise-me") {
                SurpriseMeRow(
                    recipeCount = state.recipes.size,
                    pick = state.pick,
                    onSurprise = viewModel::onSurpriseMe,
                    onOpenRecipe = onOpenRecipe,
                )
            }
        }
        if (state.showCookAgain) {
            item(span = full, key = "cook-again") {
                CookAgainRow(
                    recipes = state.recentlyCooked,
                    onOpenRecipe = {
                        viewModel.onCookAgainTap()
                        onOpenRecipe(it)
                    },
                )
            }
        }
        if (state.atLimit) {
            item(span = full) { LimitBanner(onOpenPro) }
        }
        if (state.showBackupNudge) {
            item(span = full) { BackupNudgeBanner(onBackUp = onOpenSettings, onDismiss = viewModel::dismissBackupNudge) }
        }
        if (proCard != null) {
            item(span = full, key = "pro-card") {
                ProInlineCard(
                    price = proCard.price,
                    onSeePro = proCard.onSeePro,
                    onNotNow = proCard.onNotNow,
                    trigger = proCard.trigger,
                )
            }
        }
        if (state.categories.isNotEmpty()) {
            item(span = full) {
                CategoryTiles(state, onSelect = viewModel::selectCategory, onSeeAll = onSeeAll)
            }
        }
        item(span = full) {
            Text(stringResource(sortHeadingRes(state.sort)), style = MaterialTheme.typography.titleLarge)
        }
        if (state.showNoResults) {
            item(span = full) {
                NoResultsBlock(
                    noFavouritesYet = state.noFavouritesYet,
                    hasActiveFilters = state.hasActiveFilters,
                    onClear = viewModel::clearFilters,
                )
            }
        }
        items(state.recipes, key = { it.id }) { recipe ->
            if (state.grid) {
                RecipeGridCard(recipe, viewModel::loadPhoto) { onOpenRecipe(recipe.id) }
            } else {
                RecipeRow(recipe, viewModel::loadPhoto) { onOpenRecipe(recipe.id) }
            }
        }
    }
}

@Composable
internal fun RecipeSearchField(query: String, onQuery: (String) -> Unit) {
    OutlinedTextField(
        value = query,
        onValueChange = onQuery,
        placeholder = { Text(stringResource(R.string.recipes_search_hint)) },
        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
        trailingIcon = if (query.isNotEmpty()) {
            {
                IconButton(onClick = { onQuery("") }) {
                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.recipes_search_clear))
                }
            }
        } else {
            null
        },
        singleLine = true,
        shape = MaterialTheme.shapes.extraLarge,
        modifier = Modifier.fillMaxWidth(),
    )
}

/** "Under 30 min" and "Not cooked yet" chips: 48dp tall, scrollable sideways so large fonts never clip them. */
@Composable
internal fun RecipeFilterChips(
    quickOnly: Boolean,
    uncookedOnly: Boolean,
    onQuick: () -> Unit,
    onUncooked: () -> Unit,
) {
    val quickDesc = stringResource(R.string.filter_quick_desc)
    val uncookedDesc = stringResource(R.string.filter_uncooked_desc)
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FilterChip(
            selected = quickOnly,
            onClick = onQuick,
            label = { Text(stringResource(R.string.filter_quick)) },
            modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = quickDesc },
        )
        FilterChip(
            selected = uncookedOnly,
            onClick = onUncooked,
            label = { Text(stringResource(R.string.filter_uncooked)) },
            modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = uncookedDesc },
        )
    }
}

@Composable
internal fun NoResultsBlock(noFavouritesYet: Boolean, hasActiveFilters: Boolean, onClear: () -> Unit) {
    Column(horizontalAlignment = Alignment.Start, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            stringResource(if (noFavouritesYet) R.string.recipes_no_favorites else R.string.recipes_no_results),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (hasActiveFilters) {
            OutlinedButton(onClick = onClear, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.recipes_clear_filters))
            }
        }
    }
}

private const val TODAY_PLAN_MAX_ITEMS = 3

/** Pro owners' planned recipes for today: up to three rows, "+N more", a Cook button each and "See the week". */
@Composable
internal fun TodayPlanCard(
    items: List<TodayPlanItem>,
    onOpenRecipe: (Long) -> Unit,
    onCook: (Long) -> Unit,
    onSeeWeek: () -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                stringResource(R.string.recipes_today_plan_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
            val openLabel = stringResource(R.string.recipes_today_plan_open_label)
            items.take(TODAY_PLAN_MAX_ITEMS).forEach { item ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable(onClickLabel = openLabel) { onOpenRecipe(item.recipeId) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        item.title,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    IconButton(onClick = { onCook(item.recipeId) }, modifier = Modifier.size(48.dp)) {
                        Icon(
                            Icons.Filled.PlayArrow,
                            contentDescription = stringResource(R.string.recipes_today_plan_cook_cd, item.title),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
            val more = items.size - TODAY_PLAN_MAX_ITEMS
            if (more > 0) {
                Text(
                    pluralStringResource(R.plurals.recipes_today_plan_more, more, more),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            TextButton(onClick = onSeeWeek, modifier = Modifier.align(Alignment.End)) {
                Text(stringResource(R.string.recipes_today_plan_see_week))
            }
        }
    }
}

/**
 * Free "Surprise me" action. Hidden with fewer than 2 recipes. Once a pick exists it shows a small result card
 * (tap opens the recipe) with "Try another". Everything is at least 48dp tall and wraps at large font scales.
 */
@Composable
internal fun SurpriseMeRow(
    recipeCount: Int,
    pick: RecipeEntity?,
    onSurprise: () -> Unit,
    onOpenRecipe: (Long) -> Unit,
) {
    if (recipeCount < 2) return
    if (pick == null) {
        val cd = stringResource(R.string.recipes_surprise_cd)
        OutlinedButton(
            onClick = onSurprise,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).semantics { contentDescription = cd },
        ) {
            Text(stringResource(R.string.recipes_surprise_me), textAlign = TextAlign.Center)
        }
    } else {
        val openCd = stringResource(R.string.recipes_surprise_open_cd, pick.title)
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    stringResource(R.string.recipes_surprise_title),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    pick.title,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable { onOpenRecipe(pick.id) }
                        .wrapContentHeight(Alignment.CenterVertically)
                        .semantics { contentDescription = openCd },
                )
                TextButton(onClick = onSurprise, modifier = Modifier.heightIn(min = 48.dp).align(Alignment.End)) {
                    Text(stringResource(R.string.recipes_surprise_another))
                }
            }
        }
    }
}

/** Free "Cook again" row: recently cooked recipes, newest first. Each card is at least 48dp tall. */
@Composable
internal fun CookAgainRow(recipes: List<RecipeEntity>, onOpenRecipe: (Long) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(R.string.recipes_cook_again_title),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.semantics { heading() },
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(recipes, key = { it.id }) { recipe ->
                Surface(
                    onClick = { onOpenRecipe(recipe.id) },
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier
                        .width(160.dp)
                        .heightIn(min = 72.dp)
                        .semantics { contentDescription = recipe.title },
                ) {
                    Box(Modifier.padding(12.dp), contentAlignment = Alignment.CenterStart) {
                        Text(
                            recipe.title,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

/** Monthly reminder; no notification permission needed because it only shows inside the app. */
@Composable
private fun BackupNudgeBanner(onBackUp: () -> Unit, onDismiss: () -> Unit) {
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.recipes_backup_nudge), style = MaterialTheme.typography.bodyLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onBackUp) { Text(stringResource(R.string.backup_now)) }
                androidx.compose.material3.TextButton(onClick = onDismiss) { Text(stringResource(R.string.recipes_backup_nudge_dismiss)) }
            }
        }
    }
}

@Composable
internal fun LimitBanner(onOpenPro: () -> Unit) {
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.recipes_limit_banner, Limits.FREE_RECIPE_LIMIT), style = MaterialTheme.typography.bodyLarge)
            Button(onClick = onOpenPro) { Text(stringResource(R.string.pro_buy_no_price)) }
        }
    }
}

@Composable
private fun CategoryTiles(state: RecipeListUiState, onSelect: (Long?) -> Unit, onSeeAll: () -> Unit) {
    val shapes = SpoonfilePolygons.categoryTiles
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(vertical = 4.dp),
    ) {
        itemsIndexed(state.visibleCategories, key = { _, c -> c.category.id }) { index, item ->
            CategoryTile(
                label = item.category.name,
                shape = shapes[index % shapes.size],
                selected = state.selectedCategoryId == item.category.id,
                onClick = { onSelect(item.category.id) },
            )
        }
        if (state.showSeeAll) {
            item(key = "see_all") {
                Surface(
                    onClick = onSeeAll,
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(96.dp),
                ) {
                    Column(
                        Modifier.fillMaxSize().padding(8.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(painterResource(R.drawable.ic_grid), contentDescription = null)
                        Text(
                            stringResource(R.string.categories_see_all),
                            style = MaterialTheme.typography.labelLarge,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun CategoryTile(label: String, shape: Shape, selected: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = shape,
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondaryContainer,
        contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier.size(96.dp),
    ) {
        // Narrow side padding keeps the text area wide; one line, never wrapped, so a word can't be split.
        Box(Modifier.fillMaxSize().padding(horizontal = 6.dp, vertical = 16.dp), contentAlignment = Alignment.Center) {
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun RecipeRow(
    recipe: RecipeEntity,
    load: suspend (String, Int) -> androidx.compose.ui.graphics.ImageBitmap?,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            RecipePhoto(
                imageFile = recipe.imageFile,
                load = load,
                shape = SpoonfilePolygons.thumbnail,
                modifier = Modifier.size(56.dp),
                maxEdge = 160,
            )
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(recipe.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                RecipeMeta(recipe)
            }
            if (recipe.favorite) {
                Icon(Icons.Filled.Favorite, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
            }
        }
    }
}

@Composable
internal fun RecipeGridCard(
    recipe: RecipeEntity,
    load: suspend (String, Int) -> androidx.compose.ui.graphics.ImageBitmap?,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            RecipePhoto(
                imageFile = recipe.imageFile,
                load = load,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth().height(110.dp),
                maxEdge = 480,
            )
            Text(recipe.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            RecipeMeta(recipe)
        }
    }
}

@Composable
internal fun RecipeMeta(recipe: RecipeEntity) {
    val minutes = recipe.totalMinutes ?: recipe.cookMinutes
    val parts = buildList {
        if (recipe.rating > 0) add("★".repeat(recipe.rating.coerceIn(0, 5)))
        if (minutes != null) add(stringResource(R.string.detail_minutes, minutes))
    }
    if (parts.isNotEmpty()) {
        Text(
            parts.joinToString("  ·  "),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    // Wraps at large font scales instead of clipping.
    lastCookedText(recipe.lastCookedAt)?.let {
        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** What the Recipes body shows. [BLANK] until the saved choices are restored. */
internal enum class RecipesBody { BLANK, EMPTY, LIST }

internal fun recipesBody(loaded: Boolean, isEmptyLibrary: Boolean): RecipesBody = when {
    !loaded -> RecipesBody.BLANK
    isEmptyLibrary -> RecipesBody.EMPTY
    else -> RecipesBody.LIST
}

/**
 * First-run state: zero recipes. Four big actions (each opens an existing flow) and a privacy line.
 * Scrolls so nothing clips at large font scales. Free for everyone; never mentions Pro or the limit.
 */
@Composable
internal fun EmptyState(onPasteLink: () -> Unit, onScan: () -> Unit, onImport: () -> Unit, onWriteOwn: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp)
            .padding(bottom = 120.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
    ) {
        Text(
            stringResource(R.string.empty_title),
            style = MaterialTheme.typography.displaySmall,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        Spacer(Modifier.height(8.dp))
        BigButton(stringResource(R.string.empty_paste_link), onPasteLink)
        BigButton(stringResource(R.string.empty_scan), onScan)
        BigButton(stringResource(R.string.empty_import_file), onImport)
        BigButton(stringResource(R.string.empty_write_own), onWriteOwn)
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.empty_privacy),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun BigButton(label: String, onClick: () -> Unit) {
    // Grows with the font scale instead of clipping the label; the visible label is the accessible name.
    FilledTonalButton(onClick = onClick, modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp)) {
        Text(label, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddRecipeSheet(onDismiss: () -> Unit, onAction: (AddAction) -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState()) {
        AddRecipeSheetContent(onAction)
    }
}

/** Sheet body. [insets] (the navigation bar by default) keeps the footer clear of the gesture bar. */
@Composable
internal fun AddRecipeSheetContent(
    onAction: (AddAction) -> Unit,
    insets: WindowInsets = WindowInsets.navigationBars,
) {
    run {
        Column(
            Modifier.windowInsetsPadding(insets).padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(ConnectedGap),
        ) {
            Text(
                stringResource(R.string.add_sheet_title),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.padding(start = 8.dp, bottom = 12.dp),
            )
            val rows = listOf(
                Triple(AddAction.PASTE_LINK, R.string.add_paste_link, R.string.add_paste_link_hint),
                Triple(AddAction.SCAN_PAGE, R.string.add_scan, R.string.add_scan_hint),
                Triple(AddAction.TYPE_IT_IN, R.string.add_type_it_in, R.string.add_type_it_in_hint),
                Triple(AddAction.IMPORT_FILE, R.string.add_import_file, R.string.add_import_file_hint),
            )
            rows.forEachIndexed { index, (action, title, hint) ->
                Surface(
                    onClick = { onAction(action) },
                    shape = connectedShape(index, rows.size),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth().height(72.dp),
                ) {
                    Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.Center) {
                        Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
                        Text(
                            stringResource(hint),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Text(
                stringResource(R.string.chrome_share_tip),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
            Text(
                stringResource(R.string.add_privacy),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CategoriesSheet(
    categories: List<CategoryWithCount>,
    selectedId: Long?,
    onDismiss: () -> Unit,
    onSelect: (Long?) -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        androidx.compose.foundation.lazy.LazyColumn(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(ConnectedGap),
        ) {
            item {
                Text(
                    stringResource(R.string.categories_title),
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.padding(start = 8.dp, bottom = 12.dp),
                )
            }
            item {
                CategoryRow(stringResource(R.string.categories_all), null, selectedId == null, 0, categories.size + 1) { onSelect(null) }
            }
            items(categories.size) { index ->
                val c = categories[index]
                CategoryRow(c.category.name, c.recipeCount, selectedId == c.category.id, index + 1, categories.size + 1) {
                    onSelect(c.category.id)
                }
            }
        }
    }
}

@Composable
private fun CategoryRow(name: String, count: Int?, selected: Boolean, index: Int, total: Int, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = connectedShape(index, total),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth().height(56.dp),
    ) {
        Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            count?.let { Text(it.toString(), style = MaterialTheme.typography.bodyMedium) }
        }
    }
}
