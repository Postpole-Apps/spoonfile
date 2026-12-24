package com.postpole.spoonfile.ui.settings

import android.content.ContentResolver
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.postpole.spoonfile.analytics.Analytics
import com.postpole.spoonfile.analytics.AdPaywallSource
import com.postpole.spoonfile.analytics.AnalyticsEvents
import com.postpole.spoonfile.analytics.AnalyticsParams
import com.postpole.spoonfile.analytics.CrashReporter
import com.postpole.spoonfile.analytics.CrashTags
import com.postpole.spoonfile.analytics.NoOpCrashReporter
import com.postpole.spoonfile.billing.BillingProduct
import com.postpole.spoonfile.billing.BillingRepository
import com.postpole.spoonfile.data.BackupRepository
import com.postpole.spoonfile.data.BackupRejection
import com.postpole.spoonfile.data.InvalidBackupException
import com.postpole.spoonfile.data.RecipeRepository
import com.postpole.spoonfile.data.SettingsRepository
import com.postpole.spoonfile.data.ThemeMode
import com.postpole.spoonfile.domain.UnitSystem
import com.postpole.spoonfile.exporter.PaprikaArchiveWriter
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** One-shot results shown as a snackbar. */
sealed interface SettingsEvent {
    data class Exported(val count: Int) : SettingsEvent
    data object ExportFailed : SettingsEvent
    data class Imported(val count: Int) : SettingsEvent
    data object ImportInvalid : SettingsEvent
    data object ImportFailed : SettingsEvent
    data object ImportTooLarge : SettingsEvent
}

/** The snackbar for a failed Restore; null when the coroutine was cancelled (nothing to show). */
internal fun restoreFailureEvent(e: Throwable): SettingsEvent? = when {
    e is CancellationException -> null
    e is InvalidBackupException ->
        if (e.reason == BackupRejection.TOO_LARGE) SettingsEvent.ImportTooLarge else SettingsEvent.ImportInvalid
    e is OutOfMemoryError -> SettingsEvent.ImportTooLarge
    else -> SettingsEvent.ImportFailed
}

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val billing: BillingRepository,
    private val settings: SettingsRepository,
    private val backup: BackupRepository,
    private val recipes: RecipeRepository,
    private val analytics: Analytics,
    private val crashReporter: CrashReporter = NoOpCrashReporter,
) : ViewModel() {
    val isPro: StateFlow<Boolean> = billing.isPro
    val removeAdsOwned: StateFlow<Boolean> = billing.removeAdsOwned
    val removeAdsPrice: StateFlow<String?> = billing.removeAdsPrice
    val removeAdsUnavailable: StateFlow<Boolean> = billing.removeAdsUnavailable
    val removeAdsPending: StateFlow<Boolean> = billing.removeAdsPending

    private val removeAdsRow = RemoveAdsRowGate(billing.adsRemovedOrUnknown, viewModelScope, analytics)

    /** Show the Remove ads row only once entitlement has resolved and the user has neither Pro nor Remove ads. */
    val showRemoveAdsRow: StateFlow<Boolean> = removeAdsRow.show

    /** The Remove ads row is on screen. The screen calls this once per visit, not per recomposition. */
    fun onRemoveAdsPaywallViewed() = removeAdsRow.onViewed()

    fun buyRemoveAds(activity: android.app.Activity) {
        analytics.logEvent(
            AnalyticsEvents.AD_PAYWALL_ENTRY,
            mapOf(AnalyticsParams.SOURCE to AdPaywallSource.SETTINGS_ROW),
        )
        billing.launchPurchase(activity, BillingProduct.REMOVE_ADS)
    }

    /** Retry after "unavailable" (e.g. the product was not reachable yet). */
    fun retryProducts() {
        viewModelScope.launch { billing.refresh() }
    }

    val themeMode: StateFlow<ThemeMode> = settings.themeMode
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ThemeMode.SYSTEM)
    val unitSystem: StateFlow<UnitSystem> = settings.unitSystem
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UnitSystem.AS_WRITTEN)
    val shoppingGroupByAisle: StateFlow<Boolean> = settings.shoppingGroupByAisle
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)
    val lastBackupAt: StateFlow<Long?> = settings.lastBackupAt
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val remindBackup: StateFlow<Boolean> = settings.remindBackup
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    private val _events = Channel<SettingsEvent>(Channel.BUFFERED)
    val events: Flow<SettingsEvent> = _events.receiveAsFlow()

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { settings.setThemeMode(mode) }
    }

    fun setUnitSystem(system: UnitSystem) {
        viewModelScope.launch { settings.setUnitSystem(system) }
    }

    fun setShoppingGroupByAisle(enabled: Boolean) {
        viewModelScope.launch { settings.setShoppingGroupByAisle(enabled) }
    }

    fun setRemindBackup(enabled: Boolean) {
        viewModelScope.launch { settings.setRemindBackup(enabled) }
    }

    /** "Back up now": writes the `.zip` (data + photos) to [uri] and remembers the date. */
    fun backUpNow(resolver: ContentResolver, uri: Uri) = export(resolver, uri, "zip") {
        val count = backup.exportZip(it)
        settings.setLastBackupAt(System.currentTimeMillis())
        count
    }

    /** "Export recipe file": all recipes with photos as a file another app can open. */
    fun exportRecipeFile(resolver: ContentResolver, uri: Uri) = export(resolver, uri, "recipe_file") { out ->
        val all = recipes.allDetails()
        val count = PaprikaArchiveWriter().write(out, all) { name -> recipes.photoFile(name)?.readBytes() }
        settings.setLastRecipeFileAt(System.currentTimeMillis())
        count
    }

    private fun export(
        resolver: ContentResolver,
        uri: Uri,
        format: String,
        write: suspend (java.io.OutputStream) -> Int,
    ) {
        viewModelScope.launch {
            try {
                val count = withContext(Dispatchers.IO) {
                    val out = resolver.openOutputStream(uri, "wt") ?: error("Could not open $uri for writing")
                    out.use { write(it) }
                }
                analytics.logEvent(
                    AnalyticsEvents.BACKUP_EXPORTED,
                    mapOf(AnalyticsParams.FORMAT to format, AnalyticsParams.ITEM_COUNT to count),
                )
                _events.trySend(SettingsEvent.Exported(count))
            } catch (e: CancellationException) {
                withContext(NonCancellable + Dispatchers.IO) { discardPartialExport(resolver, uri) }
                throw e
            } catch (e: Exception) {
                // A failed write (disk full, revoked URI) must not leave a truncated file that looks like a backup.
                // The "last backup" time is only set inside the write block above, so it is untouched here.
                withContext(NonCancellable + Dispatchers.IO) { discardPartialExport(resolver, uri) }
                crashReporter.recordNonFatal(CrashTags.BACKUP_EXPORT, e)
                _events.trySend(SettingsEvent.ExportFailed)
            }
        }
    }

    /** Restore is never limited by the free recipe cap. */
    fun restoreBackup(resolver: ContentResolver, uri: Uri) {
        viewModelScope.launch {
            val event = runRestore(analytics, crashReporter) {
                withContext(Dispatchers.IO) {
                    val input = resolver.openInputStream(uri) ?: error("Could not open $uri for reading")
                    input.use { backup.importZip(it) }
                }
            }
            _events.trySend(event)
        }
    }
}

