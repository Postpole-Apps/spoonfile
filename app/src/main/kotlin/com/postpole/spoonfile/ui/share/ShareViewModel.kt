package com.postpole.spoonfile.ui.share

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.postpole.spoonfile.BuildConfig
import com.postpole.spoonfile.analytics.Analytics
import com.postpole.spoonfile.analytics.AnalyticsEvents
import com.postpole.spoonfile.analytics.AnalyticsParams
import com.postpole.spoonfile.analytics.CrashReporter
import com.postpole.spoonfile.analytics.CrashTags
import com.postpole.spoonfile.analytics.NoOpCrashReporter
import com.postpole.spoonfile.data.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class ShareViewModel @Inject constructor(
    private val settings: SettingsRepository,
    private val analytics: Analytics,
    private val crashReporter: CrashReporter = NoOpCrashReporter,
) : ViewModel() {

    /** A share chooser could not be opened (no handler, or blocked). Only the exception type is reported. */
    fun reportLaunchFailure(t: Throwable) = crashReporter.recordNonFatal(CrashTags.SHARE_LAUNCH, t)

    /** The recipe card image could not be drawn or written (e.g. the disk is full). Only the exception type is reported. */
    fun reportImageFailure(t: Throwable) = crashReporter.recordNonFatal(CrashTags.SHARE_IMAGE, t)

    val footerEnabled: StateFlow<Boolean> = settings.shareFooter
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    /**
     * Returns [text] with or without the footer, reading the setting now (not a cached value), and logs the
     * `share` event. Only the content type and footer state are logged, never any text.
     */
    suspend fun prepare(text: String, source: ShareSource, footerLine: String): String {
        val on = settings.shareFooter.first()
        analytics.logEvent(
            AnalyticsEvents.SHARE,
            mapOf(AnalyticsParams.CONTENT_TYPE to source.id, AnalyticsParams.FOOTER to onOff(on)),
        )
        return if (on) {
            ShareFooter.append(text, footerLine, ShareFooter.link(BuildConfig.APPLICATION_ID, source))
        } else {
            text
        }
    }

    /**
     * Text sent with a shared recipe card: the footer line and Play link when the switch is on, else null (no text
     * at all). Reads the setting now and logs the `share` event for [source] ([ShareSource.RECIPE_IMAGE] or
     * [ShareSource.MEAL_PLAN_IMAGE]).
     */
    suspend fun prepareImage(footerLine: String, source: ShareSource = ShareSource.RECIPE_IMAGE): String? {
        val on = settings.shareFooter.first()
        analytics.logEvent(
            AnalyticsEvents.SHARE,
            mapOf(AnalyticsParams.CONTENT_TYPE to source.id, AnalyticsParams.FOOTER to onOff(on)),
        )
        return if (on) footerLine + "\n" + ShareFooter.link(BuildConfig.APPLICATION_ID, source) else null
    }

    /** The "Tell a friend" row was tapped. Logs `share_app` with no params. */
    fun onTellAFriend() = analytics.logEvent(AnalyticsEvents.SHARE_APP)

    fun setFooterEnabled(enabled: Boolean) {
        viewModelScope.launch {
            val before = settings.shareFooter.first()
            settings.setShareFooter(enabled)
            if (before != enabled) {
                analytics.logEvent(AnalyticsEvents.SHARE_FOOTER_TOGGLED, mapOf(AnalyticsParams.FOOTER to onOff(enabled)))
            }
        }
    }

    private fun onOff(on: Boolean) = if (on) "on" else "off"
}
