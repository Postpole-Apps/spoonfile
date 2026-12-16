package com.postpole.spoonfile.ui.recipe

import android.view.WindowManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardCapitalization
import com.postpole.spoonfile.analytics.CookFeedbackDismissMethod
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.runtime.saveable.Saver
import androidx.compose.ui.text.style.TextDecoration
import com.postpole.spoonfile.data.IngredientEntity
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.postpole.spoonfile.R
import com.postpole.spoonfile.data.RecipeWithDetails
import com.postpole.spoonfile.domain.CookTextSize
import com.postpole.spoonfile.domain.QuantityScaler
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import com.postpole.spoonfile.ui.isWideLayout
import androidx.compose.ui.platform.LocalDensity
import com.postpole.spoonfile.domain.UnitConverter
import com.postpole.spoonfile.domain.UnitSystem
import com.postpole.spoonfile.domain.StepTimerParser
import com.postpole.spoonfile.ui.findActivity
import com.postpole.spoonfile.ui.theme.CookBackgroundDark
import com.postpole.spoonfile.ui.theme.CookBackgroundLight
import com.postpole.spoonfile.ui.theme.CookTextDark
import com.postpole.spoonfile.ui.theme.CookTextLight
import com.postpole.spoonfile.ui.theme.SpoonfilePolygons
import com.postpole.spoonfile.ui.theme.SpoonfileText
import kotlinx.coroutines.launch

/** One cook-mode page: a step plus the section header (if any) it falls under. */
internal data class CookPage(val number: Int, val text: String, val section: String?)

internal fun cookPages(details: RecipeWithDetails): List<CookPage> {
    var section: String? = null
    var number = 0
    return buildList {
        for (step in details.steps) {
            if (step.isHeader) {
                section = step.text
            } else {
                add(CookPage(++number, step.text, section))
            }
        }
    }
}

