package com.crowleysimon.browser

import android.content.Context
import android.view.KeyEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.browser.block.BlocklistLoader
import com.crowleysimon.browser.block.BlocklistRules
import com.crowleysimon.browser.block.BlocklistState
import com.crowleysimon.browser.net.HttpDefaults
import com.crowleysimon.browser.settings.SettingsStore
import com.crowleysimon.browser.testing.BlocklistEndpoint
import com.crowleysimon.browser.testing.FlowTestBase
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The one network path in the app, driven end to end: Settings' "Update
 * blocklist" row through the real `BlocklistUpdater` — the real OkHttp client
 * from `HttpDefaults`, the real `BlocklistRules.parse`, the real atomic file
 * write and the real `BlocklistLoader` refresh — against a `MockWebServer`.
 *
 * Only the list URL and the minimum host count are redirected (see
 * `TestBlockingModule`); the request still carries the app's User-Agent, which
 * is asserted from the server's side.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class BlocklistFlowTest : FlowTestBase() {

    @Inject
    lateinit var settings: SettingsStore

    @Inject
    lateinit var blocklistState: BlocklistState

    private lateinit var server: MockWebServer

    @Before
    fun startServer() {
        server = MockWebServer()
        server.start()
        BlocklistEndpoint.url = server.url("/ads.txt").toString()
    }

    @After
    fun stopServer() {
        BlocklistEndpoint.url = "http://127.0.0.1:1/blocklist.txt"
        server.shutdown()
        // The updater now writes the production location; Robolectric shares
        // the app data directory across classes in a run, so the downloaded
        // list must not leak into `BrowserApplicationStartupTest` or into
        // `BlocklistLoaderTest`.
        blocklistFile().delete()
        File(blocklistFile().parentFile, BlocklistLoader.FILE_NAME + ".part").delete()
    }

    /**
     * A body in the hosts-file format the production list ships in, large
     * enough to clear the test module's 3-host minimum: the parser must take
     * the LAST field of each line, so the hosts land in the set.
     */
    private val THREE_HOST_LIST: String = buildString {
        appendLine("# a comment the parser must skip")
        appendLine("0.0.0.0 127.0.0.1 localhost")
        appendLine("0.0.0.0 ads.example")
        appendLine("0.0.0.0 track.example")
        appendLine("0.0.0.0 pixel.example")
    }

    /** A one-host body, which must still be refused as too small. */
    private val ONE_HOST_LIST: String = buildString {
        appendLine("0.0.0.0 only.example")
    }

    /** Home → More → Settings, then Down to the Update blocklist row. */
    private fun openUpdateRow() {
        key(KeyEvent.KEYCODE_STAR)
        // Destination-unique: "1 Bookmarks" is rendered only by the More menu,
        // never by Home (Home's `*` hint is the other "More", so the old wait
        // was already satisfied before `*` was dispatched).
        awaitText("1 ${str(R.string.more_open_bookmarks)}")
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        awaitText(str(R.string.settings_title))
        // Rows: 0 engine, 1 text zoom, 2 page zoom, 3 blocking, 4 update blocklist.
        repeat(4) { key(KeyEvent.KEYCODE_DPAD_DOWN) }
        composeRule.onNodeWithText("5 ${str(R.string.settings_update_blocklist)}")
            .assertIsDisplayed()
    }

    @Test
    fun aSuccessfulUpdateStampsTheRealStoreAndWritesTheFile() {
        server.enqueue(MockResponse().setBody(THREE_HOST_LIST))
        openUpdateRow()
        assertNull(runBlocking { settings.blocklistUpdatedAt.first() })

        key(KeyEvent.KEYCODE_DPAD_CENTER)

        // The row's detail line changes from "Never updated" to a date.
        composeRule.waitUntil(
            5_000,
        ) {
            composeRule.onAllNodesWithText("Updated ", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(str(R.string.settings_blocklist_never))
            .assertDoesNotExist()
        // And the store behind the screen is stamped, which is the assertion
        // that matters: it proves the ViewModel's write path ran, not just a
        // recomposition.
        assertTrue(runBlocking { settings.blocklistUpdatedAt.first() }!! > 0L)
    }

    @Test
    fun theUpdateRequestCarriesTheAppUserAgent() {
        server.enqueue(MockResponse().setBody(THREE_HOST_LIST))
        openUpdateRow()

        key(KeyEvent.KEYCODE_DPAD_CENTER)
        composeRule.waitUntil(
            5_000,
        ) {
            composeRule.onAllNodesWithText("Updated ", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }

        assertEquals(1, server.requestCount)
        val recorded = server.takeRequest()
        assertEquals(
            "the blocklist fetch must identify the app, as HttpDefaults promises",
            HttpDefaults.userAgent(composeRule.activity),
            recorded.getHeader("User-Agent"),
        )
        assertEquals("/ads.txt", recorded.path)
    }

    @Test
    fun anHtmlResponseIsRejectedAndLeavesTheStampAlone() {
        server.enqueue(
            MockResponse().setBody("<!DOCTYPE html><html><body>Not a list</body></html>"),
        )
        openUpdateRow()

        key(KeyEvent.KEYCODE_DPAD_CENTER)

        // The real updater refuses HTML (an ad-blocker list is not a page), so
        // the screen says so and the store is not stamped.
        composeRule.waitUntilExactlyOneExists(
            hasText(str(R.string.settings_blocklist_failed)),
            5_000,
        )
        assertNull(runBlocking { settings.blocklistUpdatedAt.first() })
        composeRule.onNodeWithText(str(R.string.settings_blocklist_never))
            .assertIsDisplayed()
    }

    @Test
    fun aTooSmallListIsRejected() {
        // The real rule is 3,000 hosts in production; the test module lowers it
        // to 3, so a one-host body is still "too small" and must be refused.
        server.enqueue(MockResponse().setBody(ONE_HOST_LIST))
        openUpdateRow()

        key(KeyEvent.KEYCODE_DPAD_CENTER)

        composeRule.waitUntilExactlyOneExists(
            hasText(str(R.string.settings_blocklist_failed)),
            5_000,
        )
        assertNull(runBlocking { settings.blocklistUpdatedAt.first() })
    }

    @Test
    fun aServerErrorIsReportedAsAFailure() {
        server.enqueue(MockResponse().setResponseCode(500))
        openUpdateRow()

        key(KeyEvent.KEYCODE_DPAD_CENTER)

        composeRule.waitUntilExactlyOneExists(
            hasText(str(R.string.settings_blocklist_failed)),
            5_000,
        )
        assertNull(runBlocking { settings.blocklistUpdatedAt.first() })
    }

    @Test
    fun aHostsFileStyleBodyIsAcceptedByTheRealParser() {
        server.enqueue(MockResponse().setBody(THREE_HOST_LIST))
        openUpdateRow()

        key(KeyEvent.KEYCODE_DPAD_CENTER)

        composeRule.waitUntil(
            5_000,
        ) {
            composeRule.onAllNodesWithText("Updated ", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        // And the file really landed, which is what the loader will read next.
        val written = blocklistFile()
        assertTrue("the updater must write $written", written.exists())
        val hosts = BlocklistRules.parse(written.readText())
        assertTrue("ads.example" in hosts)
        assertTrue("track.example" in hosts)
    }

    @Test
    fun aSuccessfulUpdateRefreshesTheInMemorySetFromTheDownloadedFile() {
        server.enqueue(MockResponse().setBody(THREE_HOST_LIST))
        openUpdateRow()
        // This test application never ran BrowserApplication's startup load,
        // so a populated set can only come from the update path.
        assertTrue("a fresh graph starts with no hosts", blocklistState.hosts.isEmpty())

        key(KeyEvent.KEYCODE_DPAD_CENTER)

        // The updater renamed the file into the path the real loader reads and
        // called load(); the shared set the WebView client consults must now be
        // the downloaded list, not the bundled one.
        composeRule.waitUntil(5_000) { "ads.example" in blocklistState.hosts }
        assertTrue("track.example" in blocklistState.hosts)
        assertTrue("pixel.example" in blocklistState.hosts)
        assertFalse(
            "the downloaded list must replace the bundled one, not merge with it",
            "doubleclick.net" in blocklistState.hosts,
        )
    }

    /** The production path the real `BlocklistLoader` reads. */
    private fun blocklistFile(): File =
        ApplicationProvider.getApplicationContext<Context>()
            .filesDir
            .resolve(BlocklistLoader.FILE_NAME)
}
