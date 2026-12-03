package com.crowleysimon.browser.reader

data class Article(
    val title: String,
    val byline: String?,
    val siteName: String?,
    val contentHtml: String,
    val textContent: String,
)
