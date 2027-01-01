package com.crowleysimon.browser.web

import java.net.URI

/**
 * Pure URL policy: detection, normalisation and the HTTPS-only gate. No
 * Android dependencies — exhaustively unit testable.
 */
object UrlRules {
    private val bareDomain = Regex("""^([a-zA-Z0-9-]+\.)+[a-zA-Z]{2,}(:\d+)?(/.*)?$""")
    private val ipv4Host = Regex(
        """^(?:(?:25[0-5]|2[0-4]\d|1\d{2}|[1-9]?\d)\.){3}(?:25[0-5]|2[0-4]\d|1\d{2}|[1-9]?\d)(?::\d+)?(?:/.*)?$""",
    )
    private val localhost = Regex("""^localhost(:\d+)?(/.*)?$""", RegexOption.IGNORE_CASE)
    private val explicitScheme = Regex("""^[a-zA-Z][a-zA-Z0-9+.-]*://""")
    private val externalFeedSchemes = setOf("feed", "itpc", "pcast", "podcast", "podcasts")

    /** True when a typed HTTP(S) URL has no authority before any path, query or fragment. */
    fun isWebUrlWithEmptyAuthority(url: String): Boolean {
        val trimmed = url.trim()
        val remainder = when {
            trimmed.startsWith("http://", ignoreCase = true) -> trimmed.substring(7)
            trimmed.startsWith("https://", ignoreCase = true) -> trimmed.substring(8)
            else -> return false
        }
        return remainder.isEmpty() || remainder[0] in charArrayOf('/', '?', '#')
    }

    /** True when the typed text should be treated as a URL, not a search query. */
    fun isLikelyUrl(input: String): Boolean {
        val text = input.trim()
        if (text.isEmpty()) return false
        if (text.contains(' ') || text.contains('\t')) return false
        if (explicitScheme.containsMatchIn(text)) return true
        if (ipv4Host.matches(text)) return true
        // Numeric versions like 1.5 are not domains.
        if (text.all { it.isDigit() || it == '.' }) return false
        return bareDomain.matches(text) || localhost.matches(text)
    }

    /**
     * Prepares the typed text for a load: trims, lowercases scheme/host and
     * prefixes https:// to bare domains. Returns null for blank input.
     * Non-URL text is returned unchanged (it becomes a search query).
     */
    fun normalize(input: String): String? {
        val text = input.trim()
        if (text.isEmpty()) return null
        if (!isLikelyUrl(text)) return text
        return if (explicitScheme.containsMatchIn(text)) {
            lowercasedAuthority(text)
        } else {
            "https://" + lowercasedAuthority(text)
        }
    }

    /** Lowercases scheme and authority (host:port), leaving path/query alone. */
    private fun lowercasedAuthority(url: String): String {
        val schemeSeparator = url.indexOf("://")
        val rest = if (schemeSeparator == -1) url else url.substring(schemeSeparator + 3)
        val authorityEnd = rest.indexOfAny(charArrayOf('/', '?', '#'))
            .takeIf { it != -1 } ?: rest.length
        val authority = rest.substring(0, authorityEnd).lowercase()
        val tail = rest.substring(authorityEnd)
        return if (schemeSeparator == -1) {
            authority + tail
        } else {
            url.substring(0, schemeSeparator).lowercase() + "://" + authority + tail
        }
    }

    /** The host of a well-formed URL, or null. */
    fun hostOf(url: String): String? {
        return try {
            URI(url).host?.lowercase()
        } catch (_: Exception) {
            null
        }
    }

    /** True when loading this URL must be refused by the HTTPS-only policy. */
    fun requiresHttpsRefusal(url: String): Boolean {
        return url.substringBefore("://", missingDelimiterValue = "").lowercase() != "https"
    }

    /**
     * True when [url] uses an external RSS or podcast subscription scheme
     * (`feed:`, `itpc:`, `pcast:`, `podcast:`, `podcasts:`) that should be
     * handed off via `ACTION_VIEW` rather than refused by the HTTPS-only gate.
     */
    fun isExternalFeedScheme(url: String): Boolean {
        val trimmed = url.trim()
        val colon = trimmed.indexOf(':')
        if (colon <= 0 || colon >= trimmed.lastIndex) return false
        val scheme = trimmed.substring(0, colon).lowercase()
        return scheme in externalFeedSchemes
    }
}
