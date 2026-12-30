package com.crowleysimon.browser.data

data class LicenseEntry(
    val groupPrefix: String,
    val name: String,
    val licence: String,
)

/** The licence coverage list; a drift test keeps it honest against the catalog. */
object Licenses {
    val entries = listOf(
        LicenseEntry(
            groupPrefix = "androidx",
            name = "AndroidX libraries (core, activity, lifecycle, compose, room, datastore, hilt, test)",
            licence = "Apache-2.0",
        ),
        LicenseEntry(
            groupPrefix = "com.google.dagger",
            name = "Dagger/Hilt",
            licence = "Apache-2.0",
        ),
        LicenseEntry(
            groupPrefix = "com.squareup.okhttp3",
            name = "OkHttp",
            licence = "Apache-2.0",
        ),
        LicenseEntry(
            groupPrefix = "io.sentry",
            name = "Sentry Android SDK",
            licence = "MIT",
        ),
        LicenseEntry(
            groupPrefix = "org.jetbrains.kotlinx",
            name = "Kotlin coroutines",
            licence = "Apache-2.0",
        ),
        LicenseEntry(
            groupPrefix = "org.jsoup",
            name = "Jsoup HTML parser and safelist sanitizer",
            licence = "MIT",
        ),
        LicenseEntry(
            groupPrefix = "org.robolectric",
            name = "Robolectric (test only)",
            licence = "MIT",
        ),
        LicenseEntry(
            groupPrefix = "junit",
            name = "JUnit 4 (test only)",
            licence = "EPL-1.0",
        ),
        LicenseEntry(
            groupPrefix = "mozilla.readability",
            name = "Readability.js (bundled asset)",
            licence = "Apache-2.0",
        ),
        LicenseEntry(
            groupPrefix = "pgl.yoyo",
            name = "Peter Lowe's Ad and tracking server list (bundled asset)",
            licence = "MIT",
        ),
        LicenseEntry(
            groupPrefix = "org.rsms.inter",
            name = "Inter typeface (bundled in family-ui)",
            licence = "SIL OFL 1.1",
        ),
    )
}
