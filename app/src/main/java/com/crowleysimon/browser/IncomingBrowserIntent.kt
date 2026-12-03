package com.crowleysimon.browser

import android.content.Intent
import java.net.URI
import java.util.Locale

/** Parsed incoming `ACTION_VIEW` request for Browser. */
data class IncomingViewRequest(
    val url: String,
    val readerMode: Boolean = false,
)

/**
 * Pure parser for incoming cross-app `ACTION_VIEW` intents targeting Browser.
 * Only `http` and `https` URLs with a non-blank host are accepted; all other
 * actions, schemes, and malformed URIs return null.
 */
object IncomingBrowserIntent {
    const val EXTRA_READER_MODE = "com.crowleysimon.browser.EXTRA_READER_MODE"

    fun parse(intent: Intent?): IncomingViewRequest? {
        if (intent == null) return null
        return parse(
            action = intent.action,
            dataString = intent.dataString,
            readerMode = intent.getBooleanExtra(EXTRA_READER_MODE, false),
        )
    }

    fun parse(
        action: String?,
        dataString: String?,
        readerMode: Boolean = false,
    ): IncomingViewRequest? {
        if (action != Intent.ACTION_VIEW) return null
        val raw = dataString?.trim().orEmpty()
        if (raw.isEmpty()) return null

        val uri = runCatching { URI(raw) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return null
        if (scheme != "http" && scheme != "https") return null
        if (uri.host.isNullOrBlank()) return null

        return IncomingViewRequest(
            url = normalizeSchemeAndAuthority(raw),
            readerMode = readerMode,
        )
    }

    private fun normalizeSchemeAndAuthority(url: String): String {
        val schemeSep = url.indexOf("://")
        if (schemeSep <= 0) return url
        val scheme = url.substring(0, schemeSep).lowercase(Locale.ROOT)
        val rest = url.substring(schemeSep + 3)
        val authorityEnd = rest.indexOfAny(charArrayOf('/', '?', '#'))
            .takeIf { it != -1 } ?: rest.length
        val authority = rest.substring(0, authorityEnd).lowercase(Locale.ROOT)
        val tail = rest.substring(authorityEnd)
        return "$scheme://$authority$tail"
    }
}
