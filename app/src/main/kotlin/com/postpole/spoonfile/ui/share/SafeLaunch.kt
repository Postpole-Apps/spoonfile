package com.postpole.spoonfile.ui.share

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent

/** Largest text we put in a share intent; bigger payloads risk the binder transaction limit. */
const val MAX_SHARE_CHARS = 100_000

fun capShareText(text: String): String = if (text.length <= MAX_SHARE_CHARS) text else text.take(MAX_SHARE_CHARS)

/**
 * Runs [launch] and returns true on success. Returns false (never throws) when no app can handle the
 * intent or it is blocked.
 */
fun safeLaunch(launch: () -> Unit): Boolean = try {
    launch()
    true
} catch (_: ActivityNotFoundException) {
    false
} catch (_: SecurityException) {
    false
}

/** Starts [intent] from this context; false if nothing could handle it. */
fun Context.safeStartActivity(intent: Intent): Boolean = safeLaunch { startActivity(intent) }
