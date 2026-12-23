package com.postpole.spoonfile.analytics

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.crashlytics.FirebaseCrashlytics

/**
 * The Firebase implementation when this app was built with a google-services.json (the plugin then initialises
 * [FirebaseApp]), otherwise [NoOpCrashReporter].
 */
fun createCrashReporter(context: Context): CrashReporter {
    val configured = runCatching { FirebaseApp.getApps(context).isNotEmpty() }.getOrDefault(false)
    if (!configured) return NoOpCrashReporter
    val crashlytics = FirebaseCrashlytics.getInstance()
    return SanitizingCrashReporter { crashlytics.recordException(it) }
}
