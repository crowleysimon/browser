package com.crowleysimon.browser.web

import com.crowleysimon.browser.data.BookmarkEntity
import com.crowleysimon.browser.data.HistoryEntity

/** What activating a synthesized first row does with the typed text. */
enum class TypedAction {
    SEARCH,
    OPEN,
}

data class Suggestion(
    val url: String,
    val title: String,
    val isBookmark: Boolean,
    val typedAction: TypedAction? = null,
) {
    internal var relevance: Int = 0
    internal var recency: Long = 0

    internal constructor(url: String, title: String, isBookmark: Boolean, relevance: Int, recency: Long) : this(url, title, isBookmark) {
        this.relevance = relevance
        this.recency = recency
    }
}

/**
 * Pure ranking for address autocomplete: bookmarks beat history, prefix match
 * beats substring, recency breaks ties, dedupe by url, capped at nine rows.
 */
object AddressRules {
    fun rank(
        query: String,
        bookmarks: List<BookmarkEntity>,
        history: List<HistoryEntity>,
    ): List<Suggestion> {
        val trimmed = query.trim()
        val scored = buildList {
            bookmarks.forEach {
                add(
                    Suggestion(it.url, it.title, true, relevance(trimmed, it.url, it.title, isBookmark = true), it.createdAt),
                )
            }
            history.forEach {
                add(
                    Suggestion(it.url, it.title, false, relevance(trimmed, it.url, it.title, isBookmark = false), it.visitedAt),
                )
            }
        }
        return scored
            // The DAO LIKE also finds a row when the query occurs only in its
            // URL's path or query string; host and title are what a suggestion
            // claims to match, so drop those relevance-zero rows — except for
            // the blank query, whose whole feed is relevance zero.
            .filter { trimmed.isEmpty() || it.relevance > 0 }
            .sortedWith(
                compareByDescending<Suggestion> { it.relevance }
                    .thenByDescending { it.recency },
            )
            .distinctBy { it.url }
            .take(9)
    }

    private fun relevance(query: String, url: String, title: String, isBookmark: Boolean): Int {
        if (query.isEmpty()) return 0
        val host = UrlRules.hostOf(url) ?: url
        var s = 0
        if (host.startsWith(query, ignoreCase = true)) s += 4
        if (title.startsWith(query, ignoreCase = true)) s += 3
        if (host.contains(query, ignoreCase = true)) s += 2
        if (title.contains(query, ignoreCase = true)) s += 1
        if (isBookmark) s += 10
        return s
    }
}
