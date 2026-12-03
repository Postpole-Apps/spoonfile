package com.postpole.spoonfile.ui.importer

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.postpole.spoonfile.R
import com.postpole.spoonfile.data.CategoryEntity
import com.postpole.spoonfile.ui.recipe.RecipeEditForm
import com.postpole.spoonfile.ui.recipe.RecipeFormFields
import com.postpole.spoonfile.ui.recipe.contentEquals
import com.postpole.spoonfile.ui.theme.RecipePhotoShape

private class PreviewBaseline(val form: RecipeEditForm, val hasPhoto: Boolean, val selected: Set<String>)

/** The editable preview of an imported recipe. Nothing is saved until Save is tapped. */
@Composable
fun ImportPreviewScreen(
    suggestedCategories: List<String>,
    onClose: () -> Unit,
    viewModel: ImportLinkViewModel,
) {
    val form by viewModel.form.collectAsStateWithLifecycle()
    val photo by viewModel.photo.collectAsStateWithLifecycle()
    val categories by viewModel.categories.collectAsStateWithLifecycle()
    val selected by viewModel.selectedSuggestions.collectAsStateWithLifecycle()

    // Baseline taken on first composition, when the preview form is already filled.
    val baseline = remember { PreviewBaseline(form, photo != null, selected) }
    val isDirty = !baseline.form.contentEquals(form) ||
        baseline.hasPhoto != (photo != null) ||
        baseline.selected != selected

    ImportPreviewContent(
        form = form,
        photo = photo,
        categories = categories,
        suggestedCategories = suggestedCategories,
        selectedSuggestions = selected,
        isDirty = isDirty,
        onClose = onClose,
        onSave = viewModel::save,
        onEdit = viewModel::edit,
        onTitle = viewModel::setTitle,
        onRating = viewModel::setRating,
        onToggleCategory = viewModel::toggleCategory,
        onCreateCategory = viewModel::createCategory,
        onToggleSuggestion = viewModel::toggleSuggestion,
        onRemovePhoto = viewModel::removePhoto,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ImportPreviewContent(
    form: RecipeEditForm,
    photo: ImageBitmap?,
    categories: List<CategoryEntity>,
    suggestedCategories: List<String>,
    selectedSuggestions: Set<String>,
    isDirty: Boolean,
    onClose: () -> Unit,
    onSave: () -> Unit,
    onEdit: ((RecipeEditForm) -> RecipeEditForm) -> Unit,
    onTitle: (String) -> Unit,
    onRating: (Int) -> Unit,
    onToggleCategory: (Long) -> Unit,
    onCreateCategory: (String) -> Unit,
    onToggleSuggestion: (String) -> Unit,
    onRemovePhoto: () -> Unit,
) {
    var confirmLeave by remember { mutableStateOf(false) }
    val requestClose = { if (isDirty) confirmLeave = true else onClose() }
    BackHandler(onBack = requestClose)

    if (confirmLeave) {
        AlertDialog(
            onDismissRequest = { confirmLeave = false },
            title = { Text(stringResource(R.string.import_preview_unsaved_title)) },
            text = { Text(stringResource(R.string.import_preview_unsaved_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmLeave = false
                        onClose()
                    },
                ) { Text(stringResource(R.string.import_preview_unsaved_leave)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmLeave = false }) {
                    Text(stringResource(R.string.import_preview_unsaved_keep))
                }
            },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.import_preview_title)) },
                navigationIcon = {
                    IconButton(onClick = requestClose) {
                        Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.cancel))
                    }
                },
                actions = {
                    TextButton(onClick = onSave, enabled = !form.saving) { Text(stringResource(R.string.save)) }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            photo?.let { bitmap ->
                Surface(
                    shape = RecipePhotoShape,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.widthIn(max = 328.dp).fillMaxWidth().height(160.dp)
                        .align(Alignment.CenterHorizontally).clip(RecipePhotoShape),
                ) {
                    Image(
                        bitmap = bitmap,
                        contentDescription = stringResource(R.string.detail_photo_cd),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                OutlinedButton(onClick = onRemovePhoto, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    Text(stringResource(R.string.edit_photo_remove))
                }
            }
            if (form.sourceName.isNotBlank()) {
                Text(
                    stringResource(R.string.detail_source, form.sourceName),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            val missing = when {
                form.ingredients.isBlank() && form.steps.isBlank() -> R.string.import_preview_no_ingredients_or_steps
                form.ingredients.isBlank() -> R.string.import_preview_no_ingredients
                form.steps.isBlank() -> R.string.import_preview_no_steps
                else -> null
            }
            if (missing != null) {
                Surface(
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
                ) {
                    Text(
                        stringResource(missing),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }
            RecipeFormFields(
                form = form,
                categories = categories,
                onEdit = onEdit,
                onTitle = onTitle,
                onRating = onRating,
                onToggleCategory = onToggleCategory,
                onCreateCategory = onCreateCategory,
                suggestedCategories = suggestedCategories,
                selectedSuggestions = selectedSuggestions,
                onToggleSuggestion = onToggleSuggestion,
            )
        }
    }
}
