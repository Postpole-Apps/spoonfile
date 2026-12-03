package com.postpole.spoonfile.importer.web

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SharedTextUrlTest {
    @Test
    fun extractsUrlFromTitleAndLink() {
        assertEquals(
            "https://example.com/recipes/soup",
            SharedTextUrl.extract("Great Soup https://example.com/recipes/soup"),
        )
    }

    @Test
    fun takesTheFirstLinkAndTrimsTrailingPunctuation() {
        assertEquals(
            "https://a.example.com/x",
            SharedTextUrl.extract("see (https://a.example.com/x), or https://b.example.com/y."),
        )
    }

    @Test
    fun keepsQueryStrings() {
        assertEquals("http://example.com/r?id=3&x=1", SharedTextUrl.extract("http://example.com/r?id=3&x=1"))
    }

    @Test
    fun ignoresOtherSchemesAndPlainText() {
        assertNull(SharedTextUrl.extract("javascript:alert(1)"))
        assertNull(SharedTextUrl.extract("file:///etc/passwd"))
        assertNull(SharedTextUrl.extract("intent://scan/#Intent;scheme=zxing;end"))
        assertNull(SharedTextUrl.extract("just some words"))
        assertNull(SharedTextUrl.extract(""))
        assertNull(SharedTextUrl.extract(null))
    }

    @Test
    fun rejectsLinksWithoutAHost() {
        assertNull(SharedTextUrl.extract("https:///nohost"))
        assertNull(SharedTextUrl.extract("http://localhost/path"))
    }

    @Test
    fun readsNoFurtherThanTheLengthCap() {
        val padding = "x ".repeat(SharedTextUrl.MAX_INPUT_CHARS)
        assertNull(SharedTextUrl.extract("$padding https://example.com/late"))
        assertEquals("https://example.com/early", SharedTextUrl.extract("https://example.com/early $padding"))
    }

    @Test
    fun linkRunningIntoTheCapIsNotTrusted() {
        val text = "a ".repeat(2040) + "https://example.com/" + "p".repeat(500)
        assertNull(SharedTextUrl.extract(text))
    }

    @Test
    fun importUrlUpgradesHttpAndAddsSchemeToBareHosts() {
        assertEquals("https://example.com/r", SharedTextUrl.toImportUrl("http://example.com/r"))
        assertEquals("https://example.com/r", SharedTextUrl.toImportUrl("  example.com/r  "))
        assertEquals("https://example.com/r", SharedTextUrl.toImportUrl("Soup https://example.com/r"))
    }

    @Test
    fun importUrlRejectsUnusableInput() {
        assertNull(SharedTextUrl.toImportUrl("not a link"))
        assertNull(SharedTextUrl.toImportUrl("ftp://example.com/file"))
        assertNull(SharedTextUrl.toImportUrl("javascript:alert(1)"))
        assertNull(SharedTextUrl.toImportUrl("nodots"))
        assertNull(SharedTextUrl.toImportUrl(""))
    }

    @Test
    fun importUrlStripsTrackingParametersAndKeepsRealOnes() {
        assertEquals(
            "https://example.com/soup",
            SharedTextUrl.toImportUrl("https://example.com/soup?utm_source=share&utm_campaign=x"),
        )
        assertEquals(
            "https://example.com/r?id=3&x=1",
            SharedTextUrl.toImportUrl("https://example.com/r?id=3&utm_campaign=a&x=1"),
        )
        assertEquals(
            "https://example.com/r?p=2",
            SharedTextUrl.toImportUrl("https://example.com/r?UTM_Medium=a&FBCLID=1&gclid=2&p=2&mc_eid=9"),
        )
    }

    @Test
    fun importUrlStripsFragmentTrailingSlashAndLowercasesHost() {
        assertEquals(
            "https://example.com/Recipe",
            SharedTextUrl.toImportUrl("http://Example.COM/Recipe/?utm_source=x#section"),
        )
        assertEquals("https://example.com/soup", SharedTextUrl.toImportUrl("https://example.com/soup/"))
    }

    @Test
    fun importUrlKeepsWwwAndRootSlash() {
        assertEquals("https://www.example.com/soup", SharedTextUrl.toImportUrl("https://www.example.com/soup"))
        assertEquals("https://example.com/", SharedTextUrl.toImportUrl("https://example.com/"))
    }

    @Test
    fun importUrlCleansABareHostWithTrackingParams() {
        assertEquals("https://example.com/soup", SharedTextUrl.toImportUrl("example.com/soup?fbclid=abc"))
    }
}
