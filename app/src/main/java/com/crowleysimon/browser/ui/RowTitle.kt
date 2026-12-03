package com.crowleysimon.browser.ui

import com.crowleysimon.browser.web.UrlRules

/**
 * A title that is blank or merely echoes the URL would render as the same
 * text as the row's URL line, so such rows show the host instead. Real
 * titles, and URLs without a parseable host, are left as they are.
 */
fun rowTitle(title: String, url: String): String {
    return if (title.isBlank() || title == url) UrlRules.hostOf(url) ?: url else title
}
