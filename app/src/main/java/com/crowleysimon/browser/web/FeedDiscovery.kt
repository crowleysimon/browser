package com.crowleysimon.browser.web

import java.net.URI
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

enum class FeedType {
    RSS,
    ATOM,
    PODCAST,
}

data class DiscoveredFeed(
    val url: String,
    val title: String,
    val type: FeedType,
)

/**
 * Pure feed discovery helper: generates the lightweight JS snippet that
 * collects `<link rel="alternate">` RSS/Atom feeds resolved against
 * `document.baseURI`, parses its JSON response, and converts HTTP(S) feed URLs
 * to `feed:` URIs for direct handoff to RSS / Podcasts apps.
 */
object FeedDiscovery {
    const val MAX_FEEDS = 9

    private val podcastHints = listOf(
        "podcast",
        "podcasts",
        "itpc",
        "pcast",
        "audio",
        "episodes",
    )

    /**
     * Collects `<link rel="alternate" type="application/rss+xml|application/atom+xml">`
     * elements from the current document, resolved to absolute URLs against
     * `document.baseURI`, and returns them as a JSON array string.
     */
    fun collectJs(): String = """
        (function () {
          var nodes = document.querySelectorAll('link[rel][href]');
          var feeds = [];
          var seen = {};
          for (var i = 0; i < nodes.length && feeds.length < $MAX_FEEDS; i++) {
            var el = nodes[i];
            var rel = (el.getAttribute('rel') || '').toLowerCase().split(/\s+/);
            if (rel.indexOf('alternate') === -1) continue;
            var mime = (el.getAttribute('type') || '').split(';')[0].trim().toLowerCase();
            if (mime !== 'application/rss+xml' && mime !== 'application/atom+xml') continue;
            var href = (el.getAttribute('href') || '').trim();
            if (!href) continue;
            var resolved;
            try {
              resolved = new URL(href, document.baseURI).href;
            } catch (e) {
              continue;
            }
            if (!/^https?:/i.test(resolved) || seen[resolved]) continue;
            seen[resolved] = true;
            feeds.push({
              url: resolved,
              title: (el.getAttribute('title') || '').trim(),
              type: mime
            });
          }
          return JSON.stringify(feeds);
        })();
    """.trimIndent()

    /**
     * Parses the JSON array returned by [collectJs]. Accepts both bare JSON
     * arrays and the JSON-quoted strings delivered by `evaluateJavascript`.
     */
    fun parseFeeds(raw: String?): List<DiscoveredFeed> {
        if (raw.isNullOrBlank() || raw.trim() == "null") return emptyList()
        var value: Any? = try {
            JSONTokener(raw.trim()).nextValue()
        } catch (_: Exception) {
            return emptyList()
        }
        if (value is String) {
            value = try {
                JSONTokener(value).nextValue()
            } catch (_: Exception) {
                return emptyList()
            }
        }
        if (value !is JSONArray) return emptyList()

        val result = ArrayList<DiscoveredFeed>(value.length())
        val seen = HashSet<String>()
        for (i in 0 until value.length()) {
            val obj = value.optJSONObject(i) ?: continue
            val url = obj.optString("url", "").trim()
            if (!isValidFeedHttpUrl(url) || !seen.add(url)) continue
            val title = obj.optString("title", "").trim()
            val mimeType = obj.optString("type", "").trim()
            result.add(
                DiscoveredFeed(
                    url = url,
                    title = title,
                    type = classifyFeedType(mimeType, title, url),
                ),
            )
            if (result.size == MAX_FEEDS) break
        }
        return result
    }

    /**
     * Converts an `http://` or `https://` feed URL into a `feed:` URI accepted
     * by both the sibling RSS and Podcasts apps (`feed://host/path` for HTTPS,
     * `feed:http://host/path` for HTTP).
     */
    fun toFeedSchemeUrl(url: String): String {
        val trimmed = url.trim()
        return when {
            trimmed.startsWith("https://", ignoreCase = true) ->
                "feed://" + trimmed.substring("https://".length)
            trimmed.startsWith("http://", ignoreCase = true) ->
                "feed:http://" + trimmed.substring("http://".length)
            else -> trimmed
        }
    }

    private fun isValidFeedHttpUrl(url: String): Boolean {
        val uri = runCatching { URI(url) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return false
        return (scheme == "https" || scheme == "http") && !uri.host.isNullOrBlank()
    }

    private fun classifyFeedType(mimeType: String, title: String, url: String): FeedType {
        val lowerMime = mimeType.substringBefore(';').trim().lowercase(Locale.ROOT)
        if (lowerMime == "application/atom+xml") return FeedType.ATOM
        val combined = "${title.lowercase(Locale.ROOT)} ${url.lowercase(Locale.ROOT)}"
        if (podcastHints.any { combined.contains(it) }) return FeedType.PODCAST
        return FeedType.RSS
    }
}
