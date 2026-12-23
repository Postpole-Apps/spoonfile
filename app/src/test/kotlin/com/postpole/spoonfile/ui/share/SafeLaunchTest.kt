package com.postpole.spoonfile.ui.share

import android.content.ActivityNotFoundException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SafeLaunchTest {
    @Test
    fun successReturnsTrue() {
        var called = false
        assertTrue(safeLaunch { called = true })
        assertTrue(called)
    }

    @Test
    fun activityNotFoundReturnsFalse() {
        assertFalse(safeLaunch { throw ActivityNotFoundException("none") })
    }

    @Test
    fun securityExceptionReturnsFalse() {
        assertFalse(safeLaunch { throw SecurityException("blocked") })
    }

    @Test
    fun failuresAreReportedOnce_successIsNot() {
        val reported = mutableListOf<Throwable>()
        assertTrue(safeLaunch(reported::add) { })
        assertFalse(safeLaunch(reported::add) { throw ActivityNotFoundException("none") })
        assertEquals(1, reported.size)
    }

    @Test
    fun longTextIsCapped() {
        assertEquals(MAX_SHARE_CHARS, capShareText("a".repeat(MAX_SHARE_CHARS + 50)).length)
        assertEquals("short", capShareText("short"))
    }
}
