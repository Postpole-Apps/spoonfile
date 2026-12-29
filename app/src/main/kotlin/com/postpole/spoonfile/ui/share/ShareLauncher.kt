package com.postpole.spoonfile.ui.share

import android.content.Intent
import android.graphics.Bitmap
import com.postpole.spoonfile.data.RecipeWithDetails
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import com.postpole.spoonfile.BuildConfig
import com.postpole.spoonfile.R
import kotlinx.coroutines.launch

/**
 * Returns a function that renders a recipe card image, writes it to the cache (deleting older cards) and opens the
 * share chooser for it. The Play link text is added only when the Settings footer switch is on. Never throws:
 * a render or write failure, or a missing handler, shows a toast.
 */
@Composable
fun rememberShareImageLauncher(): (details: RecipeWithDetails, loadPhoto: suspend (String) -> Bitmap?, chooserTitle: String) -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val viewModel = hiltViewModel<ShareViewModel>()
    val labels = RecipeCardLabels(
        servings = stringResource(R.string.detail_servings),
        total = stringResource(R.string.detail_time_total),
        minutes = { context.getString(R.string.detail_minutes, it) },
        more = { context.getString(R.string.share_image_more, it) },
        footer = stringResource(R.string.app_name),
    )
    val currentLabels by rememberUpdatedState(labels)
    val footerLine = stringResource(R.string.share_footer_line)
    val currentFooterLine by rememberUpdatedState(footerLine)
    val noAppMessage = stringResource(R.string.share_no_app)
    val failedMessage = stringResource(R.string.share_image_failed)
    return remember(context, scope, viewModel) {
        { details, loadPhoto, chooserTitle ->
            scope.launch {
                val file = try {
                    withContext(Dispatchers.Default) {
                        val card = RecipeCardRenderer.renderRecipe(details, currentLabels, loadPhoto)
                        try {
                            RecipeCardRenderer.writeToCache(context.cacheDir, card)
                        } finally {
                            card.recycle()
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    viewModel.reportImageFailure(e)
                    null
                }
                if (file == null) {
                    Toast.makeText(context, failedMessage, Toast.LENGTH_SHORT).show()
                    return@launch
                }
                val text = viewModel.prepareImage(currentFooterLine)
                val launched = try {
                    val send = RecipeCardRenderer.shareIntent(
                        RecipeCardRenderer.uriFor(context, file),
                        details.recipe.title,
                        text,
                    )
                    safeLaunch(viewModel::reportLaunchFailure) { context.startActivity(Intent.createChooser(send, chooserTitle)) }
                } catch (_: IllegalArgumentException) {
                    false
                }
                if (!launched) Toast.makeText(context, noAppMessage, Toast.LENGTH_SHORT).show()
            }
            Unit
        }
    }
}

/**
 * Returns a function that renders the visible week as a card image ([WeekCardRenderer]), writes it to the same
 * cache folder (deleting older cards) and opens the share chooser. Same footer switch, failure reporting and
 * "no app" handling as [rememberShareImageLauncher]; logs `share` with `content_type=meal_plan_image`.
 */
@Composable
fun rememberShareWeekImageLauncher(): (content: WeekCardContent, subject: String, chooserTitle: String) -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val viewModel = hiltViewModel<ShareViewModel>()
    val labels = WeekCardLabels(
        more = { context.getString(R.string.share_image_more, it) },
        footer = stringResource(R.string.app_name),
    )
    val currentLabels by rememberUpdatedState(labels)
    val footerLine = stringResource(R.string.share_footer_line)
    val currentFooterLine by rememberUpdatedState(footerLine)
    val noAppMessage = stringResource(R.string.share_no_app)
    val failedMessage = stringResource(R.string.share_image_failed)
    return remember(context, scope, viewModel) {
        { content, subject, chooserTitle ->
            scope.launch {
                val file = try {
                    withContext(Dispatchers.Default) {
                        val card = WeekCardRenderer.render(content, currentLabels)
                        try {
                            RecipeCardRenderer.writeToCache(context.cacheDir, card, WeekCardRenderer.CACHE_PREFIX)
                        } finally {
                            card.recycle()
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    viewModel.reportImageFailure(e)
                    null
                }
                if (file == null) {
                    Toast.makeText(context, failedMessage, Toast.LENGTH_SHORT).show()
                    return@launch
                }
                val text = viewModel.prepareImage(currentFooterLine, ShareSource.MEAL_PLAN_IMAGE)
                val launched = try {
                    val send = RecipeCardRenderer.shareIntent(RecipeCardRenderer.uriFor(context, file), subject, text)
                    safeLaunch(viewModel::reportLaunchFailure) { context.startActivity(Intent.createChooser(send, chooserTitle)) }
                } catch (_: IllegalArgumentException) {
                    false
                }
                if (!launched) Toast.makeText(context, noAppMessage, Toast.LENGTH_SHORT).show()
            }
            Unit
        }
    }
}

/** The "Tell a friend" share: one fixed sentence plus the Play link, nothing from the user's data. */
object TellAFriend {
    fun text(sentence: String, applicationId: String): String =
        sentence + "\n" + ShareFooter.link(applicationId, ShareSource.TELL_A_FRIEND)

    /** A plain `ACTION_SEND` with only `EXTRA_TEXT` (no subject, stream or other extras). */
    fun intent(text: String): Intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
}

/**
 * Returns a function that opens the system share chooser with the fixed "Tell a friend" text and Play link, and
 * logs `share_app`. Independent of the recipe footer switch. A missing handler shows the usual "no app" toast.
 */
@Composable
fun rememberTellAFriendLauncher(): () -> Unit {
    val context = LocalContext.current
    val viewModel = hiltViewModel<ShareViewModel>()
    val sentence = stringResource(R.string.share_app_text)
    val currentSentence by rememberUpdatedState(sentence)
    val chooserTitle = stringResource(R.string.settings_tell_a_friend)
    val noAppMessage = stringResource(R.string.share_no_app)
    return remember(context, viewModel) {
        {
            viewModel.onTellAFriend()
            val send = TellAFriend.intent(TellAFriend.text(currentSentence, BuildConfig.APPLICATION_ID))
            val launched = safeLaunch(viewModel::reportLaunchFailure) { context.startActivity(Intent.createChooser(send, chooserTitle)) }
            if (!launched) Toast.makeText(context, noAppMessage, Toast.LENGTH_SHORT).show()
        }
    }
}

/**
 * Returns a function that opens the system share chooser for plain text. The setting is read when it is
 * called, and the footer line and Play link are added unless the user turned them off.
 */
@Composable
fun rememberShareLauncher(): (subject: String, text: String, source: ShareSource, chooserTitle: String) -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val viewModel = hiltViewModel<ShareViewModel>()
    val footerLine = stringResource(R.string.share_footer_line)
    val currentFooterLine by rememberUpdatedState(footerLine)
    val noAppMessage = stringResource(R.string.share_no_app)
    return remember(context, scope, viewModel) {
        { subject, text, source, chooserTitle ->
            scope.launch {
                val body = capShareText(viewModel.prepare(text, source, currentFooterLine))
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, subject)
                    putExtra(Intent.EXTRA_TEXT, body)
                }
                val launched = safeLaunch(viewModel::reportLaunchFailure) { context.startActivity(Intent.createChooser(send, chooserTitle)) }
                if (!launched) {
                    Toast.makeText(context, noAppMessage, Toast.LENGTH_SHORT).show()
                }
            }
            Unit
        }
    }
}
