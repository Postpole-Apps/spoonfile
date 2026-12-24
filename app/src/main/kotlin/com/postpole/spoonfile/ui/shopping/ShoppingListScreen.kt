package com.postpole.spoonfile.ui.shopping

import com.postpole.spoonfile.ui.share.ShareSource
import com.postpole.spoonfile.ui.share.rememberShareLauncher
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import com.postpole.spoonfile.ui.findActivity
import com.postpole.spoonfile.ui.showLatestSnackbar
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import com.postpole.spoonfile.exporter.ShoppingListTextFormatter
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.foundation.clickable
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.ui.platform.LocalDensity
import com.postpole.spoonfile.BuildConfig
import com.postpole.spoonfile.R
import com.postpole.spoonfile.ads.AdBanner
import com.postpole.spoonfile.data.ShoppingItemEntity
import com.postpole.spoonfile.domain.QuantityScaler

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShoppingListScreen(
    onBack: () -> Unit,
    viewModel: ShoppingListViewModel = hiltViewModel(),
    banner: @Composable () -> Unit = { AdBanner(BuildConfig.AD_UNIT_BANNER_SHOPPING) },
    share: (subject: String, text: String, source: ShareSource, chooserTitle: String) -> Unit = rememberShareLauncher(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val otherLabel = stringResource(R.string.shopping_other)
    val shareTitle = stringResource(R.string.shopping_share)
    val pendingUndo by viewModel.pendingUndo.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val undoLabel = stringResource(R.string.shopping_undo)
    var editingId by rememberSaveable { mutableStateOf<Long?>(null) }

    LaunchedEffect(pendingUndo) {
        val pending = pendingUndo ?: return@LaunchedEffect
        val message = when (pending.kind) {
            UndoKind.REMOVE -> {
                val text = pending.items.single().text
                val capped = if (text.length > MAX_SNACKBAR_ITEM_CHARS) text.take(MAX_SNACKBAR_ITEM_CHARS) + "…" else text
                context.getString(R.string.shopping_item_removed, capped)
            }
            UndoKind.CLEAR_CHECKED -> context.resources.getQuantityString(
                R.plurals.shopping_cleared,
                pending.items.size,
                pending.items.size,
            )
        }
        val result = snackbarHostState.showLatestSnackbar(
            message,
            actionLabel = undoLabel,
            withDismissAction = true,
            duration = SnackbarDuration.Long,
        )
        when (result) {
            SnackbarResult.ActionPerformed -> viewModel.undo()
            SnackbarResult.Dismissed -> viewModel.clearUndo()
        }
    }
    // Leaving the screen drops any pending Undo so coming back never shows a stale one.
    // onDispose also runs on rotation/config change, but the ViewModel survives that and the
    // Undo (and its snackbar, re-shown by the LaunchedEffect above) must survive too, so skip
    // the clear then. Do not remove this check.
    val activity = context.findActivity()
    DisposableEffect(Unit) {
        onDispose {
            if (activity?.isChangingConfigurations != true) {
                viewModel.clearUndo()
            }
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.nav_shopping_list)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                actions = {
                    TextButton(onClick = viewModel::clearChecked, enabled = state.hasChecked) {
                        Text(stringResource(R.string.shopping_clear_checked))
                    }
                    var menu by remember { mutableStateOf(false) }
                    IconButton(onClick = { menu = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.detail_more))
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text(shareTitle) },
                            leadingIcon = { Icon(Icons.Filled.Share, contentDescription = null) },
                            enabled = state.canShare,
                            onClick = {
                                menu = false
                                val text = ShoppingListTextFormatter.format(
                                    state.groups.map { g ->
                                        ShoppingListTextFormatter.Section(
                                            g.aisle?.let { context.getString(AisleKeywords.label(it)) } ?: g.title ?: otherLabel,
                                            g.items.map { ShoppingListTextFormatter.Item(it.text, it.checked) },
                                        )
                                    },
                                )
                                if (text.isNotEmpty()) {
                                    viewModel.onShareList()
                                    share(context.getString(R.string.nav_shopping_list), text, ShareSource.SHOPPING_LIST, shareTitle)
                                }
                            },
                        )
                    }
                },
            )
        },
        bottomBar = {
            Column {
                // Banner above the add-item field, hidden while the keyboard is open so it never rides up
                // over what the user is typing. The add bar below owns the navigation-bar inset.
                if (WindowInsets.ime.getBottom(LocalDensity.current) == 0) {
                    banner()
                }
                val suggestions by viewModel.suggestions.collectAsStateWithLifecycle()
                AddItemBar(
                    onAdd = viewModel::addItem,
                    suggestions = suggestions,
                    onQueryChange = viewModel::onQueryChange,
                    onSuggestion = viewModel::addSuggestion,
                )
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                !state.loaded -> Unit
                state.isEmpty -> Text(
                    stringResource(R.string.shopping_empty),
                    modifier = Modifier.padding(24.dp),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                else -> LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    state.groups.forEach { group ->
                        item(key = group.key) {
                            Text(
                                group.aisle?.let { stringResource(AisleKeywords.label(it)) } ?: group.title ?: otherLabel,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(top = 16.dp, bottom = 4.dp).semantics { heading() },
                            )
                        }
                        items(group.items, key = { "i${it.id}" }) { item ->
                            ShoppingItemRow(
                                item,
                                onChecked = { viewModel.setChecked(item.id, it) },
                                onRemove = { viewModel.removeItem(item.id) },
                                onEdit = { editingId = item.id },
                            )
                        }
                    }
                }
            }
        }
    }
    val editing = editingId?.let { id -> state.groups.firstNotNullOfOrNull { g -> g.items.firstOrNull { it.id == id } } }
    if (editing != null) {
        EditItemDialog(
            initial = editing.text,
            onSave = { text -> viewModel.editItem(editing, text).also { if (it) editingId = null } },
            onDismiss = { editingId = null },
        )
    }
}

