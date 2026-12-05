package com.postpole.spoonfile.data

import java.io.FileNotFoundException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class SafeImageTest {
    @Test fun securityExceptionGivesPlaceholder() {
        assertNull(loadOrPlaceholder<String> { throw SecurityException("revoked") })
    }

    @Test fun fileNotFoundGivesPlaceholder() {
        assertNull(loadOrPlaceholder<String> { throw FileNotFoundException("gone") })
    }

    @Test fun illegalArgumentGivesPlaceholder() {
        assertNull(loadOrPlaceholder<String> { throw IllegalArgumentException("bad uri") })
    }

    @Test fun normalImageStillLoads() {
        assertEquals("bitmap", loadOrPlaceholder { "bitmap" })
    }

    @Test fun nullResultStaysPlaceholder() {
        assertNull(loadOrPlaceholder<String> { null })
    }

    @Test fun unrelatedErrorsAreNotSwallowed() {
        assertThrows(IllegalStateException::class.java) { loadOrPlaceholder<String> { throw IllegalStateException() } }
    }
}
