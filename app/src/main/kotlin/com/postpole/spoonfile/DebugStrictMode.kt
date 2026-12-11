package com.postpole.spoonfile

import android.os.StrictMode

/** Development-only StrictMode: logs main-thread disk/network work and leaks. Never kills the process. */
internal object DebugStrictMode {
    /** Enables the log-only policies when [debug] is true; returns whether anything was enabled. */
    fun install(debug: Boolean): Boolean {
        if (!debug) return false
        StrictMode.setThreadPolicy(
            StrictMode.ThreadPolicy.Builder()
                .detectDiskReads()
                .detectDiskWrites()
                .detectNetwork()
                .penaltyLog()
                .build(),
        )
        StrictMode.setVmPolicy(
            StrictMode.VmPolicy.Builder()
                .detectLeakedClosableObjects()
                .detectActivityLeaks()
                .penaltyLog()
                .build(),
        )
        return true
    }
}
