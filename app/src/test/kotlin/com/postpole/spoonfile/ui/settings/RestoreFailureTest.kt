package com.postpole.spoonfile.ui.settings

import com.postpole.spoonfile.analytics.Analytics
import com.postpole.spoonfile.analytics.CrashTags
import com.postpole.spoonfile.analytics.FakeCrashReporter
import com.postpole.spoonfile.data.BackupRejection
import com.postpole.spoonfile.data.InvalidBackupException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList

class RestoreFailureTest {
    private class Recorder : Analytics {
        val events = CopyOnWriteArrayList<Pair<String, Map<String, Any>>>()
        val nonFatals = CopyOnWriteArrayList<Throwable>()
        override fun logEvent(name: String, params: Map<String, Any>) { events += name to params }
        override fun setUserProperty(name: String, value: String?) = Unit
        override fun logScreenView(screenName: String) = Unit
        override fun recordNonFatal(throwable: Throwable) { nonFatals += throwable }
    }

    private val crash = FakeCrashReporter()

    private fun invalid(reason: BackupRejection) = InvalidBackupException("x", reason = reason)

    @Test fun restoreFailureEvent_tooLarge_isImportTooLarge() {
        assertEquals(SettingsEvent.ImportTooLarge, restoreFailureEvent(invalid(BackupRejection.TOO_LARGE)))
    }

    @Test fun restoreFailureEvent_outOfMemory_isImportTooLarge() {
        assertEquals(SettingsEvent.ImportTooLarge, restoreFailureEvent(OutOfMemoryError()))
    }

    @Test fun restoreFailureEvent_notBackup_isImportInvalid() {
        assertEquals(SettingsEvent.ImportInvalid, restoreFailureEvent(invalid(BackupRejection.NOT_BACKUP)))
    }

    @Test fun restoreFailureEvent_newerVersion_isImportInvalid() {
        assertEquals(SettingsEvent.ImportInvalid, restoreFailureEvent(invalid(BackupRejection.NEWER_VERSION)))
    }

    @Test fun restoreFailureEvent_ioException_isImportFailed() {
        assertEquals(SettingsEvent.ImportFailed, restoreFailureEvent(IOException("disk")))
    }

    @Test fun restoreFailureEvent_cancellation_isNull() {
        assertNull(restoreFailureEvent(CancellationException("stop")))
    }

    @Test fun rejectedRestore_logsReasonOnly() = runBlocking {
        val analytics = Recorder()
        val event = runRestore(analytics, crash) { throw invalid(BackupRejection.TOO_LARGE) }
        assertEquals(SettingsEvent.ImportTooLarge, event)
        assertEquals(listOf("backup_import_rejected" to mapOf<String, Any>("reason" to "too_large")), analytics.events.toList())
        assertTrue(crash.reports.isEmpty())
    }

    @Test fun outOfMemory_isCaught_recordsNonFatal_andLogsTooLarge() = runBlocking {
        val analytics = Recorder()
        val event = runRestore(analytics, crash) { throw OutOfMemoryError() }
        assertEquals(SettingsEvent.ImportTooLarge, event)
        assertEquals(listOf("backup_import_rejected" to mapOf<String, Any>("reason" to "too_large")), analytics.events.toList())
        assertEquals(listOf(CrashTags.RESTORE), crash.tags)
    }

    @Test fun ioFailure_logsNoRejection() = runBlocking {
        val analytics = Recorder()
        assertEquals(SettingsEvent.ImportFailed, runRestore(analytics, crash) { throw IOException("disk") })
        assertTrue(analytics.events.isEmpty())
    }

    @Test fun ioFailure_recordsOneRestoreNonFatal_withoutUserText() = runBlocking {
        val analytics = Recorder()
        runRestore(analytics, crash) { throw IOException("Could not open content://files/Grandma Pie.zip") }
        assertEquals(listOf(CrashTags.RESTORE), crash.tags)
        assertTrue(analytics.nonFatals.isEmpty())
    }
}
