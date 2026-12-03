package com.crowleysimon.browser.reader

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderTemplateTest {
    private val article = Article(
        title = "The Title",
        byline = "By Someone",
        siteName = "A Site",
        contentHtml = "<p>First paragraph.</p><p>Second.</p>",
        textContent = "First paragraph. Second.",
    )

    @Test
    fun render_lightContainsTitleContentAndImagesRule() {
        val html = ReaderTemplate.render(article, dark = false)
        assertTrue(html.contains("The Title"))
        assertTrue(html.contains("First paragraph."))
        assertTrue(html.contains("max-width:100%"))
        assertFalse(html.contains("#0e1114"))
    }

    @Test
    fun render_darkUsesDarkBackground() {
        val html = ReaderTemplate.render(article, dark = true)
        assertTrue(html.contains("#0e1114"))
        assertTrue(html.contains("The Title"))
    }

    @Test
    fun render_escapesTitleAndByline() {
        val hostile = Article(
            title = "Evil<script>alert(1)</script>",
            byline = "By \"quoted\" & <tag>",
            siteName = null,
            contentHtml = "<p>x</p>",
            textContent = "x".repeat(200),
        )
        val html = ReaderTemplate.render(hostile, dark = false)
        assertFalse(html.contains("<script>alert"))
        assertTrue(html.contains("Evil&lt;script&gt;"))
        assertTrue(html.contains("By &quot;quoted&quot; &amp; &lt;tag&gt;"))
    }

    @Test
    fun render_hasNoScriptAndHasViewport() {
        val html = ReaderTemplate.render(article, dark = false)
        assertFalse(html.contains("<script"))
        assertTrue(html.contains("viewport"))
    }
}
