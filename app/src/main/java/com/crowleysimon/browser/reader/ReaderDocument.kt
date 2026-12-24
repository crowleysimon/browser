package com.crowleysimon.browser.reader

import org.jsoup.Jsoup
import org.jsoup.safety.Safelist
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** The untrusted-page-to-Reader boundary: allow article markup, not active content. */
object ReaderDocument {
    /** Synthetic local origin; client policy gates its loads and subresources. */
    const val BASE_URL = "https://reader.local/"

    /** Origin equality, not a URL prefix: reader.local.evil is ordinary browsing. */
    fun isReaderDocumentUrl(value: String): Boolean {
        val url = value.toHttpUrlOrNull() ?: return false
        return url.scheme == "https" && url.host == "reader.local" && url.port == 443
    }

    private val allowedArticleTags = listOf(
        "p", "br", "blockquote", "pre", "hr",
        "h1", "h2", "h3", "h4", "h5", "h6",
        "strong", "b", "em", "i", "u", "s", "sub", "sup", "small", "code", "kbd", "var", "mark", "q", "abbr", "cite", "dfn", "time",
        "ul", "ol", "li", "dl", "dt", "dd",
        "table", "caption", "thead", "tbody", "tfoot", "tr", "th", "td", "colgroup", "col",
        "figure", "figcaption", "a", "div", "span", "section", "article", "header", "address",
    )

    fun sanitize(article: Article, sourceUrl: String): Article {
        // HTML parser/body mode retains legitimate text when malformed article wrappers are removed.
        val parsed = Jsoup.parseBodyFragment(article.contentHtml)
        parsed.outputSettings().prettyPrint(false)
        val safelist = Safelist.none()
            .addTags(*allowedArticleTags.toTypedArray())
            .addAttributes("a", "href", "title")
            .addAttributes("abbr", "title")
            .addAttributes("time", "datetime")
            .addAttributes("th", "scope", "colspan", "rowspan")
            .addAttributes("td", "colspan", "rowspan")
            .addAttributes("col", "span")
            .addProtocols("a", "href", "https", "http")
        // Resolve legitimate relative links before the document moves to its synthetic origin.
        // Cleanup never consults source page resources or grants its origin to Reader. OkHttp's
        // maintained URL parser canonicalizes hosts (including IDNs) and rejects ambiguous authority.
        val source = sourceUrl.toHttpUrlOrNull()
        parsed.select("a[href]").forEach { link ->
            val safe = source?.resolve(link.attr("href"))?.takeIf {
                (it.scheme == "https" || it.scheme == "http") &&
                    it.username.isEmpty() && it.password.isEmpty()
            }?.toString()
            if (safe == null) link.removeAttr("href") else link.attr("href", safe)
        }
        val clean = Jsoup.clean(parsed.body().html(), BASE_URL, safelist)
        // External images/media, forms, SVG, iframes, srcdoc, inline handlers/styles and scripts
        // are deliberately absent: Reader makes no subresource requests and permits no code.
        // Parsing normalizes source links; cleanup permits only safe absolute links.
        return article.copy(contentHtml = clean)
    }
}
