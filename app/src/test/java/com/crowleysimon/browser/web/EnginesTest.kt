package com.crowleysimon.browser.web

import org.junit.Assert.assertEquals
import org.junit.Test

class EnginesTest {
    @Test
    fun searchUrl_buildsHttpsSearchUrls() {
        assertEquals(
            "https://html.duckduckgo.com/html/?q=cat+videos",
            Engines.searchUrl(SearchEngine.DUCKDUCKGO, "cat videos"),
        )
        assertEquals(
            "https://www.startpage.com/sp/search?query=cat+videos",
            Engines.searchUrl(SearchEngine.STARTPAGE, "cat videos"),
        )
        assertEquals(
            "https://www.google.com/search?q=cat+videos",
            Engines.searchUrl(SearchEngine.GOOGLE, "cat videos"),
        )
        assertEquals(
            "https://www.bing.com/search?q=cat+videos",
            Engines.searchUrl(SearchEngine.BING, "cat videos"),
        )
    }

    @Test
    fun searchUrl_encodesSpecialCharacters() {
        assertEquals(
            "https://html.duckduckgo.com/html/?q=a%26b%3Dc",
            Engines.searchUrl(SearchEngine.DUCKDUCKGO, "a&b=c"),
        )
    }
}
