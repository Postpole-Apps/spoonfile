package com.postpole.spoonfile.analytics

import java.util.concurrent.CopyOnWriteArrayList

/** Records every call as (tag, throwable); no rate limit, so tests can assert one call per failure. */
class FakeCrashReporter : CrashReporter {
    val reports = CopyOnWriteArrayList<Pair<String, Throwable>>()
    val tags: List<String> get() = reports.map { it.first }

    override fun recordNonFatal(tag: String, t: Throwable) {
        reports += tag to t
    }
}
