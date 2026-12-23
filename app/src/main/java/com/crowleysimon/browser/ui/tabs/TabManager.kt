package com.crowleysimon.browser.ui.tabs

import android.os.Bundle
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * A single open browser tab. The WebView itself is not kept per tab (RAM on
 * the Doov R77 Pro is tight); instead its saved [webViewState] Bundle carries
 * the back/forward list across tab switches, and [url]/[title] survive process
 * death through [TabManager.saveState].
 */
data class BrowserTab(
    val id: String,
    val url: String,
    val title: String = "",
    val webViewState: Bundle? = null,
)

data class TabsState(
    val tabs: List<BrowserTab> = emptyList(),
    val activeTabId: String? = null,
) {
    val activeTab: BrowserTab? get() = tabs.firstOrNull { it.id == activeTabId }
    val activeIndex: Int get() = tabs.indexOfFirst { it.id == activeTabId }
    val count: Int get() = tabs.size
}

/**
 * Process-scoped holder of open tabs. Saves and restores tab metadata (IDs,
 * URLs, titles and the active tab) in the Activity instance-state Bundle just
 * like [com.crowleysimon.browser.ui.nav.Navigator].
 */
@Singleton
class TabManager @Inject constructor() {
    private val _state = MutableStateFlow(TabsState())
    val state: StateFlow<TabsState> = _state.asStateFlow()

    private val lock = Any()
    private var nextId = 1L

    /** Opens a new tab for [url], activating it unless [activate] is false. */
    fun openTab(url: String, activate: Boolean = true): BrowserTab = synchronized(lock) {
        openTabLocked(url, activate)
    }

    private fun openTabLocked(url: String, activate: Boolean): BrowserTab {
        val tab = BrowserTab(id = "tab-${nextId++}", url = url)
        val current = _state.value
        val nextActive = if (activate || current.activeTabId == null) tab.id else current.activeTabId
        _state.value = current.copy(
            tabs = current.tabs + tab,
            activeTabId = nextActive,
        )
        return tab
    }

    /**
     * Activates an existing tab whose URL matches [url], preserving its title
     * and saved WebView state, or opens a new tab if none matches. The
     * check-and-create runs under the same lock as every mutation so a
     * concurrent activation cannot append a duplicate tab.
     */
    fun openOrSwitchTo(url: String): BrowserTab = synchronized(lock) {
        val current = _state.value
        val existing = current.tabs.firstOrNull { it.url == url }
        if (existing != null) {
            _state.value = current.copy(activeTabId = existing.id)
            return@synchronized existing
        }
        openTabLocked(url, activate = true)
    }

    /**
     * Navigates the active tab to [url] (dropping its previous WebView snapshot
     * and title), or opens a first tab if none are open yet.
     */
    fun openInActiveOrNew(url: String): BrowserTab = synchronized(lock) {
        openInActiveOrNewLocked(url)
    }

    private fun openInActiveOrNewLocked(url: String): BrowserTab {
        val current = _state.value
        val activeId = current.activeTabId
        val activeIndex = current.tabs.indexOfFirst { it.id == activeId }
        if (activeIndex < 0) return openTabLocked(url, activate = true)

        val updated = current.tabs[activeIndex].copy(
            url = url,
            title = "",
            webViewState = null,
        )
        val nextTabs = current.tabs.toMutableList().apply { set(activeIndex, updated) }
        _state.value = current.copy(tabs = nextTabs)
        return updated
    }

    /**
     * Ensures an active tab exists for [url] when Browse opens. If the active
     * tab already points at [url], keeps it (preserving its title and saved
     * WebView state); otherwise updates the active tab or opens one.
     */
    fun ensureActiveTab(url: String): BrowserTab = synchronized(lock) {
        val current = _state.value.activeTab
        if (current != null && current.url == url) return@synchronized current
        openInActiveOrNewLocked(url)
    }

    /** Makes [tabId] the active tab, returning it or null if it does not exist. */
    fun switchTo(tabId: String): BrowserTab? = synchronized(lock) {
        val current = _state.value
        val target = current.tabs.firstOrNull { it.id == tabId } ?: return@synchronized null
        _state.value = current.copy(activeTabId = target.id)
        target
    }

    /**
     * Cycles the active tab by [delta] (wrapping at both ends). Returns the new
     * active tab, or null when fewer than two tabs are open.
     */
    fun cycleTab(delta: Int): BrowserTab? = synchronized(lock) {
        val current = _state.value
        if (current.tabs.size < 2) return@synchronized null
        val index = current.activeIndex.coerceAtLeast(0)
        val nextIndex = Math.floorMod(index + delta, current.tabs.size)
        val target = current.tabs[nextIndex]
        _state.value = current.copy(activeTabId = target.id)
        target
    }

