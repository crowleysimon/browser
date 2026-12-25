package com.crowleysimon.browser.ui.screens.browse

import android.content.Context
import android.webkit.SslErrorHandler
import android.webkit.WebView
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.crowleysimon.browser.data.BookmarkEntity
import com.crowleysimon.browser.data.BookmarkSource
import com.crowleysimon.browser.data.BrowserDatabase
import com.crowleysimon.browser.data.HistoryEntity
import com.crowleysimon.browser.data.HistoryRepository
import com.crowleysimon.browser.data.HistorySource
import com.crowleysimon.browser.block.BlocklistState
import com.crowleysimon.browser.reader.ReaderDocument
import com.crowleysimon.browser.ui.tabs.TabManager
import com.crowleysimon.browser.settings.SettingsStore
import com.crowleysimon.browser.testing.robots.LegacyScreenTestHarness
import com.crowleysimon.browser.web.BrowserWebChromeClient
import com.crowleysimon.browser.web.BrowserWebViewClient
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import com.crowleysimon.browser.FailingSettingsDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File
import java.time.Clock

class RecordingHistorySource : HistorySource {
    val visits = mutableListOf<Pair<String, String>>()
    override fun recents(limit: Int): Flow<List<HistoryEntity>> = MutableStateFlow(emptyList())
    var failWrite = false
    override fun all(): Flow<List<HistoryEntity>> = MutableStateFlow(emptyList())
    override fun candidates(query: String): Flow<List<HistoryEntity>> = MutableStateFlow(emptyList())
    override suspend fun recordVisit(url: String, title: String) { visits.add(url to title) }
    override suspend fun tryRecordVisit(url: String, title: String): com.crowleysimon.browser.data.PersistenceOutcome =
        if (failWrite) com.crowleysimon.browser.data.PersistenceOutcome.FAILED else super<HistorySource>.tryRecordVisit(url, title)
    override suspend fun clear() {}
}

