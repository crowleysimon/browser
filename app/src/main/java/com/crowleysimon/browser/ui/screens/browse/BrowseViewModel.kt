package com.crowleysimon.browser.ui.screens.browse

import android.os.Bundle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.crowleysimon.browser.block.BlocklistState
import com.crowleysimon.browser.data.BookmarkSource
import com.crowleysimon.browser.data.HistorySource
import com.crowleysimon.browser.reader.ReaderDocument
import com.crowleysimon.browser.settings.SettingsStore
import com.crowleysimon.browser.ui.tabs.BrowserTab
import com.crowleysimon.browser.ui.tabs.TabManager
import com.crowleysimon.browser.web.ClientEvents
import com.crowleysimon.browser.web.DiscoveredFeed
import com.crowleysimon.browser.web.FeedDiscovery
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

enum class BrowseMode { WEB, READER }

data class BrowseState(
    val url: String = "",
    val title: String = "",
    val progress: Int = 0,
    val blockedCount: Int = 0,
    val refusedUrl: String? = null,
    val error: String? = null,
    val zoom: Int = 100,
    val pageZoom: Int = 100,
    val night: Boolean = false,
    val mode: BrowseMode = BrowseMode.WEB,
    val readerArticle: com.crowleysimon.browser.reader.Article? = null,
    val reloadToken: Int = 0,
    val status: String? = null,
    val linkMode: Boolean = false,
    val links: List<String> = emptyList(),
    val selectedLink: Int = 0,
    val activeTabId: String? = null,
    val tabIndex: Int = 0,
    val tabCount: Int = 0,
    val feeds: List<DiscoveredFeed> = emptyList(),
    val pageFinishedToken: Int = 0,
    /** Invalidates JavaScript callbacks before navigation, tabs, reload, or Reader exit. */
    val readerGeneration: Int = 0,
    val autoReaderTriggerToken: Int = 0,
    val pendingExternalFeedUrl: String? = null,
)

data class ReaderRequest(
    val requestId: Long,
    val tabId: String,
    val url: String,
    val entryToken: Long,
    val loadGeneration: Int,
)

data class ReaderResult(val json: String, val request: ReaderRequest)

/**
 * Holds browsing state; doubles as the [ClientEvents] sink for the WebView
 * clients. Thin: every decision lives in pure helpers.
 */