    /**
     * Closes [tabId]. If it was active, activates the neighbour at the same
     * position (or the new last tab), or clears the active tab when none remain.
     * Returns the resulting active tab, or null if no tabs remain.
     */
    fun closeTab(tabId: String): BrowserTab? = synchronized(lock) {
        val current = _state.value
        val removedIndex = current.tabs.indexOfFirst { it.id == tabId }
        if (removedIndex < 0) return@synchronized current.activeTab

        val remaining = current.tabs.toMutableList().apply { removeAt(removedIndex) }
        val nextActiveId = when {
            remaining.isEmpty() -> null
            current.activeTabId != tabId -> current.activeTabId
            else -> remaining[removedIndex.coerceAtMost(remaining.lastIndex)].id
        }
        _state.value = TabsState(tabs = remaining, activeTabId = nextActiveId)
        _state.value.activeTab
    }

    /** Closes every open tab. */
    fun closeAllTabs() {
        synchronized(lock) { _state.value = TabsState() }
    }

    /** Keeps the active tab's live [url] and/or [title] in sync with the WebView. */
    fun updateActiveTab(url: String? = null, title: String? = null) {
        synchronized(lock) {
            val current = _state.value
            val activeIndex = current.activeIndex
            if (activeIndex < 0) return
            val existing = current.tabs[activeIndex]
            val updated = existing.copy(
                url = url ?: existing.url,
                title = title ?: existing.title,
            )
            if (updated == existing) return
            val nextTabs = current.tabs.toMutableList().apply { set(activeIndex, updated) }
            _state.value = current.copy(tabs = nextTabs)
        }
    }

    /** Stores a [Bundle] produced by `WebView.saveState` for [tabId]. */
    fun saveWebViewState(tabId: String, webViewState: Bundle) {
        synchronized(lock) {
            val current = _state.value
            val index = current.tabs.indexOfFirst { it.id == tabId }
            if (index < 0) return
            val nextTabs = current.tabs.toMutableList().apply {
                set(index, get(index).copy(webViewState = Bundle(webViewState)))
            }
            _state.value = current.copy(tabs = nextTabs)
        }
    }

    /** Returns the saved `WebView` state for [tabId], if any. */
    fun getWebViewState(tabId: String): Bundle? = synchronized(lock) {
        _state.value.tabs.firstOrNull { it.id == tabId }?.webViewState
    }

    /** Writes open tab metadata into [outState] so tabs survive process death. */
    fun saveState(outState: Bundle) {
        synchronized(lock) {
            val current = _state.value
            val entries = ArrayList(
                current.tabs.map { tab ->
                    Bundle().apply {
                        putString(KEY_TAB_ID, tab.id)
                        putString(KEY_TAB_URL, tab.url)
                        putString(KEY_TAB_TITLE, tab.title)
                    }
                },
            )
            outState.putParcelableArrayList(KEY_TABS, entries)
            outState.putString(KEY_ACTIVE_TAB_ID, current.activeTabId)
            outState.putLong(KEY_NEXT_ID, nextId)
        }
    }

    /** Restores tab metadata written by [saveState]. */
    fun restoreState(savedState: Bundle?) {
        if (savedState == null) return
        synchronized(lock) {
            val entries = savedState.getParcelableArrayList(KEY_TABS, Bundle::class.java) ?: return
            val restored = entries.mapNotNull { bundle ->
                val id = bundle.getString(KEY_TAB_ID) ?: return@mapNotNull null
                val url = bundle.getString(KEY_TAB_URL) ?: return@mapNotNull null
                val title = bundle.getString(KEY_TAB_TITLE).orEmpty()
                BrowserTab(id = id, url = url, title = title)
            }
            val activeId = savedState.getString(KEY_ACTIVE_TAB_ID)
                ?.takeIf { candidate -> restored.any { it.id == candidate } }
                ?: restored.firstOrNull()?.id
            val savedNextId = savedState.getLong(KEY_NEXT_ID, 1L)
            val maxParsedId = restored.mapNotNull { it.id.removePrefix("tab-").toLongOrNull() }
                .maxOrNull() ?: 0L
            nextId = maxOf(savedNextId, maxParsedId + 1L)
            _state.value = TabsState(tabs = restored, activeTabId = activeId)
        }
    }

    private companion object {
        const val KEY_TABS = "tabs.entries"
        const val KEY_ACTIVE_TAB_ID = "tabs.activeTabId"
        const val KEY_NEXT_ID = "tabs.nextId"
        const val KEY_TAB_ID = "id"
        const val KEY_TAB_URL = "url"
        const val KEY_TAB_TITLE = "title"
    }
}
