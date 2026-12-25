package com.postpole.spoonfile.ui.share

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import com.postpole.spoonfile.BuildConfig
import com.postpole.spoonfile.analytics.Analytics
import com.postpole.spoonfile.analytics.CrashTags
import com.postpole.spoonfile.analytics.FakeCrashReporter
import com.postpole.spoonfile.analytics.SanitizingCrashReporter
import com.postpole.spoonfile.data.SettingsRepository
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class ShareViewModelTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val scopes = mutableListOf<CoroutineScope>()
    private val events = CopyOnWriteArrayList<Pair<String, Map<String, Any>>>()

    private val analytics = object : Analytics {
        override fun logEvent(name: String, params: Map<String, Any>) {
            events += name to params
        }
        override fun setUserProperty(name: String, value: String?) = Unit
        override fun logScreenView(screenName: String) = Unit
        override fun recordNonFatal(throwable: Throwable) = Unit
    }

    @Before fun setUp() = Dispatchers.setMain(Dispatchers.Unconfined)

    @After fun tearDown() {
        Dispatchers.resetMain()
        runBlocking { scopes.forEach { it.coroutineContext[Job]!!.cancelAndJoin() } }
    }

    private fun openStore(file: File): DataStore<Preferences> {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scopes += scope
        return PreferenceDataStoreFactory.create(scope = scope) { file }
    }

    private val settings by lazy { SettingsRepository(openStore(File(tmp.root, "prefs.preferences_pb"))) }
    private val crash = FakeCrashReporter()
    private val viewModel by lazy { ShareViewModel(settings, analytics, crash) }

    private val expectedLink get() = ShareFooter.link(BuildConfig.APPLICATION_ID, ShareSource.RECIPE)

    private suspend fun awaitEvents(count: Int) = withTimeout(10_000) { while (events.size < count) yield() }

    @Test fun reportLaunchFailure_recordsOneShareLaunchNonFatal_withNoUserText() {
        val secret = "Grandma Secret Pie"
        viewModel.reportLaunchFailure(android.content.ActivityNotFoundException("No Activity found to handle $secret"))
        assertEquals(listOf(CrashTags.SHARE_LAUNCH), crash.tags)
        val sent = mutableListOf<Throwable>()
        SanitizingCrashReporter { sent += it }.recordNonFatal(crash.tags.single(), crash.reports.single().second)
        assertEquals("share_launch: android.content.ActivityNotFoundException", sent.single().message)
        assertEquals(false, sent.single().stackTraceToString().substringBefore("\n\tat ").contains(secret))
    }

    @Test fun reportImageFailure_recordsExactlyOneShareImageNonFatal() {
        viewModel.reportImageFailure(java.io.IOException("disk full"))
        assertEquals(listOf(CrashTags.SHARE_IMAGE), crash.tags)
        assertEquals(1, crash.reports.size)
    }

    @Test fun prepare_defaultSetting_appendsFooter() = runBlocking {
        val result = viewModel.prepare("Soup\n", ShareSource.RECIPE, "Shared from Spoonfile")
        assertEquals("Soup\n\nShared from Spoonfile\n$expectedLink", result)
    }

    @Test fun prepare_switchOff_returnsOriginalText() = runBlocking {
        settings.setShareFooter(false)
        assertEquals("Soup\n", viewModel.prepare("Soup\n", ShareSource.RECIPE, "Shared from Spoonfile"))
    }

    @Test fun prepare_readsSettingAtCallTime() = runBlocking {
        settings.setShareFooter(false)
        assertEquals("Soup", viewModel.prepare("Soup", ShareSource.RECIPE, "F"))
        settings.setShareFooter(true)
        assertEquals("Soup\n\nF\n$expectedLink", viewModel.prepare("Soup", ShareSource.RECIPE, "F"))
    }

    @Test fun prepare_logsShareEventWithContentTypeAndFooter_andNothingElse() = runBlocking {
        viewModel.prepare("Soup", ShareSource.RECIPE, "F")
        awaitEvents(1)
        assertEquals(1, events.size)
        assertEquals("share", events[0].first)
        assertEquals(mapOf("content_type" to "recipe", "footer" to "on"), events[0].second)
        settings.setShareFooter(false)
        viewModel.prepare("List", ShareSource.SHOPPING_LIST, "F")
        awaitEvents(2)
        assertEquals(mapOf("content_type" to "shopping_list", "footer" to "off"), events[1].second)
    }

    @Test fun prepareImage_switchOn_returnsFooterAndRecipeImageLink_andLogs() = runBlocking {
        val text = viewModel.prepareImage("Shared from Spoonfile")
        assertEquals("Shared from Spoonfile\n" + ShareFooter.link(BuildConfig.APPLICATION_ID, ShareSource.RECIPE_IMAGE), text)
        awaitEvents(1)
        assertEquals("share", events[0].first)
        assertEquals(mapOf("content_type" to "recipe_image", "footer" to "on"), events[0].second)
    }

    @Test fun prepareImage_mealPlan_logsShareWithMealPlanImageContentType() = runBlocking {
        val text = viewModel.prepareImage("F", ShareSource.MEAL_PLAN_IMAGE)
        assertEquals("F\n" + ShareFooter.link(BuildConfig.APPLICATION_ID, ShareSource.MEAL_PLAN_IMAGE), text)
        awaitEvents(1)
        assertEquals("share", events[0].first)
        assertEquals(mapOf("content_type" to "meal_plan_image", "footer" to "on"), events[0].second)
    }

    @Test fun prepareImage_switchOff_hasNoLink() = runBlocking {
        settings.setShareFooter(false)
        assertEquals(null, viewModel.prepareImage("Shared from Spoonfile"))
        awaitEvents(1)
        assertEquals(mapOf("content_type" to "recipe_image", "footer" to "off"), events[0].second)
    }

    @Test fun onTellAFriend_logsShareAppWithNoParams() {
        viewModel.onTellAFriend()
        assertEquals(listOf("share_app" to emptyMap<String, Any>()), events.toList())
    }

    @Test fun setFooterEnabled_updatesFlow_andLogsToggleOnce() = runBlocking {
        viewModel.setFooterEnabled(false)
        awaitEvents(1)
        assertEquals("share_footer_toggled", events[0].first)
        assertEquals(mapOf<String, Any>("footer" to "off"), events[0].second)
        assertEquals(false, settings.shareFooter.first())
        assertEquals(1, events.size)
    }

    @Test fun setFooterEnabled_sameValue_doesNotLog() = runBlocking {
        // Default is on, so this is not a change. A later real change is the only event.
        viewModel.setFooterEnabled(true)
        viewModel.setFooterEnabled(false)
        awaitEvents(1)
        assertEquals(1, events.size)
        assertEquals(mapOf<String, Any>("footer" to "off"), events[0].second)
    }
}
