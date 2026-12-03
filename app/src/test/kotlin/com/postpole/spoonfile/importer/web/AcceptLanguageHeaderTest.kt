package com.postpole.spoonfile.importer.web

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.util.Locale

class AcceptLanguageHeaderTest {
    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer().also { it.start() }
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun header(locale: Locale) = WebPageFetcher.acceptLanguageHeader(locale)

    private fun firstRequestFor(locale: Locale) = run {
        server.enqueue(MockResponse().setHeader("Content-Type", "text/html; charset=utf-8").setBody("<html>hi</html>"))
        val fetcher = WebPageFetcher(OkHttpClient(), requireHttps = false, timeoutMillis = 5_000, locale = locale)
        runBlocking { fetcher.fetchPage(server.url("/").toString()) }
        server.takeRequest()
    }

    @Test
    fun acceptLanguageHeader_englishWithAndWithoutCountry() {
        assertEquals("en", header(Locale("en")))
        assertEquals("en-US,en;q=0.9", header(Locale.US))
        assertEquals("en-GB,en;q=0.9", header(Locale.UK))
    }

    @Test
    fun acceptLanguageHeader_germanFrenchSpanishItalianPortuguese() {
        assertEquals("de-DE,de;q=0.9,en;q=0.8", header(Locale.GERMANY))
        assertEquals("fr-FR,fr;q=0.9,en;q=0.8", header(Locale.FRANCE))
        assertEquals("es-ES,es;q=0.9,en;q=0.8", header(Locale("es", "ES")))
        assertEquals("it-IT,it;q=0.9,en;q=0.8", header(Locale.ITALY))
        assertEquals("pt-BR,pt;q=0.9,en;q=0.8", header(Locale("pt", "BR")))
    }

    @Test
    fun acceptLanguageHeader_languageOnlyAndBlankLanguage() {
        assertEquals("de,en;q=0.8", header(Locale("de")))
        assertEquals("pt,en;q=0.8", header(Locale("pt")))
        assertEquals("en", header(Locale("")))
    }

    @Test
    fun fetcherWithGermanLocaleSendsDeAcceptLanguage() {
        val request = firstRequestFor(Locale.GERMANY)
        assertEquals("de-DE,de;q=0.9,en;q=0.8", request.getHeader("Accept-Language"))
        assertEquals(WebPageFetcher.USER_AGENT, request.getHeader("User-Agent"))
    }

    @Test
    fun fetcherWithUsLocaleSendsEnAcceptLanguage() {
        assertEquals("en-US,en;q=0.9", firstRequestFor(Locale.US).getHeader("Accept-Language"))
    }
}