/** Best-effort removal of the file the user just chose for an export that failed half-way. Never throws. */
internal fun discardPartialExport(resolver: ContentResolver, uri: Uri) {
    try {
        if (uri.scheme == "file") {
            uri.path?.let { java.io.File(it).delete() }
        } else {
            android.provider.DocumentsContract.deleteDocument(resolver, uri)
        }
    } catch (_: Exception) {
        // The provider may not support delete, or the grant is gone; nothing more to do.
    }
}

/**
 * Runs a Restore and turns its outcome into the snackbar event, logging analytics on the way. Rethrows
 * cancellation; an [OutOfMemoryError] is caught so a huge file never kills the app.
 */
internal suspend fun runRestore(
    analytics: Analytics,
    crashReporter: CrashReporter,
    restore: suspend () -> Int,
): SettingsEvent =
    try {
        val count = restore()
        analytics.logEvent(AnalyticsEvents.BACKUP_IMPORTED, mapOf(AnalyticsParams.ITEM_COUNT to count))
        SettingsEvent.Imported(count)
    } catch (e: CancellationException) {
        throw e
    } catch (e: InvalidBackupException) {
        // User picked a wrong/newer/too large file: expected, not a crash-worthy event.
        analytics.logEvent(AnalyticsEvents.BACKUP_IMPORT_REJECTED, mapOf(AnalyticsParams.REASON to e.reason.id))
        restoreFailureEvent(e) ?: SettingsEvent.ImportInvalid
    } catch (e: OutOfMemoryError) {
        // The repository already removed its temp photo folder; nothing was changed.
        crashReporter.recordNonFatal(CrashTags.RESTORE, e)
        analytics.logEvent(
            AnalyticsEvents.BACKUP_IMPORT_REJECTED,
            mapOf(AnalyticsParams.REASON to BackupRejection.TOO_LARGE.id),
        )
        restoreFailureEvent(e) ?: SettingsEvent.ImportTooLarge
    } catch (e: Exception) {
        crashReporter.recordNonFatal(CrashTags.RESTORE, e)
        restoreFailureEvent(e) ?: SettingsEvent.ImportFailed
    }

/**
 * Decides whether the Settings Remove ads row is shown, and logs `remove_ads_paywall_view` only when it is.
 * [adsRemovedOrUnknown] is null until the entitlement has resolved, true for Pro / Remove ads owners.
 */
internal class RemoveAdsRowGate(
    adsRemovedOrUnknown: Flow<Boolean?>,
    scope: kotlinx.coroutines.CoroutineScope,
    private val analytics: Analytics,
) {
    val show: StateFlow<Boolean> = adsRemovedOrUnknown
        .map { it == false }
        .stateIn(scope, SharingStarted.Eagerly, false)

    fun onViewed() {
        if (!show.value) return
        analytics.logEvent(AnalyticsEvents.REMOVE_ADS_PAYWALL_VIEW)
    }
}
