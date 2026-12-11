package com.postpole.spoonfile

import android.os.StrictMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DebugStrictModeTest {
    @Test fun releaseLeavesPoliciesUntouched() {
        val before = StrictMode.getThreadPolicy().toString()
        assertFalse(DebugStrictMode.install(debug = false))
        assertEquals(before, StrictMode.getThreadPolicy().toString())
    }

    @Test fun debugEnablesLogOnlyPolicy() {
        assertTrue(DebugStrictMode.install(debug = true))
        val policy = StrictMode.getThreadPolicy().toString()
        assertFalse("penaltyDeath must never be used: $policy", policy.contains("DEATH", ignoreCase = true))
    }

    @Test fun appOnlyInstallsBehindTheDebugFlag() {
        val src = java.io.File("src/main/kotlin/com/postpole/spoonfile/SpoonfileApp.kt").readText()
        assertTrue(src.contains("DebugStrictMode.install(BuildConfig.DEBUG)"))
    }
}