@HiltViewModel
class BrowseViewModel @Inject constructor(
    private val history: HistorySource,
    private val bookmarks: BookmarkSource,
    private val settings: SettingsStore,
    val blocklistState: BlocklistState,
    private val tabManager: TabManager = TabManager(),
) : ViewModel(), ClientEvents {
    private val _state = MutableStateFlow(BrowseState())
    val state: StateFlow<BrowseState> = _state

    /**
     * True once the current load has reported a failure. Android still
     * delivers [onPageFinished] for the generated error page; while this is
     * set, that finish must not enter history. [retry] clears it so a
     * successful retry records normally.
     */
    private var loadFailed = false

    /**
     * The last title the WebView reported and the URL it reported it for.
     * `onReceivedTitle` can arrive after the [onPageFinished] of the page it
     * describes (or while the previous page is still current), so a recorded
     * visit may only use a title captured for its own URL.
     */
    private var capturedTitle: Pair<String, String>? = null

    /**
     * The URL of the visit this load wrote, so a failure that arrives after
     * [onPageFinished] can take that visit back. Android can report the SSL
     * error of a cancelled certificate after the error page finishes; without
     * this, the failed page keeps the visit the finish recorded.
     */
    private var recordedVisit: String? = null

    /**
     * Set when Browser was launched via `ACTION_VIEW` with `EXTRA_READER_MODE`.
     * Consumed once on the first successful [onPageFinished] to trigger Reader.
     */
    private var autoReaderPending = false

    /**
     * The Browse navigation entry this ViewModel last started. A re-entry
     * (Back from Address, Page actions or Tabs) keeps the same token and must
     * keep the session's page; a new destination (Address submitting a URL, a
     * tab switch, a row opened from a list) replaces the entry and gets a new
     * token.
     */
    private var nextReaderRequest = 0L
    private var activeReaderRequest: ReaderRequest? = null
    private var startedEntryToken = NO_ENTRY_TOKEN
    /** The navigating or attempted document, independently of the displayed or error URL. */
    private var readerNavigationUrl = ""

    init {
        viewModelScope.launch {
            settings.blocklistEnabled.collect { blocklistState.enabled = it }
        }
        viewModelScope.launch {
            settings.nightMode.collect { night -> _state.value = _state.value.copy(night = night) }
        }
        viewModelScope.launch {
            settings.textZoomPercent.collect { zoom -> _state.value = _state.value.copy(zoom = zoom) }
        }
        viewModelScope.launch {
            settings.pageZoomPercent.collect { zoom -> _state.value = _state.value.copy(pageZoom = zoom) }
        }
        viewModelScope.launch {
            tabManager.state.collect { tabsState ->
                _state.value = _state.value.copy(
                    activeTabId = tabsState.activeTabId,
                    tabIndex = tabsState.activeIndex.coerceAtLeast(0),
                    tabCount = tabsState.count,
                )
            }
        }
    }

    /**
     * Issues identity that must match when a JavaScript result arrives. Exhaustion
     * resets to 1: identity also includes URL, tab, entry and a bounded generation.
     */
    fun beginReaderRequest(entryToken: Long): ReaderRequest? {
        val current = _state.value
        val tabId = current.activeTabId ?: return null
        if (current.mode != BrowseMode.WEB || activeReaderRequest != null) return null
        if (current.url.isBlank()) return null
        nextReaderRequest = if (nextReaderRequest == Long.MAX_VALUE) 1L else nextReaderRequest + 1L
        return ReaderRequest(nextReaderRequest, tabId, current.url, entryToken, current.readerGeneration).also {
            activeReaderRequest = it
        }
    }

    private var readerTransition: () -> Unit = {}

    /**
     * Invalidates pending callbacks before changing the state they captured. The screen owns
     * only the presentation latch; this synchronous signal cannot fall behind a Flow emission.
     */
    private fun invalidateReader() {
        activeReaderRequest = null
        readerTransition()
        _state.value = _state.value.copy(readerGeneration = _state.value.readerGeneration + 1)
    }

    fun setReaderTransitionListener(listener: () -> Unit) {
        readerTransition = listener
    }

    fun onWebViewDisposed() = invalidateReader()

    override fun onNavigationStarted() = invalidateReader()

    override fun onNavigationRequested(url: String) {
        if (url.isNotEmpty()) readerNavigationUrl = url
    }

    /**
     * Called by the screen on entry: adopts the URL it is given for a new
     * navigation entry, or keeps the session's page when the same entry
     * re-enters.
     *
     * Not only on first run. `AddressViewModel.navigateTo` reuses the same
     * `Screen.Browse` entry to avoid stacking pages, every `Screen.Browse` has
     * the same `saveKey()`, and so this ViewModel survives the navigation --
     * which used to mean a new URL was ignored and the previous page stayed
     * loaded, contradicting AddressViewModel's own KDoc. A new entry adopts its
     * url; the same entry returning from Address, Page actions or Tabs keeps
     * the page the tab actually navigated to (and its reader state) instead of
     * reloading the stale argument.
     */
    fun start(
        initialUrl: String,
        autoReader: Boolean = false,
        entryToken: Long? = null,
    ) {
        // The same entry re-entering composition (Back from an overlay, or a
        // configuration recreation) is not a new destination. Its page and
        // reader state belong to the session, not to the stale Screen.Browse
        // argument captured when the tab was opened.
        if (entryToken != null && entryToken == startedEntryToken) return
        if (initialUrl.isEmpty()) return
        invalidateReader()
        startedEntryToken = entryToken ?: NO_ENTRY_TOKEN
        val tab = tabManager.ensureActiveTab(initialUrl)
        readerNavigationUrl = tab.url
        val tabsState = tabManager.state.value
        // Every field below belongs to the page that produced it. Every load --
        // including reopening the same URL -- starts a fresh page, so none of it
        // (including the failure latch that suppresses history) may survive.
        loadFailed = false
        capturedTitle = null
        recordedVisit = null
        autoReaderPending = autoReader
        _state.value = _state.value.copy(
            url = tab.url,
            title = tab.title,
            progress = 0,
            blockedCount = 0,
            refusedUrl = null,
            error = null,
            mode = BrowseMode.WEB,
            readerArticle = null,
            status = null,
            linkMode = false,
            links = emptyList(),
            selectedLink = 0,
            activeTabId = tab.id,
            tabIndex = tabsState.activeIndex.coerceAtLeast(0),
            tabCount = tabsState.count,
            feeds = emptyList(),
            pendingExternalFeedUrl = null,
        )
    }

    /** Saves the current WebView state snapshot for the active tab. */
    fun saveActiveTabWebViewState(bundle: Bundle) {
        val tabId = _state.value.activeTabId ?: return
        tabManager.saveWebViewState(tabId, bundle)
    }

    /** Returns the saved WebView state for the active tab, if any. */
    fun activeTabWebViewState(): Bundle? =
        _state.value.activeTabId?.let(tabManager::getWebViewState)

    /** Cycles to the previous/next tab when multiple tabs are open. */
    fun cycleTab(delta: Int): BrowserTab? {
        val target = tabManager.cycleTab(delta) ?: return null
        readerNavigationUrl = target.url
        invalidateReader()
        val tabsState = tabManager.state.value
        loadFailed = false
        capturedTitle = null
        recordedVisit = null
        autoReaderPending = false
        _state.value = _state.value.copy(
            url = target.url,
            title = target.title,
            progress = 0,
            blockedCount = 0,
            refusedUrl = null,
            error = null,
            mode = BrowseMode.WEB,
            readerArticle = null,
            status = null,
            linkMode = false,
            links = emptyList(),
            selectedLink = 0,
            activeTabId = target.id,
            tabIndex = tabsState.activeIndex.coerceAtLeast(0),
            tabCount = tabsState.count,
            feeds = emptyList(),
            pendingExternalFeedUrl = null,
        )
        return target
    }

    /** Opens [url] in a new background tab and shows a transient status message. */
    fun openLinkInNewTab(url: String) {
        tabManager.openTab(url, activate = false)
        _state.value = _state.value.copy(
            linkMode = false,
            links = emptyList(),
            selectedLink = 0,
            status = "new_tab",
        )
    }

    /** The URL a (re)created WebView must show: the session's current page. */
    fun currentUrl(): String = _state.value.url

    override fun onProgress(percent: Int) {
        _state.value = _state.value.copy(progress = percent)
    }

    override fun onTitle(title: String) {
        _state.value = _state.value.copy(title = title)
        tabManager.updateActiveTab(title = title)
    }

    /**
     * The title [title] was observed on the page at [url]; remember that so
     * [onPageFinished] can refuse to attach it to a different page.
     */
    override fun onTitle(url: String, title: String) {
        capturedTitle = url to title
        _state.value = _state.value.copy(title = title)
        tabManager.updateActiveTab(title = title)
    }

    override fun onPageFinished(url: String) {
        // A page navigation (for example a touch on a numbered link) replaces
        // the document the overlay was drawn on; stale numbers must not stay.
        if (_state.value.linkMode) exitLinkMode()
        if (ReaderDocument.isReaderDocumentUrl(url)) {
            if (_state.value.mode == BrowseMode.READER) {
                _state.value = _state.value.copy(
                    progress = 100,
                    status = null,
                    pageFinishedToken = _state.value.pageFinishedToken + 1,
                )
            }
            return
        }
        val previousUrl = _state.value.url
        readerNavigationUrl = url
        val leavingReaderForNewPage =
            _state.value.mode == BrowseMode.READER &&
                url.isNotEmpty() &&
                url != "about:blank" &&
                url != previousUrl
        // status is page-scoped: a new page replacing this one must not keep
        // the previous page's transient message (e.g. a stale no-article).
        _state.value = _state.value.copy(
            progress = 100,
            url = url,
            status = null,
            mode = if (leavingReaderForNewPage) BrowseMode.WEB else _state.value.mode,
            readerArticle = if (leavingReaderForNewPage) null else _state.value.readerArticle,
        )
        // Reader loads (base-URL template) must not re-record history (spec §7),
        // but they still replace the document, so page zoom must be reapplied.
        if (_state.value.mode == BrowseMode.READER) {
            _state.value = _state.value.copy(
                pageFinishedToken = _state.value.pageFinishedToken + 1,
            )
            return
        }
        // A failed load finishes on its error page too; recording that would
        // put an unreachable URL and an error-page title into recents and
        // autocomplete suggestions.
        if (loadFailed) return
        val shouldTriggerReader = autoReaderPending
        if (shouldTriggerReader) autoReaderPending = false
        _state.value = _state.value.copy(
            feeds = emptyList(),
            pageFinishedToken = _state.value.pageFinishedToken + 1,
            autoReaderTriggerToken = if (shouldTriggerReader) {
                _state.value.autoReaderTriggerToken + 1
            } else {
                _state.value.autoReaderTriggerToken
            },
        )
        tabManager.updateActiveTab(url = url)
        // Only the title observed for this exact URL: a finish can beat the
        // title callback of the page it ends, leaving the previous page's
        // title in state. Recording blank shows the URL instead of a wrong name.
        val title = capturedTitle?.takeIf { it.first == url }?.second ?: ""
        recordedVisit = url
        viewModelScope.launch {
            if (history.tryRecordVisit(url, title) == com.crowleysimon.browser.data.PersistenceOutcome.FAILED) {
                _state.value = _state.value.copy(status = "storage_error")
            }
        }
    }

    /** Records feeds discovered on the current page from [FeedDiscovery.collectJs]. */
    fun onFeedsDiscovered(raw: String?) {
        _state.value = _state.value.copy(feeds = FeedDiscovery.parseFeeds(raw))
    }

    override fun onExternalFeedUrl(url: String) {
        _state.value = _state.value.copy(pendingExternalFeedUrl = url)
    }

    /** Clears the pending external feed URL after the screen has launched it. */
    fun consumeExternalFeedUrl() {
        _state.value = _state.value.copy(pendingExternalFeedUrl = null)
    }

    /** Reports that no installed app could handle the external feed/share intent. */
    fun onExternalAppUnavailable() {
        _state.value = _state.value.copy(status = "no_feed_app")
    }

    // The error pane replaces the page, so the previous page's identity must
    // not linger in the strip above it. An http refusal arrives from
    // BrowserWebViewClient without a start() reset, so each handler drops
    // the page-scoped fields here. The failing destination also moves into
    // `url`: the failing page's onPageFinished may never arrive (or may have
    // arrived before the failure), so waiting for it would leave the strip
    // naming the page the error replaced. `progress` is deliberately left
    // alone (changing it would fire the night-CSS effect on the hidden
    // WebView). StatusStrip renders the refused/failing destination while an
    // error shows, so a late title/blocked callback cannot resurrect the old
    // page there either.
    /** Canonical HTTP(S) document equality, never scheme or string-prefix aliases. */
    private fun sameDocument(first: String, second: String): Boolean {
        val a = first.toHttpUrlOrNull()?.newBuilder()?.fragment(null)?.build() ?: return false
        val b = second.toHttpUrlOrNull()?.newBuilder()?.fragment(null)?.build() ?: return false
        return a == b
    }

    private fun failureTouchesReader(url: String): Boolean {
        // A legacy callback without a URL still describes the current main-frame load.
        if (url.isEmpty()) return true
        return listOfNotNull(activeReaderRequest?.url, readerNavigationUrl)
            .any { candidate -> sameDocument(url, candidate) }
    }

    fun onInvalidWebAddress(url: String) {
        if (failureTouchesReader(url)) invalidateReader()
        loadFailed = true
        retractRecordedVisit(url)
        _state.value = _state.value.copy(
            title = "",
            blockedCount = 0,
            refusedUrl = url,
            error = "invalid_address",
            status = null,
            feeds = emptyList(),
        )
    }

    override fun onHttpRefused(url: String) {
        if (failureTouchesReader(url)) invalidateReader()
        loadFailed = true
        retractRecordedVisit(url)
        _state.value = _state.value.copy(
            title = "",
            blockedCount = 0,
            refusedUrl = url,
            error = "insecure",
            status = null,
            feeds = emptyList(),
        )
    }

    override fun onLoadError(url: String, description: String) {
        if (failureTouchesReader(url)) invalidateReader()
        loadFailed = true
        _state.value = _state.value.copy(
            url = url.ifEmpty { _state.value.url },
            title = "",
            blockedCount = 0,
            error = description,
            status = null,
            feeds = emptyList(),
        )
    }

    override fun onSslError(url: String) {
        if (failureTouchesReader(url)) invalidateReader()
        loadFailed = true
        // The certificate was rejected, so the page cannot load: the visit its
        // finish may have written before this callback arrived must go. Only
        // this page's visit -- an earlier page that finished for real keeps
        // its own.
        retractRecordedVisit(url)
        _state.value = _state.value.copy(
            url = url.ifEmpty { _state.value.url },
            title = "",
            blockedCount = 0,
            error = "SSL error",
            status = null,
            feeds = emptyList(),
        )
    }

    /**
     * Removes the visit the current load wrote, when the load turns out to
     * have failed. [errorUrl] is the page the failure named; a failure for a
     * different page must not take another page's visit with it.
     */
    private fun retractRecordedVisit(errorUrl: String) {
        val url = recordedVisit ?: return
        if (errorUrl.isNotEmpty() && errorUrl != url) return
        recordedVisit = null
        viewModelScope.launch {
            if (history.tryRemoveVisit(url) == com.crowleysimon.browser.data.PersistenceOutcome.FAILED) {
                _state.value = _state.value.copy(status = "storage_error")
            }
        }
    }

    override fun onBlockedRequest() {
        _state.value = _state.value.copy(blockedCount = _state.value.blockedCount + 1)
    }

    fun retry() {
        invalidateReader()
        loadFailed = false
        recordedVisit = null
        _state.value = _state.value.copy(error = null, refusedUrl = null)
    }

    private var settingsWriteGeneration = 0L

    private fun settingsWrite(block: suspend () -> com.crowleysimon.browser.data.PersistenceOutcome) {
        val generation = ++settingsWriteGeneration
        _state.value = _state.value.copy(status = _state.value.status?.takeUnless { it == "storage_error" })
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            val outcome = block()
            // The older write still runs, but cannot publish failure over a newer user's action.
            if (generation == settingsWriteGeneration &&
                outcome == com.crowleysimon.browser.data.PersistenceOutcome.FAILED
            ) {
                _state.value = _state.value.copy(status = "storage_error")
            }
        }
    }

    fun adjustZoom(delta: Int) {
        val current = _state.value
        val nextText = (current.zoom + delta).coerceIn(MIN_ZOOM, MAX_ZOOM)
        val nextPage = (current.pageZoom + delta / 2).coerceIn(MIN_ZOOM, MAX_ZOOM)
        _state.value = current.copy(zoom = nextText, pageZoom = nextPage)
        settingsWrite {
            settings.setZoomPercents(
                nextText,
                nextPage,
                expectedText = current.zoom,
                expectedPage = current.pageZoom,
            )
        }
    }

    /** Applies the requested value before persistence and preserves it with an observable failure. */
    fun toggleNight() {
        val expected = _state.value.night
        _state.value = _state.value.copy(night = !expected)
        settingsWrite { settings.setNightMode(!expected, expected = expected) }
    }

    fun saveBookmark() {
        val current = _state.value
        val url = current.url
        if (url.isEmpty()) return
        viewModelScope.launch {
            val result = bookmarks.trySave(url, current.title.ifBlank { url })
            _state.value = _state.value.copy(
                status = if (result == com.crowleysimon.browser.data.PersistenceOutcome.SAVED) "saved" else "storage_error",
            )
        }
    }

    fun isStale(request: ReaderRequest): Boolean {
        val current = _state.value
        val active = activeReaderRequest
        return active == null || request != active ||
            request.url != readerNavigationUrl ||
            request.loadGeneration != current.readerGeneration ||
            request.entryToken != startedEntryToken ||
            current.mode != BrowseMode.WEB
    }

    /** Result of the injected Readability extraction. False means the initiating load is no longer current. */
    fun onArticleExtracted(result: ReaderResult): Boolean {
        val current = _state.value
        if (isStale(result.request)) return false
        activeReaderRequest = null
        val article = com.crowleysimon.browser.reader.ReaderEngine.parseArticleJson(result.json)
        if (article != null && com.crowleysimon.browser.reader.ReaderEngine.isArticleUsable(article)) {
            // A successful (re)extraction clears any earlier no-article status.
            _state.value = current.copy(
                mode = BrowseMode.READER,
                readerArticle = article,
                status = null,
            )
        } else {
            _state.value = _state.value.copy(status = "no_article")
        }
        return true
    }

    /** Compatibility for deterministic non-WebView unit callers; production always supplies the request. */
    fun onArticleExtracted(json: String): Boolean =
        beginReaderRequest(startedEntryToken)?.let { onArticleExtracted(ReaderResult(json, it)) } ?: false

    /** Turns link mode on before the screen asks the page for its links. */
    fun enterLinkMode() {
        val current = _state.value
        _state.value = current.copy(
            linkMode = true,
            links = emptyList(),
            selectedLink = 0,
            // A fresh attempt starts by collecting; the previous attempt's
            // "No links on this page" must not outlive the mode it describes.
            status = current.status?.takeUnless { it == "no_links" },
        )
    }

    /** The page answered [collectJs][com.crowleysimon.browser.web.LinkMode.collectJs]. */
    fun onLinksFound(raw: String?) {
        if (!_state.value.linkMode) return
        val links = com.crowleysimon.browser.web.LinkMode.parseLinks(raw)
        // A page with nothing to open has no link mode to be in: staying in it
        // would advertise Open/1-9 over a document that never produced a
        // link. Leave the mode and let the strip keep saying why.
        _state.value = _state.value.copy(
            linkMode = links.isNotEmpty(),
            links = links,
            selectedLink = 0,
            status = if (links.isEmpty()) "no_links" else _state.value.status,
        )
    }

    /** Moves the link cursor by [delta], clamped to the numbered links. */
    fun moveLinkSelection(delta: Int) {
        val current = _state.value
        if (!current.linkMode || current.links.isEmpty()) return
        _state.value = current.copy(
            selectedLink = (current.selectedLink + delta).coerceIn(0, current.links.lastIndex),
        )
    }

    /** Leaves link mode, dropping the page's numbered overlay with it. */
    fun exitLinkMode() {
        _state.value = _state.value.copy(linkMode = false, links = emptyList(), selectedLink = 0)
    }

    /**
     * Asks the screen to reload the current page, the same way [exitReader]
     * returns from a reader page. A reader page is a generated document, not
     * the site, so reloading it in place is [exitReader]'s job, not this one's.
     */
    fun reload() {
        if (_state.value.mode != BrowseMode.WEB) return
        invalidateReader()
        _state.value = _state.value.copy(reloadToken = _state.value.reloadToken + 1)
    }

    /** Leaves reader mode and asks the screen to reload the original page. */
    fun exitReader() {
        invalidateReader()
        _state.value = _state.value.copy(
            mode = BrowseMode.WEB,
            readerArticle = null,
            reloadToken = _state.value.reloadToken + 1,
        )
    }

    /** Leaves Reader and invalidates page-scoped callbacks before every numbered-link navigation. */
    fun leaveReaderForNavigation() {
        invalidateReader()
        if (_state.value.mode != BrowseMode.READER) return
        _state.value = _state.value.copy(
            mode = BrowseMode.WEB,
            readerArticle = null,
        )
    }

    companion object {
        private const val NO_ENTRY_TOKEN = 0L
        const val MIN_ZOOM = 50
        const val MAX_ZOOM = 200
    }
}