class RecordingBookmarkSource : BookmarkSource {
    val saved = mutableListOf<Pair<String, String>>()
    override fun observeAll(): Flow<List<BookmarkEntity>> = MutableStateFlow(emptyList())
    override fun candidates(query: String): Flow<List<BookmarkEntity>> = MutableStateFlow(emptyList())
    override suspend fun save(url: String, title: String) { saved.add(url to title) }
    var failWrite = false
    override suspend fun trySave(url: String, title: String): com.crowleysimon.browser.data.PersistenceOutcome =
        if (failWrite) com.crowleysimon.browser.data.PersistenceOutcome.FAILED else super<BookmarkSource>.trySave(url, title)
    override suspend fun delete(entity: BookmarkEntity) {}
    override suspend fun findByUrl(url: String): BookmarkEntity? = null
}

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class BrowseViewModelTest {
    @get:Rule
    val compose = LegacyScreenTestHarness()

    private val testDispatcher = UnconfinedTestDispatcher()
    private val history = RecordingHistorySource()
    private val bookmarks = RecordingBookmarkSource()
    private val viewModels = mutableListOf<BrowseViewModel>()
    private lateinit var settings: SettingsStore
    private lateinit var settingsScope: CoroutineScope
    private var tempFile: File? = null

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        val file = File.createTempFile("settings-browse-", ".preferences_pb")
        file.delete()
        tempFile = file
        settingsScope = CoroutineScope(testDispatcher + SupervisorJob())
        val dataStore: DataStore<Preferences> = PreferenceDataStoreFactory.create(
            scope = settingsScope,
            produceFile = { file },
        )
        settings = SettingsStore(dataStore)
    }

    @After
    fun tearDown() {
        // These scopes resume on Dispatchers.Main, and DataStore resumes them
        // from its IO thread. Left running, a collection can read
        // `Dispatchers.Main` after this class reset it, racing the next
        // class's setMain/resetMain; kotlinx-coroutines-test then throws
        // "Dispatchers.Main is used concurrently with setting it" there.
        viewModels.forEach { it.viewModelScope.cancel() }
        settingsScope.cancel()
        tempFile?.delete()
        Dispatchers.resetMain()
    }

    /** Every ViewModel this test builds, so [tearDown] can stop its work. */
    private fun track(viewModel: BrowseViewModel): BrowseViewModel {
        viewModels += viewModel
        return viewModel
    }

    private fun vm(): BrowseViewModel =
        track(BrowseViewModel(history, bookmarks, settings, BlocklistState()))

    /**
     * Reports a page title through the real chrome client, the way the
     * WebView does: the title and the url of the page that reported it
     * travel together.
     */
    private fun reportTitle(viewModel: BrowseViewModel, url: String, title: String) {
        val webView = WebView(ApplicationProvider.getApplicationContext())
        webView.loadUrl(url)
        BrowserWebChromeClient(viewModel).onReceivedTitle(webView, title)
    }

    /** A handler instance for [BrowserWebViewClient.onReceivedSslError]. */
    private fun sslHandler(): SslErrorHandler {
        val constructor = SslErrorHandler::class.java.declaredConstructors
            .first { it.parameterCount == 0 }
        constructor.isAccessible = true
        return constructor.newInstance() as SslErrorHandler
    }

    @Test
    fun start_setsUrlAndProgress() {
        val viewModel = vm()
        viewModel.start("https://start.com")
        assertEquals("https://start.com", viewModel.state.value.url)
        assertEquals(0, viewModel.state.value.progress)
    }

    @Test
    fun start_newUrl_clearsPreviousPageStateAndAllowsHistoryAgain() {
        val viewModel = vm()
        viewModel.start("https://badssl.com/")
        reportTitle(viewModel, "https://badssl.com/", "Privacy error")
        viewModel.onBlockedRequest()
        val json = """{"title":"T","content":"<p>article</p>","textContent":"""" + "x".repeat(200) + """"}"""
        viewModel.onArticleExtracted(json)
        compose.waitForIdle()
        viewModel.onHttpRefused("http://badssl.com/")
        viewModel.onLoadError("https://badssl.com/", "SSL error")

        viewModel.start("https://www.theguardian.com/au")

        assertEquals("https://www.theguardian.com/au", viewModel.state.value.url)
        assertEquals(null, viewModel.state.value.error)
        assertEquals(null, viewModel.state.value.refusedUrl)
        assertEquals("", viewModel.state.value.title)
        assertEquals(BrowseMode.WEB, viewModel.state.value.mode)
        assertEquals(null, viewModel.state.value.readerArticle)
        assertEquals(0, viewModel.state.value.blockedCount)
        assertEquals(0, viewModel.state.value.progress)
        assertEquals(null, viewModel.state.value.status)
        // A failed load must not suppress history for the page that replaced it.
        reportTitle(viewModel, "https://www.theguardian.com/au", "News")
        viewModel.onPageFinished("https://www.theguardian.com/au")
        compose.waitForIdle()
        assertEquals(listOf("https://www.theguardian.com/au" to "News"), history.visits)
    }

    @Test
    fun progressAndTitle_forwardToState() {
        val viewModel = vm()
        viewModel.onProgress(40)
        viewModel.onTitle("Hello")
        assertEquals(40, viewModel.state.value.progress)
        assertEquals("Hello", viewModel.state.value.title)
    }

    @Test
    fun httpRefused_setsHttpsError() {
        val viewModel = vm()
        viewModel.onHttpRefused("http://insecure.com")
        assertEquals(true, viewModel.state.value.error != null)
        assertEquals("http://insecure.com", viewModel.state.value.refusedUrl)
    }

    @Test
    fun loadError_setsError_retryClears() {
        val viewModel = vm()
        viewModel.onLoadError("https://example.com/", "net down")
        assertTrue(viewModel.state.value.error != null)
        viewModel.retry()
        assertEquals(null, viewModel.state.value.error)
    }

    @Test
    fun loadError_movesUrlToTheFailingDestination() {
        val viewModel = vm()
        viewModel.start("https://previous.example/")

        viewModel.onLoadError("https://failing.example/", "net down")

        // The strip names the destination the error replaced, not the page
        // that was still current when the callback arrived.
        assertEquals("https://failing.example/", viewModel.state.value.url)
    }

    @Test
    fun sslError_movesUrlToTheFailingDestination() {
        val viewModel = vm()
        viewModel.start("https://previous.example/")

        viewModel.onSslError("https://expired.example/")

        assertEquals("https://expired.example/", viewModel.state.value.url)
    }

    @Test
    fun loadError_thenPageFinished_doesNotRecordVisit() {
        val viewModel = vm()
        viewModel.start("https://en.wikipedia.orgexample.com/")
        viewModel.onTitle("Web page not available")
        viewModel.onLoadError(
            "https://en.wikipedia.orgexample.com/",
            "net::ERR_NAME_NOT_RESOLVED",
        )
        // Android still delivers onPageFinished for the generated error page.
        viewModel.onPageFinished("https://en.wikipedia.orgexample.com/")
        compose.waitForIdle()
        assertEquals(emptyList<Pair<String, String>>(), history.visits)
    }

    @Test
    fun httpRefused_thenPageFinished_doesNotRecordVisit() {
        val viewModel = vm()
        viewModel.onHttpRefused("http://insecure.example/")
        viewModel.onPageFinished("http://insecure.example/")
        compose.waitForIdle()
        assertEquals(emptyList<Pair<String, String>>(), history.visits)
    }

    @Test
    fun sslError_afterPageFinished_doesNotLeaveVisitInRecents() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, BrowserDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .build()
        try {
            val viewModel = track(
                BrowseViewModel(
                    HistoryRepository(db.historyDao(), Clock.systemUTC()),
                    bookmarks,
                    settings,
                    BlocklistState(),
                ),
            )
            val webView = WebView(context)
            val client = BrowserWebViewClient(
                blocklist = { emptySet() },
                blockingEnabled = { false },
                events = viewModel,
            )
            viewModel.start("https://expired.badssl.com/")
            webView.loadUrl("https://expired.badssl.com/")
            // Android delivers the finish before the SSL error that cancels the
            // expired certificate: the visit the finish wrote must be retracted,
            // or a page that never loaded sits in Recents.
            client.onPageFinished(webView, "https://expired.badssl.com/")
            client.onReceivedSslError(webView, sslHandler(), null)
            compose.waitForIdle()
            testDispatcher.scheduler.advanceUntilIdle()
            assertEquals(0, runBlocking { db.historyDao().count() })
        } finally {
            db.close()
        }
    }

    @Test
    fun sslError_forAnotherPage_keepsTheFinishedPagesVisit() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, BrowserDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .build()
        try {
            val viewModel = track(
                BrowseViewModel(
                    HistoryRepository(db.historyDao(), Clock.systemUTC()),
                    bookmarks,
                    settings,
                    BlocklistState(),
                ),
            )
            val client = BrowserWebViewClient(
                blocklist = { emptySet() },
                blockingEnabled = { false },
                events = viewModel,
            )
            viewModel.start("https://loaded.example/")
            client.onPageFinished(WebView(context), "https://loaded.example/")
            // The next navigation fails before it finishes: the visit the
            // previous page earned belongs to that page, not to this failure.
            val failing = WebView(context)
            failing.loadUrl("https://expired.badssl.com/")
            client.onReceivedSslError(failing, sslHandler(), null)
            compose.waitForIdle()
            testDispatcher.scheduler.advanceUntilIdle()
            assertEquals(1, runBlocking { db.historyDao().count() })
        } finally {
            db.close()
        }
    }

    @Test
    fun pageFinished_cleanLoad_recordsExactlyOnce() {
        val viewModel = vm()
        viewModel.start("https://example.com/")
        reportTitle(viewModel, "https://example.com/", "Example Domain")
        viewModel.onPageFinished("https://example.com/")
        compose.waitForIdle()
        assertEquals(listOf("https://example.com/" to "Example Domain"), history.visits)
    }

    @Test
    fun loadError_retry_thenPageFinished_recordsExactlyOnce() {
        val viewModel = vm()
        viewModel.start("https://en.wikipedia.orgexample.com/")
        viewModel.onLoadError("https://en.wikipedia.orgexample.com/", "net down")
        viewModel.onPageFinished("https://en.wikipedia.orgexample.com/")
        compose.waitForIdle()
        // Retry is a fresh attempt: a successful load after it records once.
        viewModel.retry()
        reportTitle(viewModel, "https://example.com/", "Example Domain")
        viewModel.onPageFinished("https://example.com/")
        compose.waitForIdle()
        assertEquals(listOf("https://example.com/" to "Example Domain"), history.visits)
    }

    @Test
    fun pageFinished_recordsVisit_andTracksCurrentUrl() {
        val viewModel = vm()
        viewModel.start("https://start.com")
        reportTitle(viewModel, "https://visited.com", "Visited")
        viewModel.onPageFinished("https://visited.com")
        compose.waitForIdle()
        assertEquals(listOf("https://visited.com" to "Visited"), history.visits)
        assertEquals("https://visited.com", viewModel.currentUrl())
    }

    @Test
    fun pageFinished_withoutATitleForThePage_recordsBlankNotThePreviousPagesTitle() {
        val viewModel = vm()
        reportTitle(viewModel, "https://a.example/", "A title")
        // B's title has not arrived yet; A's must not be attached to B.
        viewModel.onPageFinished("https://b.example/")
        compose.waitForIdle()
        assertEquals(listOf("https://b.example/" to ""), history.visits)
    }

    @Test
    fun pageFinished_titledBeforeTheFinish_recordsTheTitleForThatPage() {
        val viewModel = vm()
        reportTitle(viewModel, "https://a.example/", "A title")
        reportTitle(viewModel, "https://b.example/", "B title")
        viewModel.onPageFinished("https://b.example/")
        compose.waitForIdle()
        assertEquals(listOf("https://b.example/" to "B title"), history.visits)
    }

    @Test
    fun pageFinished_inReaderMode_doesNotRecordHistory() {
        val viewModel = vm()
        viewModel.start("https://article.com")
        val json = """{"title":"T","content":"<p>article</p>","textContent":"""" + "x".repeat(200) + """"}"""
        viewModel.onArticleExtracted(json)
        compose.waitForIdle()
        val before = history.visits.size
        viewModel.onPageFinished("https://article.com")
        compose.waitForIdle()
        assertEquals(before, history.visits.size)
        assertEquals(BrowseMode.READER, viewModel.state.value.mode)
        assertEquals(1, viewModel.state.value.pageFinishedToken)
    }

    @Test
    fun adjustZoom_clampsAtBounds() {
        val viewModel = vm()
        viewModel.adjustZoom(-10)
        assertEquals(90, viewModel.state.value.zoom)
        assertEquals(95, viewModel.state.value.pageZoom)
        repeat(9) { viewModel.adjustZoom(-10) }
        assertEquals(50, viewModel.state.value.zoom)
        assertEquals(50, viewModel.state.value.pageZoom)
        viewModel.adjustZoom(-10)
        assertEquals(50, viewModel.state.value.zoom)
        assertEquals(50, viewModel.state.value.pageZoom)
        repeat(30) { viewModel.adjustZoom(10) }
        assertEquals(200, viewModel.state.value.zoom)
        assertEquals(200, viewModel.state.value.pageZoom)
        viewModel.adjustZoom(10)
        assertEquals(200, viewModel.state.value.zoom)
        assertEquals(200, viewModel.state.value.pageZoom)
    }

    @Test
    fun readerDocumentLifecyclePreservesSourceArticleAndHistoryAcrossDuplicates() {
        val tabs = TabManager()
        val source = "https://one.example/article"
        val viewModel = track(BrowseViewModel(history, bookmarks, settings, BlocklistState(), tabs))
        val entry = 42L
        viewModel.start(source, entryToken = entry)
        val request = viewModel.beginReaderRequest(entry)!!
        val generation = viewModel.state.value.readerGeneration
        val webView = WebView(ApplicationProvider.getApplicationContext())
        val client = BrowserWebViewClient({ emptySet() }, { false }, viewModel)
        webView.settings.javaScriptEnabled = true

        // Reader's own start is not an outbound navigation and must not invalidate extraction.
        client.onPageStarted(webView, ReaderDocument.BASE_URL, null)
        assertFalse(webView.settings.javaScriptEnabled)
        assertEquals(generation, viewModel.state.value.readerGeneration)
        val json = """{"title":"T","content":"<p>article</p>","textContent":"${"x".repeat(200)}"}"""
        assertTrue(viewModel.onArticleExtracted(ReaderResult(json, request)))
        assertFalse(viewModel.onArticleExtracted(ReaderResult(json, request)))
        val article = viewModel.state.value.readerArticle
        repeat(2) { client.onPageFinished(webView, ReaderDocument.BASE_URL) }

        assertEquals(BrowseMode.READER, viewModel.state.value.mode)
        assertEquals(article, viewModel.state.value.readerArticle)
        assertEquals(source, viewModel.state.value.url)
        assertEquals(generation, viewModel.state.value.readerGeneration)
        assertEquals("the synthetic origin is not tab identity", source, tabs.state.value.activeTab?.url)
        assertEquals(emptyList<Pair<String, String>>(), history.visits)
        assertFalse(webView.settings.javaScriptEnabled)
        assertEquals(2, viewModel.state.value.pageFinishedToken)

        viewModel.openLinkInNewTab("https://two.example/")
        viewModel.cycleTab(1)
        assertFalse("a replay after a tab switch is stale", viewModel.onArticleExtracted(ReaderResult(json, request)))
        assertEquals(BrowseMode.WEB, viewModel.state.value.mode)
        assertEquals("https://two.example/", viewModel.state.value.url)
        client.onPageStarted(webView, "https://two.example/", null)
        assertTrue(webView.settings.javaScriptEnabled)
    }

    @Test
    fun httpRefusalOrWebViewErrorBeforeStartInvalidatesPendingExtraction() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val failures = listOf<Pair<String, (BrowseViewModel) -> Unit>>(
            "http://one.example/" to { it.onHttpRefused("http://one.example/") },
            "https://one.example/" to { BrowserWebViewClient({ emptySet() }, { false }, it).onReceivedError(
                WebView(context),
                android.webkit.WebViewClient.ERROR_CONNECT,
                "offline",
                "https://one.example/",
            ) },
            "https://one.example/" to { it.onSslError("https://one.example/") },
        )
        failures.forEach { (source, fail) ->
            val viewModel = vm()
            viewModel.start(source, entryToken = 7)
            val request = viewModel.beginReaderRequest(7)!!

            fail(viewModel)

            assertTrue(viewModel.isStale(request))
            val json = """{"title":"T","content":"<p>article</p>","textContent":"${"x".repeat(200)}"}"""
            assertFalse(viewModel.onArticleExtracted(ReaderResult(json, request)))
            assertEquals(BrowseMode.WEB, viewModel.state.value.mode)
            assertEquals(null, viewModel.state.value.readerArticle)
        }
    }

    @Test
    fun refusedMainFrameDestinationInvalidatesAWithoutMovingTheDisplayedUrl() {
        val viewModel = vm()
        val source = "https://one.example/article"
        val refused = "http://insecure.example/destination"
        viewModel.start(source, entryToken = 7)
        val request = viewModel.beginReaderRequest(7)!!
        val client = BrowserWebViewClient({ emptySet() }, { false }, viewModel)

        assertTrue(client.shouldOverrideUrlLoading(
            WebView(ApplicationProvider.getApplicationContext()),
            com.crowleysimon.browser.testing.TestRequest(refused),
        ))
        // No onPageStarted: the attempted destination itself must supersede A.
        assertEquals(source, viewModel.state.value.url)
        assertEquals(refused, viewModel.state.value.refusedUrl)
        assertTrue(viewModel.isStale(request))
        assertFalse(viewModel.onArticleExtracted(ReaderResult(
            """{"title":"A","content":"<p>article</p>","textContent":"${"x".repeat(200)}"}""",
            request,
        )))
        assertEquals(BrowseMode.WEB, viewModel.state.value.mode)
        assertEquals(null, viewModel.state.value.readerArticle)
    }

    @Test
    fun refusedSubframeDoesNotRetargetThePendingExtraction() {
        val viewModel = vm()
        val source = "https://one.example/article"
        viewModel.start(source, entryToken = 7)
        val request = viewModel.beginReaderRequest(7)!!
        val client = BrowserWebViewClient({ emptySet() }, { false }, viewModel)

        client.shouldOverrideUrlLoading(
            WebView(ApplicationProvider.getApplicationContext()),
            com.crowleysimon.browser.testing.TestRequest(
                "http://insecure.example/frame",
                mainFrame = false,
            ),
        )

        assertFalse(viewModel.isStale(request))
        assertTrue(viewModel.onArticleExtracted(ReaderResult(
            """{"title":"A","content":"<p>article</p>","textContent":"${"x".repeat(200)}"}""",
            request,
        )))
    }

    @Test
    fun failedZoomAndNightWritesAreObservableRetryableAndDoNotLoseOptimisticState() = runTest {
        val faults = FailingSettingsDataStore()
        faults.failReads = true
        settings = SettingsStore(faults)
        val viewModel = vm()

        viewModel.adjustZoom(-10)
        viewModel.toggleNight()
        compose.waitForIdle()
        assertEquals(90, viewModel.state.value.zoom)
        assertEquals(95, viewModel.state.value.pageZoom)
        assertTrue(viewModel.state.value.night)
        assertEquals("storage_error", viewModel.state.value.status)
        assertEquals(true, settings.nightMode.first())

        faults.failReads = false
        faults.failWrites = false
        viewModel.adjustZoom(10)
        assertEquals(null, viewModel.state.value.status)
        viewModel.toggleNight()
        compose.waitForIdle()
        assertEquals(100, viewModel.state.value.zoom)
        assertEquals(100, viewModel.state.value.pageZoom)
        assertFalse(viewModel.state.value.night)
        assertEquals(null, viewModel.state.value.status)
        assertFalse(settings.nightMode.first())
    }

    @Test
    fun unrelatedAsyncFailureRetainsExtractionOwnedByActiveNavigation() {
        val viewModel = vm()
        val source = "https://one.example/article"
        viewModel.start(source, entryToken = 7)
        BrowserWebChromeClient(viewModel).onProgressChanged(null, 100)
        viewModel.onPageFinished(source)
        val request = viewModel.beginReaderRequest(7)!!
        viewModel.onSslError("https://other.example/certificate")
        assertFalse(viewModel.isStale(request))
        assertTrue("unrelated SSL errors must remain visible", viewModel.state.value.error != null)
    }

    @Test
    fun unrelatedAsyncFailuresDoNotInvalidatePendingExtraction() {
        val json = """{"title":"A","content":"<p>article</p>","textContent":"${"x".repeat(200)}"}"""
        val failures = listOf<(BrowseViewModel) -> Unit>(
            { it.onHttpRefused("http://one.example/") },
            { it.onHttpRefused("https://one.example.evil.invalid/") },
            { it.onLoadError("https://other.example/", "offline") },
            { it.onLoadError("https://one.example:444/", "offline") },
            { it.onSslError("https://other.example/") },
            { it.onSslError("httpss://one.example/") },
        )
        failures.forEach { fail ->
            val viewModel = vm()
            val source = "https://one.example/article"
            viewModel.start(source, entryToken = 7)
            val request = viewModel.beginReaderRequest(7)!!
            fail(viewModel)
            assertFalse("an unrelated error strip must not invalidate $request", viewModel.isStale(request))
            assertTrue(viewModel.onArticleExtracted(ReaderResult(json, request)))
            assertEquals("A", viewModel.state.value.readerArticle?.title)
        }
    }

    @Test
    fun matchingAsyncFailuresInvalidatePendingExtractionBeforePageStarted() {
        val failures = listOf<(BrowseViewModel) -> Unit>(
            { it.onHttpRefused("https://one.example/article#response") },
            { it.onLoadError("https://ONE.example/article", "offline") },
            { it.onSslError("https://one.example:443/article") },
        )
        failures.forEach { fail ->
            val viewModel = vm()
            viewModel.start("https://one.example/article", entryToken = 7)
            val request = viewModel.beginReaderRequest(7)!!
            fail(viewModel)
            assertTrue(viewModel.isStale(request))
            assertFalse(viewModel.onArticleExtracted(ReaderResult(
                """{"title":"A","content":"<p>article</p>","textContent":"${"x".repeat(200)}"}""",
                request,
            )))
        }
    }

    @Test
    fun pendingNightFailureCannotPublishOverNewerSuccessfulRequest() = runTest {
        val firstUpdate = kotlinx.coroutines.CompletableDeferred<Unit>()
        val releaseFirst = kotlinx.coroutines.CompletableDeferred<Unit>()
        settings = SettingsStore(object : DataStore<Preferences> {
            private var count = 0
            override val data: Flow<Preferences> = kotlinx.coroutines.flow.flowOf(androidx.datastore.preferences.core.emptyPreferences())
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
                if (count++ == 0) {
                    firstUpdate.complete(Unit)
                    releaseFirst.await()
                    throw java.io.IOException("injected first write failure")
                }
                return transform(androidx.datastore.preferences.core.emptyPreferences())
            }
        })
        val viewModel = vm()

        viewModel.toggleNight()
        firstUpdate.await()
        viewModel.toggleNight()
        releaseFirst.complete(Unit)
        compose.waitForIdle()

        assertEquals(false, viewModel.state.value.night)
        assertEquals(null, viewModel.state.value.status)
        assertEquals(false, settings.nightMode.first())
        assertEquals(SettingsStore.WriteOutcome(2L, com.crowleysimon.browser.data.PersistenceOutcome.SAVED), settings.writeOutcome.first())
    }

    @Test
    fun latestNightFailureIsStillObservableAfterOlderSuccess() = runTest {
        val firstUpdate = kotlinx.coroutines.CompletableDeferred<Unit>()
        val releaseFirst = kotlinx.coroutines.CompletableDeferred<Unit>()
        settings = SettingsStore(object : DataStore<Preferences> {
            private var count = 0
            override val data: Flow<Preferences> = kotlinx.coroutines.flow.flowOf(androidx.datastore.preferences.core.emptyPreferences())
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
                if (count++ == 0) {
                    firstUpdate.complete(Unit)
                    releaseFirst.await()
                } else throw java.io.IOException("latest write failed")
                return transform(androidx.datastore.preferences.core.emptyPreferences())
            }
        })
        val viewModel = vm()
        viewModel.toggleNight()
        firstUpdate.await()
        viewModel.toggleNight()
        releaseFirst.complete(Unit)
        compose.waitForIdle()
        assertEquals("storage_error", viewModel.state.value.status)
        assertFalse("a failed latest write retains its optimistic value for retry", settings.nightMode.first())
    }

    @Test
    fun cancellingASettingsWriteDoesNotReportFailure() = runBlocking {
        val write = kotlinx.coroutines.CompletableDeferred<Unit>()
        settings = SettingsStore(object : androidx.datastore.core.DataStore<Preferences> {
            override val data: Flow<Preferences> = MutableStateFlow(androidx.datastore.preferences.core.emptyPreferences())
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
                write.await()
                return transform(androidx.datastore.preferences.core.emptyPreferences())
            }
        })
        val viewModel = vm()
        viewModel.toggleNight()

        viewModel.viewModelScope.cancel()
        write.cancel()

        assertEquals(null, viewModel.state.value.status)
    }

    @Test
    fun saveBookmark_savesAndSetsStatus() {
        val viewModel = vm()
        viewModel.start("https://a.com")
        viewModel.onTitle("A")
        viewModel.saveBookmark()
        compose.waitForIdle()
        assertEquals(listOf("https://a.com" to "A"), bookmarks.saved)
        assertEquals("saved", viewModel.state.value.status)
    }

    @Test
    fun articleExtracted_usable_entersReaderMode() {
        val viewModel = vm()
        viewModel.start("https://a.com")
        val json = """{"title":"T","content":"<p>article</p>","textContent":"""" + "x".repeat(200) + """"}"""
        viewModel.onArticleExtracted(json)
        compose.waitForIdle()
        assertEquals(BrowseMode.READER, viewModel.state.value.mode)
        assertEquals("T", viewModel.state.value.readerArticle?.title)
    }

    @Test
    fun articleExtracted_unusable_staysWebWithMessage() {
        val viewModel = vm()
        viewModel.start("https://a.com")
        viewModel.onArticleExtracted("""{"title":"T","textContent":"short"}""")
        compose.waitForIdle()
        assertEquals(BrowseMode.WEB, viewModel.state.value.mode)
        assertEquals("no_article", viewModel.state.value.status)
    }

    @Test
    fun pageFinished_onDifferentPage_clearsTransientStatus() {
        val viewModel = vm()
        viewModel.start("https://results.example/")
        // A refused extraction leaves a page-scoped transient message...
        viewModel.onArticleExtracted("""{"title":"T","textContent":"short"}""")
        compose.waitForIdle()
        assertEquals("no_article", viewModel.state.value.status)

        // ...but a different page replacing this one clears it; in-page link
        // navigation never calls start(), so onPageFinished is the boundary.
        viewModel.onPageFinished("https://en.wikipedia.org/wiki/Example")
        compose.waitForIdle()
        assertEquals(null, viewModel.state.value.status)
    }

    @Test
    fun articleExtracted_afterRejectedExtraction_clearsNoArticleStatus() {
        val viewModel = vm()
        viewModel.start("https://a.com")
        viewModel.onArticleExtracted("""{"title":"T","textContent":"short"}""")
        compose.waitForIdle()
        assertEquals("no_article", viewModel.state.value.status)

        // A retry that succeeds on the same page must not keep the refusal.
        val json = """{"title":"T","content":"<p>article</p>","textContent":"""" + "x".repeat(200) + """"}"""
        viewModel.onArticleExtracted(json)
        compose.waitForIdle()
        assertEquals(BrowseMode.READER, viewModel.state.value.mode)
        assertEquals(null, viewModel.state.value.status)
    }

    @Test
    fun exitReader_returnsToWebAndBumpsReloadToken() {
        val viewModel = vm()
        viewModel.start("https://a.com")
        val json = """{"title":"T","content":"<p>article</p>","textContent":"""" + "x".repeat(200) + """"}"""
        viewModel.onArticleExtracted(json)
        compose.waitForIdle()
        viewModel.exitReader()
        compose.waitForIdle()
        assertEquals(BrowseMode.WEB, viewModel.state.value.mode)
        assertEquals(1, viewModel.state.value.reloadToken)
    }
    @Test
    fun failedHistoryAndBookmarkWritesDoNotCorruptPageOrShowSaved() {
        val viewModel = vm()
        viewModel.start("https://good.example/")
        history.failWrite = true
        viewModel.onPageFinished("https://good.example/")
        compose.waitForIdle()
        assertEquals("https://good.example/", viewModel.currentUrl())
        assertEquals(emptyList<Pair<String, String>>(), history.visits)
        bookmarks.failWrite = true
        viewModel.saveBookmark()
        compose.waitForIdle()
        assertEquals("storage_error", viewModel.state.value.status)
        assertEquals(emptyList<Pair<String, String>>(), bookmarks.saved)
    }

    @Test
    fun delayedExtraction_rejectedAfterNavigationTabExitReloadAndEntryChanges() {
        val viewModel = vm()
        val json = """{"title":"T","content":"<p>article</p>","textContent":"${"x".repeat(200)}"}"""
        fun result(request: ReaderRequest) = ReaderResult(json, request)
        viewModel.start("https://one.example/", entryToken = 1)
        viewModel.openLinkInNewTab("https://two.example/")
        val navigation = viewModel.beginReaderRequest(1)!!
        viewModel.onNavigationStarted()
        assertFalse(viewModel.onArticleExtracted(result(navigation)))
        assertEquals(BrowseMode.WEB, viewModel.state.value.mode)
        val tab = viewModel.beginReaderRequest(1)!!
        viewModel.cycleTab(1)
        assertFalse(viewModel.onArticleExtracted(result(tab)))
        val reload = viewModel.beginReaderRequest(1)!!
        viewModel.retry()
        assertFalse(viewModel.onArticleExtracted(result(reload)))
        val exit = viewModel.beginReaderRequest(1)!!
        viewModel.exitReader()
        assertFalse(viewModel.onArticleExtracted(result(exit)))
        val previousEntry = viewModel.beginReaderRequest(1)!!
        viewModel.start("https://four.example", entryToken = 2)
        assertFalse(viewModel.onArticleExtracted(result(previousEntry)))
    }

    @Test
    fun readerRequest_uniqueAndSameEntryReentryIsNotAChange() {
        val viewModel = vm()
        viewModel.start("https://one.example/", entryToken = 1)
        val first = viewModel.beginReaderRequest(1)!!
        assertTrue(viewModel.onArticleExtracted(ReaderResult("{}", first)))
        val second = viewModel.beginReaderRequest(1)!!
        assertTrue(first.requestId < second.requestId)
        viewModel.start("https://ignored.example/", entryToken = 1)
        assertFalse(viewModel.isStale(second))
        viewModel.onNavigationStarted()
        assertTrue(viewModel.isStale(second))
    }

    @Test
    fun readerRequest_replayedResultIsRejected() {
        val viewModel = vm()
        viewModel.start("https://one.example/", entryToken = 1)
        val request = viewModel.beginReaderRequest(1)!!
        val result = ReaderResult("{}", request)
        assertTrue(viewModel.onArticleExtracted(result))
        assertEquals("no_article", viewModel.state.value.status)
        assertFalse(viewModel.onArticleExtracted(result.copy(json = "not a duplicate")))
        assertEquals("no_article", viewModel.state.value.status)
    }

    @Test
    fun readerTransition_resetsBusyBeforeInvalidatingPendingRequest() {
        val viewModel = vm()
        viewModel.start("https://one.example/", entryToken = 1)
        var busy = false
        viewModel.setReaderTransitionListener { busy = false }
        viewModel.beginReaderRequest(1)!!
        busy = true

        viewModel.onNavigationStarted()

        assertFalse(busy)
        assertTrue(viewModel.beginReaderRequest(1) != null)
    }

}
