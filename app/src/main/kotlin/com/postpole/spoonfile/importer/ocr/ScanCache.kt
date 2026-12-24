package com.postpole.spoonfile.importer.ocr

import android.content.Context
import com.postpole.spoonfile.analytics.CrashReporter
import com.postpole.spoonfile.analytics.CrashTags
import com.postpole.spoonfile.analytics.NoOpCrashReporter
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject

/** The app's own cache of camera captures. It never touches photos the user picked. */
interface ScanCache {
    /** Deletes every cached scan JPEG. Safe to call any time, and more than once; never throws. */
    fun clear()
}

/**
 * Camera captures live in `cacheDir/scan/page-<uuid>.jpg`. The app itself only deletes here (the camera app writes
 * the captures), so the one failure to handle is a cache that can't be listed or cleaned.
 */
class FileScanCache(
    private val dir: File,
    private val crashReporter: CrashReporter = NoOpCrashReporter,
) : ScanCache {
    @Inject
    constructor(
        @ApplicationContext context: Context,
        crashReporter: CrashReporter,
    ) : this(File(context.cacheDir, DIR), crashReporter)

    override fun clear() {
        try {
            dir.listFiles()?.forEach { it.delete() }
        } catch (e: SecurityException) {
            crashReporter.recordNonFatal(CrashTags.SCAN, e)
        }
    }

    companion object {
        const val DIR = "scan"
    }
}
