package com.crowleysimon.browser

import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class IncomingBrowserIntentTest {

    @Test
    fun parse_httpsViewIntent_returnsUrlAndDefaultReaderModeFalse() {
        val result = IncomingBrowserIntent.parse(
            action = Intent.ACTION_VIEW,
            dataString = "https://example.org/articles/1?ref=rss",
        )

        assertEquals(
            IncomingViewRequest("https://example.org/articles/1?ref=rss", readerMode = false),
            result,
        )
    }

    @Test
    fun parse_httpViewIntentWithReaderMode_returnsRequestWithReaderModeTrue() {
        val result = IncomingBrowserIntent.parse(
            action = Intent.ACTION_VIEW,
            dataString = "http://example.org/story",
            readerMode = true,
        )

        assertEquals(
            IncomingViewRequest("http://example.org/story", readerMode = true),
            result,
        )
    }

    @Test
    fun parse_normalizesSchemeAndHostCaseOnly() {
        val result = IncomingBrowserIntent.parse(
            action = Intent.ACTION_VIEW,
            dataString = "  HTTPS://Example.ORG/Path/CaseSensitive?Key=Val  ",
            readerMode = true,
        )

        assertEquals(
            IncomingViewRequest("https://example.org/Path/CaseSensitive?Key=Val", readerMode = true),
            result,
        )
    }

    @Test
    fun parse_nonViewActions_returnNull() {
        assertNull(IncomingBrowserIntent.parse(Intent.ACTION_MAIN, "https://example.org"))
        assertNull(IncomingBrowserIntent.parse(Intent.ACTION_SEND, "https://example.org"))
        assertNull(IncomingBrowserIntent.parse(null, "https://example.org"))
    }

    @Test
    fun parse_nonHttpSchemesAndMalformedUris_returnNull() {
        val rejected = listOf(
            null,
            "",
            "   ",
            "file:///etc/passwd",
            "content://com.example/doc/1",
            "javascript:alert(1)",
            "feed://example.org/rss.xml",
            "mailto:user@example.org",
            "https:///missing-host",
            "not a valid url at all",
        )
        for (raw in rejected) {
            assertNull("Expected null for $raw", IncomingBrowserIntent.parse(Intent.ACTION_VIEW, raw))
        }
    }

    @Test
    fun extraReaderModeConstant_matchesPublicContract() {
        assertEquals("com.crowleysimon.browser.EXTRA_READER_MODE", IncomingBrowserIntent.EXTRA_READER_MODE)
        assertEquals(IncomingBrowserIntent.EXTRA_READER_MODE, MainActivity.EXTRA_READER_MODE)
    }
}