@Composable
internal fun EditItemDialog(initial: String, onSave: (String) -> Boolean, onDismiss: () -> Unit) {
    var text by rememberSaveable { mutableStateOf(initial) }
    var error by rememberSaveable { mutableStateOf(false) }
    val save = { if (!onSave(text)) error = true }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.shopping_edit_title)) },
        text = {
            EditItemField(
                text = text,
                error = error,
                onChange = {
                    text = it
                    error = false
                },
                onDone = { save() },
            )
        },
        confirmButton = { TextButton(onClick = { save() }) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** The dialog's text field: shows an inline error when [error] is set. */
@Composable
internal fun EditItemField(text: String, error: Boolean, onChange: (String) -> Unit, onDone: () -> Unit) {
    OutlinedTextField(
        value = text,
        onValueChange = onChange,
        label = { Text(stringResource(R.string.shopping_edit_label)) },
        singleLine = true,
        isError = error,
        supportingText = if (error) {
            { Text(stringResource(R.string.shopping_edit_empty_error)) }
        } else {
            null
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
internal fun ShoppingItemRow(
    item: ShoppingItemEntity,
    onChecked: (Boolean) -> Unit,
    onRemove: () -> Unit,
    onEdit: () -> Unit = {},
) {
    val (quantity, name) = remember(item.text) { QuantityScaler.split(item.text) }
    val decoration = if (item.checked) TextDecoration.LineThrough else TextDecoration.None
    val color = if (item.checked) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = item.checked, onCheckedChange = onChecked)
        // Quantity column, then the item. Text always wraps in full: no truncation.
        Text(
            quantity,
            style = MaterialTheme.typography.bodyLarge,
            textDecoration = decoration,
            color = color,
            modifier = Modifier.width(64.dp).clickable(onClick = onEdit),
        )
        Text(
            name,
            style = MaterialTheme.typography.bodyLarge,
            textDecoration = decoration,
            color = color,
            modifier = Modifier.weight(1f).clickable(onClick = onEdit).padding(vertical = 8.dp),
        )
        IconButton(onClick = onRemove, modifier = Modifier.size(48.dp)) {
            Icon(
                Icons.Filled.Close,
                contentDescription = stringResource(R.string.shopping_remove_item_cd, item.text),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private const val MAX_SNACKBAR_ITEM_CHARS = 40

/** Docked at the bottom: a 56 dp pill. New items go to "Other". */
@Composable
internal fun AddItemBar(
    onAdd: (String) -> Unit,
    suggestions: List<String> = emptyList(),
    onQueryChange: (String) -> Unit = {},
    onSuggestion: (String) -> Unit = {},
) {
    var text by rememberSaveable { mutableStateOf("") }
    // Keeps the ViewModel's query in step with the field, including after the field's text is restored.
    LaunchedEffect(text) { onQueryChange(text) }
    val submit = {
        if (text.isNotBlank()) {
            onAdd(text)
            text = ""
        }
    }
    Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.navigationBarsPadding().imePadding()) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
            if (text.isNotBlank() && suggestions.isNotEmpty()) {
                // Capped and scrollable so five rows at a large font scale never push the field off screen.
                Column(Modifier.fillMaxWidth().heightIn(max = 240.dp).verticalScroll(rememberScrollState())) {
                    suggestions.forEach { suggestion ->
                        val cd = stringResource(R.string.shopping_suggestion_cd, suggestion)
                        Text(
                            suggestion,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable(onClick = {
                                    onSuggestion(suggestion)
                                    text = ""
                                })
                                .padding(horizontal = 16.dp, vertical = 12.dp)
                                .semantics { contentDescription = cd },
                        )
                    }
                }
            }
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                placeholder = { Text(stringResource(R.string.shopping_add_item)) },
                singleLine = true,
                shape = RoundedCornerShape(28.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submit() }),
                trailingIcon = {
                    IconButton(onClick = { submit() }, enabled = text.isNotBlank()) {
                        Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.shopping_add_item_cd))
                    }
                },
                modifier = Modifier.fillMaxWidth().height(56.dp),
            )
        }
    }
}
