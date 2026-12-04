package com.postpole.spoonfile.ui.share

import android.content.ActivityNotFoundException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SafeLaunchTest {
    @Test
    fun activityNotFoundReturnsFalse() {
        assertFalse(safeLaunch { throw ActivityNotFoundException() })
    }

    @Test
    fun securityExceptionReturnsFalse() {
        assertFalse(safeLaunch { throw SecurityException("blocked") })
    }

    @Test
    fun successReturnsTrue() {
        var ran = false
        assertTrue(safeLaunch { ran = true })
        assertTrue(ran)
    }

    @Test
    fun capLeavesNormalTextAlone() {
        assertEquals("hello", capShareText("hello"))
    }

    @Test
    fun capTruncatesHugeText() {
        assertEquals(MAX_SHARE_CHARS, capShareText("a".repeat(MAX_SHARE_CHARS + 5)).length)
    }
}
