package com.postpole.spoonfile.analytics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CrashReporterTest {
    private val sent = mutableListOf<Throwable>()
    private val reporter = SanitizingCrashReporter { sent += it }

    @Test fun firstFailurePerTagIsReported_laterOnesAreNot() {
        reporter.recordNonFatal(CrashTags.RESTORE, IllegalStateException("a"))
        reporter.recordNonFatal(CrashTags.RESTORE, IllegalStateException("b"))
        assertEquals(1, sent.size)
    }

    @Test fun eachTagHasItsOwnBudget() {
        CrashTags.ALL.forEach { reporter.recordNonFatal(it, RuntimeException()) }
        assertEquals(CrashTags.ALL.size, sent.size)
    }

    @Test fun unknownTagsAreDropped() {
        reporter.recordNonFatal("https://example.com/my-secret-recipe", RuntimeException())
        reporter.recordNonFatal("", RuntimeException())
        assertTrue(sent.isEmpty())
    }

    @Test fun reportedThrowableCarriesNoMessageOrCauseFromTheOriginal() {
        val original = java.io.IOException("Could not open content://media/Grandma's Secret Pie.pdf")
        reporter.recordNonFatal(CrashTags.IMPORT_PAPRIKA, original)
        val safe = sent.single()
        assertEquals("import_paprika: java.io.IOException", safe.message)
        assertEquals(null, safe.cause)
        assertFalse(safe.stackTraceToString().contains("Secret"))
        assertEquals(original.stackTrace.toList(), safe.stackTrace.toList())
    }

    @Test fun everyTagReportsOnlyTagAndClassName_neverTheOriginalText() {
        val secrets = listOf("Grandma Secret Pie", "https://example.com/secret-recipe", "content://files/Secret.zip")
        CrashTags.ALL.forEach { tag ->
            val original = java.io.IOException("failed on ${secrets.joinToString(" ")}", IllegalStateException(secrets[0]))
            reporter.recordNonFatal(tag, original)
        }
        assertEquals(CrashTags.ALL.size, sent.size)
        sent.forEach { safe ->
            assertEquals(null, safe.cause)
            assertTrue(safe.message!!.matches(Regex("[a-z_]+: java\\.io\\.IOException")))
            val header = safe.stackTraceToString().substringBefore("\n\tat ")
            secrets.forEach { assertFalse("$header leaks $it", header.contains(it)) }
        }
    }

    @Test fun aFailingSinkNeverThrows() {
        SanitizingCrashReporter { error("crashlytics down") }.recordNonFatal(CrashTags.SCAN, RuntimeException())
    }

    @Test fun noOpDoesNothing() {
        NoOpCrashReporter.recordNonFatal(CrashTags.SCAN, RuntimeException())
    }

    @Test fun tagsAreShortAndLowerSnakeCase() {
        assertTrue(CrashTags.ALL.all { it.matches(Regex("[a-z_]{1,20}")) })
    }
}