/** Clamps a restored step [index] into `0..lastStep`; 0 when there are no steps. */
internal fun clampStepIndex(index: Int, stepCount: Int): Int = index.coerceIn(0, maxOf(stepCount - 1, 0))

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CookModeScreen(onBack: () -> Unit, viewModel: RecipeDetailViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val details = state.details

    // The screen stays on only while cook mode is visible; the flag is cleared as soon as it leaves.
    val activity = LocalContext.current.findActivity()
    DisposableEffect(activity) {
        activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }

    // Follows the Theme setting: pure black when dark (the screen stays on, OLED), primaryContainer when light.
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val background = if (dark) CookBackgroundDark else CookBackgroundLight
    val content = if (dark) CookTextDark else CookTextLight

    Surface(color = background, contentColor = content, modifier = Modifier.fillMaxSize()) {
        val pages = remember(details) { details?.let(::cookPages).orEmpty() }
        if (details == null || pages.isEmpty()) {
            Column(
                Modifier.fillMaxSize().statusBarsPadding().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                if (details != null) Text(stringResource(R.string.cook_no_steps), style = MaterialTheme.typography.titleLarge)
                TextButton(onClick = onBack) { Text(stringResource(R.string.cook_exit), color = content) }
            }
        } else {
            val noteEntry = stringResource(R.string.cook_feedback_note_entry)
            CookPager(
                details,
                pages,
                state.scale,
                content,
                background,
                onBack,
                onCompleted = viewModel::onCookCompleted,
                onSaveFeedback = { rating, note ->
                    viewModel.saveCookFeedback(rating, note, { date, text -> noteEntry.format(date, text) }) { onBack() }
                },
                onSkipFeedback = { method ->
                    viewModel.skipCookFeedback(method)
                    onBack()
                },
                units = state.units,
                textSize = state.cookTextSize,
                onTextSizeChange = viewModel::setCookTextSize,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun CookPager(
    details: RecipeWithDetails,
    pages: List<CookPage>,
    scale: Double,
    content: Color,
    background: Color,
    onBack: () -> Unit,
    onCompleted: suspend () -> Unit,
    onSaveFeedback: (rating: Int, note: String) -> Unit,
    onSkipFeedback: (method: String) -> Unit,
    units: UnitSystem = UnitSystem.AS_WRITTEN,
    textSize: CookTextSize = CookTextSize.NORMAL,
    onTextSizeChange: (CookTextSize) -> Unit = {},
) {
    val textFactor = CookTextSize.effectiveMultiplier(LocalDensity.current.fontScale, textSize)
    val wide = isWideLayout()
    val pagerState = rememberPagerState { pages.size }
    val scope = rememberCoroutineScope()
    var showIngredients by rememberSaveable { mutableStateOf(false) }
    var showFeedback by rememberSaveable { mutableStateOf(false) }
    // The pager restores its own page across rotation and process death; clamp in case the recipe shrank.
    val page = clampStepIndex(pagerState.currentPage, pages.size)
    val last = page == pages.lastIndex
    // One timer per cook-mode session; it lives here so it survives step swipes and rotation.
    var timer by rememberSaveable(stateSaver = CookTimerState.Saver) { mutableStateOf(CookTimerState()) }
    // Ingredient ids ticked off in the drawer; session-only, cleared when cook mode is left.
    var checkedIds by rememberSaveable(stateSaver = CheckedIdsSaver) { mutableStateOf(emptySet<Long>()) }
    val suggested = remember(pages, page) { StepTimerParser.parse(pages[page].text) }

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 20.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.cook_exit))
            }
            Text(
                stringResource(R.string.cook_step_of, page + 1, pages.size),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            val sizeCd = stringResource(R.string.cook_text_size_cd, stringResource(textSize.labelRes()))
            TextButton(
                onClick = { onTextSizeChange(CookTextSize.entries[(textSize.ordinal + 1) % CookTextSize.entries.size]) },
                modifier = Modifier.heightIn(min = 48.dp).widthIn(min = 48.dp).semantics { contentDescription = sizeCd },
            ) { Text(stringResource(R.string.cook_text_size_glyph), color = content, fontWeight = FontWeight.Bold) }
            Text("●  " + stringResource(R.string.cook_screen_on), style = MaterialTheme.typography.labelLarge)
        }
        val progressCd = stringResource(R.string.cook_progress_cd)
        LinearWavyProgressIndicator(
            progress = { (page + 1f) / pages.size },
            color = content,
            trackColor = content.copy(alpha = 0.24f),
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).semantics { contentDescription = progressCd },
        )

        // On wide screens the ingredients are a side panel next to the step; on phones they are a bottom sheet.
        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            HorizontalPager(state = pagerState, modifier = Modifier.weight(1f).fillMaxHeight()) { index ->
                val item = pages[index]
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    Surface(
                        shape = SpoonfilePolygons.stepNumber,
                        color = content,
                        contentColor = background,
                        modifier = Modifier.size(120.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(item.number.toString(), style = SpoonfileText.cookStepNumber)
                        }
                    }
                    item.section?.let {
                        Text(it, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                    }
                    // The whole step is always shown; long steps scroll. A readable line length on wide screens.
                    Text(
                        item.text,
                        fontSize = 31.sp * textFactor,
                        lineHeight = 40.sp * textFactor,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.widthIn(max = COOK_TEXT_MAX_WIDTH),
                    )
                }
            }
            if (wide && showIngredients) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = content.copy(alpha = 0.08f),
                    contentColor = content,
                    modifier = Modifier.width(COOK_SIDE_PANEL_WIDTH).fillMaxHeight().testTag(COOK_INGREDIENTS_PANEL),
                ) {
                    Column {
                        Text(
                            stringResource(R.string.cook_ingredients),
                            style = MaterialTheme.typography.headlineSmall,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                        )
                        CookIngredientsList(
                            ingredients = details.ingredients,
                            scale = scale,
                            checkedIds = checkedIds,
                            onToggle = { id, checked -> checkedIds = if (checked) checkedIds + id else checkedIds - id },
                            units = units,
                            textSize = textSize,
                            horizontalPadding = 20.dp,
                            headerColor = content,
                            textColor = content,
                            checkedTextColor = content.copy(alpha = 0.6f),
                        )
                    }
                }
            }
        }

        Column(
            Modifier.widthIn(max = COOK_CONTROLS_MAX_WIDTH).fillMaxWidth().align(Alignment.CenterHorizontally),
        ) {
        CookTimerSection(
            timer = timer,
            onTimerChange = { timer = it },
            suggestedSeconds = suggested,
            content = content,
        )

        Row(
            Modifier.fillMaxWidth().padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedButton(
                onClick = { scope.launch { pagerState.animateScrollToPage(page - 1) } },
                enabled = page > 0,
                modifier = Modifier.heightIn(min = 56.dp).weight(1f),
            ) { Text(stringResource(R.string.cook_back), color = content.copy(alpha = if (page > 0) 1f else 0.4f)) }
            TextButton(onClick = { showIngredients = if (wide) !showIngredients else true }, modifier = Modifier.heightIn(min = 56.dp)) {
                Text(stringResource(R.string.cook_ingredients), color = content)
            }
            Button(
                // "Done" on the last step is a completion; Exit / back is not. Recorded first, so a cook counts
                // even if the feedback sheet is skipped.
                onClick = { if (last) scope.launch { onCompleted(); showFeedback = true } else scope.launch { pagerState.animateScrollToPage(page + 1) } },
                modifier = Modifier.heightIn(min = 56.dp).weight(1f),
            ) { Text(stringResource(if (last) R.string.cook_done else R.string.cook_next)) }
        }
        }
    }

    if (showFeedback) {
        CookFeedbackSheet(
            currentRating = details.recipe.rating,
            onSave = onSaveFeedback,
            onSkip = onSkipFeedback,
        )
    }

    if (showIngredients && !wide) {
        CookIngredientsSheet(
            ingredients = details.ingredients,
            scale = scale,
            checkedIds = checkedIds,
            onToggle = { id, checked -> checkedIds = if (checked) checkedIds + id else checkedIds - id },
            onDismiss = { showIngredients = false },
            units = units,
            textSize = textSize,
        )
    }
}

