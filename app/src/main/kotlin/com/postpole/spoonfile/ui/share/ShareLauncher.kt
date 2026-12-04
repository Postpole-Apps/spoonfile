package com.postpole.spoonfile.ui.share

import android.content.Intent
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import com.postpole.spoonfile.R
import kotlinx.coroutines.launch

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
    val currentNoAppMessage by rememberUpdatedState(noAppMessage)
    return remember(context, scope, viewModel) {
        { subject, text, source, chooserTitle ->
            scope.launch {
                val body = viewModel.prepare(text, source, currentFooterLine)
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, subject)
                    putExtra(Intent.EXTRA_TEXT, capShareText(body))
                }
                if (!context.safeStartActivity(Intent.createChooser(send, chooserTitle))) {
                    Toast.makeText(context, currentNoAppMessage, Toast.LENGTH_SHORT).show()
                }
            }
            Unit
        }
    }
}
