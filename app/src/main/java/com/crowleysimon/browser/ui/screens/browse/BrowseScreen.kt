package com.crowleysimon.browser.ui.screens.browse

import android.os.Bundle
import android.view.KeyEvent
import android.view.MotionEvent
import android.webkit.WebView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.crowleysimon.browser.R
import com.crowleysimon.browser.ui.LocalAppController
import com.crowleysimon.family.ui.components.Hint
import com.crowleysimon.family.ui.components.HintBar
import com.crowleysimon.family.ui.components.MutedText
import com.crowleysimon.browser.ui.nav.HardwareKey
import com.crowleysimon.browser.ui.nav.Navigator
import com.crowleysimon.browser.ui.nav.Screen
import com.crowleysimon.browser.web.CrossAppIntents
import com.crowleysimon.browser.web.FeedDiscovery
import com.crowleysimon.browser.web.LinkMode
import com.crowleysimon.browser.web.PageZoom
import com.crowleysimon.browser.web.UrlRules
import com.crowleysimon.browser.web.WebViewFactory
import com.crowleysimon.browser.web.scrollPage

/**
 * The Browse screen: auto-hiding status strip + single WebView + HintBar. The
 * WebView would eat D-pad events, so they are intercepted at MainActivity's
 * dispatch and routed through the controller's dpad handler (registered here);
 * Call/`*`/`#` go through key overrides.
 */
