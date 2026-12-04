package com.postpole.spoonfile.ui.share

import android.content.ActivityNotFoundException

/** Longest text handed to a share intent; stays well under the binder transaction limit. */
const val MAX_SHARE_CHARS = 100_000

/** Caps [text] at [MAX_SHARE_CHARS] so the intent cannot exceed the binder limit. */
fun capShareText(text: String): String =
    if (text.length <= MAX_SHARE_CHARS) text else text.take(MAX_SHARE_CHARS)

/**
 * Runs [launch] (a startActivity call for an external intent). Returns true on success, false when no app can
 * handle it or the intent is blocked. Never throws for those cases.
 */
inline fun safeLaunch(launch: () -> Unit): Boolean =
    try {
        launch()
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }
