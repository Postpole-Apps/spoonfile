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
    /** The policy's bit mask (`mask` field of the built policy), read from the framework object itself. */
    private fun mask(policy: Any): Int = policy.javaClass.getDeclaredField("mask").apply { isAccessible = true }.getInt(policy)

    /** A framework flag value by name; fails loudly if the framework renames it so the test cannot pass vacuously. */
    private fun flag(name: String): Int =
        StrictMode::class.java.getDeclaredField(name).apply { isAccessible = true }.getInt(null)

    private fun Int.has(flag: Int) = this and flag == flag

    @Test fun releaseLeavesPoliciesUntouched() {
        val thread = mask(StrictMode.getThreadPolicy())
        val vm = mask(StrictMode.getVmPolicy())
        assertFalse(DebugStrictMode.install(debug = false))
        assertEquals(thread, mask(StrictMode.getThreadPolicy()))
        assertEquals(vm, mask(StrictMode.getVmPolicy()))
    }

    @Test fun debugDetectsDiskAndNetworkOnTheMainThreadAndOnlyLogs() {
        assertTrue(DebugStrictMode.install(debug = true))
        val thread = mask(StrictMode.getThreadPolicy())
        assertTrue("disk reads", thread.has(flag("DETECT_THREAD_DISK_READ")))
        assertTrue("disk writes", thread.has(flag("DETECT_THREAD_DISK_WRITE")))
        assertTrue("network", thread.has(flag("DETECT_THREAD_NETWORK")))
        assertTrue("logs violations", thread.has(flag("PENALTY_LOG")))
        assertFalse("never kills the process", thread.has(flag("PENALTY_DEATH")))
    }

    @Test fun debugDetectsLeaksAndOnlyLogs() {
        assertTrue(DebugStrictMode.install(debug = true))
        val vm = mask(StrictMode.getVmPolicy())
        assertTrue("leaked closables", vm.has(flag("DETECT_VM_CLOSABLE_LEAKS")))
        assertTrue("activity leaks", vm.has(flag("DETECT_VM_ACTIVITY_LEAKS")))
        assertTrue("logs violations", vm.has(flag("PENALTY_LOG")))
        assertFalse("never kills the process", vm.has(flag("PENALTY_DEATH")))
    }

    @Test fun appOnlyInstallsBehindTheDebugFlag() {
        val src = java.io.File("src/main/kotlin/com/postpole/spoonfile/SpoonfileApp.kt").readText()
        assertTrue(src.contains("DebugStrictMode.install(BuildConfig.DEBUG)"))
    }
}