@Composable
fun BrowseScreen(
    initialUrl: String,
    navigator: Navigator,
    autoReader: Boolean = false,
    viewModel: BrowseViewModel = androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel(),
) {
    val controller = LocalAppController.current
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val webView = remember { WebViewFactory.create(context, viewModel, viewModel.blocklistState) }
    val pageZoomApplier = remember(webView) { PageZoomApplier(webView::zoomBy) }
    var lastZoomPageToken by remember(webView) { mutableStateOf(state.pageFinishedToken) }
    val readerBusy = remember { mutableStateOf(false) }
    val onReaderTransition: () -> Unit = { readerBusy.value = false }
    val readerEvaluateJs = remember {
        val readability = context.assets.open(com.crowleysimon.browser.reader.ReaderEngine.READABILITY_ASSET)
            .bufferedReader().use { it.readText() }
        val extract = context.assets.open(com.crowleysimon.browser.reader.ReaderEngine.EXTRACT_ASSET)
            .bufferedReader().use { it.readText() }
        com.crowleysimon.browser.reader.ReaderEngine.buildEvaluateJs(readability, extract)
    }

    val entryToken = navigator.topEntryToken
    LaunchedEffect(state.activeTabId, state.url, state.readerGeneration, state.mode, entryToken) {
        onReaderTransition()
        if (state.mode == BrowseMode.WEB) webView.settings.javaScriptEnabled = true
    }
    DisposableEffect(viewModel, onReaderTransition) {
        viewModel.setReaderTransitionListener(onReaderTransition)
        onDispose { viewModel.setReaderTransitionListener {} }
    }

    // Reader toggle shared by the `*` override and the hint bar (busy-guarded).
    val toggleReader: () -> Unit = {
        when (state.mode) {
            com.crowleysimon.browser.ui.screens.browse.BrowseMode.WEB -> {
                if (!readerBusy.value) {
                    val request = viewModel.beginReaderRequest(entryToken)
                    if (request != null) {
                        readerBusy.value = true
                        webView.evaluateJavascript(readerEvaluateJs) { result ->
                            viewModel.onArticleExtracted(
                                ReaderResult(
                                    com.crowleysimon.browser.reader.ReaderEngine.unwrapEvaluateResult(result),
                                    request,
                                ),
                            )
                            // A rejected result still completes this composition's callback.
                            readerBusy.value = false
                        }
                    }
                }
            }

            BrowseMode.READER -> {
                viewModel.exitReader()
                readerBusy.value = false
            }
        }
    }

    // Link mode: `5` asks the page for its visible links, then a digit opens
    // one (OK opens the cursor's link). The page owns the overlay; this only
    // starts/clears it and routes the chosen href through the WebView.
    val openLink: (String) -> Unit = { url ->
        if (!UrlRules.requiresHttpsRefusal(url)) {
            viewModel.exitLinkMode()
            viewModel.leaveReaderForNavigation()
            webView.evaluateJavascript(LinkMode.clearJs(), null)
            webView.loadUrl(url)
        }
    }
    val enterLinks: () -> Unit = {
        viewModel.enterLinkMode()
        webView.evaluateJavascript(LinkMode.collectJs()) { result ->
            viewModel.onLinksFound(result)
            if (viewModel.state.value.links.isNotEmpty()) {
                webView.evaluateJavascript(LinkMode.selectJs(0), null)
            }
        }
    }
    val exitLinks: () -> Unit = {
        viewModel.exitLinkMode()
        webView.evaluateJavascript(LinkMode.clearJs(), null)
    }
    val moveLink: (Int) -> Unit = { delta ->
        viewModel.moveLinkSelection(delta)
        if (viewModel.state.value.links.isNotEmpty()) {
            webView.evaluateJavascript(
                LinkMode.selectJs(viewModel.state.value.selectedLink),
                null,
            )
        }
    }
    val openNumberedLink: (Int) -> Unit = { number ->
        state.links.getOrNull(number - 1)?.let(openLink)
    }
    val openSelectedLink: () -> Unit = {
        state.links.getOrNull(state.selectedLink)?.let(openLink)
    }
    val openSelectedLinkInNewTab: () -> Unit = {
        val url = state.links.getOrNull(state.selectedLink)
        if (url != null && !UrlRules.requiresHttpsRefusal(url)) {
            webView.evaluateJavascript(LinkMode.clearJs(), null)
            viewModel.openLinkInNewTab(url)
        }
    }

    val saveCurrentTabState: () -> Unit = {
        val bundle = Bundle()
        webView.saveState(bundle)
        viewModel.saveActiveTabWebViewState(bundle)
    }
    val loadOrRestoreActiveTab: (String) -> Unit = { url ->
        if (url.isNotEmpty() && UrlRules.requiresHttpsRefusal(url)) {
            viewModel.onHttpRefused(url)
        } else {
            val saved = viewModel.activeTabWebViewState()
            if (saved == null || webView.restoreState(saved) == null) {
                webView.loadUrl(url)
            }
        }
    }
    val switchTab: (Int) -> Unit = { delta ->
        val previousUrl = state.url
        saveCurrentTabState()
        val next = viewModel.cycleTab(delta)
        if (next != null) {
            val topIndex = navigator.stack.lastIndex
            if (topIndex >= 0 && navigator.stack[topIndex] is Screen.Browse) {
                navigator.replace(topIndex, Screen.Browse(next.url))
            }
            if (next.url == previousUrl) {
                loadOrRestoreActiveTab(next.url)
            }
        }
    }
    val openTabs: () -> Unit = {
        saveCurrentTabState()
        navigator.push(Screen.Tabs)
    }
    val openNewTab: () -> Unit = {
        saveCurrentTabState()
        navigator.pushAddress(prefill = null, newTab = true)
    }
    val openPageMore: () -> Unit = {
        saveCurrentTabState()
        navigator.push(Screen.PageMore)
    }

    LaunchedEffect(entryToken, initialUrl, autoReader) {
        viewModel.start(initialUrl, autoReader = autoReader, entryToken = entryToken)
        // Restore the session's current page (returning from Address over an
        // existing Browse), not just the URL this screen was opened with.
        val url = viewModel.currentUrl()
        // The WebView client only sees navigations made from inside the page.
        // A typed non-HTTPS destination must be refused before it is loaded.
        loadOrRestoreActiveTab(url)
    }
    LaunchedEffect(state.pendingExternalFeedUrl) {
        val externalUrl = state.pendingExternalFeedUrl ?: return@LaunchedEffect
        viewModel.consumeExternalFeedUrl()
        runCatching {
            context.startActivity(CrossAppIntents.externalFeedViewIntent(externalUrl))
        }.onFailure {
            viewModel.onExternalAppUnavailable()
        }
    }
    LaunchedEffect(state.zoom) {
        webView.settings.textZoom = state.zoom
    }
    LaunchedEffect(state.pageZoom, state.pageFinishedToken) {
        if (state.pageFinishedToken != lastZoomPageToken) {
            lastZoomPageToken = state.pageFinishedToken
            // WebView page zoom resets on a new document; reapply the stored
            // target from the default baseline once the page has loaded.
            pageZoomApplier.reapply(state.pageZoom)
        } else {
            pageZoomApplier.apply(state.pageZoom)
        }
    }
    LaunchedEffect(state.night) {
        webView.setBackgroundColor(
            if (state.night) WebViewFactory.DARK_BACKGROUND else WebViewFactory.LIGHT_BACKGROUND,
        )
    }
    LaunchedEffect(state.mode, state.readerArticle, state.night) {
        val article = state.readerArticle
        if (state.mode == com.crowleysimon.browser.ui.screens.browse.BrowseMode.READER && article != null) {
            val html = com.crowleysimon.browser.reader.ReaderTemplate.render(
                article = article,
                dark = state.night,
                sourceUrl = state.url,
            )
            webView.settings.javaScriptEnabled = false
            webView.loadDataWithBaseURL(
                com.crowleysimon.browser.reader.ReaderDocument.BASE_URL,
                html,
                "text/html",
                "utf-8",
                null,
            )
        }
    }
    LaunchedEffect(state.reloadToken) {
        if (state.reloadToken > 0) {
            webView.loadUrl(state.url)
        }
    }
    // Night-mode CSS: inject on toggle and re-apply as pages load (idempotent).
    LaunchedEffect(state.night, state.progress) {
        if (state.mode != com.crowleysimon.browser.ui.screens.browse.BrowseMode.WEB) return@LaunchedEffect
        val js = com.crowleysimon.browser.web.PageCss.injectJs(
            if (state.night) com.crowleysimon.browser.web.PageCss.nightOverrideCss() else "",
        )
        webView.evaluateJavascript(js, null)
    }
    LaunchedEffect(state.pageFinishedToken) {
        if (state.pageFinishedToken > 0 && state.mode == BrowseMode.WEB) {
            webView.evaluateJavascript(FeedDiscovery.collectJs()) { result ->
                viewModel.onFeedsDiscovered(result)
            }
        }
    }
    LaunchedEffect(state.autoReaderTriggerToken) {
        if (state.autoReaderTriggerToken > 0 && state.mode == BrowseMode.WEB) {
            toggleReader()
        }
    }

    val overrideOwner = remember { Any() }
    SideEffect {
        controller.setKeyOverride(overrideOwner) { key ->
            when (key) {
                HardwareKey.Star -> {
                    // The error pane replaces the page, so Readability has no
                    // visible page to run on.
                    if (state.error == null) toggleReader()
                    true
                }

                HardwareKey.Pound -> {
                    viewModel.toggleNight()
                    true
                }

                HardwareKey.Call -> {
                    navigator.pushAddress(state.url)
                    true
                }
            }
        }
    }
    DisposableEffect(overrideOwner) {
        onDispose { controller.clearKeyOverride(overrideOwner) }
    }
    DisposableEffect(webView) {
        controller.backHandler = {
            if (state.linkMode) {
                exitLinks()
                true
            } else if (webView.canGoBack()) {
                webView.goBack()
                true
            } else {
                false
            }
        }
        onDispose { controller.backHandler = null }
    }
    DisposableEffect(controller) {
        controller.dpadHandler = { keyCode, firstPress ->
            if (state.linkMode) {
                when (keyCode) {
                    KeyEvent.KEYCODE_DPAD_UP -> {
                        moveLink(-1)
                        true
                    }

                    KeyEvent.KEYCODE_DPAD_DOWN -> {
                        moveLink(1)
                        true
                    }

                    KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> true

                    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                        if (firstPress) openSelectedLink()
                        true
                    }

                    KeyEvent.KEYCODE_5 -> {
                        if (firstPress) exitLinks()
                        true
                    }

                    KeyEvent.KEYCODE_0 -> {
                        if (firstPress) openSelectedLinkInNewTab()
                        true
                    }

                    in KeyEvent.KEYCODE_1..KeyEvent.KEYCODE_9 -> {
                        if (firstPress) openNumberedLink(keyCode - KeyEvent.KEYCODE_0)
                        true
                    }

                    else -> false
                }
            } else {
                when (keyCode) {
                    KeyEvent.KEYCODE_DPAD_UP -> {
                        webView.scrollPage(-1)
                        true
                    }

                    KeyEvent.KEYCODE_DPAD_DOWN -> {
                        webView.scrollPage(1)
                        true
                    }

                    KeyEvent.KEYCODE_DPAD_LEFT -> {
                        if (webView.canGoBack()) webView.goBack()
                        true
                    }

                    KeyEvent.KEYCODE_DPAD_RIGHT -> {
                        if (webView.canGoForward()) webView.goForward()
                        true
                    }

                    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                        if (firstPress) {
                            val refusedUrl = state.refusedUrl
                            if (refusedUrl != null) {
                                navigator.pushAddress(refusedUrl)
                            } else if (state.error != null) {
                                viewModel.retry()
                                webView.reload()
                            } else {
                                navigator.pushAddress(state.url)
                            }
                        }
                        true
                    }

                    KeyEvent.KEYCODE_1 -> {
                        if (firstPress) viewModel.adjustZoom(-10)
                        true
                    }

                    KeyEvent.KEYCODE_3 -> {
                        if (firstPress) viewModel.adjustZoom(10)
                        true
                    }

                    KeyEvent.KEYCODE_2 -> {
                        // The page is hidden while the error pane shows; the
                        // bar advertises no page actions there either.
                        if (firstPress && state.error == null) viewModel.saveBookmark()
                        true
                    }

                    KeyEvent.KEYCODE_4 -> {
                        if (firstPress) switchTab(-1)
                        true
                    }

                    KeyEvent.KEYCODE_5 -> {
                        // The error pane replaces the page, so there is no
                        // visible page to number: 5 must leave OK on the
                        // pane's Retry/Edit action.
                        if (firstPress && state.error == null && state.refusedUrl == null) {
                            enterLinks()
                        }
                        true
                    }

                    KeyEvent.KEYCODE_6 -> {
                        if (firstPress) switchTab(+1)
                        true
                    }

                    KeyEvent.KEYCODE_7 -> {
                        if (firstPress) openPageMore()
                        true
                    }

                    KeyEvent.KEYCODE_8 -> {
                        // Reloading would load the page behind the error pane.
                        if (firstPress && state.error == null) viewModel.reload()
                        true
                    }

                    KeyEvent.KEYCODE_9 -> {
                        if (firstPress) openNewTab()
                        true
                    }

                    KeyEvent.KEYCODE_0 -> {
                        if (firstPress) openTabs()
                        true
                    }

                    else -> false
                }
            }
        }
        onDispose { controller.dpadHandler = null }
    }
    DisposableEffect(Unit) {
        onDispose {
            readerBusy.value = false
            viewModel.onWebViewDisposed()
            webView.settings.javaScriptEnabled = true
            saveCurrentTabState()
            webView.destroy()
        }
    }

    BrowseContent(
        state = state,
        webView = webView,
        onRetry = {
            viewModel.retry()
            webView.reload()
        },
        onEditAddress = { navigator.pushAddress(state.refusedUrl) },
        onAddress = { navigator.pushAddress(state.url) },
        onToggleReader = toggleReader,
        onToggleNight = viewModel::toggleNight,
        onSaveBookmark = viewModel::saveBookmark,
        onEnterLinks = enterLinks,
        onExitLinks = exitLinks,
        onOpenSelectedLink = openSelectedLink,
        onOpenSelectedLinkInNewTab = openSelectedLinkInNewTab,
        onOpenPageMore = openPageMore,
        onReload = viewModel::reload,
        onOpenTabs = openTabs,
    )
}

