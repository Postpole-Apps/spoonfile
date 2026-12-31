package com.postpole.spoonfile

import android.app.Application
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.postpole.spoonfile.ads.AdsController
import com.postpole.spoonfile.analytics.Analytics
import com.postpole.spoonfile.analytics.AnalyticsEvents
import com.postpole.spoonfile.analytics.CrashReporter
import com.postpole.spoonfile.analytics.CrashTags
import com.postpole.spoonfile.billing.BillingRepository
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.IOException
import javax.inject.Inject

@HiltAndroidApp
class SpoonfileApp : Application() {
    @Inject lateinit var billing: BillingRepository
    @Inject lateinit var analytics: Analytics
    @Inject lateinit var dataStore: DataStore<Preferences>
    @Inject lateinit var crashReporter: CrashReporter
    @Inject lateinit var ads: AdsController
    @Inject lateinit var proPrompts: com.postpole.spoonfile.pro.ProPromptController

    override fun onCreate() {
        super.onCreate()
        DebugStrictMode.install(BuildConfig.DEBUG)
        billing.start()
        // Waits for UMP (gathered by MainActivity) before it initialises the Mobile Ads SDK.
        ads.start()
        logLaunch()
        ProcessLifecycleOwner.get().lifecycle.addObserver(
            object : DefaultLifecycleObserver {
                override fun onStart(owner: LifecycleOwner) {
                    billing.onForeground()
                    ads.onForeground()
                    proPrompts.onForeground()
                }
            },
        )
    }

    private fun logLaunch() {
        analytics.logEvent(AnalyticsEvents.APP_OPEN)
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            var first = false
            try {
                dataStore.edit {
                    if (it[LAUNCHED_BEFORE] != true) {
                        first = true
                        it[LAUNCHED_BEFORE] = true
                    }
                }
            } catch (e: IOException) {
                // A full disk or unreadable settings file must not crash the launch.
                crashReporter.recordNonFatal(CrashTags.SETTINGS_IO, e)
                return@launch
            }
            if (first) analytics.logEvent(AnalyticsEvents.FIRST_LAUNCH)
        }
    }

    private companion object {
        val LAUNCHED_BEFORE = booleanPreferencesKey("launched_before")
    }
}
