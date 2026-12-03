package com.crowleysimon.browser.web

import java.net.URLEncoder

/** Supported search engines for the address bar. Labels live in the Settings UI. */
enum class SearchEngine {
    DUCKDUCKGO,
    STARTPAGE,
    GOOGLE,
    BING,
}

/** Builds search URLs for [SearchEngine] values. Pure. */
object Engines {
    fun searchUrl(engine: SearchEngine, query: String): String {
        val encoded = URLEncoder.encode(query, "UTF-8")
        return when (engine) {
            SearchEngine.DUCKDUCKGO -> "https://html.duckduckgo.com/html/?q=$encoded"
            SearchEngine.STARTPAGE -> "https://www.startpage.com/sp/search?query=$encoded"
            SearchEngine.GOOGLE -> "https://www.google.com/search?q=$encoded"
            SearchEngine.BING -> "https://www.bing.com/search?q=$encoded"
        }
    }
}
