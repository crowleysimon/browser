package com.crowleysimon.browser.ui.screens.browse

import android.os.Looper
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.crowleysimon.browser.FailingSettingsDataStore
import com.crowleysimon.browser.R
import com.crowleysimon.browser.block.BlocklistState
import com.crowleysimon.browser.settings.SettingsStore
import com.crowleysimon.browser.testing.assertHintBarPinned
import com.crowleysimon.browser.testing.liveWebView
import com.crowleysimon.browser.testing.str
import com.crowleysimon.browser.ui.LocalAppController
import com.crowleysimon.browser.ui.nav.AppController
import com.crowleysimon.browser.ui.nav.HardwareKey
import com.crowleysimon.browser.ui.nav.Navigator
import com.crowleysimon.browser.ui.nav.Screen
import java.io.File
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * BrowseScreen had no test that rendered it. The WebView is a Robolectric
 * shadow, so the parts worth pinning here are the ones the user reads around
 * it: the status strip (title/URL, saved/blocked messages), the error pane
 * with its retry affordance, and the four-key hint bar.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class BrowseScreenRenderTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val testDispatcher = UnconfinedTestDispatcher()
    private val scope = CoroutineScope(testDispatcher + SupervisorJob())
    private lateinit var settings: SettingsStore
    private var tempFile: File? = null

    private val history = RecordingHistorySource()
    private val bookmarks = RecordingBookmarkSource()
    private val navigator = Navigator()
    private val blocklistState = BlocklistState()
    private lateinit var controller: AppController

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        val file = File.createTempFile("settings-browse-render-", ".preferences_pb")
        file.delete()
        tempFile = file
        val dataStore: DataStore<Preferences> = PreferenceDataStoreFactory.create(
            scope = scope,
            produceFile = { file },
        )
        settings = SettingsStore(dataStore)
        controller = AppController(navigator)
    }

    @After
    fun tearDown() {
        tempFile?.delete()
        scope.cancel()
        Dispatchers.resetMain()
    }

    private fun vm() = BrowseViewModel(history, bookmarks, settings, blocklistState)

    private fun show(url: String = "https://example.org", vm: BrowseViewModel = vm()) {
        compose.setContent {
            CompositionLocalProvider(LocalAppController provides controller) {
                BrowseScreen(initialUrl = url, navigator = navigator, viewModel = vm)
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun browseScreen_fallsBackToTheUrlUntilThePageReportsATitle() {
        navigator.push(Screen.Browse("https://example.org"))
        show()

        // The strip is the only text on this screen besides the hints: until
        // the page has a title the URL is what tells the user where they are.
        compose.onNodeWithText("https://example.org").assertIsDisplayed()
        // Browse's bar is three rows deep, so the last row is what has to be
        // at the bottom.
        compose.assertHintBarPinned("Address")
    }

    @Test
    fun pageZoomApplier_tracksAppliedPercentAndSkipsNoOpAt100() {
        val factors = mutableListOf<Float>()
        val applier = PageZoomApplier { factors += it }

        applier.apply(100)
        assertTrue("opening at the default zoom must not call zoomBy", factors.isEmpty())

        applier.apply(105)
        assertEquals(1, factors.size)
        assertEquals(1.05f, factors[0], 0.0001f)

        applier.apply(105)
        assertEquals("an unchanged target must not call zoomBy again", 1, factors.size)

        applier.apply(110)
        assertEquals(2, factors.size)
        assertEquals(110f / 105f, factors[1], 0.0001f)
    }

    @Test
    fun pageZoomApplier_appliesStoredNonDefaultZoomToAFreshWebView() {
        val factors = mutableListOf<Float>()
        val applier = PageZoomApplier { factors += it }

        applier.apply(150)

        assertEquals(listOf(1.5f), factors)
    }

    @Test
    fun pageZoomApplier_reapplyAfterPageLoadUsesTheAbsoluteTarget() {
        val factors = mutableListOf<Float>()
        val applier = PageZoomApplier { factors += it }
        applier.apply(150)
        factors.clear()

        // A new page starts back at 100% native zoom, so reapplying 155% must
        // use 1.55, not the stale 155/150 ratio.
        applier.reapply(155)

        assertEquals(listOf(1.55f), factors)
    }

    @Test
    fun browseScreen_rendersThePageHintsIncludingAddressInsteadOfZoom() {
        navigator.push(Screen.Browse("https://example.org"))
        show()

        // Read/Night/Save/Address/Links/Reload — dropping one would strand a
        // feature the user can only otherwise reach by remembering the key.
        // Address replaced text zoom because a new URL is the page's primary
        // action; zoom also has a Settings row.
        listOf(
            R.string.hint_read,
            R.string.hint_night,
            R.string.hint_save,
            R.string.hint_links,
            R.string.hint_reload,
        ).forEach { id -> compose.onNodeWithText(str(id)).assertIsDisplayed() }
        compose.onNodeWithText("Address").assertIsDisplayed()
        compose.onAllNodesWithText(str(R.string.hint_zoom)).assertCountEquals(0)
    }

    @Test
    fun browseScreen_readerState_namesStarWebAndDropsReload() {
        navigator.push(Screen.Browse("https://example.org"))
        val vm = vm()
        show(vm = vm)
        vm.onArticleExtracted(
            """{"title":"Article","content":"<p>article</p>","textContent":"""" +
                "x".repeat(200) + """"}""",
        )
        compose.waitForIdle()
        assertEquals(BrowseMode.READER, vm.state.value.mode)

        // `*` exits the generated Reader document instead of extracting it
        // again, so the bar must name that destination rather than repeating
        // "Read". Literal so the assertion still compiles when the production
        // change that adds the string is reverted.
        compose.onNode(
            hasTestTag("hint-*") and hasText("Web"),
        ).assertIsDisplayed()
        compose.onNode(
            hasTestTag("hint-*") and hasText(str(R.string.hint_read)),
        ).assertDoesNotExist()

        // reload() only fetches a WEB page; in Reader mode 8 returns
        // immediately, so the bar must not advertise a key that does nothing.
        compose.onAllNodesWithText(str(R.string.hint_reload)).assertCountEquals(0)

        // Tapping the named exit returns to the live page.
        compose.onNode(hasTestTag("hint-*") and hasText("Web")).performClick()
        compose.waitForIdle()
        assertEquals(BrowseMode.WEB, vm.state.value.mode)
    }

    @Test
    fun browseScreen_hintBarAdvertisesAddressAndOkStillOpensIt() {
        navigator.push(Screen.Browse("https://example.org"))
        show()

        // Address is the visible route to a new URL for a keypad user who does
        // not guess OK or Call. Literal so the assertion still compiles when
        // the production change that adds the hint string is reverted.
        compose.onNodeWithText("Address").assertIsDisplayed()

        // OK on the page still opens Address.
        compose.runOnUiThread {
            controller.dpadHandler?.invoke(KeyEvent.KEYCODE_DPAD_CENTER, true)
        }
        compose.waitForIdle()

        assertEquals(Screen.Address, navigator.top)
    }

    @Test
    fun browseScreen_pageTitleReplacesTheUrlInTheStatusStrip() {
        navigator.push(Screen.Browse("https://example.org"))
        val vm = vm()
        show(vm = vm)

        vm.onTitle("Example Domain")
        compose.waitForIdle()

        compose.onNodeWithText("Example Domain").assertIsDisplayed()
        compose.onAllNodesWithText("https://example.org").assertCountEquals(0)
    }

    @Test
    fun browseScreen_visibleStatusStrip_doesNotCoverTheTopOfThePage() {
        navigator.push(Screen.Browse("https://example.org"))
        show()

        // The strip used to float over the WebView's top edge, so the page's
        // first row was permanently clipped behind it. The page must start at
        // or below the strip's bottom while the strip is showing.
        val page = compose.onNodeWithTag("browse-page").fetchSemanticsNode()
        val strip = compose.onNodeWithTag("browse-status-strip").fetchSemanticsNode()
        val stripBottom = strip.positionInRoot.y + strip.size.height
        assertTrue(
            "page top ${page.positionInRoot.y} must not sit under the visible strip " +
                "(bottom $stripBottom)",
            page.positionInRoot.y >= stripBottom,
        )
    }

    @Test
    fun browseScreen_headerHidesOnScrollDownAndReturnsOnScrollUp() {
        navigator.push(Screen.Browse("https://example.org"))
        val vm = vm()
        show(vm = vm)
        vm.onTitle("Example Domain")
        compose.waitForIdle()
        compose.onNodeWithText("Example Domain").assertIsDisplayed()

        compose.runOnUiThread {
            controller.dpadHandler?.invoke(KeyEvent.KEYCODE_DPAD_DOWN, true)
        }
        compose.waitForIdle()
        compose.onNodeWithText("Example Domain").assertDoesNotExist()

        compose.runOnUiThread {
            controller.dpadHandler?.invoke(KeyEvent.KEYCODE_DPAD_UP, true)
        }
        compose.waitForIdle()
        compose.onNodeWithText("Example Domain").assertIsDisplayed()
    }

    @Test
    fun browseScreen_touchScroll_keepsThePageSizeStableUntilTheGestureSettles() {
        navigator.push(Screen.Browse("https://example.org"))
        val vm = vm()
        show(vm = vm)
        vm.onTitle("Example Domain")
        compose.waitForIdle()
        compose.onNodeWithText("Example Domain").assertIsDisplayed()

        val webView = compose.activity.liveWebView()
        val pageHeightBefore = compose.onNodeWithTag("browse-page").fetchSemanticsNode().size.height

        // A finger drag: the scroll callback fires while the touch is still down.
        // Moving the header here would resize the WebView under the gesture and
        // cancel the drag, which is what makes touch scrolling feel resisted.
        compose.runOnUiThread {
            webView.dispatchTouchEvent(
                MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, 100f, 100f, 0),
            )
            webView.scrollTo(0, 200)
        }
        compose.waitForIdle()

        compose.onNodeWithText("Example Domain").assertIsDisplayed()
        assertEquals(
            "the page must keep its size while the finger is still down",
            pageHeightBefore,
            compose.onNodeWithTag("browse-page").fetchSemanticsNode().size.height,
        )

        compose.runOnUiThread {
            webView.dispatchTouchEvent(
                MotionEvent.obtain(0, 10, MotionEvent.ACTION_UP, 100f, 100f, 0),
            )
        }
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(250))
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()

        compose.onNodeWithText("Example Domain").assertDoesNotExist()
    }

    @Test
    fun browseScreen_savingWhileTheHeaderIsHiddenBringsItBack() {
        navigator.push(Screen.Browse("https://example.org"))
        val vm = vm()
        show(vm = vm)
        vm.onTitle("Example Domain")
        compose.waitForIdle()

        compose.runOnUiThread {
            controller.dpadHandler?.invoke(KeyEvent.KEYCODE_DPAD_DOWN, true)
        }
        compose.waitForIdle()
        compose.onNodeWithText("Example Domain").assertDoesNotExist()

        compose.onNodeWithText(str(R.string.hint_save)).performClick()
        compose.waitForIdle()

        compose.onNodeWithText(str(R.string.browse_saved)).assertIsDisplayed()
        compose.onNodeWithText("Example Domain").assertIsDisplayed()
    }

    @Test
    fun browseScreen_failedZoomAndNightWritesAreVisibleAndRecoverable() {
        val faults = FailingSettingsDataStore()
        faults.failReads = true
        settings = SettingsStore(faults)
        navigator.push(Screen.Browse("https://example.org"))
        val vm = vm()
        show(vm = vm)

        compose.runOnUiThread { controller.dpadHandler?.invoke(KeyEvent.KEYCODE_1, true) }
        compose.onNodeWithText(str(R.string.hint_night)).performClick()
        compose.waitForIdle()

        assertEquals(90, vm.state.value.zoom)
        assertEquals(95, vm.state.value.pageZoom)
        assertTrue(vm.state.value.night)
        compose.onNodeWithText(str(R.string.browse_save_failed)).assertIsDisplayed()

        faults.failReads = false
        faults.failWrites = false
        compose.runOnUiThread { controller.dpadHandler?.invoke(KeyEvent.KEYCODE_3, true) }
        compose.onNodeWithText(str(R.string.browse_save_failed)).assertDoesNotExist()
        compose.waitForIdle()
        assertEquals(100, vm.state.value.zoom)
        assertEquals(100, vm.state.value.pageZoom)
    }

    @Test
    fun browseScreen_pageTitleKeepsTheResolvedHostVisible() {
        navigator.push(Screen.Browse("https://en.wikipedia.org/wiki/IT_Chicken_Road_2"))
        val vm = vm()
        show(url = "https://en.wikipedia.org/wiki/IT_Chicken_Road_2", vm = vm)

        vm.onTitle("IT Chicken Road 2")
        // A typo redirect: the title is unchanged, but the page is now elsewhere.
        vm.onPageFinished("https://prefcasino.com/...")
        compose.waitForIdle()

        compose.onNodeWithText("IT Chicken Road 2").assertIsDisplayed()
        compose.onNodeWithText("prefcasino.com").assertIsDisplayed()
        compose.onAllNodesWithText("en.wikipedia.org").assertCountEquals(0)
    }

    @Test
    fun browseScreen_savingABookmark_showsTheSavedMessage() {
        navigator.push(Screen.Browse("https://example.org"))
        val vm = vm()
        show(vm = vm)

        compose.onNodeWithText(str(R.string.hint_save)).performClick()
        compose.waitForIdle()

        compose.onNodeWithText(str(R.string.browse_saved)).assertIsDisplayed()
        assertEquals(listOf("https://example.org" to "https://example.org"), bookmarks.saved)
    }

    @Test
    fun browseScreen_blockedRequestsAreCountedForTheUser() {
        navigator.push(Screen.Browse("https://example.org"))
        val vm = vm()
        show(vm = vm)

        repeat(3) { vm.onBlockedRequest() }
        compose.waitForIdle()

        // The count tells the user their blocklist is actually doing
        // something; it must render the plural form with the number in it.
        compose.onNodeWithText("3 blocked", substring = true).assertIsDisplayed()
    }

    @Test
    fun browseScreen_httpRefusal_stripShowsTheRefusedUrlInsteadOfThePreviousPage() {
        navigator.push(Screen.Browse("https://one.example/"))
        val vm = vm()
        show(url = "https://one.example/", vm = vm)

        // The page the refusal arrives from: its title, host, blocked count
        // and saved message are all on the strip before the refusal.
        vm.onTitle("Previous page")
        repeat(2) { vm.onBlockedRequest() }
        compose.onNodeWithText(str(R.string.hint_save)).performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Previous page").assertIsDisplayed()
        compose.onNodeWithText("one.example").assertIsDisplayed()
        compose.onNodeWithText("2 blocked", substring = true).assertIsDisplayed()
        compose.onNodeWithText(str(R.string.browse_saved)).assertIsDisplayed()

        // An http navigation from that page is refused (the
        // shouldOverrideUrlLoading path): no start() reset runs, so the
        // previous page's identity must not linger above the error pane.
        vm.onHttpRefused("http://insecure.example/")
        compose.waitForIdle()

        compose.onNodeWithText(str(R.string.browse_error_https)).assertIsDisplayed()
        compose.onNodeWithText("http://insecure.example/").assertIsDisplayed()
        compose.onAllNodesWithText("Previous page").assertCountEquals(0)
        compose.onAllNodesWithText("one.example", substring = true).assertCountEquals(0)
        compose.onAllNodesWithText("blocked", substring = true).assertCountEquals(0)
        compose.onAllNodesWithText(str(R.string.browse_saved)).assertCountEquals(0)
    }

    @Test
    fun browseScreen_loadError_stripShowsTheFailingUrlInsteadOfThePreviousPage() {
        navigator.push(Screen.Browse("https://one.example/"))
        val vm = vm()
        show(url = "https://one.example/", vm = vm)

        vm.onTitle("Previous page")
        compose.waitForIdle()
        compose.onNodeWithText("Previous page").assertIsDisplayed()

        // An in-page navigation fails: the failing page's onPageFinished may
        // never arrive, so the error callback itself must name the destination.
        vm.onLoadError("https://failing.example/", "net down")
        compose.waitForIdle()

        compose.onNodeWithText("https://failing.example/").assertIsDisplayed()
        compose.onAllNodesWithText("Previous page").assertCountEquals(0)
        compose.onAllNodesWithText("one.example", substring = true).assertCountEquals(0)
    }

    @Test
    fun browseScreen_sslError_stripShowsTheFailingUrlInsteadOfThePreviousPage() {
        navigator.push(Screen.Browse("https://one.example/"))
        val vm = vm()
        show(url = "https://one.example/", vm = vm)

        vm.onTitle("Previous page")
        compose.waitForIdle()
        compose.onNodeWithText("Previous page").assertIsDisplayed()

        // The certificate is rejected while the previous page was current; the
        // strip must name the page that failed, not the one it replaced.
        vm.onSslError("https://expired.example/")
        compose.waitForIdle()

        compose.onNodeWithText("https://expired.example/").assertIsDisplayed()
        compose.onAllNodesWithText("Previous page").assertCountEquals(0)
        compose.onAllNodesWithText("one.example", substring = true).assertCountEquals(0)
    }

    @Test
    fun browseScreen_httpsRefusal_showsTheHttpsOnlyMessageInsteadOfThePage() {
        navigator.push(Screen.Browse("http://insecure.example"))
        val vm = vm()
        show(url = "http://insecure.example", vm = vm)

        vm.onHttpRefused("http://insecure.example")
        compose.waitForIdle()

        compose.onNodeWithText(str(R.string.browse_error_https)).assertIsDisplayed()
        // Retrying this URL can never succeed, so the pane names the way out:
        // editing the address. Literal so the assertion still compiles when the
        // production change that adds the resource is reverted.
        compose.onNodeWithText("Press OK to edit the address, Back to leave")
            .assertIsDisplayed()
    }

    @Test
    fun browseScreen_loadError_showsTheFailureTitleAndTheReason() {
        navigator.push(Screen.Browse("https://example.org"))
        val vm = vm()
        show(vm = vm)

        vm.onLoadError("https://example.org", "net down")
        compose.waitForIdle()

        // The pane stacks the title and the reason into one Text.
        compose.onNodeWithText(str(R.string.browse_error_title), substring = true)
            .assertIsDisplayed()
        compose.onNodeWithText("net down", substring = true).assertIsDisplayed()
    }

    @Test
    fun browseScreen_errorPane_keepsTheHintBarPinned() {
        navigator.push(Screen.Browse("https://example.org"))
        val vm = vm()
        show(vm = vm)

        vm.onLoadError("https://example.org", "net down")
        compose.waitForIdle()

        // The error pane is the screen's shortest state: without a weighted
        // child the pane takes the whole column and pushes the bar off the
        // bottom edge instead of letting it pin there. OK is the only hint the
        // pane's retry bar names, so it is the bar's last (and only) row.
        compose.onNode(
            hasTestTag("hint-OK") and hasText(str(R.string.browse_error_retry_action)),
        ).assertIsDisplayed()
        compose.assertHintBarPinned("OK")
    }

    @Test
    fun browseScreen_errorState_barMatchesThePaneAndPageKeysStayOffTheHiddenPage() {
        navigator.push(Screen.Browse("https://example.org"))
        val vm = vm()
        show(vm = vm)
        val webView = compose.activity.liveWebView()

        // HTTPS refusal: the pane's only action is editing the refused
        // address, so the bar must name that instead of the hidden page's
        // Read/Night/Save/Address/Links/More/Reload/Tabs.
        vm.onHttpRefused("http://insecure.example")
        compose.waitForIdle()

        compose.onNode(
            hasTestTag("hint-OK") and hasText(str(R.string.browse_error_edit_action)),
        ).assertIsDisplayed()
        assertNoPageHints()

        // 2, 8 and * belong to the page that the pane replaced. They must not
        // bookmark or reload the previous page, or run Readability on it.
        val javascriptBefore = shadowOf(webView).lastEvaluatedJavascript
        pressDpad(KeyEvent.KEYCODE_2)
        pressDpad(KeyEvent.KEYCODE_8)
        compose.runOnUiThread { controller.handleKey(HardwareKey.Star) }
        compose.waitForIdle()

        assertEquals(
            "2 must not bookmark the hidden page",
            emptyList<Pair<String, String>>(),
            bookmarks.saved,
        )
        assertEquals(
            "8 must not reload the hidden page",
            0,
            vm.state.value.reloadToken,
        )
        assertEquals(
            "* must not run Readability on the hidden page",
            javascriptBefore,
            shadowOf(webView).lastEvaluatedJavascript,
        )

        // A generic load failure retries on OK, matching the pane's wording.
        vm.retry()
        vm.onLoadError("https://example.org", "net down")
        compose.waitForIdle()

        compose.onNode(
            hasTestTag("hint-OK") and hasText(str(R.string.browse_error_retry_action)),
        ).assertIsDisplayed()
        assertNoPageHints()
    }

    @Test
    fun browseScreen_fiveOnTheErrorPane_doesNotEnterLinkModeAndOKStillRetries() {
        navigator.push(Screen.Browse("https://example.org"))
        val vm = vm()
        show(vm = vm)
        vm.onLoadError("https://example.org", "net down")
        compose.waitForIdle()

        pressDpad(KeyEvent.KEYCODE_5)

        // The pane replaces the page, so 5 must not turn on link mode behind
        // it: that state would consume OK as "open a link" while the bar still
        // advertises Retry.
        assertFalse(
            "5 must not enter link mode while the error pane is showing",
            vm.state.value.linkMode,
        )
        compose.onAllNodesWithText(str(R.string.hint_open)).assertCountEquals(0)
        compose.onAllNodesWithText("1-9").assertCountEquals(0)
        compose.onNode(
            hasTestTag("hint-OK") and hasText(str(R.string.browse_error_retry_action)),
        ).assertIsDisplayed()

        // OK must still perform the bar's visible action: retry, not open a
        // link that the hidden page never reported.
        pressDpad(KeyEvent.KEYCODE_DPAD_CENTER)
        assertNull("OK on the error pane must retry", vm.state.value.error)
    }

    private fun pressDpad(keyCode: Int) {
        compose.runOnUiThread { controller.dpadHandler?.invoke(keyCode, true) }
        compose.waitForIdle()
    }

    private fun assertNoPageHints() {
        listOf(
            R.string.hint_read,
            R.string.hint_night,
            R.string.hint_save,
            R.string.hint_address,
            R.string.hint_links,
            R.string.hint_more,
            R.string.hint_reload,
            R.string.hint_tabs,
        ).forEach { id ->
            compose.onAllNodesWithText(str(id)).assertCountEquals(0)
        }
    }

    @Test
    fun browseScreen_loadError_offersATappableRetry() {
        navigator.push(Screen.Browse("https://example.org"))
        val vm = vm()
        show(vm = vm)
        vm.onLoadError("https://example.org", "net down")
        compose.waitForIdle()

        // The bar now repeats the pane's label, so target the pane's button.
        compose.onNode(
            hasText("Retry") and hasAnyAncestor(hasTestTag("browse-page")),
        ).performClick()
        compose.waitForIdle()

        compose.onAllNodesWithText(str(R.string.browse_error_title), substring = true)
            .assertCountEquals(0)
        assertEquals(Screen.Browse("https://example.org"), navigator.top)
    }

    @Test
    fun browseScreen_pressingEight_reloadsTheCurrentPage() {
        navigator.push(Screen.Browse("https://example.org"))
        val vm = vm()
        show(vm = vm)
        assertEquals(0, vm.state.value.reloadToken)

        // 8 is the bar's Reload key; before it existed a healthy page had no
        // reload path at all.
        compose.runOnUiThread {
            controller.dpadHandler?.invoke(KeyEvent.KEYCODE_8, true)
        }
        compose.waitForIdle()

        assertEquals(1, vm.state.value.reloadToken)
        // Literal so the assertion still compiles when the production change
        // that adds the hint string is reverted.
        compose.onNodeWithText("Reload").assertIsDisplayed()
        compose.onNodeWithText("Reload").performClick()
        compose.waitForIdle()
        assertEquals(2, vm.state.value.reloadToken)
    }

    @Test
    fun browseScreen_httpsRefusal_offersATappableEditAddress() {
        val url = "http://insecure.example"
        navigator.push(Screen.Browse(url))
        val vm = vm()
        show(url = url, vm = vm)
        vm.onHttpRefused(url)
        compose.waitForIdle()

        // The bar now repeats the pane's label, so target the pane's button.
        compose.onNode(
            hasText("Edit address") and hasAnyAncestor(hasTestTag("browse-page")),
        ).performClick()
        compose.waitForIdle()

        assertEquals(Screen.Address, navigator.top)
        assertEquals(url, navigator.consumeAddressPrefill())
    }
}
