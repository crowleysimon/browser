package com.crowleysimon.browser.reader

/**
 * Pure generator of the reader-mode document: a minimal, script-free HTML
 * page with inline CSS, escaped metadata, and responsive images.
 */
object ReaderTemplate {
    private const val DARK_BG = "#0e1114"
    private const val DARK_FG = "#e6e4e1"
    private const val LIGHT_BG = "#fbfaf8"
    private const val LIGHT_FG = "#20242a"

    fun render(article: Article, dark: Boolean): String {
        val bg = if (dark) DARK_BG else LIGHT_BG
        val fg = if (dark) DARK_FG else LIGHT_FG
        val link = if (dark) "#7fb4ff" else "#1b5fbf"
        val muted = if (dark) "#9aa3ab" else "#5a6470"
        return buildString {
            append("<!DOCTYPE html><html><head><meta charset=\"utf-8\">")
            append("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">")
            append("<title>").append(escape(article.title)).append("</title>")
            append("<style>")
            append("html{background:").append(bg).append(";}")
            append("body{background:").append(bg).append(";color:").append(fg).append(";")
            append("font-family:serif;font-size:15px;line-height:1.55;")
            append("margin:0;padding:12px;}")
            append("h1{font-size:19px;line-height:1.3;margin:8px 0 4px;}")
            append(".byline{color:").append(muted).append(";font-size:12px;margin-bottom:12px;}")
            append("p{margin:0 0 10px;}")
            append("img,video,figure{max-width:100%;height:auto;}")
            append("pre{white-space:pre-wrap;overflow-wrap:anywhere;}")
            append("a{color:").append(link).append(";}")
            append("table{max-width:100%;overflow-x:auto;display:block;}")
            append("</style></head><body>")
            append("<h1>").append(escape(article.title)).append("</h1>")
            if (article.byline != null) {
                append("<div class=\"byline\">").append(escape(article.byline)).append("</div>")
            }
            append(article.contentHtml)
            append("</body></html>")
        }
    }

    /** Minimal HTML escaping for metadata text. */
    fun escape(text: String): String = text
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
}