@androidx.annotation.StringRes
private fun CookTextSize.labelRes(): Int = when (this) {
    CookTextSize.NORMAL -> R.string.cook_text_size_normal
    CookTextSize.LARGE -> R.string.cook_text_size_large
    CookTextSize.LARGER -> R.string.cook_text_size_larger
    CookTextSize.LARGEST -> R.string.cook_text_size_largest
}

/** Saves the checked ingredient ids as a list so they survive rotation (and process death when a handle exists). */
internal val CheckedIdsSaver = Saver<Set<Long>, List<Long>>(
    save = { it.toList() },
    restore = { it.toSet() },
)

/**
 * The Ingredients drawer: headers as plain text, every other line a checkbox row. The checked set is owned by the
 * caller; ticks are for this cook-mode visit only.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CookIngredientsSheet(
    ingredients: List<IngredientEntity>,
    scale: Double,
    checkedIds: Set<Long>,
    onToggle: (id: Long, checked: Boolean) -> Unit,
    onDismiss: () -> Unit,
    units: UnitSystem = UnitSystem.AS_WRITTEN,
    textSize: CookTextSize = CookTextSize.NORMAL,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Text(
            stringResource(R.string.cook_ingredients),
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
        )
        CookIngredientsList(ingredients, scale, checkedIds, onToggle, units, textSize)
    }
}

/** Every ingredient, in full: headers as plain text, other lines as checkbox rows. Shared by the sheet and the side panel. */
@Composable
internal fun CookIngredientsList(
    ingredients: List<IngredientEntity>,
    scale: Double,
    checkedIds: Set<Long>,
    onToggle: (id: Long, checked: Boolean) -> Unit,
    units: UnitSystem = UnitSystem.AS_WRITTEN,
    textSize: CookTextSize = CookTextSize.NORMAL,
    horizontalPadding: Dp = 24.dp,
    headerColor: Color = MaterialTheme.colorScheme.primary,
    textColor: Color = MaterialTheme.colorScheme.onSurface,
    checkedTextColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    val textFactor = CookTextSize.effectiveMultiplier(LocalDensity.current.fontScale, textSize)
    val bodyStyle = MaterialTheme.typography.bodyLarge
    LazyColumn(
        contentPadding = PaddingValues(horizontal = horizontalPadding, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(ingredients, key = { it.id }) { ingredient ->
            if (ingredient.isHeader) {
                Text(
                    ingredient.text,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = headerColor,
                )
            } else {
                val checked = ingredient.id in checkedIds
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .toggleable(value = checked, role = Role.Checkbox) { onToggle(ingredient.id, it) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // The row is the single toggle target, so the checkbox itself has no handler.
                    Checkbox(checked = checked, onCheckedChange = null)
                    Text(
                        UnitConverter.convert(QuantityScaler.scale(ingredient.text, scale), units),
                        style = bodyStyle,
                        fontSize = bodyStyle.fontSize * textFactor,
                        lineHeight = bodyStyle.lineHeight * textFactor,
                        textDecoration = if (checked) TextDecoration.LineThrough else TextDecoration.None,
                        color = if (checked) checkedTextColor else textColor,
                        modifier = Modifier.padding(start = 12.dp),
                    )
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

private val COOK_TEXT_MAX_WIDTH = 640.dp
private val COOK_CONTROLS_MAX_WIDTH = 720.dp
private val COOK_SIDE_PANEL_WIDTH = 320.dp
internal const val COOK_INGREDIENTS_PANEL = "cook_ingredients_panel"

/**
 * "How did it go?" after the last step: optional star rating and a note for next time. Each way out calls
 * exactly one of [onSave] / [onSkip], once.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun CookFeedbackSheet(currentRating: Int, onSave: (Int, String) -> Unit, onSkip: (method: String) -> Unit) {
    var rating by rememberSaveable { mutableIntStateOf(currentRating) }
    var note by rememberSaveable { mutableStateOf("") }
    var closing by rememberSaveable { mutableStateOf(false) }
    val selectedLabel = stringResource(R.string.cook_feedback_star_selected)
    val notSelectedLabel = stringResource(R.string.cook_feedback_star_not_selected)

    ModalBottomSheet(
        onDismissRequest = {
            if (!closing) {
                closing = true
                onSkip(CookFeedbackDismissMethod.SWIPE)
            }
        },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            Modifier
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                stringResource(R.string.cook_feedback_title),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                stringResource(R.string.cook_feedback_rating_label),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                for (star in 1..RecipeDetailViewModel.MAX_RATING) {
                    val starCd = pluralStringResource(R.plurals.cook_feedback_star_cd, star, star)
                    IconButton(
                        onClick = { rating = if (rating == star) 0 else star },
                        modifier = Modifier.size(48.dp).semantics {
                            contentDescription = starCd
                            stateDescription = if (star <= rating) selectedLabel else notSelectedLabel
                            role = Role.RadioButton
                        },
                    ) {
                        Icon(
                            Icons.Filled.Star,
                            contentDescription = null,
                            tint = if (star <= rating) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.outline,
                            modifier = Modifier.size(32.dp),
                        )
                    }
                }
            }
            OutlinedTextField(
                value = note,
                onValueChange = { note = it.take(CookFeedback.NOTE_MAX) },
                label = { Text(stringResource(R.string.cook_feedback_note_label)) },
                placeholder = { Text(stringResource(R.string.cook_feedback_note_hint)) },
                minLines = 2,
                maxLines = 5,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TextButton(
                    onClick = {
                        if (!closing) {
                            closing = true
                            onSkip(CookFeedbackDismissMethod.SKIP)
                        }
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text(stringResource(R.string.cook_feedback_skip)) }
                Button(
                    onClick = {
                        if (!closing) {
                            closing = true
                            onSave(rating, note)
                        }
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text(stringResource(R.string.save)) }
            }
        }
    }
}
