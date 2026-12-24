package com.crowleysimon.browser

import android.view.KeyEvent
import android.webkit.WebView
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextRange
import com.crowleysimon.browser.block.BlocklistLoader
import com.crowleysimon.browser.data.HistoryEntity
import com.crowleysimon.browser.data.stableIdFor
import com.crowleysimon.browser.settings.SettingsStore
import com.crowleysimon.browser.testing.FlowTestBase
import com.crowleysimon.browser.testing.TestRequest
import com.crowleysimon.browser.testing.assertConsumed
import com.crowleysimon.browser.testing.liveWebView
import com.crowleysimon.browser.ui.nav.Screen
import com.crowleysimon.browser.ui.screens.browse.BrowseViewModel
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import javax.inject.Inject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * The Browse screen over the real `MainActivity` and the real Hilt graph — the
 * half of the app that actually browses, which the routing suites only ever
 * arrived at and then asserted the stack rather than the page.
 *
 * Two things make this the deepest tier-4 suite in the app:
 *
 *  - The assertions land on the real `WebView` the screen put on screen: the
 *    settings it configured and the `webViewClient`/`webChromeClient` it
 *    installed. Page events are pushed through those installed clients, so what
 *    is under test is the wiring from WebView to `BrowseViewModel` to Room, not
 *    a hand-built ViewModel.
 *  - The outcomes are user-visible: the "Saved" strip, the blocked-request
 *    count, the error pane, the bookmark that lands in the real table.
 *
 * Nothing here can pass with the screen rendering nothing: every test drives a
 * key, a hint-bar tap or a page event, then requires a specific piece of screen
 * text or a specific row in the real database.
 *
 * Known harness limit: reader mode is unreachable here. `BrowseScreen` asks the
 * WebView to run Readability through `evaluateJavascript`, and Robolectric's
 * `ShadowWebView` never invokes the `ValueCallback`, so the extraction never
 * arrives. The rules on the far side of that callback (entering/exiting reader
 * mode, and reader loads not re-recording history) are covered at tier 3 in
 * `BrowseViewModelTest`; the extraction itself in `ReaderEngineTest`.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class BrowseFlowTest : FlowTestBase() {

    @Inject
    lateinit var settings: SettingsStore

    @Inject
    lateinit var blocklistLoader: BlocklistLoader

    @Inject
    lateinit var blocklistState: com.crowleysimon.browser.block.BlocklistState

    private val page = "https://one.example/"

    /** Home → Recents list → row 1, the production route onto a page. */
    private fun openPage(url: String = page, title: String = "Alpha"): WebView {
        history(url, title, 1_000L)
        awaitText(str(R.string.app_name))
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        assertTop(Screen.Browse(url))
        val webView = composeRule.activity.liveWebView()
        // The status strip falls back to the url until a page title arrives,
        // which is itself the assertion that the screen is really on the page
        // the user opened rather than a blank one.
        composeRule.onNodeWithText(url).assertIsDisplayed()
        return webView
    }

    /**
     * Runs a page event on the UI thread, which is where the WebView would
     * deliver it and where the ViewModel's coroutines are dispatched from.
     */
    @Test
    fun `the digit shortcuts on a page reach the screen`() {
        // The hint bar advertises 1/2/3 on a page and the empty-bookmarks hint
        // says "Press OK on a page, then 2 to save one". MainActivity's
        // dispatchKeyEvent only routed the D-pad keys and Enter to the screen's
        // dpad handler, where BrowseScreen implements them, so the focused
        // WebView swallowed all three instead.
        openPage()

        key(KeyEvent.KEYCODE_2)

        // saveBookmark writes through a coroutine, so wait on the visible
        // consequence and then on the store, rather than reading it eagerly.
        awaitText(str(R.string.browse_saved))
        composeRule.waitUntil(5_000) { bookmarkUrls().isNotEmpty() }
        assertEquals(
            "pressing 2 on a page must save it, as the hint bar promises",
            listOf(page),
            bookmarkUrls(),
        )
        // And the zoom pair, which shares the same routing. Both writes go
        // through a coroutine into the real store, hence the poll.
        key(KeyEvent.KEYCODE_3)
        awaitPersisted(::storeZoom, 110)
        awaitPersisted(::storePageZoom, 105)
        key(KeyEvent.KEYCODE_1)
        awaitPersisted(::storeZoom, 100)
        awaitPersisted(::storePageZoom, 100)
    }

    @Test
    fun aHeldDigitOnThePageRunsItsActionOnce() {
        openPage()

        // The digits are actions (zoom out / save / zoom in), so a held one
        // must act once: three auto-repeats on top of the initial press would
        // otherwise save four times and step the zoom four times.
        held(KeyEvent.KEYCODE_2, repeats = 3)
        awaitText(str(R.string.browse_saved))
        composeRule.waitUntil(5_000) { bookmarkUrls().isNotEmpty() }
        assertEquals("a held 2 must save the page once", listOf(page), bookmarkUrls())

        held(KeyEvent.KEYCODE_3, repeats = 3)
        awaitPersisted(::storeZoom, 110)
        awaitPersisted(::storePageZoom, 105)
        held(KeyEvent.KEYCODE_1, repeats = 3)
        awaitPersisted(::storeZoom, 100)
        awaitPersisted(::storePageZoom, 100)
    }

    @Test
    fun `a saved status does not follow the user to another page`() {
        // clearStatus() had no callers at all, so a stale "Saved to bookmarks"
        // survived navigation: save on one page, open another, and the strip
        // still claimed a save that never happened there.
        //
        // The second page is opened from Home rather than typed into the address
        // bar, because the saved bookmark is itself a suggestion and a focused
        // suggestion is what ENTER opens -- that behaviour is AddressFlowTest's
        // business, and using it here would test the wrong thing.
        openPage()
        key(KeyEvent.KEYCODE_2)
        awaitText(str(R.string.browse_saved))

        // Seeded after openPage, and older, so the newest-first ordering that
        // openPage's own row positions depend on is unchanged.
        history("https://two.example/", "Beta", 500L)
        key(KeyEvent.KEYCODE_BACK)
        awaitText(str(R.string.app_name))
        // The seeded row arrives through Home's flow asynchronously. Wait for
        // it: a one-row list wraps the three Downs below back onto the first
        // page, which is a race this test hit in the full-suite gate.
        awaitText("2 Beta")
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        assertTop(Screen.Browse("https://two.example/"))

        awaitGone(str(R.string.browse_saved))
    }

    private fun pageEvent(block: (WebView) -> Unit) {
        val webView = composeRule.activity.liveWebView()
        composeRule.runOnUiThread { block(webView) }
        composeRule.waitForIdle()
    }

    private fun storeZoom() = runBlocking { settings.textZoomPercent.first() }
    private fun storePageZoom() = runBlocking { settings.pageZoomPercent.first() }
    private fun storeNight() = runBlocking { settings.nightMode.first() }
    private fun storeBlocking() = runBlocking { settings.blocklistEnabled.first() }

    private fun bookmarkUrls() =
        runBlocking { database.bookmarkDao().observeAll().first().map { it.url } }

    private fun historyRows() = runBlocking { database.historyDao().all().first() }

    private fun countOf(text: String) =
        composeRule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().size

    /**
     * Waits for an async settings write to land, polling from the TEST thread
     * and pumping the main looper between reads.
     *
     * It must not be a `composeRule.waitUntil { store... }`: that runs the
     * condition on the UI thread, and each store read is a `runBlocking` on a
     * DataStore flow — blocking the very main-thread coroutine (`viewModelScope`)
     * that has to perform the write. This mirrors `SettingsFlowTest`, which
     * synchronises on the on-screen row and then reads the store from the test
     * thread. `adjustZoom`/`saveBookmark` update the ViewModel state synchronously
     * and persist asynchronously, hence the poll.
     */
    private fun <T> awaitPersisted(read: () -> T, expected: T) {
        repeat(100) {
            composeRule.waitForIdle()
            if (read() == expected) return
            Thread.sleep(20)
        }
        assertEquals("the write never reached the real store", expected, read())
    }

    /**
     * Waits for the live WebView to adopt the zoom the ViewModel holds.
     *
     * The ViewModel reads zoom back through the settings collector, so a write
     * still in flight can publish an older value after a key has already moved
     * the in-memory zoom. A burst of presses that does not wait for the page to
     * catch up can therefore lose increments on a loaded suite run and stop
     * short of the clamp — a timing artefact, not a clamp failure.
     */
    private fun awaitAppliedZoom(expected: Int) {
        repeat(100) {
            composeRule.waitForIdle()
            if (composeRule.activity.liveWebView().settings.textZoom == expected) return
            Thread.sleep(20)
        }
        assertEquals(
            "the page never adopted zoom $expected",
            expected,
            composeRule.activity.liveWebView().settings.textZoom,
        )
    }

    /**
     * The startup step `BrowserApplication` performs, run by hand: the test
     * application is `HiltTestApplication`, not the app's own, so nothing has
     * parsed the bundled list yet and no host would be blocked.
     */
    private fun loadBundledBlocklist() {
        check(blocklistLoader.load().isNotEmpty()) { "the bundled blocklist must parse" }
    }

    // ------------------------------------------------------------- arrival

    @Test
    fun openingARowLoadsThatUrlIntoAConfiguredWebView() {
        val webView = openPage()

        assertEquals(page, shadowOf(webView).lastLoadedUrl)
        // The configuration the app promises, read back off the live view: a
        // browser here has JavaScript on and file access off.
        assertTrue(webView.settings.javaScriptEnabled)
        assertFalse(
            "file access must stay off on the app's own WebView",
            webView.settings.allowFileAccess,
        )
        // This read `allowContentAccess` while its comment claimed third-party
        // cookies, so the two disagreed and neither setting was named by the
        // assertion that guarded it. Content access is its own promise:
        assertFalse(
            "content access must stay off on the app's own WebView",
            webView.settings.allowContentAccess,
        )
        // `WebViewFactory` also rejects third-party cookies
        // (`setAcceptThirdPartyCookies(webView, false)`), but Robolectric's
        // CookieManager stubs both the setter and the getter (the getter is
        // hard-coded `false`), so an assertion here would pass whatever the app
        // did. That setting is device-checklist-only; see docs/device-checklist.md.
    }

    // ------------------------------------------------------ opening the bar

    @Test
    fun theStatusStripShowsTheTitleThePageReports() {
        val webView = openPage()
        // Before any title arrives the strip falls back to the url.
        composeRule.onNodeWithText(page).assertIsDisplayed()

        pageEvent { it.webChromeClient?.onReceivedTitle(it, "Example Domain") }

        // The title replaces the url, which is what the user reads to know where
        // they are.
        composeRule.onNodeWithText("Example Domain").assertIsDisplayed()
        composeRule.onNodeWithText(page).assertDoesNotExist()
    }

    @Test
    fun aProgressBarIsShownWhileThePageLoadsAndGoneWhenItFinishes() {
        val webView = openPage()
        assertEquals("no progress bar before anything reports any", 0, progressBars())

        pageEvent { it.webChromeClient?.onProgressChanged(it, 40) }
        assertEquals("a bar must appear while the page is loading", 1, progressBars())

        pageEvent { it.webViewClient.onPageFinished(it, page) }
        assertEquals("the bar must be gone once the page has loaded", 0, progressBars())
    }

    private fun progressBars() = composeRule
        .onAllNodes(hasProgressBarRangeInfo(ProgressBarRangeInfo(0.4f, 0f..1f)))
        .fetchSemanticsNodes().size

    @Test
    fun okOnThePageOpensTheAddressBar() {
        openPage()

        key(KeyEvent.KEYCODE_DPAD_CENTER)

        assertTop(Screen.Address)
        assertEquals("OK must push exactly one Address screen", 3, stackSize())
    }

    @Test
    fun enterOnThePageOpensTheAddressBar() {
        openPage()

        assertConsumed(keyConsumed(KeyEvent.KEYCODE_ENTER), "Enter on Browse")

        assertTop(Screen.Address)
        assertEquals("Enter must push exactly one Address screen", 3, stackSize())
    }

    @Test
    fun callOnThePageOpensTheAddressBarToo() {
        openPage()

        // On Browse, CALL is claimed by the screen's own key override rather
        // than MainActivity's global rule; both must land in the same place.
        key(KeyEvent.KEYCODE_CALL)

        assertTop(Screen.Address)
        assertEquals(3, stackSize())
    }

    @Test
    fun callOnThePagePrefillsTheAddressBarWithTheCurrentUrl() {
        openPage()

        key(KeyEvent.KEYCODE_CALL)
        composeRule.waitUntilExactlyOneExists(
            hasSetTextAction() and hasText(page),
            5_000,
        )

        assertTop(Screen.Address)
        val field = composeRule.onNode(hasSetTextAction())
        field.assertTextEquals(page)
        assertEquals(
            "the prefilled URL must be selected so typing replaces it",
            TextRange(0, page.length),
            field.fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange],
        )

        // OK with no typing uses the prefilled URL, which reloads the page
        // rather than leaving the bar open or opening a different destination.
        key(KeyEvent.KEYCODE_DPAD_CENTER)

        assertTop(Screen.Browse(page))
        // Pushing Address disposes the Browse composition, so returning
        // recreates it: give the new WebView a moment to attach and load.
        val deadline = System.currentTimeMillis() + 5_000
        while (System.currentTimeMillis() < deadline) {
            composeRule.waitForIdle()
            val current = runCatching { composeRule.activity.liveWebView() }.getOrNull()
            if (current != null && shadowOf(current).lastLoadedUrl == page) break
            Thread.sleep(20)
        }
        assertEquals(
            "OK without typing must reload the prefilled URL",
            page,
            shadowOf(composeRule.activity.liveWebView()).lastLoadedUrl,
        )
    }

    @Test
    fun aHeldOkOnThePageOpensTheAddressBarOnce() {
        openPage()

        held(KeyEvent.KEYCODE_DPAD_CENTER, repeats = 3)

        assertEquals("a held OK must open the address bar once", 3, stackSize())
    }

    @Test
    fun returningFromPageActionsKeepsThePageTheTabNavigatedTo() {
        // The tab was opened at `page`, then the page itself followed a link to
        // `navigated`. The Browse screen's argument still says `page`: leaving
        // for Page actions and coming Back must not treat that stale argument
        // as a new destination and reload the tab at the old page.
        val navigated = "https://two.example/"
        openPage()
        pageEvent {
            it.loadUrl(navigated)
            it.webViewClient.onPageFinished(it, navigated)
        }
        composeRule.onNodeWithText(navigated).assertIsDisplayed()

        key(KeyEvent.KEYCODE_7)
        assertTop(Screen.PageMore)
        key(KeyEvent.KEYCODE_BACK)

        // The navigator entry keeps its original URL, but the session is still
        // on the page the WebView navigated to.
        assertTop(Screen.Browse(page))
        assertEquals(
            "returning to Browse must keep the tab's current page, not reload the stale one",
            navigated,
            shadowOf(composeRule.activity.liveWebView()).lastLoadedUrl,
        )
    }

    // ------------------------------------------------------ saving a bookmark

    @Test
    fun theSaveHintStoresThePageInTheRealTable() {
        val webView = openPage()
        pageEvent { it.webChromeClient?.onReceivedTitle(it, "Alpha page") }

        // The Browse hint bar's "2 Save" is the reachable route to this action.
        composeRule.onNodeWithText(str(R.string.hint_save)).performClick()

        // The strip confirms it, and it is only rendered for a non-null status.
        awaitText(str(R.string.browse_saved))
        assertEquals(listOf(page), bookmarkUrls())
        assertEquals(
            "Alpha page",
            runBlocking { database.bookmarkDao().findByUrl(page) }!!.title,
        )
    }

    @Test
    fun theSavedBookmarkIsVisibleOnTheBookmarksScreen() {
        openPage()
        composeRule.onNodeWithText(str(R.string.hint_save)).performClick()
        awaitText(str(R.string.browse_saved))

        key(KeyEvent.KEYCODE_BACK)
        awaitText(str(R.string.app_name))
        key(KeyEvent.KEYCODE_STAR)
        // Destination-unique: "1 Bookmarks" is rendered only by the More menu,
        // never by Home (Home's `*` hint is the other "More", so the old wait
        // was already satisfied before `*` was dispatched).
        awaitText("1 ${str(R.string.more_open_bookmarks)}")
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        awaitText(str(R.string.bookmarks_title))

        // The end-to-end proof: saved from a page, listed in the app. No page
        // title ever arrived, so the stored title is the url and the row shows
        // the host fallback (`rowTitle`) instead of echoing the url line.
        composeRule.onNodeWithText("1 one.example").assertIsDisplayed()
    }

    @Test
    fun savingTheSamePageTwiceKeepsOneBookmark() {
        openPage()

        composeRule.onNodeWithText(str(R.string.hint_save)).performClick()
        awaitText(str(R.string.browse_saved))
        composeRule.onNodeWithText(str(R.string.hint_save)).performClick()
        composeRule.waitForIdle()

        // `BookmarkRepository.save` updates in place, so a second save must not
        // duplicate the row.
        assertEquals(1, runBlocking { database.bookmarkDao().observeAll().first().size })
    }

    // ------------------------------------------------------------------ zoom

    @Test
    fun theZoomKeysStepTheZoomThroughTheStoreAndOntoTheRealWebView() {
        val webView = openPage()
        assertEquals(100, storeZoom())
        assertEquals(100, storePageZoom())

        key(KeyEvent.KEYCODE_3)

        // The page's "3" key steps zoom up; the store is half the claim and
        // the live view is the other half.
        awaitPersisted(::storeZoom, 110)
        awaitPersisted(::storePageZoom, 105)
        assertEquals(
            "the page must actually be re-zoomed, not just the setting",
            110,
            webView.settings.textZoom,
        )
    }

    @Test
    fun theZoomStopsAtTheMaximumInsteadOfRunningAway() {
        openPage()

        // 100 + 10 * 20 overshoots 200 three times over. Each press waits for
        // the store and the live view to catch up before the next: the
        // ViewModel adopts the stored zoom through its collector, so without
        // that handshake a write still in flight can publish an older value
        // between presses and the burst stops short of the clamp under load.
        repeat(21) { step ->
            key(KeyEvent.KEYCODE_3)
            val expected = (100 + 10 * (step + 1))
                .coerceAtMost(BrowseViewModel.MAX_ZOOM)
            val expectedPage = (100 + 5 * (step + 1))
                .coerceAtMost(BrowseViewModel.MAX_ZOOM)
            awaitPersisted(::storeZoom, expected)
            awaitPersisted(::storePageZoom, expectedPage)
            awaitAppliedZoom(expected)
        }

        // The store clamps too, so the store alone cannot prove the ViewModel
        // clamped -- the live view is driven straight from the in-memory zoom,
        // so it can.
        val applied = composeRule.activity.liveWebView().settings.textZoom
        assertEquals(
            "zoom must clamp at the app's maximum, not go above it",
            BrowseViewModel.MAX_ZOOM,
            applied,
        )
        assertEquals(BrowseViewModel.MAX_ZOOM, storePageZoom())
        assertTrue(
            "the page must never be rendered past the maximum, store or not",
            applied <= BrowseViewModel.MAX_ZOOM,
        )
    }

    @Test
    fun aStoredZoomIsAppliedToTheTextZoomWhenItOpens() {
        runBlocking {
            settings.setTextZoomPercent(150)
            settings.setPageZoomPercent(150)
        }
        openPage()

        // `BrowseScreen` re-applies the stored zoom on composition, so a page
        // opened at a user's chosen zoom is not shown at 100%. Robolectric's
        // ShadowWebView does not expose native page zoom, so page-zoom
        // application is pinned by the PageZoomApplier tests in
        // BrowseScreenRenderTest instead of a vacuous store read here.
        assertEquals(150, composeRule.activity.liveWebView().settings.textZoom)
    }

    // ------------------------------------------------------------ night mode

    @Test
    fun hashTogglesNightModeAndTheStoreKeepsIt() {
        openPage()
        assertFalse(storeNight())

        key(KeyEvent.KEYCODE_POUND)

        awaitPersisted(::storeNight, true)
        assertTrue("the page's own # override must persist the toggle", storeNight())
    }

    @Test
    fun aHeldHashTogglesNightModeOnce() {
        openPage()

        // Four toggles of a two-state flag finish where they started, so `true`
        // is only reachable if the repeats were absorbed. The four writes are
        // queued, so the final settled value is what decides.
        held(KeyEvent.KEYCODE_POUND, repeats = 3)

        awaitPersisted(::storeNight, true)
    }

    // --------------------------------------------------------------- history

    @Test
    fun aFinishedPageIsRecordedInTheRealHistory() {
        openPage()

        // Drive the real chrome/view clients the screen installed, which is how
        // a real load reaches the ViewModel.
        pageEvent { it.webViewClient.onPageFinished(it, "https://fresh.example/") }

        assertEquals(2, runBlocking { database.historyDao().count() })
        assertTrue(
            "the visited url must be in the real table",
            historyRows().any { it.url == "https://fresh.example/" },
        )
    }

    @Test
    fun aVisitedPageShowsUpOnHomeWhenTheUserGoesBack() {
        openPage()
        pageEvent {
            // The WebView is on the fresh page when it reports the title, so
            // the finish scopes that title to this same url.
            it.loadUrl("https://fresh.example/")
            it.webChromeClient?.onReceivedTitle(it, "Fresh page")
            it.webViewClient.onPageFinished(it, "https://fresh.example/")
        }

        key(KeyEvent.KEYCODE_BACK)
        awaitText(str(R.string.app_name))

        // Newest first, and the label is the title the page reported. The row
        // lands through Home's async flow, so wait for it before asserting.
        awaitText("1 Fresh page")
        composeRule.onNodeWithText("1 Fresh page").assertIsDisplayed()
        composeRule.onNodeWithText("https://fresh.example/").assertIsDisplayed()
    }

    @Test
    fun revisitingAPageUpdatesItRatherThanAddingASecondRow() {
        openPage()
        pageEvent { it.webViewClient.onPageFinished(it, page) }

        // The seeded row is upserted by its stable id, so one visit means one row.
        val rows = historyRows()
        assertEquals(1, rows.size)
        assertEquals("Alpha", rows[0].title)
    }

    @Test
    fun aRealPageFinishPrunesTheHistoryBackToTheDurableCap() {
        openPage()
        // Seed past the cap through the real DAO: 5,000 rows newer than the
        // page's own visit, so the prune has something to remove.
        runBlocking {
            repeat(5_000) { index ->
                database.historyDao().upsert(
                    HistoryEntity(
                        stableIdFor("https://bulk$index.example/"),
                        "https://bulk$index.example/",
                        "Bulk $index",
                        10_000L + index,
                    ),
                )
            }
        }
        assertEquals(5_001, runBlocking { database.historyDao().count() })

        // One real page finish: `BrowseViewModel.onPageFinished` records the
        // visit through the real repository, which prunes back to the cap.
        pageEvent { it.webViewClient.onPageFinished(it, "https://fresh.example/") }

        var rows = emptyList<HistoryEntity>()
        repeat(300) {
            composeRule.waitForIdle()
            rows = runBlocking { database.historyDao().all().first() }
            if (rows.size == 5_000 && rows.any { it.url == "https://fresh.example/" }) return
            Thread.sleep(20)
        }
        assertEquals("the real recordVisit must prune back to the cap", 5_000, rows.size)
        assertTrue(rows.any { it.url == "https://fresh.example/" })
        assertFalse(
            "the oldest visit must be the one the prune removed",
            rows.any { it.url == page },
        )
    }

    // ---------------------------------------------------------------- error

    @Test
    fun aLoadErrorShowsTheErrorPaneInPlaceOfThePage() {
        openPage()

        pageEvent { it.webViewClient.onReceivedError(it, TestRequest(page), null) }

        // `substring` because the pane appends the reason under the title.
        composeRule.onNodeWithText(str(R.string.browse_error_title), substring = true)
            .assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.browse_error_retry_hint)).assertIsDisplayed()
    }

    @Test
    fun okOnTheErrorPaneRetriesInsteadOfOpeningTheAddressBar() {
        openPage()
        pageEvent { it.webViewClient.onReceivedError(it, TestRequest(page), null) }
        awaitText(str(R.string.browse_error_retry_hint), 5_000)

        key(KeyEvent.KEYCODE_DPAD_CENTER)

        // Retry, not navigate: the error clears and no Address screen is pushed,
        // which is the branch the dpad handler takes while an error is showing.
        awaitGone(str(R.string.browse_error_retry_hint))
        assertTop(Screen.Browse(page))
        assertEquals(2, stackSize())
    }

    @Test
    fun enterOnTheErrorPaneRetriesInsteadOfOpeningTheAddressBar() {
        openPage()
        pageEvent { it.webViewClient.onReceivedError(it, TestRequest(page), null) }
        awaitText(str(R.string.browse_error_retry_hint), 5_000)

        assertConsumed(keyConsumed(KeyEvent.KEYCODE_ENTER), "Enter on error pane")

        awaitGone(str(R.string.browse_error_retry_hint))
        assertTop(Screen.Browse(page))
        assertEquals(2, stackSize())
    }

    @Test
    fun theRetryButtonOnTheErrorPaneRetriesInPlace() {
        openPage()
        pageEvent { it.webViewClient.onReceivedError(it, TestRequest(page), null) }
        awaitText(str(R.string.browse_error_retry_hint), 5_000)

        // The touch path lives on the pane. The bar now repeats the label, so
        // target the pane's button rather than whichever node matches first.
        composeRule.onNode(
            hasText("Retry") and hasAnyAncestor(hasTestTag("browse-page")),
        ).performClick()

        awaitGone(str(R.string.browse_error_retry_hint))
        assertTop(Screen.Browse(page))
    }

    @Test
    fun theEditAddressButtonOnTheRefusedPaneOpensAddressWithTheUrl() {
        val webView = openPage()
        val refused = "http://insecure.example/"
        pageEvent2(webView) {
            it.webViewClient.shouldOverrideUrlLoading(it, TestRequest(refused))
        }
        awaitText(str(R.string.browse_error_https))

        // The bar now repeats the label, so target the pane's button.
        composeRule.onNode(
            hasText("Edit address") and hasAnyAncestor(hasTestTag("browse-page")),
        ).performClick()

        assertTop(Screen.Address)
        composeRule.onNode(hasSetTextAction()).assertTextEquals(refused)
    }

    @Test
    fun anInsecureUrlIsRefusedWithTheHttpsMessage() {
        val webView = openPage()

        // The real client: an http navigation must be refused outright and the
        // refusal reported, not silently loaded.
        val refused = pageEvent2(webView) {
            it.webViewClient.shouldOverrideUrlLoading(
                it,
                TestRequest("http://insecure.example/"),
            )
        }

        assertTrue("an http navigation must not be allowed to load", refused)
        composeRule.onNodeWithText(str(R.string.browse_error_https)).assertIsDisplayed()
    }

    @Test
    fun okOnTheHttpsRefusalOpensTheAddressBarWithTheRefusedUrl() {
        val webView = openPage()

        pageEvent2(webView) {
            it.webViewClient.shouldOverrideUrlLoading(
                it,
                TestRequest("http://insecure.example/"),
            )
        }
        awaitText(str(R.string.browse_error_https))

        // The pane names the OK route; the bar deliberately has no OK hint.
        key(KeyEvent.KEYCODE_DPAD_CENTER)

        // OK opens the bar with the offending URL already in the field, ready
        // for the user to correct it rather than replaying the refusal.
        assertTop(Screen.Address)
        composeRule.onNode(hasSetTextAction())
            .assertTextEquals("http://insecure.example/")
    }

    @Test
    fun enterOnTheHttpsRefusalOpensTheAddressBarWithTheRefusedUrl() {
        val webView = openPage()

        pageEvent2(webView) {
            it.webViewClient.shouldOverrideUrlLoading(
                it,
                TestRequest("http://insecure.example/"),
            )
        }
        awaitText(str(R.string.browse_error_https))

        assertConsumed(keyConsumed(KeyEvent.KEYCODE_ENTER), "Enter on HTTPS refusal")

        assertTop(Screen.Address)
        composeRule.onNode(hasSetTextAction())
            .assertTextEquals("http://insecure.example/")
    }

    @Test
    fun anHttpsUrlIsNotRefused() {
        val webView = openPage()

        val refused = pageEvent2(webView) {
            it.webViewClient.shouldOverrideUrlLoading(
                it,
                TestRequest("https://secure.example/"),
            )
        }

        // The control for the test above: without it, a client that refused
        // everything would satisfy that assertion too.
        assertFalse("https must be allowed through", refused)
        composeRule.onNodeWithText(str(R.string.browse_error_https)).assertDoesNotExist()
        composeRule.onNodeWithText(
            str(R.string.browse_error_title),
            substring = true,
        ).assertDoesNotExist()
    }

    @Test
    fun aSubFrameErrorIsNotShownAsAPageFailure() {
        openPage()

        // Only main-frame failures reach the user as a dead page; an image or
        // an ad failing must not blank the screen.
        pageEvent {
            it.webViewClient.onReceivedError(
                it,
                TestRequest("https://img.example/a.png", mainFrame = false),
                null,
            )
        }

        composeRule.onNodeWithText(
            str(R.string.browse_error_title),
            substring = true,
        ).assertDoesNotExist()
    }

    // ------------------------------------------------------------- blocking

    /** `doubleclick.net` is in the bundled Peter Lowe list the app ships. */
    private val blockedHost = "https://ads.doubleclick.net/pixel"
    private val cleanHost = "https://one.example/asset.css"

    @Test
    fun aBlockedRequestIsSwallowedAndCountedForTheUser() {
        val webView = openPage()
        loadBundledBlocklist()
        assertTrue(storeBlocking())

        val response = pageEvent2(webView) {
            it.webViewClient.shouldInterceptRequest(
                it,
                TestRequest(blockedHost, mainFrame = false),
            )
        }

        // Swallowed: an empty response rather than a pass-through to the network.
        assertEquals("text/plain", response?.mimeType)
        composeRule.onNodeWithText("1 blocked", substring = true).assertIsDisplayed()
    }

    @Test
    fun aSubDomainOfAListedHostIsBlockedToo() {
        val webView = openPage()
        loadBundledBlocklist()

        val response = pageEvent2(webView) {
            it.webViewClient.shouldInterceptRequest(
                it,
                TestRequest("https://static.doubleclick.net/lib.js", mainFrame = false),
            )
        }

        assertEquals("text/plain", response?.mimeType)
    }

    @Test
    fun aRequestToACleanHostIsPassedThrough() {
        val webView = openPage()
        loadBundledBlocklist()

        val response = pageEvent2(webView) {
            it.webViewClient.shouldInterceptRequest(
                it,
                TestRequest(cleanHost, mainFrame = false),
            )
        }

        // The control: null means "not blocked, load it".
        assertNull("a clean host must not be swallowed", response)
        assertEquals("nothing blocked means nothing counted", 0, countOf("blocked"))
    }

    @Test
    fun turningBlockingOffInSettingsStopsThePageBlocking() {
        runBlocking { settings.setBlocklistEnabled(false) }
        val webView = openPage()
        loadBundledBlocklist()
        // The Browse ViewModel collects the setting into the shared state the
        // WebView client actually reads, so wait for the mirror to land rather
        // than racing the first request. `storeBlocking()` is already false
        // here (the write above completed), so waiting on it would be
        // decorative; the mirrored state starts true.
        composeRule.waitUntil(5_000) { !blocklistState.enabled }

        val response = pageEvent2(webView) {
            it.webViewClient.shouldInterceptRequest(
                it,
                TestRequest(blockedHost, mainFrame = false),
            )
        }

        // Same host, same list, switch off: the user's setting is the decider.
        assertNull("blocking is off, so the request must reach the network", response)
        assertEquals(0, countOf("blocked"))
    }

    @Test
    fun severalBlockedRequestsCountUp() {
        val webView = openPage()
        loadBundledBlocklist()

        repeat(3) {
            pageEvent2(webView) { view ->
                view.webViewClient.shouldInterceptRequest(
                    view,
                    TestRequest(blockedHost, mainFrame = false),
                )
            }
        }

        // A strip that only ever said "blocked" would not be a count.
        composeRule.onNodeWithText("3 blocked", substring = true).assertIsDisplayed()
    }

    @Test
    fun reopeningTheSameUrlWithBlockingOffClearsThePreviousBlockedCount() {
        val webView = openPage()
        loadBundledBlocklist()
        pageEvent2(webView) {
            it.webViewClient.shouldInterceptRequest(
                it,
                TestRequest(blockedHost, mainFrame = false),
            )
        }
        composeRule.onNodeWithText("1 blocked", substring = true).assertIsDisplayed()

        key(KeyEvent.KEYCODE_BACK)
        awaitText(str(R.string.app_name))
        runBlocking { settings.setBlocklistEnabled(false) }
        assertFalse("blocking must be off before the page is reopened", storeBlocking())

        // Tap the same Home row to reopen it without depending on focus memory.
        composeRule.onNodeWithText("1 Alpha").performClick()
        assertTop(Screen.Browse(page))
        composeRule.onNodeWithText(page).assertIsDisplayed()

        // A fresh load starts with no blocked requests; the previous page's
        // count must not make the now-off blocking setting look broken.
        assertEquals(0, countOf("blocked"))
    }

    @Test
    fun thePageItselfLoadsEvenWhenOtherRequestsAreBlocked() {
        val webView = openPage()
        loadBundledBlocklist()

        val mainFrame = pageEvent2(webView) {
            it.webViewClient.shouldInterceptRequest(it, TestRequest(page))
        }
        val tracker = pageEvent2(webView) {
            it.webViewClient.shouldInterceptRequest(
                it,
                TestRequest(blockedHost, mainFrame = false),
            )
        }

        // Blocking the main frame would break every site, so only sub-resources
        // are ever swallowed.
        assertNull("the page itself must load", mainFrame)
        assertEquals("text/plain", tracker?.mimeType)
    }

    /** Like [pageEvent] but returns the client's answer, read on the UI thread. */
    private fun <T> pageEvent2(webView: WebView, block: (WebView) -> T): T {
        var result: T? = null
        composeRule.runOnUiThread { result = block(webView) }
        composeRule.waitForIdle()
        @Suppress("UNCHECKED_CAST")
        return result as T
    }
}
