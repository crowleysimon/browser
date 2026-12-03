package com.crowleysimon.browser.web

import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import com.crowleysimon.browser.reader.Article

/**
 * Pure builders for cross-app handoff intents (Browser → RSS, Podcasts, Notes).
 */
object CrossAppIntents {

    /** `ACTION_SEND` (`text/plain`) carrying the current page's title and URL. */
    fun sharePageIntent(title: String, url: String): Intent =
        Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            if (title.isNotBlank()) {
                putExtra(Intent.EXTRA_SUBJECT, title.trim())
            }
            putExtra(Intent.EXTRA_TEXT, url.trim())
        }

    /** Formats a Reader-mode [Article] and its source URL for Notes / text sharing. */
    fun formatArticleShareText(article: Article, sourceUrl: String): String {
        val body = article.textContent.trim()
        val cleanUrl = sourceUrl.trim()
        return buildString {
            if (body.isNotEmpty()) append(body)
            if (cleanUrl.isNotEmpty()) {
                if (isNotEmpty()) append("\n\n")
                append(cleanUrl)
            }
        }
    }

    /** `ACTION_SEND` (`text/plain`) carrying an extracted Reader article + source URL. */
    fun shareArticleIntent(article: Article, sourceUrl: String): Intent =
        Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            if (article.title.isNotBlank()) {
                putExtra(Intent.EXTRA_SUBJECT, article.title.trim())
            }
            putExtra(Intent.EXTRA_TEXT, formatArticleShareText(article, sourceUrl))
        }

    /**
     * `ACTION_VIEW` with a `feed:` URI so only feed / podcast apps (RSS,
     * Podcasts) appear in the chooser.
     */
    fun subscribeFeedViewIntent(feed: DiscoveredFeed): Intent =
        Intent(Intent.ACTION_VIEW, FeedDiscovery.toFeedSchemeUrl(feed.url).toUri())

    /**
     * `ACTION_SEND` (`text/plain`) fallback carrying the raw feed URL, handled
     * by both RSS and Podcasts when no `feed:` handler is registered.
     */
    fun subscribeFeedSendIntent(feed: DiscoveredFeed): Intent =
        Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            if (feed.title.isNotBlank()) {
                putExtra(Intent.EXTRA_SUBJECT, feed.title.trim())
            }
            putExtra(Intent.EXTRA_TEXT, feed.url.trim())
        }

    /** `ACTION_VIEW` for an external feed/podcast scheme (`feed://`, `itpc://`, etc.). */
    fun externalFeedViewIntent(url: String): Intent =
        Intent(Intent.ACTION_VIEW, url.trim().toUri())

    /**
     * Chooses the cleanest subscribe intent for [feed]: prefers `ACTION_VIEW`
     * with `feed:` when at least one app handles it (so only RSS / Podcasts
     * appear), falling back to `ACTION_SEND` `text/plain` otherwise.
     */
    fun createSubscribeChooser(
        context: Context,
        feed: DiscoveredFeed,
        chooserTitle: CharSequence,
    ): Intent {
        val viewIntent = subscribeFeedViewIntent(feed)
        val hasFeedHandler = runCatching {
            context.packageManager.queryIntentActivities(viewIntent, 0).isNotEmpty()
        }.getOrDefault(false)
        val target = if (hasFeedHandler) viewIntent else subscribeFeedSendIntent(feed)
        return Intent.createChooser(target, chooserTitle)
    }
}
