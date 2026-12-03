package com.crowleysimon.browser.web

import com.crowleysimon.browser.data.BookmarkEntity
import com.crowleysimon.browser.data.HistoryEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class AddressRulesTest {
    private fun bookmark(url: String, title: String) =
        BookmarkEntity(id = "b-$url", url = url, title = title, createdAt = 1, updatedAt = 1)

    private fun visited(url: String, title: String, at: Long) =
        HistoryEntity(id = "h-$url", url = url, title = title, visitedAt = at)

    @Test
    fun rank_bookmarksBeatHistory() {
        val result = AddressRules.rank(
            query = "ma",
            bookmarks = listOf(bookmark("https://mail.org", "Mail")),
            history = listOf(visited("https://marmot.org", "Marmots", 5)),
        )
        assertEquals("https://mail.org", result.first().url)
        assertEquals(true, result.first().isBookmark)
    }

    @Test
    fun rank_historyNewestFirst() {
        val result = AddressRules.rank(
            query = "or",
            bookmarks = emptyList(),
            history = listOf(
                visited("https://a.org", "A", 3),
                visited("https://b.org", "B", 9),
            ),
        )
        assertEquals(listOf("https://b.org", "https://a.org"), result.map { it.url })
    }

    @Test
    fun rank_prefixBeatsSubstring() {
        val result = AddressRules.rank(
            query = "ma",
            bookmarks = listOf(
                bookmark("https://xform.org", "Transform"),
                bookmark("https://mail.org", "Mail"),
            ),
            history = emptyList(),
        )
        assertEquals("https://mail.org", result.first().url)
    }

    @Test
    fun rank_dedupesByUrlKeepingFirst() {
        val result = AddressRules.rank(
            query = "mail",
            bookmarks = listOf(bookmark("https://mail.org", "Mail")),
            history = listOf(visited("https://mail.org", "Mail visited", 5)),
        )
        assertEquals(1, result.size)
        assertEquals(true, result.first().isBookmark)
    }

    @Test
    fun rank_capsAtNine() {
        val history = (1..20).map { visited("https://s$it.org", "S$it", it.toLong()) }
        val result = AddressRules.rank(query = "s", bookmarks = emptyList(), history = history)
        assertEquals(9, result.size)
    }

    @Test
    fun rank_dropsQueryStringOnlyMatchWhenQueryIsNonBlank() {
        // Probe 0003: a past DuckDuckGo search for http://example.com left
        // this row in history. The typed domain occurs only inside the URL's
        // query string — neither host nor title matches — so it is URL noise
        // the DAO LIKE found, not a suggestion the user should be offered.
        val result = AddressRules.rank(
            query = "example.com",
            bookmarks = emptyList(),
            history = listOf(
                visited(
                    "https://html.duckduckgo.com/html/?q=http%3A%2F%2Fexample.com",
                    "DuckDuckGo",
                    1_000L,
                ),
            ),
        )
        assertEquals(emptyList<String>(), result.map { it.url })
    }

    @Test
    fun rank_keepsHostAndTitleMatchesForNonBlankQuery() {
        val result = AddressRules.rank(
            query = "example.com",
            bookmarks = emptyList(),
            history = listOf(
                visited("https://example.com/guide", "Guide", 1_000L),
                visited("https://docs.example.net/page", "example.com docs", 2_000L),
            ),
        )
        assertEquals(
            listOf("https://example.com/guide", "https://docs.example.net/page"),
            result.map { it.url },
        )
    }

    @Test
    fun rank_blankQuery_keepsTheRecentsFeed() {
        val result = AddressRules.rank(
            query = "   ",
            bookmarks = emptyList(),
            history = listOf(
                visited("https://one.example/", "One", 1_000L),
                visited("https://two.example/", "Two", 2_000L),
            ),
        )
        assertEquals(
            listOf("https://two.example/", "https://one.example/"),
            result.map { it.url },
        )
    }
}
