package com.crowleysimon.browser.net

import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test

class HttpDefaultsTest {
    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun appToken_identifiesTheApp() {
        assertEquals("Browser/1.0", HttpDefaults.APP_TOKEN)
    }

    @Test
    fun client_sendsTheGivenUserAgentOnEveryRequest() {
        val userAgent = "TestAgent/1.0 (Linux; Android 14; Mobile) Browser/1.0"
        val client = HttpDefaults.client(userAgent)
        server.enqueue(MockResponse())
        server.enqueue(MockResponse())
        client.newCall(Request.Builder().url(server.url("/a").toString()).build())
            .execute().close()
        client.newCall(Request.Builder().url(server.url("/b").toString()).build())
            .execute().close()

        assertEquals(2, server.requestCount)
        for (i in 0 until 2) {
            val recorded = server.takeRequest()
            assertEquals(
                "request $i must carry the configured identity",
                userAgent,
                recorded.getHeader("User-Agent"),
            )
        }
    }

    @Test
    fun appToken_isNotTheOkHttpDefault() {
        // OkHttp's default is "okhttp/4.x", which identifies the library
        // rather than the app. This is the regression that motivated the helper.
        assertFalse(
            "must not fall back to the OkHttp default",
            HttpDefaults.APP_TOKEN.startsWith("okhttp/"),
        )
    }
}
