package com.crowleysimon.browser.reader

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class ReaderEngineTest {
    /** Shaped like the google.com extraction in 0019: links only, no article body. */
    private val googleTrendingListJson: String = JSONObject()
        .put("title", "Google")
        .put(
            "content",
            "<div><ul>" +
                "<li><a href=\"/search?q=weather\">Weather</a></li>" +
                "<li><a href=\"/search?q=news\">News</a></li>" +
                "<li><a href=\"/search?q=sports\">Sports</a></li>" +
                "</ul></div>",
        )
        .put(
            "textContent",
            "Trending searches Weather News Sports " + "Weather News Sports ".repeat(10),
        )
        .toString()

    /** Shaped like the Cat article in 0012: a real body made of paragraphs. */
    private val catArticleJson: String = JSONObject()
        .put("title", "Cat")
        .put(
            "content",
            "<div>" +
                "<p>The cat (Felis catus) is a domestic species of small carnivorous mammal.</p>" +
                "<p>Cats are commonly kept as house pets and are valued for companionship " +
                "and their ability to hunt rodents.</p>" +
                "</div>",
        )
        .put(
            "textContent",
            "The cat (Felis catus) is a domestic species of small carnivorous mammal. " +
                "Cats are commonly kept as house pets and are valued for companionship " +
                "and their ability to hunt rodents. " + "Cats are popular pets. ".repeat(10),
        )
        .toString()

    @Test
    fun parseArticleJson_validFields() {
        val article = ReaderEngine.parseArticleJson(
            """{"title":"A title","byline":"An author","siteName":"A site",""" +
                """"content":"<p>body</p>","textContent":"body text","length":9}""",
        )
        assertEquals("A title", article?.title)
        assertEquals("An author", article?.byline)
        assertEquals("A site", article?.siteName)
        assertEquals("<p>body</p>", article?.contentHtml)
    }

    @Test
    fun parseArticleJson_missingBylineIsNull() {
        val article = ReaderEngine.parseArticleJson(
            """{"title":"T","content":"<p>x</p>","textContent":"some text"}""",
        )
        assertNull(article?.byline)
        assertEquals("T", article?.title)
    }

    @Test
    fun parseArticleJson_jsonNullBylineIsNull() {
        val parsed = ReaderEngine.parseArticleJson(
            """{"title":"T","byline":null,"siteName":null,"content":"<p>x</p>","textContent":"some text"}""",
        )
        assertNull(parsed?.byline)
        assertNull(parsed?.siteName)
        val html = ReaderTemplate.render(parsed!!, dark = false)
        assertFalse(html.contains("""<div class="byline">"""))
    }

    @Test
    fun parseArticleJson_nullAndGarbageReturnNull() {
        assertNull(ReaderEngine.parseArticleJson("null"))
        assertNull(ReaderEngine.parseArticleJson("{}"))
        assertNull(ReaderEngine.parseArticleJson("not json"))
        assertNull(ReaderEngine.parseArticleJson(""))
    }

    @Test
    fun isArticleUsable_requiresTitleAndBody() {
        assertTrue(
            ReaderEngine.isArticleUsable(
                Article(
                    title = "T",
                    byline = null,
                    siteName = null,
                    contentHtml = "<p>x</p>",
                    textContent = "x".repeat(200),
                ),
            ),
        )
        assertFalse(
            ReaderEngine.isArticleUsable(
                Article("", null, null, "<p>x</p>", "x".repeat(500)),
            ),
        )
        assertFalse(
            ReaderEngine.isArticleUsable(
                Article("T", null, null, "<p>x</p>", "short"),
            ),
        )
    }

    @Test
    fun isArticleUsable_rejectsGoogleTrendingListButAcceptsCatArticle() {
        val googleList = ReaderEngine.parseArticleJson(googleTrendingListJson)
        assertNotNull(googleList)
        assertFalse(
            "a navigation/list page with no article paragraph must not open Reader",
            ReaderEngine.isArticleUsable(googleList!!),
        )

        val catArticle = ReaderEngine.parseArticleJson(catArticleJson)
        assertNotNull(catArticle)
        assertTrue(
            "a real article with paragraphs must stay usable",
            ReaderEngine.isArticleUsable(catArticle!!),
        )
    }

    @Test
    fun isArticleUsable_rejectsParagraphWithOnlyWhitespace() {
        assertFalse(
            ReaderEngine.isArticleUsable(
                Article(
                    title = "T",
                    byline = null,
                    siteName = null,
                    contentHtml = "<p>   </p><p><span> </span></p>",
                    textContent = "x".repeat(300),
                ),
            ),
        )
    }

    @Test
    fun unwrapEvaluateResult_unwrapsQuotedJson() {
        val inner = """{"title":"T","textContent":"body"}"""
        val wrapped = "\"" + inner.replace("\"", "\\\"") + "\""
        assertEquals(inner, ReaderEngine.unwrapEvaluateResult(wrapped))
        assertEquals(inner, ReaderEngine.unwrapEvaluateResult(inner))
        assertEquals("null", ReaderEngine.unwrapEvaluateResult("\"null\""))
    }

    @Test
    fun buildEvaluateJs_definesReadabilityBeforeExtraction() {
        val readability = "// Readability.js library code\nfunction Readability() {}"
        val extract = "(function () { return new Readability(document).parse(); })();"
        val combined = ReaderEngine.buildEvaluateJs(readability, extract)
        val libAt = combined.indexOf("Readability.js library code")
        val usageAt = combined.indexOf("new Readability")
        assertTrue("library must come before usage", libAt in 0 until usageAt)
        assertTrue(combined.contains("(function ()"))
    }
}
