package com.crowleysimon.browser.reader

import org.json.JSONObject
import org.json.JSONTokener

/**
 * Bridges the injected Readability.js result into [Article] values and
 * unwraps `evaluateJavascript`'s quoted-string results. `org.json` only.
 */
object ReaderEngine {
    const val EXTRACT_ASSET = "reader_extract.js"
    const val READABILITY_ASSET = "readability/Readability.js"
    const val MIN_TEXT_LENGTH = 200

    /** Parses the extraction JSON; returns null for null/garbage/empty. */
    fun parseArticleJson(json: String): Article? {
        if (json.isBlank()) return null
        val value = try {
            JSONTokener(json.trim()).nextValue()
        } catch (_: Exception) {
            return null
        }
        if (value == JSONObject.NULL || value !is JSONObject) return null
        val obj: JSONObject = value
        val title = obj.optString("title", "")
        val content = obj.optString("content", "")
        val textContent = obj.optString("textContent", "")
        if (title.isBlank() && content.isBlank() && textContent.isBlank()) return null
        return Article(
            title = title,
            byline = optStringOrNull(obj, "byline"),
            siteName = optStringOrNull(obj, "siteName"),
            contentHtml = content,
            textContent = textContent,
        )
    }

    /**
     * Optional metadata string, or null when absent: a missing key, a JSON null,
     * a blank value, or the literal "null" all mean absent. Android's org.json
     * renders a present-but-null value as the string "null" rather than the
     * fallback, so both shapes must be treated as absent.
     */
    private fun optStringOrNull(obj: JSONObject, key: String): String? {
        if (obj.isNull(key)) return null
        val value = obj.optString(key, "")
        return if (value.isBlank() || value.equals("null", ignoreCase = true)) null else value
    }

    private val paragraphRegex =
        Regex("<p(?:\\s[^>]*)?>(.*?)</p>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))

    private val tagRegex = Regex("<[^>]*>")

    /**
     * Usable = real title, a body of at least [MIN_TEXT_LENGTH] chars, and at
     * least one paragraph with non-whitespace text. The paragraph check rejects
     * navigation/list pages (such as Google's trending searches) that have a
     * title and plenty of link text but no article body.
     */
    fun isArticleUsable(article: Article): Boolean {
        return article.title.isNotBlank() &&
            article.textContent.length >= MIN_TEXT_LENGTH &&
            hasArticleParagraph(article.contentHtml)
    }

    private fun hasArticleParagraph(contentHtml: String): Boolean {
        return paragraphRegex.findAll(contentHtml).any { match ->
            tagRegex.replace(match.groupValues[1], "").isNotBlank()
        }
    }

    /**
     * The single evaluateJavascript payload for reader extraction: defines
     * Readability (bundled library) then runs the extraction snippet. The
     * snippet alone would throw a ReferenceError — both must be evaluated.
     */
    fun buildEvaluateJs(readabilityJs: String, extractJs: String): String {
        return readabilityJs + "\n;\n" + extractJs
    }

    /**
     * `evaluateJavascript` delivers string results JSON-quoted; unwrap one
     * layer. Already-bare strings pass through.
     */
    fun unwrapEvaluateResult(raw: String): String {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("\"") || !trimmed.endsWith("\"") || trimmed.length < 2) return trimmed
        return try {
            val value = JSONTokener(trimmed).nextValue()
            when (value) {
                is String -> value
                JSONObject.NULL -> "null"
                else -> trimmed
            }
        } catch (_: Exception) {
            trimmed
        }
    }
}
