package com.postpole.spoonfile.analytics

import java.util.concurrent.ConcurrentHashMap

/**
 * Records caught failures as Crashlytics non-fatals so we can see what breaks, without any user data.
 * [tag] must be one of [CrashTags.ALL]; the throwable's message is never reported.
 */
interface CrashReporter {
    fun recordNonFatal(tag: String, t: Throwable)
}

/** Fixed short tags for the call sites. Anything else is dropped, so a tag can never carry user text. */
object CrashTags {
    const val IMPORT_LINK = "import_link"
    const val SCAN = "scan"
    const val IMPORT_PAPRIKA = "import_paprika"
    const val BACKUP_EXPORT = "backup_export"
    const val RESTORE = "restore"
    const val SHARE_LAUNCH = "share_launch"
    const val IMAGE_LOAD = "image_load"
    const val IMAGE_SAVE = "image_save"
    const val SHARE_IMAGE = "share_image"
    /** Saved UI state (after process death) that was missing, stale or of the wrong type. */
    const val STATE_RESTORE = "state_restore"
    /** Removing a recipe (row or photo) failed after its Undo window. */
    const val RECIPE_DELETE = "recipe_delete"
    /** The settings file was unreadable (corrupt) and was reset to defaults. */
    const val SETTINGS_CORRUPT = "settings_corrupt"
    /** Reading or writing the settings file failed with an I/O error; defaults were used. */
    const val SETTINGS_IO = "settings_io"

    val ALL: Set<String> = setOf(
        IMPORT_LINK, SCAN, IMPORT_PAPRIKA, BACKUP_EXPORT, RESTORE, SHARE_LAUNCH, IMAGE_LOAD, IMAGE_SAVE, SHARE_IMAGE,
        STATE_RESTORE, RECIPE_DELETE, SETTINGS_CORRUPT, SETTINGS_IO,
    )
}

/** Used when Crashlytics is not configured, and as the default in tests. */
object NoOpCrashReporter : CrashReporter {
    override fun recordNonFatal(tag: String, t: Throwable) = Unit
}

/**
 * The failure that is actually reported: only the tag and the original exception's class name in the message
 * (never its message, which can hold a URL, a file name or recipe text) and the original code-only stack trace.
 */
class CaughtFailure(tag: String, causeClass: String) : Exception("$tag: $causeClass")

/**
 * Applies the tag allow-list, the once-per-tag-per-session rate limit and the sanitizing, then hands the
 * sanitized throwable to [sink].
 */
class SanitizingCrashReporter(private val sink: (Throwable) -> Unit) : CrashReporter {
    private val reported = ConcurrentHashMap.newKeySet<String>()

    override fun recordNonFatal(tag: String, t: Throwable) {
        if (tag !in CrashTags.ALL) return
        if (!reported.add(tag)) return
        val safe = CaughtFailure(tag, t.javaClass.name).apply { stackTrace = t.stackTrace }
        try {
            sink(safe)
        } catch (_: Exception) {
            // Reporting must never be the thing that fails.
        }
    }
}
