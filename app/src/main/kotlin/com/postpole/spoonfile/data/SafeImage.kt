package com.postpole.spoonfile.data

import java.io.FileNotFoundException

/**
 * Runs an image [load] and returns its result, or null (= "show the placeholder") when the source is gone or
 * unreadable: a deleted file, a revoked content-URI permission or a malformed URI. Never throws for those.
 */
inline fun <T : Any> loadOrPlaceholder(report: (Throwable) -> Unit = {}, load: () -> T?): T? = try {
    load()
} catch (e: SecurityException) {
    report(e)
    null
} catch (e: FileNotFoundException) {
    report(e)
    null
} catch (e: IllegalArgumentException) {
    report(e)
    null
}
