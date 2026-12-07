package com.crowleysimon.browser.web

import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.crowleysimon.browser.reader.Article
import com.crowleysimon.browser.testing.TestRequest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class FeedDiscoveryTest {

    @Test
    fun parseFeeds_unwrapsQuotedJsonAndClassifiesRssAtomAndPodcast() {
        val array = JSONArray()
            .put(
                JSONObject()
                    .put("url", "https://blog.example/rss.xml")
                    .put("title", "Blog RSS")
                    .put("type", "application/rss+xml"),
            )
            .put(
                JSONObject()
                    .put("url", "https://blog.example/atom.xml")
                    .put("title", "Blog Atom")
                    .put("type", "application/atom+xml"),
            )
            .put(
                JSONObject()
                    .put("url", "https://show.example/podcast.xml")
                    .put("title", "Weekly Podcast")
                    .put("type", "application/rss+xml"),
            )
            .toString()

        val feeds = FeedDiscovery.parseFeeds(JSONObject.quote(array))

        assertEquals(
            listOf(
                DiscoveredFeed("https://blog.example/rss.xml", "Blog RSS", FeedType.RSS),
                DiscoveredFeed("https://blog.example/atom.xml", "Blog Atom", FeedType.ATOM),
                DiscoveredFeed("https://show.example/podcast.xml", "Weekly Podcast", FeedType.PODCAST),
            ),
            feeds,
        )
    }

    @Test
    fun parseFeeds_deduplicatesFiltersInvalidSchemesAndCapsAtNine() {
        val array = JSONArray()
            .put(JSONObject().put("url", "javascript:evil()").put("title", "Bad").put("type", "application/rss+xml"))
            .put(JSONObject().put("url", "https://a.example/feed").put("title", "First").put("type", "application/rss+xml"))
            .put(JSONObject().put("url", "https://a.example/feed").put("title", "Duplicate").put("type", "application/rss+xml"))
        repeat(12) { i ->
            array.put(
                JSONObject()
                    .put("url", "https://feed$i.example/rss.xml")
                    .put("title", "Feed $i")
                    .put("type", "application/rss+xml"),
            )
        }

        val feeds = FeedDiscovery.parseFeeds(array.toString())

        assertEquals(FeedDiscovery.MAX_FEEDS, feeds.size)
        assertEquals("https://a.example/feed", feeds.first().url)
        assertEquals("First", feeds.first().title)
    }

    @Test
    fun parseFeeds_handlesNullEmptyAndMalformedInput() {
        assertEquals(emptyList<DiscoveredFeed>(), FeedDiscovery.parseFeeds(null))
        assertEquals(emptyList<DiscoveredFeed>(), FeedDiscovery.parseFeeds(""))
        assertEquals(emptyList<DiscoveredFeed>(), FeedDiscovery.parseFeeds("null"))
        assertEquals(emptyList<DiscoveredFeed>(), FeedDiscovery.parseFeeds("not json"))
    }

    @Test
    fun toFeedSchemeUrl_convertsHttpAndHttps() {
        assertEquals("feed://example.org/rss.xml", FeedDiscovery.toFeedSchemeUrl("https://example.org/rss.xml"))
        assertEquals("feed:http://example.org/rss.xml", FeedDiscovery.toFeedSchemeUrl("http://example.org/rss.xml"))
    }

    @Test
    fun externalFeedSchemeDetection_matchesAllSupportedSchemes() {
        assertTrue(UrlRules.isExternalFeedScheme("feed://example.org/rss.xml"))
        assertTrue(UrlRules.isExternalFeedScheme("feed:https://example.org/rss.xml"))
        assertTrue(UrlRules.isExternalFeedScheme("itpc://example.org/podcast.xml"))
        assertTrue(UrlRules.isExternalFeedScheme("pcast://example.org/podcast.xml"))
        assertTrue(UrlRules.isExternalFeedScheme("podcast://example.org/podcast.xml"))
        assertTrue(UrlRules.isExternalFeedScheme("PODCASTS://example.org/podcast.xml"))

        assertFalse(UrlRules.isExternalFeedScheme("https://example.org/rss.xml"))
        assertFalse(UrlRules.isExternalFeedScheme("http://example.org/rss.xml"))
        assertFalse(UrlRules.isExternalFeedScheme("mailto:test@example.org"))
        assertFalse(UrlRules.isExternalFeedScheme("feed:"))
        assertFalse(UrlRules.isExternalFeedScheme(""))
    }

    @Test
    fun webViewClient_routesExternalFeedSchemeWithoutHttpsRefusal() {
        val externalUrls = mutableListOf<String>()
        val refusedUrls = mutableListOf<String>()
        val client = BrowserWebViewClient(
            blocklist = { emptySet() },
            blockingEnabled = { false },
            events = object : ClientEvents {
                override fun onProgress(percent: Int) {}
                override fun onTitle(title: String) {}
                override fun onPageFinished(url: String) {}
                override fun onHttpRefused(url: String) { refusedUrls += url }
                override fun onLoadError(url: String, description: String) {}
                override fun onBlockedRequest() {}
                override fun onExternalFeedUrl(url: String) { externalUrls += url }
            },
        )

        val intercepted = client.shouldOverrideUrlLoading(
            null,
            TestRequest("itpc://podcasts.example/show.xml"),
        )

        assertTrue(intercepted)
        assertEquals(listOf("itpc://podcasts.example/show.xml"), externalUrls)
        assertEquals(emptyList<String>(), refusedUrls)
    }

    @Test
    fun crossAppIntents_buildsSharePageArticleAndFeedIntents() {
        val sharePage = CrossAppIntents.sharePageIntent("Hello", "https://example.org/")
        assertEquals(Intent.ACTION_SEND, sharePage.action)
        assertEquals("text/plain", sharePage.type)
        assertEquals("Hello", sharePage.getStringExtra(Intent.EXTRA_SUBJECT))
        assertEquals("https://example.org/", sharePage.getStringExtra(Intent.EXTRA_TEXT))

        val article = Article(
            title = "Deep Dive",
            byline = "Author",
            siteName = "Example",
            contentHtml = "<p>Body text</p>",
            textContent = "Body text here",
        )
        val shareArticle = CrossAppIntents.shareArticleIntent(article, "https://example.org/deep")
        assertEquals(Intent.ACTION_SEND, shareArticle.action)
        assertEquals("Deep Dive", shareArticle.getStringExtra(Intent.EXTRA_SUBJECT))
        assertEquals("Body text here\n\nhttps://example.org/deep", shareArticle.getStringExtra(Intent.EXTRA_TEXT))

        val feed = DiscoveredFeed("https://example.org/feed.xml", "Example Feed", FeedType.RSS)
        val viewFeed = CrossAppIntents.subscribeFeedViewIntent(feed)
        assertEquals(Intent.ACTION_VIEW, viewFeed.action)
        assertEquals("feed://example.org/feed.xml", viewFeed.dataString)

        val sendFeed = CrossAppIntents.subscribeFeedSendIntent(feed)
        assertEquals(Intent.ACTION_SEND, sendFeed.action)
        assertEquals("text/plain", sendFeed.type)
        assertEquals("Example Feed", sendFeed.getStringExtra(Intent.EXTRA_SUBJECT))
        assertEquals("https://example.org/feed.xml", sendFeed.getStringExtra(Intent.EXTRA_TEXT))
    }
}
