package com.crowleysimon.browser.ui.screens.address

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.crowleysimon.browser.data.BookmarkSource
import com.crowleysimon.browser.data.HistorySource
import com.crowleysimon.browser.settings.SettingsStore
import com.crowleysimon.browser.ui.nav.Navigator
import com.crowleysimon.browser.ui.nav.Screen
import com.crowleysimon.browser.ui.tabs.TabManager
import com.crowleysimon.browser.web.AddressRules
import com.crowleysimon.browser.web.Engines
import com.crowleysimon.browser.web.SearchEngine
import com.crowleysimon.browser.web.Suggestion
import com.crowleysimon.browser.web.TypedAction
import com.crowleysimon.browser.web.UrlRules
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update

data class AddressState(
    val text: String = "",
    val suggestions: List<Suggestion> = emptyList(),
    /** Select the prefilled text so typing replaces the current URL. */
    val selectAllOnEntry: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class AddressViewModel @Inject constructor(
    private val history: HistorySource,
    private val bookmarks: BookmarkSource,
    settings: SettingsStore,
    private val navigator: Navigator,
    private val tabManager: TabManager = TabManager(),
) : ViewModel() {
    private val _text = MutableStateFlow("")
    private val _state = MutableStateFlow(AddressState())
    private var currentEngine: SearchEngine = SearchEngine.DUCKDUCKGO
    private var openEntryToken: Long? = null
    private var openInNewTab: Boolean = false

    private val suggestionFlow = _text.flatMapLatest { query ->
        combine(
            bookmarks.candidates(query),
            history.candidates(query),
        ) { bm, hist ->
            val ranked = AddressRules.rank(query, bm, hist)
            val typed = typedSuggestion(query)
            if (typed == null) {
                ranked
            } else {
                // The typed intent is the primary row, so Down starts on the
                // action the text names rather than on a stale history row
                // that merely matches it. Everything else stays ranked below,
                // so a moved selection keeps its row.
                listOf(typed) + ranked.filterNot { it.url == typed.url }
            }
        }
    }

    /**
     * The row the field's own text contributes: rewrite the query as a search,
     * or open it as a normalized URL. History and bookmarks remain below it.
     */
    private fun typedSuggestion(query: String): Suggestion? {
        val typed = query.trim()
        if (typed.isEmpty()) return null
        if (UrlRules.isLikelyUrl(typed)) {
            val url = UrlRules.normalize(typed) ?: return null
            return Suggestion(
                url = url,
                // The host is enough to name the destination; the full URL is
                // the row's subtitle, so repeating the typed text here would
                // wrap the title and print the same URL twice.
                title = UrlRules.hostOf(url) ?: typed,
                isBookmark = false,
                typedAction = TypedAction.OPEN,
            )
        }
        return Suggestion(
            url = Engines.searchUrl(currentEngine, typed),
            title = typed,
            isBookmark = false,
            typedAction = TypedAction.SEARCH,
        )
    }

    /**
     * Text is published straight from [onTextChange] rather than combined with
     * [suggestionFlow]: the screen is a controlled field, and waiting for a
     * suggestion DB query before emitting the typed character lets a fast IME
     * commit the next keystroke against stale text, garbling the input.
     * Suggestions are auxiliary and land asynchronously as they resolve.
     */
    val state: StateFlow<AddressState> = _state.asStateFlow()

    init {
        settings.searchEngine
            .onEach { currentEngine = it }
            .launchIn(viewModelScope)
        suggestionFlow
            .onEach { suggestions -> _state.update { it.copy(suggestions = suggestions) } }
            .launchIn(viewModelScope)
    }

    fun onTextChange(text: String) {
        _text.value = text
        _state.update { it.copy(text = text, selectAllOnEntry = false) }
    }

    /**
     * Screen-open reset. The ViewModel is activity-scoped, so it survives both
     * leaving the bar and a configuration recreation. [entryToken] tells the
     * two apart: a recreated composition keeps the same token and the typed
     * query, while a fresh navigation entry gets a new token and starts from
     * the prefill the navigator carries for it (empty unless supplied).
     */
    fun onScreenEntry(entryToken: Long) {
        if (openEntryToken == entryToken) return
        openEntryToken = entryToken
        openInNewTab = navigator.consumeAddressNewTab()
        val prefill = navigator.consumeAddressPrefill().orEmpty()
        _text.value = prefill
        _state.update { it.copy(text = prefill, selectAllOnEntry = true) }
    }

    /**
     * OK: open the given suggestion, else browse-or-search the typed text
     * (the list selection lives at screen level now).
     */
    fun activateFocused(suggestion: Suggestion? = null) {
        val url = when {
            suggestion?.typedAction == TypedAction.SEARCH -> {
                val text = state.value.text.trim()
                if (text.isEmpty()) return
                Engines.searchUrl(currentEngine, text)
            }
            suggestion != null -> suggestion.url
            else -> {
                val text = state.value.text.trim()
                if (text.isEmpty()) return
                if (UrlRules.isLikelyUrl(text)) {
                    UrlRules.normalize(text) ?: text
                } else {
                    Engines.searchUrl(currentEngine, text)
                }
            }
        }
        navigateTo(url)
    }

    /**
     * Routes to a page reusing any existing Browse screen: opening a page from
     * the address bar never stacks stale Browse/Address entries, and the
     * active Browse's WebView is (re)loaded with [url] on recompose.
     */
    private fun navigateTo(url: String) {
        if (openInNewTab) {
            tabManager.openTab(url, activate = true)
            openInNewTab = false
        } else {
            tabManager.openInActiveOrNew(url)
        }
        // Pop the bar (and any Tabs screen directly underneath it) before
        // routing so Back from the page returns to the screen below rather than
        // a spent bar or switcher.
        while (navigator.stack.size > 1 &&
            (navigator.top is Screen.Address || navigator.top is Screen.Tabs)
        ) {
            navigator.pop()
        }
        val browseIndex = navigator.stack.indexOfFirst { it is Screen.Browse }
        if (browseIndex >= 0) {
            navigator.replace(browseIndex, Screen.Browse(url))
        } else {
            navigator.push(Screen.Browse(url))
        }
    }
}