/** Rendering-only Browse (testable without VM/controller). */
@Composable
fun BrowseContent(
    state: BrowseState,
    webView: WebView,
    onRetry: () -> Unit,
    onEditAddress: () -> Unit,
    onAddress: () -> Unit,
    onToggleReader: () -> Unit,
    onToggleNight: () -> Unit,
    onSaveBookmark: () -> Unit,
    onEnterLinks: () -> Unit,
    onExitLinks: () -> Unit,
    onOpenSelectedLink: () -> Unit,
    onOpenSelectedLinkInNewTab: () -> Unit = {},
    onOpenPageMore: () -> Unit = {},
    onReload: () -> Unit,
    onOpenTabs: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val headerVisible = remember { mutableStateOf(true) }
    val chrome = remember(webView) {
        HeaderScrollController(
            onApply = { headerVisible.value = it },
            scheduleSettle = { runnable, delay ->
                webView.removeCallbacks(runnable)
                webView.postDelayed(runnable, delay)
            },
            cancelSettle = { runnable -> webView.removeCallbacks(runnable) },
        )
    }

    // Every new destination, status message, mode change or error brings the
    // strip back, even if the previous page left it hidden.
    LaunchedEffect(state.url) { chrome.show() }
    LaunchedEffect(state.status) { if (state.status != null) chrome.show() }
    LaunchedEffect(state.mode) { chrome.show() }
    LaunchedEffect(state.error) { if (state.error != null) chrome.show() }
    LaunchedEffect(state.linkMode, state.selectedLink) {
        if (state.linkMode) chrome.show()
    }

    // The strip is in the column above the page and auto-hides on scroll down,
    // giving its height back to the WebView instead of uncovering it. Touch
    // scrolls are held until the gesture settles because resizing the WebView
    // mid-drag cancels Chromium's scroll gesture (see HeaderScrollController).
    DisposableEffect(webView) {
        webView.setOnScrollChangeListener { _, _, scrollY, _, oldScrollY ->
            chrome.onScroll(scrollY, oldScrollY)
        }
        webView.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> chrome.onTouchStart()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> chrome.onTouchEnd()
            }
            false
        }
        onDispose {
            webView.setOnScrollChangeListener(null)
            webView.setOnTouchListener(null)
            chrome.dispose()
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        // The strip owns its own row above the page. When it is visible the
        // page starts below its bottom edge, so the page's first element is
        // never clipped underneath it.
        StatusHeader(
            visible = headerVisible.value,
            state = state,
            modifier = Modifier.fillMaxWidth(),
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .testTag("browse-page"),
        ) {
            if (state.error != null) {
                ErrorPane(
                    state = state,
                    onRetry = onRetry,
                    onEditAddress = onEditAddress,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                androidx.compose.ui.viewinterop.AndroidView(
                    factory = { webView },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        val readLabel = stringResource(R.string.hint_read)
        val webLabel = stringResource(R.string.hint_web)
        val nightLabel = stringResource(R.string.hint_night)
        val saveLabel = stringResource(R.string.hint_save)
        val addressLabel = stringResource(R.string.hint_address)
        val linksLabel = stringResource(R.string.hint_links)
        val moreLabel = stringResource(R.string.hint_more)
        val reloadLabel = stringResource(R.string.hint_reload)
        val openLabel = stringResource(R.string.hint_open)
        val closeLabel = stringResource(R.string.hint_close)
        val tabsLabel = stringResource(R.string.hint_tabs)
        val newTabLabel = stringResource(R.string.hint_open_new_tab)
        val editAddressLabel = stringResource(R.string.browse_error_edit_action)
        val retryLabel = stringResource(R.string.browse_error_retry_action)
        // The page bar carries the page actions plus Address, Links, More,
        // Reload and Tabs. Address is named because it is the only visible
        // route to a new URL for a keypad user who does not guess OK or Call;
        // text zoom moved to Settings as the less central action. Link mode
        // swaps in the link keys so OK and 0 (new tab) are explained in
        // place; the on-page strip names the digits.
        // When the error pane replaces the page, the bar follows the pane: OK
        // edits a refused address or retries a failure, and none of the page
        // actions are advertised because there is no visible page to act on.
        HintBar(
            hints = when {
                state.refusedUrl != null -> listOf(
                    Hint(key = "OK", label = editAddressLabel, onClick = onEditAddress),
                )

                state.error != null -> listOf(
                    Hint(key = "OK", label = retryLabel, onClick = onRetry),
                )

                state.linkMode -> listOf(
                    Hint(key = "OK", label = openLabel, onClick = onOpenSelectedLink),
                    Hint(key = "0", label = newTabLabel, onClick = onOpenSelectedLinkInNewTab),
                    Hint(key = "5", label = closeLabel, onClick = onExitLinks),
                )

                // A Reader document is generated from the page, so `*` leaves
                // it rather than reading it again, and there is no page for
                // Reload to fetch: name the exit and drop the dead key.
                state.mode == BrowseMode.READER -> listOf(
                    Hint(key = "*", label = webLabel, onClick = onToggleReader),
                    Hint(key = "#", label = nightLabel, onClick = onToggleNight),
                    Hint(key = "2", label = saveLabel, onClick = onSaveBookmark),
                    Hint(key = "OK", label = addressLabel, onClick = onAddress),
                    Hint(key = "5", label = linksLabel, onClick = onEnterLinks),
                    Hint(key = "7", label = moreLabel, onClick = onOpenPageMore),
                    Hint(key = "0", label = tabsLabel, onClick = onOpenTabs),
                )

                else -> listOf(
                    Hint(key = "*", label = readLabel, onClick = onToggleReader),
                    Hint(key = "#", label = nightLabel, onClick = onToggleNight),
                    Hint(key = "2", label = saveLabel, onClick = onSaveBookmark),
                    Hint(key = "OK", label = addressLabel, onClick = onAddress),
                    Hint(key = "5", label = linksLabel, onClick = onEnterLinks),
                    Hint(key = "7", label = moreLabel, onClick = onOpenPageMore),
                    Hint(key = "8", label = reloadLabel, onClick = onReload),
                    Hint(key = "0", label = tabsLabel, onClick = onOpenTabs),
                )
            },
        )
    }
}

@Composable
private fun StatusHeader(
    visible: Boolean,
    state: BrowseState,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = slideInVertically(initialOffsetY = { -it }) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { -it }) + fadeOut(),
    ) {
        StatusStrip(state)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun StatusStrip(state: BrowseState) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("browse-status-strip")
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        // The error pane replaces the page: name the refused/failing
        // destination instead of the page it replaced, and suppress the
        // page-scoped lines below (links, progress, status, feeds, blocked
        // count) that belong to that replaced page. The tab indicator is
        // session state, not page identity, so it stays.
        val showingError = state.error != null
        Text(
            text = if (showingError) {
                state.refusedUrl ?: state.url
            } else {
                state.title.ifBlank { state.url }
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
        )
        // A page title must not hide a cross-domain redirect; when it replaces
        // the URL, keep the resolved host visible beneath it.
        val host = UrlRules.hostOf(state.url)
        if (!showingError && state.title.isNotBlank() && host != null) {
            MutedText(text = host)
        }
        if (!showingError && state.linkMode) {
            val target = state.links.getOrNull(state.selectedLink)
            if (target == null) {
                MutedText(text = stringResource(R.string.browse_links_empty))
            } else {
                Text(
                    text = target,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 2,
                )
                MutedText(text = stringResource(R.string.browse_links_hint))
            }
        }
        if (!showingError && state.progress < 100) {
            LinearWavyProgressIndicator(
                progress = { state.progress / 100f },
                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
            )
        }
        if (state.tabCount > 1) {
            MutedText(
                text = stringResource(
                    R.string.browse_tab_indicator,
                    state.tabIndex + 1,
                    state.tabCount,
                ),
            )
        }
        if (!showingError && state.status != null) {
            MutedText(
                text = when (state.status) {
                    "no_article" -> stringResource(R.string.browse_reader_no_article)
                    "new_tab" -> stringResource(R.string.browse_opened_in_new_tab)
                    "no_feed_app" -> stringResource(R.string.browse_no_feed_app)
                    "no_links" -> stringResource(R.string.browse_links_empty)
                    "storage_error" -> stringResource(R.string.browse_save_failed)
                    else -> stringResource(R.string.browse_saved)
                },
            )
        }
        if (!showingError && state.feeds.isNotEmpty()) {
            MutedText(
                text = androidx.compose.ui.res.pluralStringResource(
                    R.plurals.browse_feeds_found,
                    state.feeds.size,
                    state.feeds.size,
                ),
            )
        }
        if (!showingError && state.blockedCount > 0) {
            MutedText(
                text = androidx.compose.ui.res.pluralStringResource(
                    R.plurals.browse_blocked_count,
                    state.blockedCount,
                    state.blockedCount,
                ),
            )
        }
    }
}

@Composable
private fun ErrorPane(
    state: BrowseState,
    onRetry: () -> Unit,
    onEditAddress: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val reason = if (state.refusedUrl != null) {
            stringResource(R.string.browse_error_https)
        } else {
            stringResource(R.string.browse_error_title) + "\n" + (state.error ?: "")
        }
        Text(
            text = reason,
            color = MaterialTheme.colorScheme.error,
        )
        MutedText(
            text = if (state.refusedUrl != null) {
                stringResource(R.string.browse_error_edit_hint)
            } else {
                stringResource(R.string.browse_error_retry_hint)
            },
        )
        // Hardware OK still runs these actions; the button is the touch path
        // that the four-hint bar no longer provides.
        if (state.refusedUrl != null) {
            Button(onClick = onEditAddress) {
                Text(stringResource(R.string.browse_error_edit_action))
            }
        } else {
            Button(onClick = onRetry) {
                Text(stringResource(R.string.browse_error_retry_action))
            }
        }
    }
}

/**
 * Applies page zoom as relative factors from the last percentage applied to a
 * WebView, so a fresh WebView can jump straight to a stored non-default zoom.
 */
internal class PageZoomApplier(
    private val zoomBy: (Float) -> Unit,
) {
    private var appliedPercent = 100

    fun apply(targetPercent: Int) {
        if (targetPercent == appliedPercent) return
        zoomBy(PageZoom.factor(appliedPercent, targetPercent))
        appliedPercent = targetPercent
    }

    fun reapply(targetPercent: Int) {
        appliedPercent = 100
        apply(targetPercent)
    }
}
