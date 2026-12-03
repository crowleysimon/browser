package com.crowleysimon.browser.testing

/**
 * The URL the test blocklist updater fetches from.
 *
 * `TestBlockingModule` points the REAL `BlocklistUpdater` — real OkHttp client,
 * real `BlocklistRules.parse`, real atomic file write — at this instead of the
 * production list, so a flow test can drive the Settings "Update blocklist" row
 * against a `MockWebServer` without a network call. Unset, it points at a closed
 * port so an accidental update fails fast rather than reaching the internet.
 */
object BlocklistEndpoint {
    @Volatile
    var url: String = "http://127.0.0.1:1/blocklist.txt"
}
