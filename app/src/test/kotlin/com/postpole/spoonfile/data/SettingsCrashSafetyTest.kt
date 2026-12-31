package com.postpole.spoonfile.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import com.postpole.spoonfile.analytics.CrashReporter
import com.postpole.spoonfile.analytics.CrashTags
import com.postpole.spoonfile.analytics.SanitizingCrashReporter
import com.postpole.spoonfile.domain.UnitSystem
import com.postpole.spoonfile.pro.ProPromptHistory
import com.postpole.spoonfile.pro.ProPromptRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class SettingsCrashSafetyTest {
    @get:Rule val tmp = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val sent = mutableListOf<Throwable>()
    private val reporter: CrashReporter = SanitizingCrashReporter { sent += it }

    @After fun tearDown() = scope.cancel()

    private fun garbageStore(): DataStore<Preferences> {
        val file = File(tmp.root, "settings.preferences_pb")
        file.writeBytes(ByteArray(64) { (it * 37 + 11).toByte() } + "Grandma Secret Pie".toByteArray())
        return PreferenceDataStoreFactory.create(
            corruptionHandler = settingsCorruptionHandler(reporter),
            scope = scope,
        ) { file }
    }

    private fun throwingStore(): DataStore<Preferences> = object : DataStore<Preferences> {
        override val data: Flow<Preferences> = flow { throw IOException("disk /Grandma Secret Pie full") }
        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
            throw IOException("no")
    }

    private fun assertOneSafeReport(tag: String) {
        val safe = sent.single()
        assertTrue(safe.message!!.matches(Regex("$tag: [\\w.]+")))
        assertFalse(safe.message!!.contains("Secret"))
        assertEquals(null, safe.cause)
    }

    @Test fun garbageSettingsFile_yieldsDefaults_andReportsOnce() = runBlocking {
        val repo = SettingsRepository(garbageStore(), reporter)
        assertEquals(ThemeMode.SYSTEM, repo.themeMode.first())
        assertEquals(true, repo.shareFooter.first())
        assertEquals(UnitSystem.fromStored(null), repo.unitSystem.first())
        assertEquals(1, sent.size)
        assertOneSafeReport(CrashTags.SETTINGS_CORRUPT)
    }

    @Test fun garbageSettingsFile_isResetAndWritableAgain() = runBlocking {
        val repo = SettingsRepository(garbageStore(), reporter)
        repo.setThemeMode(ThemeMode.DARK)
        assertEquals(ThemeMode.DARK, repo.themeMode.first())
    }

    @Test fun garbageSettingsFile_proPromptHistoryIsEmpty() = runBlocking {
        val repo = ProPromptRepository(garbageStore(), reporter)
        assertEquals(ProPromptHistory(), repo.history())
        assertOneSafeReport(CrashTags.SETTINGS_CORRUPT)
    }

    @Test fun garbageSettingsFile_doesNotTouchOtherFiles() = runBlocking {
        val recipes = File(tmp.root, "app.db").apply { writeText("recipes") }
        SettingsRepository(garbageStore(), reporter).themeMode.first()
        assertEquals("recipes", recipes.readText())
    }

    @Test fun readIOException_doesNotCrashSettings_andReportsOnce() = runBlocking {
        val repo = SettingsRepository(throwingStore(), reporter)
        assertEquals(ThemeMode.SYSTEM, repo.themeMode.first())
        assertEquals(true, repo.remindBackup.first())
        assertEquals(1, sent.size)
        assertOneSafeReport(CrashTags.SETTINGS_IO)
    }

    @Test fun readIOException_doesNotCrashProPromptHistory() = runBlocking {
        assertEquals(ProPromptHistory(), ProPromptRepository(throwingStore(), reporter).history())
        assertOneSafeReport(CrashTags.SETTINGS_IO)
    }

    @Test fun nonIOExceptionsStillPropagate() {
        val broken = object : DataStore<Preferences> {
            override val data: Flow<Preferences> = flow { throw IllegalStateException("bug") }
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
                throw IllegalStateException("bug")
        }
        val result = runCatching { runBlocking { SettingsRepository(broken, reporter).themeMode.first() } }
        assertTrue(result.exceptionOrNull() is IllegalStateException)
    }

    @Test fun crashTagsAreFixedAndRegistered() {
        assertEquals("settings_corrupt", CrashTags.SETTINGS_CORRUPT)
        assertEquals("settings_io", CrashTags.SETTINGS_IO)
        assertTrue(CrashTags.SETTINGS_CORRUPT in CrashTags.ALL && CrashTags.SETTINGS_IO in CrashTags.ALL)
    }
}
