package com.crowleysimon.browser.reader

import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderDocumentTest {
    private fun output(content: String, url: String = "https://example.com/articles/1") = Jsoup.parse(
        ReaderDocument.sanitize(
            Article("Story", "By Author", null, content, "article text ".repeat(100)), url,
        ).contentHtml,
    )

    @Test
    fun removesEveryActiveElementAttributeAndUnsafeScheme() {
        val document = output(
            """
            <p onclick=evil() onerror=evil() style=bad>Text<img src=x onerror=evil()></p>
            <script>evil()</script><form action=/track><input name=secret></form>
            <iframe srcdoc="<script>evil()</script>"></iframe><embed src=/video>
            <svg><a href="javascript:evil()">SVG LINK</a><circle onload=evil() /></svg>
            <math><mtext unsafe>Math text</mtext></math>
            <a id=s1 href="javascript:evil()">One</a><a id=s2 href="data:text/html,<script>evil()</script>">Two</a>
            <a id=s3 href="ascript:evil()">Three</a><a id=s4 href="&#106;avascript:evil()">Four</a>
            <a id=s5 href="https://user:secret@example.com/private">Credentials</a>
            <a id=s6 href="//user@example.com/private">Userinfo</a><a id=s7 href="https://:443/missing-host">No host</a>
            """,
        )
        assertEquals(0, document.select("script, form, input, iframe, embed, svg, math, img").size)
        document.select("*").forEach { element ->
            element.attributes().forEach { assertFalse("${element.tagName()} ${it.key}", it.key.startsWith("on")) }
            assertFalse(element.hasAttr("style"))
        }
        assertEquals(emptyList<String>(), document.select("[href]").map { it.attr("href").substringBefore(":") }.distinct())
        assertTrue(document.text().contains("Text"))
    }

    @Test
    fun preservesArticleContentAndResolvesSafeLinksAtSourceBeforeMovingOrigin() {
        val document = output(
            """<article><h2>Read me</h2><p>real content</p><pre>val unchanged = true</pre>
                <table><tr><th scope=col colspan=2>A</th></tr></table>
                <a href='../other?q=1'>Other</a><a href='http://legacy.example/a'>Legacy</a><a href=mailto:a@b>c</a>
            </article>""",
        )
        assertEquals(listOf("https://example.com/other?q=1", "http://legacy.example/a"), document.select("a[href]").map { it.attr("href") })
        assertTrue("mail-c", document.select("a").any { it.text() == "c" && !it.hasAttr("href") })
        assertTrue(document.select("h2, p, pre, table, th").isNotEmpty())
    }

    @Test
    fun rejectsCredentialsAndMissingHostsAndCanonicalizesInternationalLinks() {
        val document = output(
            """<p><a href="https://user:secret@example.com/private">credentials</a>
                <a href="//user@example.com/private">userinfo</a><a href="https://:443/missing-host">missing host</a>
                <a href="relative">canonical</a></p>""",
            "https://bücher.example/articles/1",
        )
        assertEquals(
            listOf("https://xn--bcher-kva.example/articles/relative"),
            document.select("a[href]").map { it.attr("href") },
        )
        assertEquals(4, document.select("a").size)
    }

    @Test
    fun readerOriginIsExactNotAHostnamePrefix() {
        assertTrue(ReaderDocument.isReaderDocumentUrl(ReaderDocument.BASE_URL))
        assertFalse(ReaderDocument.isReaderDocumentUrl("https://reader.local.evil.example/"))
        assertFalse(ReaderDocument.isReaderDocumentUrl("http://reader.local/"))
        assertFalse(ReaderDocument.isReaderDocumentUrl("https://reader.local:444/"))
    }

}
